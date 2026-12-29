package io.github.tomasmendes94.everything.feature.passwords.pc

import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.vault.ForPc
import io.github.tomasmendes94.everything.core.vault.PcCode
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What T knows after it tried to send something. No more than that: an answer can get lost. */
internal enum class Given(/** Null when it went well. */ val problem: String?, /** The page needs another code first. */ val scanAgain: Boolean = false) {
    SENT(null),
    TOO_OLD("That code is too old, so nothing was sent. Scan the one that is on the PC now.", scanAgain = true),
    ALREADY("There is already a login on its way to that page. Look at the PC, or scan its next code.", scanAgain = true),
    NO_CONNECTION("T has no connection, so nothing was sent. Try again when there is one."),
    NO_ANSWER("T got no answer, so it does not know whether the PC got the login. Look at the PC. If it is not there, try again."),
    SIGNED_OUT("Only your Google account can send something, and T is signed out here. Sign in to T first."),
    REFUSED("The service in between does not accept T’s key, so nothing was sent."),
    FAILED("The service in between does not work right now, so nothing was sent. Try again later."),
}

/** The service between T and the page on the PC (backend/share). What it gets is encrypted for the page. */
internal class Share(private val cloud: Cloud) {
    private val store = cloud.module("passwords")

    /** Of the page, as you type it on the PC. */
    val page: String get() = address(cloud).removePrefix("https://")

    suspend fun give(code: PcCode, sealed: ForPc.Sealed): Given = withContext(Dispatchers.IO) {
        if (cloud.account.email.value == null) return@withContext Given.SIGNED_OUT
        // A key for this service only. The sign-in would also open T's data to whoever takes the service over.
        val key = try {
            store.documentNow("services", "share")?.get("key") as? String ?: return@withContext Given.FAILED
        } catch (_: IOException) {
            return@withContext Given.NO_CONNECTION
        }
        val body = JSONObject().put("id", code.id).put("sealed", sealed.text).toString().toByteArray()
        val connection = URL("${address(cloud)}/give").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            // Also keeps Android from quietly sending it twice.
            connection.setFixedLengthStreamingMode(body.size)
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Content-Type", "application/json")
            try {
                connection.connect()
            } catch (_: IOException) {
                return@withContext Given.NO_CONNECTION
            }
            try {
                connection.outputStream.use { it.write(body) }
                given(connection.responseCode)
            } catch (_: IOException) {
                Given.NO_ANSWER
            }
        } finally {
            connection.disconnect()
        }
    }
}

/** The statuses of backend/share/server.mjs. */
internal fun given(status: Int): Given = when (status) {
    200 -> Given.SENT
    401 -> Given.REFUSED
    409 -> Given.ALREADY
    410 -> Given.TOO_OLD
    // What stands between T and the service can have passed it on and then lost the answer.
    502, 504 -> Given.NO_ANSWER
    else -> Given.FAILED
}
