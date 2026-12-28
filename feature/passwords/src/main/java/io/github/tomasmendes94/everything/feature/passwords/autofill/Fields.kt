package io.github.tomasmendes94.everything.feature.passwords.autofill

import java.text.Normalizer

/** One field that can hold text, with all that the app or the page says about it. */
internal class Field(
    /** Its place in the list that it came in. */
    val index: Int,
    /** Where it is on the web, such as "https://example.com". Null in an app. */
    val origin: String? = null,
    val hints: List<String> = emptyList(),
    /** Of an HTML field: "password", "email"... */
    val type: String? = null,
    /** The names and labels, for people or for programs. */
    val words: List<String> = emptyList(),
    /** Android's kind of field, see [android.text.InputType]. */
    val inputType: Int = 0,
    val focused: Boolean = false,
    val visible: Boolean = true,
    val value: String = "",
) {
    override fun toString() = "Field $index"
}

/** The fields that belong to one login. All of them are on the same site. */
internal class Form(
    val username: Field?,
    /** For the password as it is now. */
    val password: Field?,
    /** For a new password: often twice. */
    val new: List<Field>,
) {
    val fields get() = listOfNotNull(username, password) + new
    override fun toString() = "Form"
}

private enum class Kind {
    USERNAME, MAYBE_USERNAME, PASSWORD, NEW_PASSWORD, ANY_PASSWORD,

    /** "Confirm your password": a new one again, or the one of now when it is alone. */
    REPEATED_PASSWORD,
    SEARCH, OTHER,
}

/**
 * The form that the owner is in, or null when T has no business there. Without a field that has the focus, only when there is just one site on the
 * screen: a page can hold a part of another one, and then T would not know which of the two asks.
 */
internal fun formIn(fields: List<Field>): Form? {
    val focused = fields.firstOrNull { it.focused } ?: fields.firstOrNull() ?: return null
    if (!focused.focused && fields.any { it.origin != focused.origin }) return null
    val origin = focused.origin
    val forms = formsOf(fields.filter { it.origin == origin && (it.visible || it.focused) })
    // In a search field, or one for a code, the login beside it is not what the owner is busy with.
    if (focused.focused) return forms.firstOrNull { form -> form.fields.any { it.focused } }
    return forms.firstOrNull { it.password != null } ?: forms.firstOrNull()
}

/** What was typed: the form with a password in it. A username that is not on the screen counts too: pages put it there for this. */
internal fun typedIn(fields: List<Field>): Form? = fields.groupBy { it.origin }.values.flatMap(::formsOf).filter { it.typedPassword != null }
    .let { forms ->
        // Without focus: a page often fills in its login by itself, but nobody types a new password for nothing.
        forms.firstOrNull { form -> form.fields.any { it.focused } } ?: forms.firstOrNull { form -> form.new.any { it.value.isNotEmpty() } } ?: forms.firstOrNull()
    }

/** The new one if there is one, and only when both times say the same. */
internal val Form.typedPassword: String?
    get() = new.map { it.value }.filter { it.isNotEmpty() }.distinct().let { typed -> if (typed.isEmpty()) password?.value?.ifEmpty { null } else typed.singleOrNull() }

/** What was typed as the username on a page that asks for the password later. */
internal fun usernameIn(fields: List<Field>, origin: String?): String? =
    formsOf(fields.filter { isSameSite(it.origin, origin) }).firstNotNullOfOrNull { form -> form.username?.value?.ifBlank { null } }

/** The first page can be on "www." and the second one not. */
private fun isSameSite(one: String?, other: String?): Boolean {
    if (one == null || other == null) return one == other
    val address = Address.read(one) ?: return false
    return Address.read(other)?.let { it.scheme == address.scheme && it.host == address.host } == true
}

