package io.github.tomasmendes94.everything.feature.birthdays.ui.contact

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdaySettings
import io.github.tomasmendes94.everything.feature.birthdays.data.Contact
import io.github.tomasmendes94.everything.feature.birthdays.data.PhoneOption
import io.github.tomasmendes94.everything.feature.birthdays.data.ScheduledMessage
import io.github.tomasmendes94.everything.feature.birthdays.data.WishStatus
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayDate
import io.github.tomasmendes94.everything.feature.birthdays.domain.TemplateEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ContactDetailUiState(
    val loading: Boolean = true,
    val contact: Contact? = null,
    val today: LocalDate = LocalDate.now(),
    /** Null while loading. */
    val phones: List<PhoneOption>? = null,
    val settings: BirthdaySettings = BirthdaySettings(),
) {
    val selectedNumber: String? get() = phones?.let { PhoneOption.pick(it, contact?.phoneNumber) }
}

class ContactDetailViewModel(private val lookupKey: String, private val repository: BirthdayRepository) : ViewModel() {
    private val phones = MutableStateFlow<List<PhoneOption>?>(null)

    val state: StateFlow<ContactDetailUiState> =
        combine(repository.contact(lookupKey), phones, repository.settings) { contact, phoneList, settings ->
            ContactDetailUiState(false, contact, LocalDate.now(), phoneList, settings)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ContactDetailUiState())

    init {
        viewModelScope.launch { loadPhones() }
    }

    /** Back from the Contacts app: pick up name/number changes (or the contact's deletion). */
    fun refreshAfterEdit() {
        viewModelScope.launch {
            repository.readContacts()
            loadPhones()
        }
    }

    private suspend fun loadPhones() {
        phones.value = repository.contact(lookupKey).first()?.let { repository.phoneNumbers(it) } ?: emptyList()
    }

    fun saveBirthday(birthday: BirthdayDate) = change { repository.setBirthday(it, birthday) }

    fun dropOwnBirthday() = change(repository::dropOwnBirthday)

    fun setHidden(hidden: Boolean) = change { repository.setHidden(it, hidden) }

    fun selectNumber(normalized: String) = change { repository.setPhoneNumber(it, normalized) }

    fun saveTemplate(template: String?) = change { repository.setCustomTemplate(it, template) }

    fun schedule(occurrenceYear: Int, minuteOfDay: Int, text: String) =
        change { repository.setScheduledMessage(it, ScheduledMessage(occurrenceYear, minuteOfDay, text)) }

    fun cancelSchedule() = change { repository.setScheduledMessage(it, null) }

    fun setStatus(year: Int, status: WishStatus?) = change { repository.setWishStatus(it, year, status) }

    fun composeMessage(contact: Contact, occurrenceYear: Int): String = repository.composeMessage(contact, occurrenceYear)

    fun preview(template: String, contact: Contact, occurrenceYear: Int): String =
        TemplateEngine.render(template, contact.name, contact.firstName, contact.ageTurning(occurrenceYear))

    private fun change(save: (Contact) -> Unit) {
        state.value.contact?.let(save)
    }
}
