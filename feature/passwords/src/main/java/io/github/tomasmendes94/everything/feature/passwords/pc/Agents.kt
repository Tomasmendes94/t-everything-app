package io.github.tomasmendes94.everything.feature.passwords.pc

import android.content.Context
import androidx.core.content.edit
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.push.PushAddress
import io.github.tomasmendes94.everything.core.vault.PcCode
import io.github.tomasmendes94.everything.feature.passwords.autofill.Address
import io.github.tomasmendes94.everything.feature.passwords.autofill.SiteAsker
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONObject

/** How long a question can be answered. The program on the PC stops waiting a little earlier. */
internal const val ANSWER_WITHIN = 4 * 60_000L

/** The clocks of the phone and the PC are never quite the same. */
private const val CLOCKS_DIFFER = 60_000L

/** The PC whose agents may ask for a login (.claude/skills/logins). [text] is what its QR code says: a name, and the key that it signs its questions with. */
internal class AgentPc private constructor(val text: String, val name: String, private val key: PublicKey) {
    /** Null for anything that this PC did not sign, or that is over. So nothing between the PC and T can ask, or change what is asked. */
    fun question(data: Map<String, String>, now: Long): Question? {
        val (source, at, code) = listOf("source", "at", "code").map { data[it] ?: return null }
        // For a page, or to save in a file. Each has a name of its own in what is signed, so one cannot pass for the other.
        val site = data["site"]
        val what = if (site != null) listOf("T vault 1 asks for a login", site)
        else listOf("T vault 1 asks for a secret", data["secret"] ?: return null, data["use"] ?: return null)
        val signed = (what + listOf(source, at, code)).joinToString("") { "${it.length}:$it" }.toByteArray()
        val good = try {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(signed)
                verify(Base64.getUrlDecoder().decode(data["signature"] ?: return null))
            }
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
        if (!good) return null
        val time = at.toLongOrNull()?.takeIf { now - it in -CLOCKS_DIFFER..ANSWER_WITHIN } ?: return null
        val answer = PcCode.read(code) ?: return null
        if (site == null) return Question(answer, what[1], null, what[2], source, time)
        val address = Address.read(site) ?: return null
        val local = address.scheme == "http" && address.host == "localhost"
        if (address.scheme != "https" && !local) return null
        return Question(answer, address.toString(), SiteAsker(address.host, local), null, source, time)
    }

    companion object {
        private val FORM = Regex("TA1\\.([A-Za-z0-9_-]{1,160})\\.([A-Za-z0-9_-]{87})")

        /** What comes before the point in the usual form of a P-256 key. */
        private val P256 = "3059301306072a8648ce3d020106082a8648ce3d030107034200".chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        /** Null when it is anything else than the code that `logins.mjs pair` shows. */
        fun read(text: String): AgentPc? {
            val (name, point) = FORM.matchEntire(text)?.destructured ?: return null
            return try {
                val bytes = Base64.getUrlDecoder().decode(point)
                if (bytes[0] != 4.toByte()) return null
                val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(P256 + bytes))
                val shown = Base64.getUrlDecoder().decode(name).decodeToString().filterNot(Char::isISOControl).trim()
                AgentPc(text, shown.ifEmpty { "PC" }, key)
            } catch (_: GeneralSecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}

/**
 * An agent asks for a login for a site, which is [wanted] and [asker]. Or, without an [asker], for something that is called [wanted], to save it in a file
 * on the PC and [use] it for something. Nothing in it is secret.
 */
internal class Question(val code: PcCode, val wanted: String, val asker: SiteAsker?, val use: String?, val source: String, val at: Long) {
    val until get() = at + ANSWER_WITHIN
}

/** Which PC may ask, and what it asks now. Only for this device. */
internal class Agents(context: Context, private val cloud: Cloud, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("logins_for_agents", Context.MODE_PRIVATE)
    private val address = PushAddress(context, cloud, "logins")

    private val _pc = MutableStateFlow(prefs.getString(PC, null)?.let(AgentPc::read))
    val pc: StateFlow<AgentPc?> = _pc.asStateFlow()

    // Android can end T between the notification and your tap on it.
    private val _question = MutableStateFlow(prefs.getString(QUESTION, null)?.let(::JSONObject)?.let { saved -> read(saved.keys().asSequence().associateWith(saved::getString)) })

    /** The newest one that is not answered. */
    val question: StateFlow<Question?> = _question.asStateFlow()

    init {
        scope.launch { combine(cloud.account.email, pc) { _, pc -> pc != null }.collectLatest(address::register) }
        scope.launch {
            question.collectLatest { now ->
                if (now == null) return@collectLatest
                delay(now.until - System.currentTimeMillis())
                over(now)
            }
        }
    }

    private fun read(data: Map<String, String>) = pc.value?.question(data, System.currentTimeMillis())

    fun allow(pc: AgentPc) = set(pc)
    fun remove() = set(null)

    private fun set(pc: AgentPc?) {
        prefs.edit {
            clear()
            if (pc != null) putString(PC, pc.text)
        }
        _question.value = null
        _pc.value = pc
    }

    fun received(data: Map<String, String>): Question? {
        if (cloud.account.email.value == null) return null
        val new = read(data) ?: return null
        // One that was there already, answered or not, does not come back when somebody sends it again.
        if (new.at <= prefs.getLong(LAST, 0)) return null
        prefs.edit { putString(QUESTION, JSONObject(data).toString()).putLong(LAST, new.at) }
        _question.value = new
        return new
    }

    /** While the phone sleeps, the clock above stands still. */
    fun look() {
        question.value?.let { if (System.currentTimeMillis() > it.until) over(it) }
    }

    /** Answered, or too late. */
    fun over(question: Question) {
        if (_question.compareAndSet(question, null)) prefs.edit { remove(QUESTION) }
    }

    suspend fun register() = address.register(pc.value != null)

    fun addressChanged() {
        scope.launch { register() }
    }

    private companion object {
        const val PC = "pc"
        const val QUESTION = "question"
        const val LAST = "last"
    }
}
