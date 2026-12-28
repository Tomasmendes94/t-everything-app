package io.github.tomasmendes94.everything.feature.passwords.passkeys

import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.RequiresApi
import androidx.credentials.provider.CallingAppInfo
import io.github.tomasmendes94.everything.feature.passwords.autofill.AppAsker
import io.github.tomasmendes94.everything.feature.passwords.autofill.BROWSERS
import io.github.tomasmendes94.everything.feature.passwords.autofill.app
import io.github.tomasmendes94.everything.feature.passwords.autofill.vouches
import org.json.JSONArray
import org.json.JSONObject

/** Who asks for a passkey, as Android tells it. */
internal class Caller(
    val app: AppAsker,
    /** The site that a browser on T's list says it speaks for, such as "https://example.com". Null for any other app: that only speaks for itself. */
    val origin: String?,
)

/** What T knows about a [Caller] and the site ([rpId]) that it wants a passkey for. */
internal sealed interface Verdict {
    /** It may have passkeys of [rpId]. [origin] is what T signs. [app]: null for a browser. */
    data class Good(val rpId: String, val origin: String, val app: AppAsker?) : Verdict
    data object Refused : Verdict

    /** The site could not be asked whether the app is its own. */
    data class NoAnswer(val rpId: String) : Verdict
}

private const val LABEL = "[a-z0-9_](?:[a-z0-9_-]*[a-z0-9_])?"

/** The usual name of a site, in lower case and punycode. Browsers send it like that, and anything else gets nothing. */
private val NAME = Regex("$LABEL(?:\\.$LABEL)*")
private val HTTPS = Regex("https://([^:/]+)(?::\\d{1,5})?")
private val LOCALHOST = Regex("https?://localhost(?::\\d{1,5})?")

/** Under these, everybody can get a name of their own. Not complete: the browser has the full list, and this is only T's second look. */
private val OPEN_TO_ALL = setOf(
    "github.io", "gitlab.io", "pages.dev", "workers.dev", "web.app", "firebaseapp.com", "appspot.com", "run.app", "vercel.app", "netlify.app", "herokuapp.com",
    "azurewebsites.net", "cloudfront.net", "blogspot.com", "ngrok.io", "ngrok.app", "ngrok-free.app", "trycloudflare.com", "onrender.com", "fly.dev", "glitch.me",
)
private val KINDS = setOf("co", "com", "net", "org", "edu", "gov", "gob", "gouv", "ac", "or", "ne", "go", "mil", "nom", "sch", "ltd", "plc")

/** A name such as "com" or "co.uk", or one that is no name of a site at all, such as an IP address. */
internal fun isNoSite(name: String): Boolean {
    if (!NAME.matches(name)) return true
    val labels = name.split('.')
    return labels.size < 2 || labels.last().all { it.isDigit() } || name in OPEN_TO_ALL || labels.size == 2 && labels[1].length == 2 && labels[0] in KINDS
}

/** Whether a page of [origin] may use the passkeys of [rpId]: those of its own host, or of a domain that it is in. */
internal fun fits(origin: String, rpId: String): Boolean {
    if (LOCALHOST.matches(origin)) return rpId == "localhost"
    val host = HTTPS.matchEntire(origin)?.groupValues?.get(1) ?: return false
    return !isNoSite(host) && !isNoSite(rpId) && (host == rpId || host.endsWith(".$rpId"))
}

/** [links] is the assetlinks.json of a host, empty when it has none, null when it cannot be reached. */
internal suspend fun Caller.verdict(rpId: String?, links: suspend (host: String) -> String?): Verdict {
    if (origin != null) {
        // Without a name it is for the host itself.
        val name = rpId ?: if (LOCALHOST.matches(origin)) "localhost" else HTTPS.matchEntire(origin)?.groupValues?.get(1).orEmpty()
        return if (fits(origin, name)) Verdict.Good(name, origin, null) else Verdict.Refused
    }
    if (rpId == null || isNoSite(rpId)) return Verdict.Refused
    val text = links(rpId) ?: return Verdict.NoAnswer(rpId)
    if (!vouches(text, app.app.packageName, app.certificates)) return Verdict.Refused
    return Verdict.Good(rpId, "android:apk-key-hash:" + app.app.certificate.chunked(2).map { it.toInt(16).toByte() }.toByteArray().base64(), app)
}

/** T's list of browsers, in the form that [CallingAppInfo.getOrigin] wants. */
private val ALLOWED: String by lazy {
    val apps = BROWSERS.map { (packageName, certificates) ->
        val signatures = certificates.map { JSONObject().put("build", "release").put("cert_fingerprint_sha256", it.uppercase().chunked(2).joinToString(":")) }
        JSONObject().put("type", "android").put("info", JSONObject().put("package_name", packageName).put("signatures", JSONArray(signatures)))
    }
    JSONObject().put("apps", JSONArray(apps)).toString()
}

/** Null for who gets nothing in any case: T itself, or an app that speaks for a site and is not one of T's browsers. */
@RequiresApi(34)
internal fun Context.caller(info: CallingAppInfo): Caller? = try {
    if (info.packageName == packageName) null
    else Caller(app(info.packageName, info.signingInfo, applicationInfo(info.packageName)), info.getOrigin(ALLOWED)?.removeSuffix("/"))
} catch (_: RuntimeException) { // not on the list, or nothing that says who signed it
    null
}

private fun Context.applicationInfo(packageName: String) = try {
    packageManager.getApplicationInfo(packageName, 0)
} catch (_: PackageManager.NameNotFoundException) { // T does not see every app. Then its ID is its name.
    null
}
