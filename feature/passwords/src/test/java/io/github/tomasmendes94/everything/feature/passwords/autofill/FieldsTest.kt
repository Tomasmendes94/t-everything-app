package io.github.tomasmendes94.everything.feature.passwords.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val SITE = "https://example.com"

class FieldsTest {
    private val fields = mutableListOf<Field>()

    private fun web(type: String, vararg words: String, autocomplete: String = "", focused: Boolean = false, origin: String? = SITE, visible: Boolean = true, value: String = "") {
        fields += Field(fields.size, origin, autocomplete.split(' '), type, words.toList(), focused = focused, visible = visible, value = value)
    }

    private fun app(inputType: Int, vararg words: String, hint: String? = null, focused: Boolean = false, value: String = "") {
        fields += Field(fields.size, null, listOfNotNull(hint), null, words.toList(), inputType, focused, value = value)
    }

    /** "0 1 []": the username is the first field, the password the second, and none is for a new one. "-" is none. */
    private fun form() = formIn(fields)?.let { "${it.username?.index ?: "-"} ${it.password?.index ?: "-"} ${it.new.map(Field::index)}" }

    private fun check(what: String?) = assertEquals(what, form())

    // Logins

    @Test fun `a site that says what its fields are`() {
        web("text", autocomplete = "section-a username webauthn", focused = true)
        web("password", autocomplete = "current-password")
        check("0 1 []")
    }

    @Test fun `a site that says nothing`() {
        web("text", "txtUser")
        web("password", "txtPass", focused = true)
        check("0 1 []")
    }

    @Test fun `a site whose names say nothing at all`() {
        web("text", "f1", focused = true)
        web("password", "f2")
        check("0 1 []")
    }

    @Test fun `autocomplete is off`() {
        web("email", "login[email]", autocomplete = "off", focused = true)
        web("password", "login[password]", autocomplete = "off")
        check("0 1 []")
    }

    @Test fun `an app that says what its fields are`() {
        app(0x21, hint = "emailAddress", focused = true)
        app(0x81, hint = "password")
        check("0 1 []")
    }

    @Test fun `an app in Portuguese`() {
        app(0x1, "et_utilizador", "Utilizador", focused = true)
        app(0x81, "et_senha", "Palavra-passe")
        check("0 1 []")
    }

    @Test fun `a bank with a contract number and a code as the password`() {
        app(0x2, "Nº de contrato", focused = true)
        app(0x12, "Código de acesso")
        check("0 1 []")
    }

    @Test fun `an app in German`() {
        app(0x1, "Benutzername")
        app(0x81, "Kennwort", focused = true)
        check("0 1 []")
    }

    @Test fun `the password shows`() {
        web("text", "username")
        web("text", "password", focused = true)
        check("0 1 []")
    }

    @Test fun `a telephone number is the username`() {
        web("tel", "phone", autocomplete = "tel", focused = true)
        web("password", "pw")
        check("0 1 []")
    }

    @Test fun `a search field above a login is left alone`() {
        web("search", "q")
        web("text", "query", "Search")
        web("email", "Email", focused = true)
        web("password", "Password")
        check("2 3 []")
    }

    @Test fun `a login and a sign-up on one page - the one that you are in`() {
        web("email", "login_email")
        web("password", "login_password")
        web("email", "signup_email", focused = true)
        web("password", "signup_password", autocomplete = "new-password")
        check("2 - [3]")
    }

    // In two pages

    @Test fun `only the username`() {
        web("email", "identifierId", autocomplete = "username", focused = true)
        check("0 - []")
    }

    @Test fun `only the username, on a page with a search field`() {
        web("text", "q", "Search")
        web("email", "Email", focused = true)
        check("1 - []")
    }

    @Test fun `then only the password`() {
        web("password", "Passwd", autocomplete = "current-password", focused = true)
        check("- 0 []")
    }

    @Test fun `the password that a page still hides is not filled in`() {
        web("text", "username", focused = true)
        web("password", "password", visible = false)
        check("0 - []")
    }

    // New passwords

    @Test fun `sign up`() {
        web("text", "first_name", "First name")
        web("email", "email", "Email address", focused = true)
        web("password", "password", autocomplete = "new-password")
        web("password", "password_confirmation", autocomplete = "new-password")
        check("1 - [2, 3]")
    }