/** [fields] of one site, in the order of the screen. */
private fun formsOf(fields: List<Field>): List<Form> {
    val kinds = fields.map { it to kindOf(it) }
    val forms = mutableListOf<Form>()
    var from = 0
    var i = 0
    while (i < kinds.size) {
        if (!kinds[i].second.isPassword) {
            i++
            continue
        }
        // Passwords that follow each other belong together: now, new, and new again.
        val start = i
        while (i < kinds.size && kinds[i].second.isPassword) i++
        val before = kinds.subList(from, start)
        val username = before.lastOrNull { it.second == Kind.USERNAME } ?: before.lastOrNull()?.takeIf { it.second == Kind.MAYBE_USERNAME }
            ?: before.lastOrNull { it.second == Kind.MAYBE_USERNAME && isEmail(it.first) }
        forms += passwords(username?.first, settled(kinds.subList(start, i)))
        from = i
    }
    if (forms.isEmpty()) {
        // The first page of a login that asks for the password on the next one.
        val sure = kinds.firstOrNull { (field, kind) -> kind == Kind.USERNAME && (!isEmail(field) || field.hints.any { "username" in it.lowercase() }) }
            // Only an e-mail address can also be a newsletter or a message. Then it has to be the one thing that is asked.
            ?: kinds.filter { it.second != Kind.SEARCH }.singleOrNull()?.takeIf { it.second == Kind.USERNAME }
        if (sure != null) forms += Form(sure.first, null, emptyList())
    }
    return forms
}

private val Kind.isPassword get() = this == Kind.PASSWORD || this == Kind.NEW_PASSWORD || this == Kind.ANY_PASSWORD || this == Kind.REPEATED_PASSWORD

/** What each [Kind.REPEATED_PASSWORD] is, now that the others are known. [run]: the passwords that follow each other, because a page can have another login somewhere else. */
private fun settled(run: List<Pair<Field, Kind>>): List<Pair<Field, Kind>> {
    return run.mapIndexed { i, (field, kind) ->
        field to when {
            kind == Kind.REPEATED_PASSWORD -> if (run.size == 1) Kind.PASSWORD else Kind.NEW_PASSWORD
            // The one that is repeated is new too.
            kind == Kind.ANY_PASSWORD && run.getOrNull(i + 1)?.second == Kind.REPEATED_PASSWORD -> Kind.NEW_PASSWORD
            else -> kind
        }
    }
}

private fun passwords(username: Field?, run: List<Pair<Field, Kind>>): Form {
    val new = run.filter { it.second == Kind.NEW_PASSWORD }.map { it.first }
    val now = run.firstOrNull { it.second == Kind.PASSWORD }?.first
    val open = run.filter { it.second == Kind.ANY_PASSWORD }.map { it.first }
    return when {
        open.isEmpty() -> Form(username, now, new)
        // One says that it is new, so the one before it is the old one.
        new.isNotEmpty() -> if (now == null && open.first().index < new.first().index) Form(username, open.first(), open.drop(1) + new) else Form(username, now, open + new)
        now != null -> Form(username, now, open)
        open.size == 1 -> Form(username, open.single(), emptyList())
        open.size == 2 -> Form(username, null, open)
        else -> Form(username, open.first(), open.drop(1))
    }
}

private val USERNAME_HINTS = setOf("username", "newusername", "emailaddress", "email", "webauthn-username")
private val PASSWORD_HINTS = setOf("password", "currentpassword")
private val NEW_PASSWORD_HINTS = setOf("newpassword")
private val NO_INFORMATION = setOf("", "on", "off", "webauthn", "home", "work", "mobile", "shipping", "billing", "nope", "false", "true", "none")

