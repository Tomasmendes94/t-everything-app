package io.github.tomasmendes94.everything.feature.codes

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.push.PushAddress
import io.github.tomasmendes94.everything.core.push.PushReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/** Gives your agents the login codes that arrive on this device, when they ask through backend/agent. Its only screen is a part of Settings. */
class CodesModule(context: Context, private val cloud: Cloud, internal val scope: CoroutineScope) : FeatureModule, PushReceiver {
    override val id = "codes"
    override val title = "Codes for agents"

    private val prefs = context.getSharedPreferences(id, Context.MODE_PRIVATE)
    private val address = PushAddress(context, cloud, id)
    private val desk = CodeDesk(send = ::send)

    private val _enabled = MutableStateFlow(prefs.getBoolean(ENABLED, false))

    /** "Agents can ask for codes". Only for this device. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /** It only works while you are signed in: otherwise this device is not yours to ask. */
    private val ready get() = enabled.value && cloud.account.email.value != null

    init {
        scope.launch { combine(cloud.account.email, enabled) { _, enabled -> enabled }.collectLatest(address::register) }
    }

    fun setEnabled(on: Boolean) {
        prefs.edit { putBoolean(ENABLED, on) }
        _enabled.value = on
        if (!on) scope.launch { desk.clear() }
    }

    internal suspend fun arrived(message: CodeMessage) {
        if (ready) desk.arrived(message)
    }

    override suspend fun pushed(data: Map<String, String>) {
        if (ready) desk.ask(data["id"] ?: return, data["service"] ?: return)
    }

    override fun addressChanged() {
        scope.launch { address.register(enabled.value) }
    }

    override suspend fun refresh() = address.register(enabled.value)

    /** Straight to the service that waits for it, so that a code is never saved anywhere. False when nobody waits any more. */
    private suspend fun send(answer: CodeAnswer): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject().put("id", answer.id).put("from", answer.from).put("named", answer.named).put("age", answer.ageSeconds)
        answer.code?.let { body.put("code", it) }
        try {
            val connection = URL("${address(cloud)}/code_answer").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = PATIENCE_MILLIS
                connection.readTimeout = PATIENCE_MILLIS
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
                connection.responseCode == 200
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            Log.i("Codes", "Answer not sent", e)
            false
        }
    }

    override fun NavGraphBuilder.screens(nav: NavController) = Unit

    @Composable
    override fun TodayCard(nav: NavController, card: CardSettings) = Unit

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> = emptyList()

    private companion object {
        const val ENABLED = "agents_can_ask"
        const val PATIENCE_MILLIS = 4_000
    }
}
