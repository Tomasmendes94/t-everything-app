package io.github.tomasmendes94.everything.feature.passwords.domain

import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Saved
import java.text.Normalizer

/** The address without what says nothing to you: "https://www.example.com/login" is "example.com". */
internal fun host(site: String): String = site.trim().substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@').removePrefix("www.")

/**
 * The places of the letters that are not the same in two hosts, for each of them. What both start with and end with is the same; what is left is compared
 * letter by letter when it is as long in both, and is all different otherwise.
 */
internal fun differing(one: String, other: String): Pair<Set<Int>, Set<Int>> {
    val start = one.commonPrefixWith(other).length
    val end = one.drop(start).commonSuffixWith(other.drop(start)).length
    val here = start until one.length - end
    val there = start until other.length - end
    if (one.length != other.length) return here.toSet() to there.toSet()
    return here.filter { one[it] != other[it] }.toSet().let { it to it }
}

/** What to call it: not every login has a title. */
internal val Login.name: String
    get() = listOf(title, sites.firstOrNull()?.let(::host).orEmpty(), username).firstOrNull { it.isNotBlank() }?.trim() ?: "Without a name"

/** With two versions: the newest one that was not deleted. */
internal val Saved.shown: Login get() = versions.firstNotNullOf { it.login }

/** The logins in which every word of [query] is somewhere in the title, username or sites, in the order of their names. */
internal fun List<Saved>.search(query: String): List<Saved> = searched(query, { saved -> saved.versions.mapNotNull { it.login } }, { it.shown.name })

internal fun <T> List<T>.searched(query: String, logins: (T) -> List<Login>, name: (T) -> String): List<T> {
    val words = query.plain().split(' ').filter { it.isNotEmpty() }
    return filter { one ->
        val text = logins(one).flatMap { listOf(it.title, it.username) + it.sites }.joinToString("\n").plain()
        words.all { it in text }
    }.sortedBy { name(it).plain() }
}

private val ACCENTS = Regex("\\p{Mn}+")

private fun String.plain() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()

/** Something in which versions of a login are not the same, with the value in each of them; null for a version that was deleted. */
internal class Difference(val what: String, val values: List<String?>, val secret: Boolean = false)

/** Empty when they only differ in something that this T does not know. */
internal fun differences(versions: List<Login?>): List<Difference> {
    fun all(what: String, secret: Boolean = false, value: (Login) -> String) = Difference(what, versions.map { it?.let(value) }, secret)
    val extra = versions.flatMap { it?.extra?.keys.orEmpty() }.distinct()
    return buildList {
        add(all("Title") { it.title })
        add(all("Username") { it.username })
        add(all("Password", secret = true) { it.password })
        add(all("Sites") { it.sites.joinToString("\n") })
        add(all("Apps") { login -> login.apps.joinToString("\n") { it.packageName } })
        add(all("Note") { it.note })
        add(all("Never send to a PC") { if (it.neverToPc) "Yes" else "No" })
        add(all("Passkeys") { login -> login.passkeys.joinToString("\n") { it.userName.ifBlank { it.rpId } } })
        add(all("Older passwords", secret = true) { login -> login.oldPasswords.joinToString("\n") { it.password } })
        extra.forEach { name -> add(all(name, secret = true) { it.extra[name].orEmpty() }) }
    }.filter { it.values.filterNotNull().distinct().size > 1 }
}

/** [mine] with the password and the other fields of [theirs], and with what else only [theirs] has. The vault itself keeps the password that goes. */
internal fun takeTheirs(mine: Login, theirs: Login) = mine.copy(
    password = theirs.password,
    sites = (mine.sites + theirs.sites).distinct(),
    apps = (mine.apps + theirs.apps).distinct(),
    note = when {
        theirs.note.trim() in mine.note -> mine.note
        mine.note.trim() in theirs.note -> theirs.note
        else -> mine.note + "\n\n" + theirs.note
    },
    neverToPc = mine.neverToPc || theirs.neverToPc,
    passkeys = (mine.passkeys + theirs.passkeys).distinctBy { it.credentialId },
    extra = mine.extra + theirs.extraBeside(mine),
)

private val IMPORTED_APP = Regex("AndroidApp((?:_\\d+)?)")
private const val IMPORTED_CERTIFICATE = "Android certificate SHA-512"

/** The apps of an import are numbered, each with its certificate. Those that [mine] does not have get a free number, or an app would get the certificate of another one. */
private fun Login.extraBeside(mine: Login): Map<String, String> {
    fun Map<String, String>.apps() = keys.mapNotNull { IMPORTED_APP.matchEntire(it)?.groupValues?.get(1) }.associateWith { getValue("AndroidApp$it") to this["$IMPORTED_CERTIFICATE$it"] }
    val had = mine.extra.apps()
    val all = extra.toMutableMap()
    extra.apps().keys.forEach { all -= listOf("AndroidApp$it", "$IMPORTED_CERTIFICATE$it") }
    (extra.apps().values.toSet() - had.values.toSet()).forEach { (app, certificate) ->
        val number = generateSequence(0) { it + 1 }.map { if (it == 0) "" else "_$it" }
            .first { n -> listOf("AndroidApp$n", "$IMPORTED_CERTIFICATE$n").none { it in mine.extra || it in all } }
        all["AndroidApp$number"] = app
        if (certificate != null) all["$IMPORTED_CERTIFICATE$number"] = certificate
    }
    return all
}

/** What [takeTheirs] loses, in words for the owner. The vault keeps its own list of old passwords and takes none from outside. */
internal fun lostByTakingTheirs(mine: Login, theirs: Login): List<String> {
    val replaced = theirs.extraBeside(mine).filter { (name, value) -> name in mine.extra && mine.extra[name] != value }.keys
    val old = theirs.oldPasswords.map { it.password }.distinct() - (mine.oldPasswords.map { it.password } + mine.password + theirs.password).toSet()
    return listOfNotNull(
        replaced.takeIf { it.isNotEmpty() }?.let { "What your vault has under ${it.joinToString()} is replaced, and T does not keep it." },
        old.takeIf { it.isNotEmpty() }?.let { if (it.size == 1) "One old password in the file stays behind." else "${it.size} old passwords in the file stay behind." },
    )
}
