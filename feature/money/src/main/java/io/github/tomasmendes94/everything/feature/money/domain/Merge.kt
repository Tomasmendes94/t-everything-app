package io.github.tomasmendes94.everything.feature.money.domain

import java.security.MessageDigest
import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS
import java.util.Locale
import kotlin.math.abs

/** How the other source wrote a movement that both gave. Without it, that line could later be taken for another payment. */
internal data class SeenAs(val id: String, val date: LocalDate, val text: String)

/** A movement as T keeps it. What the file says counts; [bank] is the same line of the bank connection. */
internal data class Stored(val movement: Movement, val bank: SeenAs? = null)

internal class Merged(
    val save: List<Stored>,
    /** Their place was taken by one of [save]. */
    val delete: List<Movement>,
    val added: Int,
    val known: Int,
)

/** Compares [statement] with the movements of that account that T has, at least from [MATCH_DAYS] before it until as many after it. */
internal fun merge(statement: Statement, stored: List<Stored>): Merged {
    val lines = identified(statement)
    val save = ArrayList<Stored>()
    val delete = ArrayList<Movement>()
    val free = LinkedHashSet(joined(stored.filter { it.movement.account == statement.account }, save, delete))
    val pairs = LinkedHashMap<Movement, Stored>()
    fun pair(line: Movement, old: Stored) {
        pairs[line] = old
        free -= old
    }

    // The same line of the same source, by its ID.
    val byId = HashMap<String, Stored>()
    free.forEach { old -> (old.bank?.id)?.let { byId[it] = old } }
    free.forEach { byId[it.movement.id] = it }
    lines.forEach { line -> byId[line.id]?.takeIf { it in free }?.let { pair(line, it) } }

    // Still the same line, but the bank gave it another ID, or none this time.
    val byContent = free.mapNotNull { old -> old.seenBy(statement.source)?.let { content(it.date, old.movement.cents, it.text) to old } }
        .groupBy({ it.first }, { it.second })
    lines.filter { it !in pairs }.forEach { line ->
        byContent[content(line.date, line.cents, line.text)]?.firstOrNull { it in free }?.let { pair(line, it) }
    }

    // The same movement from the other source: the nearest day first, and then the same merchant.
    val others = free.filter { it.seenBy(statement.source) == null }.groupBy { it.movement.cents }
    class Candidate(val line: Movement, val old: Stored) {
        val days = abs(DAYS.between(line.date, old.movement.date))
        val otherName = merchantKey(line.text) != merchantKey(old.movement.text)
    }
    lines.filter { it !in pairs && it.cents != 0L }.flatMap { line ->
        others[line.cents].orEmpty().map { Candidate(line, it) }.filter {
            // On another day it is only the same one if this statement covers that day and does not have it there.
            // Otherwise the coffee of today would be taken for the one of yesterday, just before the statement begins.
            it.days == 0L || it.days <= MATCH_DAYS && it.old.movement.date in statement.from..statement.to
        }
    }.sortedWith(compareBy({ it.days }, { it.otherName })).forEach { if (it.line !in pairs && it.old in free) pair(it.line, it.old) }

    lines.forEach { line ->
        val old = pairs[line]
        when {
            old == null -> save += Stored(line)
            old.movement.source == statement.source -> if (line.knowsMoreThan(old.movement)) save += old.copy(movement = old.movement.copy(hint = line.hint))
            statement.source == Source.FILE -> {
                save += Stored(line.copy(chosen = old.movement.chosen), old.movement.run { SeenAs(id, date, text) })
                if (old.movement.id != line.id) delete += old.movement
            }
            old.bank == null -> save += old.copy(bank = SeenAs(line.id, line.date, line.text))
        }
    }
    // One can be there twice: joined, and with what this statement adds.
    return Merged(save.associateBy { it.movement.id }.values.toList(), delete, added = lines.size - pairs.size, known = pairs.size)
}

internal const val MATCH_DAYS = 3L

/** T learned what another code of a shop means since [old] was read. Investments have their own place, so those stay as they are. */
private fun Movement.knowsMoreThan(old: Movement) =
    hint != old.hint && hint != null && hint != Category.OTHER && !isInvestment && !old.isInvestment

/** [stored], with one left of each movement that two devices saved from both sources while one of them was offline. */
private fun joined(stored: List<Stored>, save: MutableList<Stored>, delete: MutableList<Movement>): List<Stored> {
    val (fromBank, fromFile) = stored.partition { it.movement.source == Source.BANK }
    val left = fromBank.toMutableList()
    fun take(match: (Movement) -> Boolean) = left.firstOrNull { match(it.movement) }?.movement?.also { found ->
        left.removeAll { it.movement === found }
        delete += found
    }
    fun Stored.with(double: Movement?): Stored {
        if (double == null) return this
        val one = Stored(movement.copy(chosen = movement.chosen ?: double.chosen), bank ?: double.run { SeenAs(id, date, text) })
        if (one != this) save += one
        return one
    }
    val known = fromFile.map { one -> one.with(one.bank?.let { seen -> take { it.id == seen.id } }) }
    return known.map { one ->
        if (one.bank != null) one else one.with(take { it.date == one.movement.date && it.cents == one.movement.cents && it.cents != 0L })
    } + left
}

private fun Stored.seenBy(source: Source): SeenAs? = if (movement.source == source) movement.run { SeenAs(id, date, text) } else bank

/** Gives every line an ID that is the same whenever it is read again. */
private fun identified(statement: Statement): List<Movement> {
    val count = HashMap<String, Int>()
    val bankIds = HashSet<String>()
    // A line that is there twice with the same bank ID is one movement. Without one, two equal lines are two coffees.
    val repeated = HashSet<Line>()
    return statement.lines.filter { it.bankId == null || repeated.add(it) }.map { line ->
        val content = content(line.date, line.cents, line.text)
        val key = if (line.bankId != null && bankIds.add(line.bankId)) {
            // Banks only promise that it is unique for a while, and within one account.
            "id|${line.bankId}|${line.cents}"
        } else {
            val number = count.merge(content, 1, Int::plus)
            "$content|$number"
        }
        Movement(shortHash("${statement.account}|$key"), statement.account, line.date, line.cents, line.text, statement.source, line.hint, trade = line.trade)
    }
}

private fun content(date: LocalDate, cents: Long, text: String) =
    "$date|$cents|${text.trim().replace(SPACES, " ").uppercase(Locale.ROOT)}"

private val SPACES = Regex("[\\s\\u00a0]+")

/** Fits in the name of a document or a field, whatever is in [text]. */
internal fun shortHash(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(10).joinToString("") { "%02x".format(it) }