private fun kindOf(field: Field): Kind {
    val secret = field.isSecret()
    // What the maker of the form says outright.
    val hints = field.hints.map { it.lowercase().replace("-", "").replace("_", "") }.filter { it !in NO_INFORMATION && !it.startsWith("section") }
    if (hints.isNotEmpty()) {
        if (hints.any { it in NEW_PASSWORD_HINTS }) return Kind.NEW_PASSWORD
        if (hints.any { it in PASSWORD_HINTS }) return if (field.isCodeOrCard()) Kind.OTHER else Kind.PASSWORD
        if (hints.any { it in USERNAME_HINTS } && !secret) return Kind.USERNAME
        // A telephone number is a username only next to a password.
        if (hints.any { it.startsWith("tel") || it.startsWith("phone") }) return Kind.MAYBE_USERNAME
        if (hints.any { it in OTHER_HINTS || it.startsWith("cc") || it.startsWith("creditcard") || "otp" in it || "onetime" in it || it.startsWith("postal") || it.startsWith("person") }) return Kind.OTHER
    }
    if (field.type == "search") return Kind.SEARCH
    if (field.type != null && field.type !in setOf("", "text", "email", "tel", "password", "number")) return Kind.OTHER
    if (field.isCodeOrCard()) return Kind.OTHER
    // A password that shows is in an ordinary field. But "Type your e-mail address if you forgot your password" is no such field.
    if (secret || field.says(PASSWORD) && !isEmail(field) && !field.says(USERNAME) && !field.says(REMINDER)) {
        return when {
            field.says(NEW) -> Kind.NEW_PASSWORD
            field.says(AGAIN) -> Kind.REPEATED_PASSWORD
            field.says(OLD) -> Kind.PASSWORD
            else -> Kind.ANY_PASSWORD
        }
    }
    return when {
        field.says(SEARCH) -> Kind.SEARCH
        field.says(USERNAME) || isEmail(field) -> Kind.USERNAME
        // A boarding pass, or the PIN of a parcel.
        field.says(ABOUT_YOU) || field.says(ACCESS_CODE) || field.says(PASS) -> Kind.OTHER
        else -> Kind.MAYBE_USERNAME
    }
}

private val OTHER_HINTS = setOf(
    "name", "givenname", "familyname", "additionalname", "honorificprefix", "honorificsuffix", "nickname", "organization", "organizationtitle",
    "streetaddress", "addressline1", "addressline2", "addressline3", "addresslevel1", "addresslevel2", "addresslevel3", "addresslevel4", "country",
    "countryname", "bday", "bdayday", "bdaymonth", "bdayyear", "birthdatefull", "birthdateday", "birthdatemonth", "birthdateyear", "sex", "gender",
    "language", "url", "photo", "transactioncurrency", "transactionamount", "flightnumber", "promocode", "wifipassword",
)

// Whole words in English, Portuguese and German. With a space: words that follow each other.
private val USERNAME = words("user", "username", "userid", "user name", "login", "loginid", "loginname", "loginfmt", "signin", "email", "mail", "e mail", "identifier", "account", "member id",
    "utilizador", "usuario", "nome de utilizador", "nome de usuario", "correio", "conta", "numero de adesao", "numero de cliente", "n cliente", "nif", "cpf", "contrato",
    "benutzer", "benutzername", "nutzername", "anmeldename", "nutzer", "kennung", "kundennummer", "mitgliedsnummer", "konto")

/** Only words that cannot be anything else: a field that shows is filled in on their word alone. */
private val PASSWORD = words("password", "passwd", "passwort", "kennwort", "senha", "palavra passe", "palavrapasse")
private val PASS = words("pass", "passcode")
private val NEW = words("new", "create", "choose", "newpassword", "nova", "novo", "criar", "crie", "neu", "neues", "neuer", "wahlen")
private val AGAIN = words("confirm", "confirmation", "repeat", "retype", "reenter", "again", "verify", "password2", "confirmpassword",
    "confirmar", "confirme", "confirmacao", "repetir", "repita", "wiederholen", "bestatigen", "erneut", "wiederholung")
private val OLD = words("current", "old", "existing", "atual", "actual", "antiga", "aktuell", "aktuelles", "altes", "bisheriges")

