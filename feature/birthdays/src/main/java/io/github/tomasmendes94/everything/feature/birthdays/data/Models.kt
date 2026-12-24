package io.github.tomasmendes94.everything.feature.birthdays.data

import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayDate
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayMath
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** APP: kept in T, because the contact is not in Google or T may not change the contacts. */
enum class BirthdaySource { PHONE, APP }

/** A contact as the UI and reminders see it: this device's data merged with what you set in T. */
data class Contact(
    /** Android's name for the contact on this device. */
    val lookupKey: String,
    /** Where the cloud keeps what you set for it. */
    val documentId: String,
    val contactId: Long,
    val name: String,
    val firstName: String?,
    val photoUri: String?,
    /** Effective birthday: T's own if set, otherwise the one in the contacts. */
    val birthday: BirthdayDate?,
    val source: BirthdaySource?,
    val phoneBirthday: BirthdayDate?,
    val hidden: Boolean,
    val phoneNumber: String?,
    val customTemplate: String?,
    val statuses: Map<Int, WishStatus> = emptyMap(),
    val scheduledMessage: ScheduledMessage? = null,
) {
    fun nextOccurrence(today: LocalDate): LocalDate? = birthday?.let { BirthdayMath.nextOccurrence(it, today) }

    fun daysUntil(today: LocalDate): Int? = birthday?.let { BirthdayMath.daysUntil(it, today) }

    fun ageTurning(occurrenceYear: Int): Int? = birthday?.let { BirthdayMath.ageTurning(it, occurrenceYear) }

    /** The most recent celebration strictly before the next one (always in the past). */
    fun previousOccurrence(today: LocalDate): LocalDate? =
        birthday?.let { BirthdayMath.occurrenceIn(it, BirthdayMath.nextOccurrence(it, today).year - 1) }

    /**
     * The celebration the user is most likely acting on: one that passed in the last
     * [BELATED_DAYS] days and hasn't been marked yet (belated wishes), otherwise the next one.
     */
    fun focusOccurrence(today: LocalDate): LocalDate? {
        val next = nextOccurrence(today) ?: return null
        val previous = previousOccurrence(today)!!
        val belated = ChronoUnit.DAYS.between(previous, today) <= BELATED_DAYS && statuses[previous.year] == null
        return if (belated) previous else next
    }

    /** Year whose sent/skipped mark the list shows: the upcoming celebration's, else this year's. */
    fun displayStatusYear(today: LocalDate): Int? {
        val next = nextOccurrence(today) ?: return null
        if (next.year in statuses) return next.year
        val previous = previousOccurrence(today)!!
        val recent = previous.year == today.year || ChronoUnit.DAYS.between(previous, today) <= BELATED_DAYS
        return previous.year.takeIf { recent && it in statuses }
    }

    fun displayStatus(today: LocalDate): WishStatus? = displayStatusYear(today)?.let { statuses[it] }

    companion object {
        const val BELATED_DAYS = 14L
    }
}

internal fun PhoneContact.with(documentId: String, data: ContactData) = Contact(
    lookupKey = lookupKey,
    documentId = documentId,
    contactId = contactId,
    name = name,
    firstName = firstName,
    photoUri = photoUri,
    birthday = data.birthday ?: birthday,
    source = when {
        data.birthday != null -> BirthdaySource.APP
        birthday != null -> BirthdaySource.PHONE
        else -> null
    },
    phoneBirthday = birthday,
    hidden = data.hidden,
    phoneNumber = data.phoneNumber,
    customTemplate = data.customTemplate,
    statuses = data.statuses,
    scheduledMessage = data.scheduledMessage,
)
