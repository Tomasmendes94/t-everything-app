package io.github.tomasmendes94.everything.feature.codes

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import io.github.tomasmendes94.everything.core.push.PushAddress
import io.github.tomasmendes94.everything.core.push.PushReceiver
import io.github.tomasmendes94.everything.core.reminders.reminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Gives your agents the login codes that arrive on this device, when they ask through backend/agent. It has a part of Settings, and a screen for a code that is about a payment. */
class CodesModule(private val context: Context, private val cloud: Cloud, internal val scope: CoroutineScope) : FeatureModule, PushReceiver {
    override val id = "codes"
    override val title = "Codes for agents"

    private val prefs = context.getSharedPreferences(id, Context.MODE_PRIVATE)
    private val address = PushAddress(context, cloud, id)
    private val desk = CodeDesk(askOwner = ::askOwner, send = ::send)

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
        if (!on) scope.launch {
            desk.clear()
            _asked.value = null
        }
    }

    private val _asked = MutableStateFlow<PaymentQuestion?>(null)

    /** The code for a payment that waits for your approval. */
    internal val asked: StateFlow<PaymentQuestion?> = _asked.asStateFlow()

    private suspend fun askOwner(question: PaymentQuestion) {
        _asked.value = question
        context.reminders.showNow(id, listOf(question.reminder()))
    }

    internal fun forgetOldQuestion() {
        val now = _asked.value ?: return
        if (System.currentTimeMillis() - now.message.at > CodeDesk.KEPT_MILLIS) _asked.compareAndSet(now, null)
    }

    /** What became of it, in words. */
    internal suspend fun decide(question: PaymentQuestion, give: Boolean): String {
        val text = if (!give) {
            desk.refuse(question)
            "Refused. The agent does not get the code."
        } else when (desk.approve(question)) {
            Given.SENT -> "Given to ${question.source}."
            Given.LATER -> "Approved. ${question.source} gets the code when it asks again."
            Given.TOO_LATE -> "Too late: the code is no longer here. The agent can have a new one sent."
        }
        _asked.compareAndSet(question, null)
        return text
    }

    private fun PaymentQuestion.reminder(): Reminder {
        fun time(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        // Without the message: a notification can show on a locked phone.
        return Reminder(
            "payment-${message.at}-$source", minOf(time(message.at), LocalDateTime.now()), time(message.at + CodeDesk.KEPT_MILLIS), "$source asks for a code for a payment",
            "From ${message.from}. Tap to read the message, and give the code or refuse.",
            ReminderChannel("codes_for_payments", "Codes for payments", "When an agent asks for a code that can confirm a payment", Priority.HIGH), PAYMENT,
        )
    }

    internal suspend fun arrived(message: CodeMessage) {
        if (ready) desk.arrived(message)
    }

    override suspend fun pushed(data: Map<String, String>) {
        if (ready) desk.ask(data["id"] ?: return, data["service"] ?: return, data["source"] ?: "An agent")
    }

    override fun addressChanged() {
        scope.launch { address.register(enabled.value) }
    }

    override suspend fun refresh() = address.register(enabled.value)

    /** Straight to the service that waits for it, so that a code is never saved anywhere. False when nobody waits any more. */
    private suspend fun send(answer: CodeAnswer): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject().put("id", answer.id).put("from", answer.from).put("named", answer.named).put("age", answer.ageSeconds)
            .put("approved", answer.approved)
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

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(PAYMENT) { PaymentScreen(this@CodesModule, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun TodayCard(nav: NavController, card: CardSettings) = Unit

    /** Android can bundle the notifications of T, and a tap on the bundle only opens T. */
    @Composable
    override fun TodayUrgent(nav: NavController) = PaymentNote(this) { nav.navigate(PAYMENT) { launchSingleTop = true } }

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> = listOfNotNull(asked.value?.reminder())

    override val remindersChanged = asked.map { }

    private companion object {
        const val ENABLED = "agents_can_ask"
        const val PAYMENT = "codes/payment"
        const val PATIENCE_MILLIS = 4_000
    }
}
