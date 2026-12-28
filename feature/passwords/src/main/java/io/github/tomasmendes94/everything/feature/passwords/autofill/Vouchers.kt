package io.github.tomasmendes94.everything.feature.passwords.autofill

import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.VaultState
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException

/**
 * Asks a site whether an app is its own (Digital Asset Links). Only sites of logins that could belong to the app are asked, and only while the vault
 * is open. The site learns nothing but that somebody asked.
 */
internal class Vouchers(private val states: StateFlow<VaultState>, private val scope: CoroutineScope, private val fetch: (host: String) -> String? = ::fetchAssetLinks) {
    /** By host. What is in here says which logins there are, so it goes when the vault locks. */
    private val answers = HashMap<String, Deferred<String?>>()

    init {
        scope.launch { states.collect { if (it !is VaultState.Open) forget() } }
    }

    private fun forget() = synchronized(answers) {
        answers.values.forEach { it.cancel() }
        answers.clear()
    }

    /** In the background, so that a slow answer is there the next time. Null when the vault has locked: nothing may come in after [forget]. */
    private fun ask(host: String): Deferred<String?>? = synchronized(answers) {
        if (states.value !is VaultState.Open) null else answers.getOrPut(host) { scope.async(Dispatchers.IO) { fetch(host) } }
    }

    private suspend fun Deferred<String?>.orNull() = try {
        await()
    } catch (_: CancellationException) {
        // Either the vault locked, or nobody waits for this any more.
        currentCoroutineContext().ensureActive()
        null
    }

    /** Which of [logins] have a site that says that they may be used in the app of [asker]. */
    suspend fun vouched(asker: AppAsker, logins: List<Login>): Set<Login> {
        if (asker.page != null) return emptySet()
        val hosts = logins.associateWith { login -> login.sites.mapNotNull(Address::read).filter { it.mayBelongTo(asker.app.packageName) }.map { it.host } }
        val good = hosts.values.flatten().distinct().take(MOST_HOSTS).mapNotNull { host ->
            val answer = ask(host) ?: return@mapNotNull null
            scope.async {
                val text = answer.orNull()
                // It could not be reached. That can be over in a moment.
                if (text == null) synchronized(answers) { answers.remove(host, answer) }
                host.takeIf { text != null && vouches(text, asker.app.packageName, asker.certificates) }
            }
        }.awaitAll().filterNotNull()
        return hosts.filterValues { mine -> mine.any { it in good } }.keys
    }

    private companion object {
        const val MOST_HOSTS = 3
    }
}

/** Names in addresses that say nothing about whose it is. */
private val COMMON = setOf("app", "apps", "android", "mobile", "login", "auth", "account", "accounts", "secure", "shop", "store", "web", "online", "home", "mail", "cloud", "blog", "info", "github", "google")

/** "accounts.example.com" may belong to "com.example.shop". Only a first guess: the site has the last word. */
internal fun Address.mayBelongTo(packageName: String): Boolean {
    if (scheme != null && scheme != "https" && scheme != "http" || port != null || '.' !in host || host.startsWith("[") || host.all { it.isDigit() || it == '.' }) return false
    val app = packageName.lowercase().split('.')
    val labels = host.split('.')
    // The company comes just before the ending, or one further ("example.co.uk", "example.github.io"): then that one has to be the same too.
    val same = if (labels.size > 2 && labels[labels.size - 2].let { it.length <= 3 || it in COMMON }) 3 else 2
    return app.take(same) == labels.takeLast(same).reversed() || labels.dropLast(1).takeLast(2).any { it.length > 3 && it !in COMMON && it.replace("-", "") in app.map { part -> part.replace("_", "") } }
}

/** [text] is what a site has in its assetlinks.json. */
internal fun vouches(text: String, packageName: String, certificates: Set<String>): Boolean = try {
    val statements = JSONArray(text)
    (0 until statements.length()).any { i ->
        val statement = statements.optJSONObject(i)
        val target = statement?.optJSONObject("target")
        statement?.optJSONArray("relation").strings().any { it == "delegate_permission/common.get_login_creds" } &&
            target?.optString("namespace") == "android_app" && target.optString("package_name") == packageName &&
            target.optJSONArray("sha256_cert_fingerprints").strings().any { it.replace(":", "").lowercase() in certificates }
    }
} catch (_: JSONException) {
    false
} catch (_: StackOverflowError) { // thousands of brackets in each other
    false
}

private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { optString(it) }

internal const val MOST_ASSET_LINKS = 256 * 1024

/** Empty when the site has nothing there that T takes. Null when there is no answer: then T does not know. */
internal fun fetchAssetLinks(host: String): String? = try {
    read(URL("https://$host/.well-known/assetlinks.json").openConnection() as HttpsURLConnection)
} catch (_: IOException) {
    null
} catch (_: RuntimeException) { // an address that Java does not take
    null
}

internal fun read(connection: HttpURLConnection): String? = try {
    connection.connectTimeout = 2_000
    connection.readTimeout = 2_000
    // A redirect would let another site answer.
    connection.instanceFollowRedirects = false
    connection.useCaches = false
    // Android's own tells which phone this is.
    connection.setRequestProperty("User-Agent", "Mozilla/5.0")
    val status = connection.responseCode
    if (status >= 500 || status == 408 || status == 429) null // it may answer later
    else if (status != 200) ""
    else {
        val end = System.nanoTime() + 5_000_000_000
        connection.inputStream.use { input ->
            val all = ByteArrayOutputStream()
            val part = ByteArray(8 * 1024)
            while (true) {
                val count = input.read(part)
                if (count < 0) break
                all.write(part, 0, count)
                if (all.size() > MOST_ASSET_LINKS) return@use ""
                if (System.nanoTime() > end) return@use null
            }
            all.toString("UTF-8")
        }
    }
} finally {
    connection.disconnect()
}