    @Test fun `sign up, with only names to go by`() {
        app(0x1, "Benutzername", focused = true)
        app(0x81, "Neues Passwort")
        app(0x81, "Passwort wiederholen")
        check("0 - [1, 2]")
    }

    @Test fun `two passwords that say nothing are a new one, twice`() {
        web("text", "user", focused = true)
        web("password", "p1")
        web("password", "p2")
        check("0 - [1, 2]")
    }

    @Test fun `change a password`() {
        web("password", "current_password", autocomplete = "current-password", focused = true)
        web("password", "new_password", autocomplete = "new-password")
        web("password", "confirm", autocomplete = "new-password")
        check("- 0 [1, 2]")
    }

    @Test fun `change a password, in Portuguese`() {
        web("password", "atual", "Palavra-passe atual", focused = true)
        web("password", "nova", "Nova palavra-passe")
        web("password", "conf", "Confirmar nova palavra-passe")
        check("- 0 [1, 2]")
    }

    @Test fun `change a password, and nothing says which is which`() {
        web("password", "a", focused = true)
        web("password", "b")
        web("password", "c")
        check("- 0 [1, 2]")
    }

    // Not for T

    @Test fun `a code from a text message`() {
        web("text", "otp", autocomplete = "one-time-code", focused = true)
        check(null)
    }

    @Test fun `a code in a password field`() {
        web("password", "smsCode", "Verification code", focused = true)
        check(null)
    }

    @Test fun `a code in an app`() {
        app(0x12, "Código SMS", focused = true)
        check(null)
    }

    @Test fun `a card`() {
        web("text", "cardnumber", autocomplete = "cc-number", focused = true)
        web("text", "exp-date", autocomplete = "cc-exp")
        web("password", "cvc", "CVV")
        check(null)
    }

    @Test fun `a card without any help`() {
        web("tel", "Card number", focused = true)
        web("password", "Security code (CVC)")
        check(null)
    }

    @Test fun `only a search field`() {
        web("text", "q", "Search", focused = true)
        check(null)
    }

    @Test fun `an address`() {
        web("text", "name", autocomplete = "name", focused = true)
        web("text", "street", autocomplete = "street-address")
        web("email", "email", autocomplete = "email")
        check(null)
    }

    @Test fun `a forgotten password is not a password`() {
        web("text", "Forgot your password? Type your e-mail address", focused = true)
        check("0 - []")
    }

    @Test fun `nor is a hint for it`() {
        web("text", "Password hint", focused = true)
        check(null)
    }

    @Test fun `a field that shows is a password only when it says so outright`() {
        for (word in listOf("Boarding pass", "Pass number", "Pass-Nr.", "PIN", "Delivery PIN", "Passcode", "Access code", "Palavra-chave")) {
            fields.clear()
            web("text", word, focused = true)
            check(null)
            // Nor is it the username of the login below it.
            web("password", "Password")
            if (word != "Palavra-chave") check(null)
        }
        for (word in listOf("Password", "Passwort", "Palavra-passe", "Senha")) {
            fields.clear()
            web("text", word, focused = true)
            check("- 0 []")
        }
        fields.clear()
        // Android's kind of password that shows. Apps also use it for other things.
        app(0x91, "Booking number", focused = true)
        check(null)
    }

    @Test fun `a code for once in a masked field, also when it says PIN`() {
        for (word in listOf("SMS PIN", "One-time PIN", "2FA PIN", "One-time password", "OTP password", "MFA code", "TOTP", "Verification PIN", "Einmalpasswort", "Einmal-PIN", "EinmalPasswort", "PIN de verificação", "SMS-TAN")) {
            fields.clear()
            web("password", word, focused = true)
            check(null)
        }
        fields.clear()
        web("password", "smsPin", "PIN", focused = true)
        check(null)
    }

    @Test fun `a masked field for a PIN or an access code is a password`() {
        for (word in listOf("PIN", "PIN code", "Código de acesso", "Zugangscode", "Password verification")) {
            fields.clear()
            web("password", word, focused = true)
            check("- 0 []")
        }
    }

    @Test fun `the password once more, alone, is the one of now`() {
        for (word in listOf("Confirm your password", "Verify password", "Confirmar palavra-passe", "Passwort bestätigen")) {
            fields.clear()
            web("password", word, focused = true)
            check("- 0 []")
        }
        fields.clear()
        web("password", "Confirm your new password", focused = true)
        check("- - [0]")
    }

