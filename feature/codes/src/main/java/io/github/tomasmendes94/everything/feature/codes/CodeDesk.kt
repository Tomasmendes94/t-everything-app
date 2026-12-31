package io.github.tomasmendes94.everything.feature.codes

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What T sends to backend/agent for the question [id]. Without a [code] while you did not approve it, because the message is about a payment. */
data class CodeAnswer(val id: String, val code: String?, val from: String, val named: Boolean, val ageSeconds: Long, val approved: Boolean = false)

/** [source] wants the code from [service], and the only one there is, is in a [message] about a payment. */
data class PaymentQuestion(val message: CodeMessage, val service: String, val source: String)

enum class Given { SENT, LATER, TOO_LATE }

/**
 * Brings the questions of agents and the codes that arrive together, whichever comes first. A code is for one question.
 * [send] says whether somebody still waited for the answer. If not, the code stays for the next question.
 * A code for a payment first goes to [askOwner], and is given once that is followed by [approve].
 */
class CodeDesk(
    private val now: () -> Long = System::currentTimeMillis,
    private val askOwner: suspend (PaymentQuestion) -> Unit = {},
    private val send: suspend (CodeAnswer) -> Boolean,
) {
    private class Question(val id: String, val service: String, val source: String, val at: Long)

    /** [approvedFor]: the agent that may have it, of a code for a payment. */
    private class Kept(val message: CodeMessage, var given: Boolean = false, var approvedFor: String? = null)

    private val mutex = Mutex()
    private val questions = mutableListOf<Question>()
    private val kept = mutableListOf<Kept>()

    /** backend/agent asks for the code from [service], for the agent [source]. */
    suspend fun ask(id: String, service: String, source: String = "") {
        val question = Question(id, service, source, now())
        val best = mutex.withLock {
            forgetOld()
            questions += question
            kept.filterNot { it.given }
                .maxWithOrNull(compareBy({ now() - it.message.at <= FRESH_MILLIS }, { it.message.names(service) }, { it.message.at }))
                ?.also { it.given = true }
        }
        if (best != null && !give(best, question)) mutex.withLock { best.given = false }
    }

    /** The same code comes twice when an SMS app shows the SMS that T has read itself, and when a notification changes. */
    suspend fun arrived(message: CodeMessage) {
        val new = mutex.withLock {
            forgetOld()
            if (now() - message.at > KEPT_MILLIS || kept.any { it.message.code == message.code }) return
            // While it is offered here, another question does not get it.
            Kept(message, given = true).also { kept += it }
        }
        offer(new) { true }
    }

    /** You approved it: it goes to the agent that asked, now or when that asks again. */
    suspend fun approve(asked: PaymentQuestion): Given {
        val kept = mutex.withLock {
            forgetOld()
            kept.find { it.message == asked.message && !it.given }?.also {
                it.given = true
                it.approvedFor = asked.source
            }
        } ?: return Given.TOO_LATE
        return if (offer(kept) { it.source == asked.source }) Given.SENT else Given.LATER
    }

    suspend fun refuse(asked: PaymentQuestion) = mutex.withLock { kept.find { it.message == asked.message }?.given = true }

    /** T does not hear when a question has its answer, so it can take a few to find one that still waits. */
    private suspend fun offer(new: Kept, to: (Question) -> Boolean): Boolean {
        while (true) {
            val question = mutex.withLock {
                val open = questions.filter(to)
                (open.lastOrNull { new.message.names(it.service) } ?: open.lastOrNull()).also { if (it == null) new.given = false }
            } ?: return false
            if (give(new, question)) return true
        }
    }

    /** You switched it off. */
    suspend fun clear() = mutex.withLock {
        questions.clear()
        kept.clear()
    }

    /** False when nobody waited for the answer any more, or it did not get there. */
    private suspend fun give(kept: Kept, question: Question): Boolean {
        val message = kept.message
        val age = ((now() - message.at) / 1_000).coerceAtLeast(0)
        val approved = message.payment && kept.approvedFor == question.source
        val held = message.payment && !approved
        val taken = send(CodeAnswer(question.id, message.code.takeUnless { held }, message.from, message.names(question.service), age, approved))
        if (!taken) {
            mutex.withLock { questions.removeAll { it.id == question.id } }
        } else if (held) {
            mutex.withLock { kept.given = false }
            askOwner(PaymentQuestion(message, question.service, question.source))
        }
        return taken
    }

    private fun forgetOld() {
        questions.removeAll { now() - it.at > WAITS_MILLIS }
        kept.removeAll { now() - it.message.at > KEPT_MILLIS }
    }

    companion object {
        /** As long as most codes can be used. */
        const val KEPT_MILLIS = 5 * 60_000L

        /** As in backend/agent/codes.mjs. */
        private const val FRESH_MILLIS = 60_000L
        private const val WAITS_MILLIS = 25_000L
    }
}
