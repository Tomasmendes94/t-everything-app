package io.github.tomasmendes94.everything.core.ai

import io.github.tomasmendes94.everything.core.data.Cloud
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** [message] can be shown as it is. */
class AiException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * T's own cloud function (backend/ai). It knows which model does which task, so T only names the task. It also
 * has the bank connection.
 */
class Ai(private val cloud: Cloud) {
    /** Throws [AiException] when there is no usable answer. Can take up to a minute. */
    suspend fun ask(task: String, input: JSONObject): JSONObject = send("ai/$task", input, AI)

    /** One step of the bank connection, such as "movements". Throws [AiException] like [ask]. */
    suspend fun bank(step: String, input: JSONObject): JSONObject = send("bank/$step", input, BANK)

    private suspend fun send(path: String, input: JSONObject, words: Words): JSONObject = withContext(Dispatchers.IO) {
        try {
            val token = cloud.account.idToken() ?: throw AiException("Sign in to T first.")
            post(URL("${address(cloud)}/$path"), token, input, words)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw AiException(words.offline, e)
        } catch (e: JSONException) {
            throw AiException(words.unusable, e)
        }
    }

    private fun post(url: URL, token: String, input: JSONObject, words: Words): JSONObject {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 75_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(input.toString().toByteArray()) }
            return when (val status = connection.responseCode) {
                200 -> JSONObject(connection.inputStream.use { it.readBytes() }.decodeToString())
                else -> throw AiException(words.refused(status))
            }
        } finally {
            connection.disconnect()
        }
    }

    /** What to say when [ask] or [bank] does not work. */
    private class Words(val offline: String, val unusable: String, val refused: (status: Int) -> String)

    private companion object {
        val AI = Words("No connection to the AI. Try again.", "The AI gave no usable answer. Try again.") { status ->
            when (status) {
                401 -> "The AI does not accept this account."
                502 -> "The AI gave no usable answer. Try again."
                else -> "The AI does not work right now ($status)."
            }
        }

        // The statuses of backend/ai/bank.mjs.
        val BANK = Words("No connection to the bank. Try again.", "The bank connection gave no usable answer. Try again.") { status ->
            when (status) {
                401 -> "The bank connection does not accept this account."
                409 -> "Give permission again."
                410 -> "That permission can no longer be used. Start again."
                429 -> "The bank allows no more fetches today. Try again later."
                502 -> "The bank did not answer properly. Try again."
                503 -> "The bank connection is not set up yet."
                else -> "The bank connection does not work right now ($status)."
            }
        }
    }
}