    @Test fun `the password once more, under another one, is a new one`() {
        web("email", "E-mail", focused = true)
        web("password", "Password")
        web("password", "Confirm password")
        check("0 - [1, 2]")
        fields.clear()
        web("password", "Current password", focused = true)
        web("password", "Password")
        web("password", "Repeat password")
        check("- 0 [1, 2]")
    }

    @Test fun `a telephone number as the username, and nothing says so but its name`() {
        for (word in listOf("Phone", "Telemóvel", "Telefone", "Telefon")) {
            fields.clear()
            app(0x3, word, focused = true)
            check(null)
            app(0x81, "Password")
            check("0 1 []")
        }
    }

    @Test fun `a field beside a login gets nothing`() {
        web("text", "q", "Search", focused = true)
        web("email", "Email")
        web("password", "Password")
        check(null)
        fields.clear()
        web("email", "Email")
        web("password", "Password")
        web("text", "otp", autocomplete = "one-time-code", focused = true)
        check(null)
        // Nobody says where the owner is: then the login is the best guess.
        fields.clear()
        web("text", "q", "Search")
        web("email", "Email")
        web("password", "Password")
        check("1 2 []")
    }

    // More than one site on the screen

    @Test fun `a part with a scheme but no domain is on no site`() {
        assertEquals("https://example.com", originOf("https", "example.com", null))
        assertEquals("unknown://example.com", originOf(null, "example.com", SITE))
        assertEquals(SITE, originOf(null, null, SITE))
        assertEquals(SITE, originOf("", "", SITE))
        for (scheme in listOf("data", "blob", "about", "https")) assertNull(Address.read(originOf(scheme, "", SITE)!!))
    }

    @Test fun `a part of another site is not filled in with the rest`() {
        web("text", "username", focused = true)
        web("password", "password", origin = "https://evil.example")
        check("0 - []")
    }

    @Test fun `and not the other way around`() {
        web("text", "username", origin = "https://evil.example")
        web("password", "password", focused = true)
        check("- 1 []")
    }

    @Test fun `the same host without https is another site`() {
        web("text", "username", focused = true)
        web("password", "password", origin = "http://example.com")
        check("0 - []")
    }

    @Test fun `with two sites and no field that you are in, T does not guess`() {
        web("text", "username")
        web("password", "password", origin = "https://evil.example")
        check(null)
    }

    // What was typed

    private fun typed() = typedIn(fields)?.let { "${it.username?.value} ${it.typedPassword}" }

    @Test fun `the new password is the one to keep`() {
        web("text", "username", value = "ana")
        web("password", "current", value = "old")
        web("password", "new", value = "fresh")
        web("password", "repeat", value = "fresh")
        assertEquals("ana fresh", typed())
    }

    @Test fun `not when the two are not the same`() {
        web("password", "new", value = "fresh")
        web("password", "repeat", value = "frehs")
        assertNull(typed())
    }

    @Test fun `a username that the page hides still counts`() {
        web("email", "email", visible = false, value = "ana@example.com")
        web("password", "password", focused = true, value = "secret")
        assertEquals("ana@example.com secret", typed())
        assertEquals("- 1 []", form())
    }

    @Test fun `without focus, the form with a new password`() {
        web("text", "username", value = "ana")
        web("password", "password", value = "filled in")
        web("email", "signup_email", value = "ben@example.com")
        web("password", "p1", autocomplete = "new-password", value = "fresh")
        assertEquals("ben@example.com fresh", typed())
    }

    @Test fun `the username of the page before, by address`() {
        fun before(origin: String) = usernameIn(fields, origin)
        web("text", "username", origin = "https://www.Example.com", value = "ana")
        assertEquals("ana", before("https://example.com"))
        assertNull(before("http://example.com"))
        assertNull(before("https://login.example.com"))
        fields.clear()
        app(0x1, "username", value = "ana")
        assertNull(before("https://example.com"))
        assertEquals("ana", usernameIn(fields, null))
    }

    @Test fun `a username of another site does not`() {
        web("email", "email", value = "ana@example.com", origin = "https://other.example")
        web("password", "password", focused = true, value = "secret")
        assertEquals("null secret", typed())
    }

    @Test fun `the password once more, on a page that has a login elsewhere`() {
        web("email", "email")
        web("password", "password")
        web("text", "Reason")
        web("password", "Confirm your password", focused = true)
        assertEquals("3 []", form()?.substringAfter(' '))
    }
}
