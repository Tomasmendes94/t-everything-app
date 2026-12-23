package io.github.tomasmendes94.everything.feature.birthdays.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdaySettings
import io.github.tomasmendes94.everything.feature.birthdays.data.Contact
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class SettingsUiState(
    val settings: BirthdaySettings = BirthdaySettings(),
    val hidden: List<Contact> = emptyList(),
)

/** Shared by the Settings and Hidden contacts screens. */
class SettingsViewModel(private val repository: BirthdayRepository) : ViewModel() {
    val state: StateFlow<SettingsUiState> =
        combine(repository.settings, repository.contacts) { settings, contacts ->
            SettingsUiState(settings, contacts.filter { it.hidden })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState(repository.settings.value))

    fun setNotifyMinute(minuteOfDay: Int) = repository.setNotifyMinute(minuteOfDay)

    fun setAdvanceDays(days: Int) = repository.setAdvanceDays(days)

    fun setDefaultTemplate(template: String) = repository.setDefaultTemplate(template)

    fun setCountryCode(code: String) = repository.setCountryCode(code)

    fun restore(contact: Contact) = repository.setHidden(contact, false)
}
