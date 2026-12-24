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

/** T's own cloud function (backend/ai). It knows which model does which task, so T only names the task. */
class Ai(private val cloud: Cloud) {
    /** Throws [AiException] when there is no usable answer. Can take up to a minute. */
    suspend fun ask(task: String, input: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        try {
            val token = cloud.account.idToken() ?: throw AiException("Sign in to T first.")
            post(URL("${address(cloud)}/ai/$task"), token, input)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw AiException("No connection to the AI. Try again.", e)
        } catch (e: JSONException) {
            throw AiException("The AI gave no usable answer. Try again.", e)
        }
    }

    private fun post(url: URL, token: String, input: JSONObject): JSONObject {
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
                401 -> throw AiException("The AI does not accept this account.")
                502 -> throw AiException("The AI gave no usable answer. Try again.")
                else -> throw AiException("The AI does not work right now ($status).")
            }
        } finally {
            connection.disconnect()
        }
    }
}
