package io.github.tomasmendes94.everything.core.push

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import io.github.tomasmendes94.everything.core.data.Cloud
import kotlinx.coroutines.CancellationException
import java.util.UUID

/** Where backend/agent finds this device: `modules/<module>/devices/<id>`, with its address for push messages. */
class PushAddress(context: Context, private val cloud: Cloud, module: String) {
    private val store = cloud.module(module)
    private val prefs = context.getSharedPreferences(module, Context.MODE_PRIVATE)

    /** Only a name for this device in the list of devices. */
    private val device: String
        get() = prefs.getString(DEVICE, null) ?: UUID.randomUUID().toString().also { prefs.edit { putString(DEVICE, it) } }

    /** Tells the server where to push messages for the module to, or not to push them to this device any more. */
    suspend fun register(wanted: Boolean) {
        if (cloud.account.email.value == null) return
        if (!wanted) return store.delete(DEVICES, device)
        val token = try {
            pushToken()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Without a connection or Google Play services. It is tried again about every hour.
            Log.i("Push", "No address for push messages", e)
            return
        }
        store.save(DEVICES, device, mapOf(listOf("token") to token, listOf("name") to Build.MODEL))
    }

    private companion object {
        const val DEVICES = "devices"
        const val DEVICE = "device"
    }
}
