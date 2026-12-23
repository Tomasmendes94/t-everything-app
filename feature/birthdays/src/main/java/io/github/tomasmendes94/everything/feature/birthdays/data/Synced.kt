package io.github.tomasmendes94.everything.feature.birthdays.data

import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayDate
import io.github.tomasmendes94.everything.feature.birthdays.domain.TemplateEngine
import java.time.LocalTime

// What is synced, and how it is written in Firestore:
//   modules/birthdays                  the settings
//   modules/birthdays/contacts/<key>   what you set for one contact; contacts you set nothing for have no document

enum class WishStatus { SENT, SKIPPED }

data class ScheduledMessage(val occurrenceYear: Int, val minuteOfDay: Int, val text: String) {
    val time: LocalTime get() = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
}

/** What you set in T for a contact. */
data class ContactData(
    /** Only used to find the contact again when its key is gone. */
    val name: String? = null,
    val birthday: BirthdayDate? = null,
    val hidden: Boolean = false,
    /** Chosen WhatsApp/SMS number, normalized (digits with country code). */
    val phoneNumber: String? = null,
    val customTemplate: String? = null,
    val scheduledMessage: ScheduledMessage? = null,
    /** Per year: whether you congratulated or skipped. */
    val statuses: Map<Int, WishStatus> = emptyMap(),
) {
    companion object {
        const val NAME = "name"
        const val BIRTHDAY = "birthday"
        const val HIDDEN = "hidden"
        const val PHONE_NUMBER = "phoneNumber"
        const val TEMPLATE = "template"
        const val SCHEDULED = "scheduledMessage"
        const val WISHES = "wishes"

        fun from(fields: Fields) = ContactData(
            name = fields[NAME] as? String,
            birthday = (fields[BIRTHDAY] as? Map<*, *>)?.let { birthday ->
                BirthdayDate.orNull(birthday["month"].int() ?: 0, birthday["day"].int() ?: 0, birthday["year"].int())
            },
            hidden = fields[HIDDEN] == true,
            phoneNumber = fields[PHONE_NUMBER] as? String,
            customTemplate = fields[TEMPLATE] as? String,
            scheduledMessage = (fields[SCHEDULED] as? Map<*, *>)?.let { message ->
                ScheduledMessage(
                    occurrenceYear = message["year"].int() ?: return@let null,
                    minuteOfDay = message["minute"].minuteOfDay() ?: return@let null,
                    text = message["text"] as? String ?: return@let null,
                )
            },
            statuses = (fields[WISHES] as? Map<*, *>).orEmpty().entries.mapNotNull { (year, status) ->
                val known = WishStatus.entries.firstOrNull { it.name == status } ?: return@mapNotNull null
                (year as? String)?.toIntOrNull()?.let { it to known }
            }.toMap(),
        )

        fun fields(birthday: BirthdayDate): Fields =
            mapOf("month" to birthday.month, "day" to birthday.day) + (birthday.year?.let { mapOf("year" to it) }.orEmpty())

        fun fields(message: ScheduledMessage): Fields =
            mapOf("year" to message.occurrenceYear, "minute" to message.minuteOfDay, "text" to message.text)
    }
}

data class BirthdaySettings(
    val notifyMinuteOfDay: Int = 9 * 60,
    /** 0 = off, otherwise days before the birthday (1, 3 or 7). */
    val advanceDays: Int = 0,
    val defaultTemplate: String = TemplateEngine.DEFAULT_TEMPLATE,
    val countryCode: String = "+351",
) {
    val notifyTime: LocalTime get() = LocalTime.of(notifyMinuteOfDay / 60, notifyMinuteOfDay % 60)

    companion object {
        const val NOTIFY_MINUTE = "notifyMinute"
        const val ADVANCE_DAYS = "advanceDays"
        const val DEFAULT_TEMPLATE = "defaultTemplate"
        const val COUNTRY_CODE = "countryCode"

        fun from(fields: Fields): BirthdaySettings {
            val defaults = BirthdaySettings()
            return BirthdaySettings(
                notifyMinuteOfDay = fields[NOTIFY_MINUTE].minuteOfDay() ?: defaults.notifyMinuteOfDay,
                advanceDays = fields[ADVANCE_DAYS].int() ?: defaults.advanceDays,
                defaultTemplate = fields[DEFAULT_TEMPLATE] as? String ?: defaults.defaultTemplate,
                countryCode = fields[COUNTRY_CODE] as? String ?: defaults.countryCode,
            )
        }
    }
}

/** Firestore returns every whole number as a Long. */
private fun Any?.int(): Int? = (this as? Number)?.toInt()

private fun Any?.minuteOfDay(): Int? = int()?.takeIf { it in 0 until 24 * 60 }
