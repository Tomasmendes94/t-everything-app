package io.github.tomasmendes94.everything.feature.passwords.autofill

import io.github.tomasmendes94.everything.core.vault.AppSignature
import io.github.tomasmendes94.everything.core.vault.Login
import java.net.IDN

/** The part of an address that says which site it is. [host] is lower case, punycode, without a dot at the end and without "www.". */
internal data class Address(val scheme: String?, val host: String, /** Null when it is the usual one. */ val port: Int?) {
    override fun toString() = if (port == null) host else "$host:$port"

    companion object {
        private val PARTS = Regex("(?:([A-Za-z][A-Za-z0-9+.-]*)://)?(?:[^/?#\\\\@]*@)?(\\[[0-9A-Fa-f:.]+]|[^/?#\\\\@:\\[\\]\\s]+)(?::(\\d{1,5}))?(?:[/?#\\\\].*)?")

        /** Java also makes a "/" or an "@" of letters that look like one, and that would be another site. */
        private val HOST = Regex("[a-z0-9._-]+|\\[[0-9a-f:.]+]")

        /** Letters that the older rules for names turn into others: a browser goes to another site than the one that Java would make of it. */
        private const val NOT_SURE = "\u00DF\u03C2\u200C\u200D"

        /** Null for anything that is not clearly the address of a site. */
        fun read(text: String): Address? {
            val (scheme, name, port) = PARTS.matchEntire(text.trim())?.destructured ?: return null
            if (name.any { it.lowercaseChar() in NOT_SURE || it == '\u1E9E' }) return null
            val host = try {
                IDN.toASCII(name).lowercase().removeSuffix(".")
            } catch (_: IllegalArgumentException) {
                return null
            }
            if (!HOST.matches(host) || host.startsWith(".") || ".." in host) return null
            val kind = scheme.lowercase().ifEmpty { null }
            val usual = if (kind == "http") 80 else 443
            return Address(kind, withoutWww(host), port.toIntOrNull()?.takeIf { it != usual })
        }

        private fun withoutWww(host: String) = host.removePrefix("www.").takeIf { '.' in it } ?: host
    }
}

/** How sure it is that a login is for whoever asks. */
internal enum class Fit {
    /** T offers it. */
    YES,

    /** Something points that way, but it proves nothing. T only puts it on top of the list to choose from. */
    MAYBE,
    NO,
}

/** Who wants a login, as far as T can know for sure. */
internal sealed interface Asker {
    /** In large letters above the list, and in the question whether you are sure. */
    val name: String

    /** A login that was typed here can be kept: the next time, T knows this place again. */
    val known: Boolean

    fun fit(login: Login): Fit

    /** [login] with this place in it. Only when [known]. */
    fun rememberedIn(login: Login): Login
}

/** A site, in a browser that is on the list. [local]: this device itself, over http, for who makes websites. T offers nothing there by itself. */
internal data class SiteAsker(val host: String, val local: Boolean = false) : Asker {
    override val name get() = host
    override val known get() = !local

    /** Android does not say which port the page came from. So a login that is only for one port is never offered: you choose it. */
    override fun fit(login: Login): Fit {
        val same = login.sites.mapNotNull(Address::read).filter { it.host == host && (it.scheme == null || it.scheme == "https" || it.scheme == "http") }
        return when {
            same.isEmpty() -> Fit.NO
            local || same.none { it.port == null } -> Fit.MAYBE
            else -> Fit.YES
        }
    }

    override fun rememberedIn(login: Login) = login.copy(sites = login.sites + "https://$host")
}

/** Any other app. */
internal data class AppAsker(
    override val name: String,
    /** With the certificate that it is signed with now. */
    val app: AppSignature,
    /** All that Android vouches for: also older ones, whose owner signed that the present one took over. SHA-256, lower-case hex. */
    val certificates: Set<String>,
    /** The same as SHA-512, base64url: Google's exports have those. */
    val sha512: Set<String> = emptySet(),
    /** The field is on a web page inside the app, and this is what the app says about it. It can say anything, so this never opens a door: it only closes some. */
    val page: Page? = null,
) : Asker {
    data class Page(/** Null when it is nothing that T fills in by itself. */ val host: String?, val shown: String)

    override val known get() = page == null

    override fun fit(login: Login): Fit {
        val mine = isMine(login)
        return when {
            // The app is the right one, but its page can be anybody's: a link that was opened inside a chat app, for example.
            mine && (page == null || page.host != null && SiteAsker(page.host).fit(login) == Fit.YES) -> Fit.YES
            mine || login.apps.any { it.packageName == app.packageName } || login.importedApps().any { it.first == app.packageName } -> Fit.MAYBE
            else -> Fit.NO
        }
    }

    private fun isMine(login: Login) = login.apps.any { it.packageName == app.packageName && it.certificate.lowercase() in certificates } ||
        login.importedApps().any { (packageName, hash) -> packageName == app.packageName && hash in sha512 }

    /** T knows an app with this ID, but it was signed by somebody else. */
    fun isOtherThanIn(logins: List<Login>) = logins.none(::isMine) &&
        logins.any { login -> login.apps.any { it.packageName == app.packageName } || login.importedApps().any { (packageName, hash) -> packageName == app.packageName && hash != null } }

    override fun rememberedIn(login: Login) = login.copy(apps = login.apps + app)

    private companion object {
        val APP = Regex("AndroidApp(_\\d+)?")

        /** Each with its own certificate, if the file had one: that has the same number. See ReadCsv. */
        fun Login.importedApps(): List<Pair<String, String?>> = extra.mapNotNull { (name, value) ->
            APP.matchEntire(name)?.let { value to extra["Android certificate SHA-512" + it.groupValues[1]]?.trimEnd('=') }
        }
    }
}

/**
 * Null when T has nothing for this field. [signedBy]: the certificates of [app], as Android read them. [origin] is where the app says that the
 * field is on the web, such as "https://example.com"; null for a field of the app itself.
 */
internal fun askerOf(app: AppAsker, signedBy: Set<String>, origin: String?, browsers: Map<String, Set<String>> = BROWSERS): Asker? {
    val browser = browsers[app.app.packageName]
    val address = origin?.let(Address::read)
    val local = address != null && address.scheme == "http" && address.host == "localhost"
    val site = address?.takeIf { it.scheme == "https" || local }
    return when {
        // Something that only calls itself a browser that T knows gets nothing at all.
        browser != null -> if (signedBy.none { it in browser }) null else site?.let { SiteAsker(it.host, local) }
        origin == null -> app
        else -> app.copy(page = AppAsker.Page(site?.takeIf { !local }?.host, address?.toString() ?: "an unknown address"))
    }
}
