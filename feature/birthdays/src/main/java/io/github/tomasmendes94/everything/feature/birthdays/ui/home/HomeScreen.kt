package io.github.tomasmendes94.everything.feature.birthdays.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.DateColumn
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.IconAction
import io.github.tomasmendes94.everything.core.ui.Note
import io.github.tomasmendes94.everything.core.ui.NoticeCard
import io.github.tomasmendes94.everything.core.ui.Scene
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.SegmentedTabs
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.WishStatus
import io.github.tomasmendes94.everything.feature.birthdays.data.contactsAllowed
import io.github.tomasmendes94.everything.feature.birthdays.data.contactsWritable
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.StatusTag
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

private enum class HomeTab(val title: String) { UPCOMING("Upcoming"), NO_BIRTHDAY("No birthday"), ALL("All") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    repository: BirthdayRepository,
    onBack: () -> Unit,
    onOpenContact: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val vm = viewModel { HomeViewModel(repository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var hasContacts by remember { mutableStateOf(contactsAllowed(context)) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // ON_START = screen shown again; ON_RESUME also fires when returning from system settings.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.onForeground() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hasContacts = contactsAllowed(context) }

    val requestContacts = rememberPermissionRequest(Manifest.permission.READ_CONTACTS) { granted ->
        hasContacts = granted
        if (granted) vm.refresh()
    }
    // Android treats reading and changing contacts as one permission towards you, so with the first
    // granted this shows no dialog. It still has to be asked for.
    val requestWriting = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.onContactsWritable()
    }
    LaunchedEffect(hasContacts) {
        if (hasContacts && !contactsWritable(context)) requestWriting.launch(Manifest.permission.WRITE_CONTACTS)
    }

    fun hide(item: ContactItem) {
        vm.setHidden(item.contact, true)
        scope.launch {
            val result = snackbar.showSnackbar(
                message = "${item.contact.name} hidden",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) vm.setHidden(item.contact, false)
        }
    }

    val tabs = HomeTab.entries
    TScreen(
        "Birthdays", onBack, scene = Scene.BIRTHDAYS,
        actions = { IconAction(TIcons.Settings, "Settings", onOpenSettings) },
        snackbar = snackbar,
        part = tab,
        header = {
            SearchField(state.query, vm::onQueryChange, Modifier.align(Alignment.CenterHorizontally))
            SegmentedTabs(
                tabs.map { t ->
                    val count = when (t) {
                        HomeTab.UPCOMING -> state.upcoming.size
                        HomeTab.NO_BIRTHDAY -> state.noBirthday.size
                        HomeTab.ALL -> state.all.size
                    }
                    "${t.title} ($count)"
                },
                tab, onSelect = { tab = it }, if (LocalConfiguration.current.screenWidthDp < 600) Modifier else Modifier.align(Alignment.CenterHorizontally).widthIn(max = FORM_WIDTH),
            )
        },
    ) {
        val current = tabs[tab]
        val items = when (current) {
            HomeTab.UPCOMING -> state.upcoming
            HomeTab.NO_BIRTHDAY -> state.noBirthday
            HomeTab.ALL -> state.all
        }
        val row = @Composable { item: ContactItem, line: Boolean ->
            SwipeToHide(onHide = { hide(item) }) {
                ContactRow(
                    item, current, line,
                    onClick = { onOpenContact(item.contact.lookupKey) },
                    onHide = { hide(item) },
                    onClearStatus = { vm.clearStatus(item) },
                )
            }
        }
        PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints {
                val side = maxOf(GUTTER, (maxWidth - FORM_WIDTH) / 2)
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = side, end = side, top = 8.dp, bottom = 24.dp)) {
                    if (!hasContacts) item {
                        NoticeCard(
                            title = "No access to contacts",
                            body = "T can't show your contacts' birthdays or remind you of them.",
                            action = "Allow access",
                            onAction = requestContacts,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                    if (state.loaded && items.isEmpty()) {
                        item { EmptyMessage(current, searching = state.query.isNotBlank(), hasContacts = hasContacts) }
                    } else if (current == HomeTab.UPCOMING && state.loaded) {
                        val groups = items.groupBy { Group.of(it.nextOccurrence!!, state.today) }
                        Group.entries.forEach { group ->
                            val people = groups[group].orEmpty()
                            val saysNone = group == Group.THIS_MONTH && state.query.isBlank()
                            if (people.isEmpty() && !saysNone) return@forEach
                            item(key = group.name) {
                                Column(Modifier.padding(top = 8.dp)) {
                                    SectionHeader(group.title)
                                    if (people.isEmpty()) Text(
                                        "No more birthdays in ${state.today.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}.",
                                        Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            itemsIndexed(people, key = { _, item -> item.contact.lookupKey }) { _, item -> row(item, true) }
                        }
                    } else {
                        itemsIndexed(items, key = { _, item -> item.contact.lookupKey }) { index, item -> row(item, index > 0) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier) {
    TTextField(
        value = query,
        onValueChange = onChange,
        modifier = modifier.widthIn(max = FORM_WIDTH + GUTTER * 2).fillMaxWidth().padding(start = GUTTER, end = GUTTER, top = 14.dp, bottom = 6.dp),
        label = { Text("Search contacts") },
        placeholder = { Text("Name") },
        trailingIcon = {
            if (query.isEmpty()) TIcon(TIcons.Search, null, Modifier.padding(end = 12.dp))
            else IconAction(TIcons.Close, "Clear search", onClick = { onChange("") })
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    )
}

@Composable
private fun SwipeToHide(onHide: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onHide() },
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp), contentAlignment = Alignment.CenterEnd) {
                Text("Hide", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) {
        Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() }
    }
}

@Composable
private fun ContactRow(item: ContactItem, tab: HomeTab, line: Boolean, onClick: () -> Unit, onHide: () -> Unit, onClearStatus: () -> Unit) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val next = item.nextOccurrence
    Box {
        if (tab == HomeTab.UPCOMING && next != null) {
            val message = item.scheduledMinute?.let { "message at ${Format.time(context, it)}" }
            if (item.daysUntil == 0) {
                Note(Tone.Warn, Modifier.combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })) {
                    Row(Modifier.heightIn(min = 54.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        DateColumn(Format.dayMonth(next), 56.dp, Tone.Warn.ink)
                        TwoLines(item.contact.name, listOfNotNull(item.ageTurning?.let { "Turns $it" }, message).joinToString(" · ").ifEmpty { null })
                        if (item.status != null) StatusTag(item.status) else TIcon(TIcons.Cake, null, tint = Tone.Warn.ink)
                    }
                }
            } else {
                TRow(onClick, line = line, onLongClick = { menuOpen = true }) {
                    DateColumn(Format.dayMonth(next), 70.dp)
                    TwoLines(item.contact.name, listOfNotNull(Format.relativeDays(item.daysUntil!!), item.ageTurning?.let { "turns $it" }, message).joinToString(" · "))
                    item.status?.let { StatusTag(it) }
                    Go()
                }
            }
        } else {
            TRow(onClick, line = line, onLongClick = { menuOpen = true }) {
                ContactAvatar(item.contact.photoUri, item.contact.name)
                TwoLines(item.contact.name, item.contact.birthday?.let(Format::birthday) ?: if (tab == HomeTab.ALL) "No birthday" else "Tap to add a birthday")
                item.status?.let { StatusTag(it) }
                Go()
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text("Hide contact") }, onClick = { menuOpen = false; onHide() })
            if (item.status != null) {
                val label = if (item.status == WishStatus.SENT) "Sent" else "Skipped"
                DropdownMenuItem(text = { Text("Clear \"$label\" mark") }, onClick = {
                    menuOpen = false
                    onClearStatus()
                })
            }
        }
    }
}

@Composable
private fun EmptyMessage(tab: HomeTab, searching: Boolean, hasContacts: Boolean) {
    val text = when {
        searching -> "No contacts match your search."
        !hasContacts -> "Allow access to contacts to see them here."
        tab == HomeTab.UPCOMING -> "No birthdays yet.\nAdd them from the \"No birthday\" tab."
        tab == HomeTab.NO_BIRTHDAY -> "Everyone has a birthday."
        else -> "No contacts found."
    }
    Text(text, Modifier.padding(vertical = 20.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
