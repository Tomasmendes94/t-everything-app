package io.github.tomasmendes94.everything.feature.birthdays.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.Contact
import io.github.tomasmendes94.everything.feature.birthdays.data.PhoneOption
import io.github.tomasmendes94.everything.feature.birthdays.data.WishStatus
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayMath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ReviewUiState(
    val loading: Boolean = true,
    val contact: Contact? = null,
    val occurrence: LocalDate? = null,
    val phones: List<PhoneOption>? = null,
    val status: WishStatus? = null,
) {
    val selectedNumber: String? get() = phones?.let { PhoneOption.pick(it, contact?.phoneNumber) }
}

/** The celebration in [occurrenceYear] for [lookupKey]: review the text, then hand it to WhatsApp/SMS. */
class ReviewViewModel(
    private val lookupKey: String,
    private val occurrenceYear: Int,
    private val repository: BirthdayRepository,
) : ViewModel() {
    private val phones = MutableStateFlow<List<PhoneOption>?>(null)

    val state: StateFlow<ReviewUiState> = combine(repository.contact(lookupKey), phones) { contact, phoneList ->
        ReviewUiState(
            loading = false,
            contact = contact,
            occurrence = contact?.birthday?.let { BirthdayMath.occurrenceIn(it, occurrenceYear) },
            phones = phoneList,
            status = contact?.statuses?.get(occurrenceYear),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUiState())

    init {
        viewModelScope.launch {
            phones.value = repository.contact(lookupKey).first()?.let { repository.phoneNumbers(it) } ?: emptyList()
        }
    }

    /** The scheduled text for this birthday if there is one, else the template rendered. */
    fun initialMessage(contact: Contact): String =
        contact.scheduledMessage?.takeIf { it.occurrenceYear == occurrenceYear }?.text
            ?: repository.composeMessage(contact, occurrenceYear)

    fun templateMessage(contact: Contact): String = repository.composeMessage(contact, occurrenceYear)

    fun selectNumber(normalized: String) {
        state.value.contact?.let { repository.setPhoneNumber(it, normalized) }
    }

    fun markSent() = setStatus(WishStatus.SENT)

    fun skip() = setStatus(WishStatus.SKIPPED)

    fun undo() = setStatus(null)

    private fun setStatus(status: WishStatus?) {
        state.value.contact?.let { repository.setWishStatus(it, occurrenceYear, status) }
    }
}
