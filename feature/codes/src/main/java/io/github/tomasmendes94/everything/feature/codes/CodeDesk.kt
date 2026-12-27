package io.github.tomasmendes94.everything.feature.codes

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What T sends to backend/agent for the question [id]. Without a [code] when the message is about a payment. */
data class CodeAnswer(val id: String, val code: String?, val from: String, val named: Boolean, val ageSeconds: Long)

/**
 * Brings the questions of agents and the codes that arrive together, whichever comes first. A code is for one question.
 * [send] says whether somebody still waited for the answer. If not, the code stays for the next question.
 */
class CodeDesk(private val now: () -> Long = System::currentTimeMillis, private val send: suspend (CodeAnswer) -> Boolean) {
    private class Question(val id: String, val service: String, val at: Long)
    private class Kept(val message: CodeMessage, var given: Boolean = false)

    private val mutex = Mutex()
    private val questions = mutableListOf<Question>()
    private val kept = mutableListOf<Kept>()

    /** backend/agent asks for the code from [service]. */
    suspend fun ask(id: String, service: String) {
        val best = mutex.withLock {
            forgetOld()
            questions += Question(id, service, now())
            kept.filterNot { it.given }
                .maxWithOrNull(compareBy({ now() - it.message.at <= FRESH_MILLIS }, { it.message.names(service) }, { it.message.at }))
                ?.also { it.given = true }
        }
        if (best != null && !give(best, id, service)) mutex.withLock { best.given = false }
    }

    /** The same code comes twice when an SMS app shows the SMS that T has read itself, and when a notification changes. */
    suspend fun arrived(message: CodeMessage) {
        val new = mutex.withLock {
            forgetOld()
            if (now() - message.at > KEPT_MILLIS || kept.any { it.message.code == message.code }) return
            // While it is offered here, another question does not get it.
            Kept(message, given = true).also { kept += it }
        }
        // T does not hear when a question has its answer, so it can take a few to find one that still waits.
        while (true) {
            val question = mutex.withLock {
                (questions.lastOrNull { message.names(it.service) } ?: questions.lastOrNull()).also { if (it == null) new.given = false }
            } ?: return
            if (give(new, question.id, question.service)) return
        }
    }

    /** You switched it off. */
    suspend fun clear() = mutex.withLock {
        questions.clear()
        kept.clear()
    }

    /** False when nobody waited for the answer any more, or it did not get there. */
    private suspend fun give(kept: Kept, id: String, service: String): Boolean {
        val message = kept.message
        val age = ((now() - message.at) / 1_000).coerceAtLeast(0)
        val taken = send(CodeAnswer(id, message.code.takeUnless { message.payment }, message.from, message.names(service), age))
        if (!taken) mutex.withLock { questions.removeAll { it.id == id } }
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
