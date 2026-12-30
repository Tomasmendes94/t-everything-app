package io.github.tomasmendes94.everything.feature.birthdays.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.Contact
import io.github.tomasmendes94.everything.feature.birthdays.data.WishStatus
import io.github.tomasmendes94.everything.feature.birthdays.domain.Names
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.YearMonth

data class ContactItem(
    val contact: Contact,
    val nextOccurrence: LocalDate?,
    val daysUntil: Int?,
    val ageTurning: Int?,
    val status: WishStatus?,
    /** Time of a message scheduled for the next birthday, if any. */
    val scheduledMinute: Int?,
)

/** The parts of the list of birthdays. */
enum class Group(val title: String) {
    TODAY("Today"), THIS_MONTH("This month"), LATER("Later");

    companion object {
        fun of(date: LocalDate, today: LocalDate) = when {
            date == today -> TODAY
            YearMonth.from(date) == YearMonth.from(today) -> THIS_MONTH
            else -> LATER
        }
    }
}

data class HomeUiState(
    val today: LocalDate = LocalDate.now(),
    val loaded: Boolean = false,
    val query: String = "",
    val refreshing: Boolean = false,
    val upcoming: List<ContactItem> = emptyList(),
    val noBirthday: List<ContactItem> = emptyList(),
    val all: List<ContactItem> = emptyList(),
)

class HomeViewModel(private val repository: BirthdayRepository) : ViewModel() {
    private val query = MutableStateFlow("")
    private val refreshing = MutableStateFlow(false)
    private val today = MutableStateFlow(LocalDate.now())

    val state: StateFlow<HomeUiState> = combine(repository.contacts, query, refreshing, today) { contacts, q, isRefreshing, day ->
        val needle = Names.fold(q)
        val items = contacts
            .filter { !it.hidden && (needle.isEmpty() || Names.fold(it.name).contains(needle)) }
            .map { it.toItem(day) }
        HomeUiState(
            today = day,
            loaded = true,
            query = q,
            refreshing = isRefreshing,
            upcoming = items.filter { it.daysUntil != null }
                .sortedWith(compareBy<ContactItem> { it.daysUntil }.thenBy { it.contact.name.lowercase() }),
            // The contacts are already in alphabetical order.
            noBirthday = items.filter { it.daysUntil == null },
            all = items,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun onQueryChange(value: String) {
        query.value = value
    }

    /** The list may have been open since yesterday; the refresh itself is done by core/reminders. */
    fun onForeground() {
        today.value = LocalDate.now()
    }

    fun onContactsWritable() {
        viewModelScope.launch { repository.moveBirthdaysToContacts() }
    }

    /** Pull-to-refresh: contacts and cloud. The spinner stops even without a connection. */
    fun refresh() {
        viewModelScope.launch {
            refreshing.value = true
            try {
                repository.readContacts()
                withTimeoutOrNull(5_000) { repository.syncCloud() }
            } finally {
                refreshing.value = false
            }
        }
    }

    fun setHidden(contact: Contact, hidden: Boolean) = repository.setHidden(contact, hidden)

    fun clearStatus(item: ContactItem) {
        val year = item.contact.displayStatusYear(today.value) ?: return
        repository.setWishStatus(item.contact, year, null)
    }

    private fun Contact.toItem(day: LocalDate): ContactItem {
        val next = nextOccurrence(day)
        return ContactItem(
            contact = this,
            nextOccurrence = next,
            daysUntil = daysUntil(day),
            ageTurning = next?.let { ageTurning(it.year) },
            status = displayStatus(day),
            scheduledMinute = scheduledMessage?.takeIf { it.occurrenceYear == next?.year }?.minuteOfDay,
        )
    }
}