/** Good for once. Never a password, whatever else the field says: "SMS PIN", "one-time password". */
private val ONE_TIME = words("otp", "totp", "2fa", "2 fa", "mfa", "two factor", "2 factor", "one time", "onetime", "verificationcode", "verification pin", "security code", "securitycode", "auth code", "authcode",
    "authentication code", "authenticator", "sms", "smscode", "text message", "token", "tan", "codigo de verificacao", "pin de verificacao", "codigo de seguranca", "codigo de confirmacao", "uso unico",
    "bestatigungscode", "sicherheitscode", "einmal", "einmalcode", "einmalpasswort", "einmalkennwort", "einmalpin", "captcha", "voucher", "coupon")
private val VERIFICATION = words("verification", "verificacao", "verifizierung")
private val CODE = words("code", "codigo")
private val CARD = words("cvc", "cvv", "cvv2", "csc", "card", "cardnumber", "cc number", "cc", "creditcard", "iban", "cartao", "kreditkarte", "kartennummer", "karte", "prufnummer", "expiry", "validade")
private val SEARCH = words("search", "query", "q", "find", "pesquisa", "pesquisar", "procurar", "suche", "suchen", "suchbegriff")
private val ABOUT_YOU = words("name", "first name", "firstname", "lastname", "surname", "fullname", "address", "street", "city", "zip", "postcode", "postal", "country", "birthday", "birth", "company", "message",
    "comment", "subject", "amount", "nome", "apelido", "morada", "rua", "cidade", "codigo postal", "pais", "empresa", "mensagem", "assunto", "montante",
    "vorname", "nachname", "adresse", "strasse", "stadt", "ort", "plz", "land", "geburtsdatum", "firma", "nachricht", "betreff", "betrag")

/** What some banks call the password. Only in a field that does not show. */
private val ACCESS_CODE = words("access code", "codigo de acesso", "pin", "zugangscode", "geheimzahl")
private val REMINDER = words("hint", "forgot", "forgotten", "reset", "dica", "esqueceu", "recuperar", "hinweis", "vergessen")

private fun words(vararg words: String) = words.map { " $it " }

private val ACCENTS = Regex("\\p{Mn}+")
private val HUMP = Regex("(?<=[a-z0-9])(?=[A-Z])")
private val NO_LETTER = Regex("[^a-z0-9]+")

/** "loginEmail_1" becomes " login email 1 ". */
private fun plain(text: String) = Normalizer.normalize(text.take(200).replace(HUMP, " "), Normalizer.Form.NFD).replace(ACCENTS, "").lowercase().replace("ß", "ss").replace(NO_LETTER, " ").trim().let { " $it " }

// "Password verification" is the password once more.
private fun Field.isCodeOrCard() = says(CARD) || says(ONE_TIME) || says(VERIFICATION) && !says(PASSWORD) || says(CODE) && !says(ACCESS_CODE)

private fun Field.says(words: List<String>) = this.words.any { own -> plain(own).let { text -> words.any { it in text } } }

private const val CLASS = 0x0f
private const val VARIATION = 0xff0
private const val TEXT = 1
private const val NUMBER = 2

/** Whether what is typed is masked. */
private fun Field.isSecret(): Boolean = type == "password" || when (inputType and CLASS) {
    TEXT -> (inputType and VARIATION) in setOf(0x80, 0xe0) // a password, and one on a web page; 0x90 is one that shows
    NUMBER -> (inputType and VARIATION) == 0x10
    else -> false
}

private fun isEmail(field: Field) = field.type == "email" || field.inputType and CLASS == TEXT && (field.inputType and VARIATION) in setOf(0x20, 0xd0) ||
    field.says(EMAIL) || field.hints.any { it.lowercase().replace("-", "") in setOf("email", "emailaddress") }

private val EMAIL = words("email", "mail", "e mail", "correio")
