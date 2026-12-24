package io.github.tomasmendes94.everything.feature.birthdays.ui.home

import android.Manifest
import android.provider.ContactsContract.CommonDataKinds.Event
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.NoticeCard
import io.github.tomasmendes94.everything.core.ui.SegmentedTabs
import io.github.tomasmendes94.everything.core.ui.TScreen
import io.github.tomasmendes94.everything.core.ui.TTextField
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.WishStatus
import io.github.tomasmendes94.everything.feature.birthdays.data.contactsAllowed
import io.github.tomasmendes94.everything.feature.birthdays.data.contactsWritable
import io.github.tomasmendes94.everything.feature.birthdays.ui.Format
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.ContactAvatar
import io.github.tomasmendes94.everything.feature.birthdays.ui.components.StatusChip
import kotlinx.coroutines.flow.map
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
        "Birthdays", Tint.Birthdays, onBack,
        actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") } },
        snackbar = snackbar,
        header = {
            SearchField(state.query, vm::onQueryChange)
            SegmentedTabs(
                tabs.map { t ->
                    val count = when (t) {
                        HomeTab.UPCOMING -> state.upcoming.size
                        HomeTab.NO_BIRTHDAY -> state.noBirthday.size
                        HomeTab.ALL -> state.all.size
                    }
                    "${t.title} ($count)"
                },
                tab, onSelect = { tab = it },
            )
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (!hasContacts) {
                NoticeCard(
                    title = "No access to contacts",
                    body = "T can't show your contacts' birthdays or remind you of them.",
                    action = "Allow access",
                    onAction = requestContacts,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            val current = tabs[tab]
            val items = when (current) {
                HomeTab.UPCOMING -> state.upcoming
                HomeTab.NO_BIRTHDAY -> state.noBirthday
                HomeTab.ALL -> state.all
            }
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = vm::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (state.loaded && items.isEmpty()) {
                        item { EmptyMessage(current, searching = state.query.isNotBlank(), hasContacts = hasContacts) }
                    }
                    itemsIndexed(items, key = { _, item -> item.contact.lookupKey }) { index, item ->
                        val shape = groupShape(index, items.size)
                        SwipeToHide(shape, onHide = { hide(item) }) {
                            ContactListItem(
                                item = item,
                                shape = shape,
                                tab = current,
                                onClick = { onOpenContact(item.contact.lookupKey) },
                                onHide = { hide(item) },
                                onClearStatus = { vm.clearStatus(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    TTextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        placeholder = { Text("Search contacts") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Clear, contentDescription = "Clear search") }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    )
}

@Composable
private fun SwipeToHide(shape: Shape, onHide: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        onDismiss = { if (it == SwipeToDismissBoxValue.EndToStart) onHide() },
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer, shape).padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text("Hide", color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.Medium)
            }
        },
    ) {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactListItem(
    item: ContactItem,
    shape: Shape,
    tab: HomeTab,
    onClick: () -> Unit,
    onHide: () -> Unit,
    onClearStatus: () -> Unit,
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        val isToday = item.daysUntil == 0 && tab == HomeTab.UPCOMING
        GroupRow(
            shape, onClick = null, Modifier.clip(shape).combinedClickable(onClick = onClick, onLongClick = { menuOpen = true }),
            color = if (isToday) Tone.Pink.soft else MaterialTheme.colorScheme.surfaceContainer,
        ) {
            ContactAvatar(item.contact.photoUri, item.contact.name)
            TwoLines(
                item.contact.name,
                when {
                    item.daysUntil == null -> if (tab == HomeTab.ALL) "No birthday" else "Tap to add a birthday"
                    tab == HomeTab.ALL -> Format.birthday(item.contact.birthday!!)
                    else -> buildList {
                        add(Format.relativeDays(item.daysUntil))
                        if (item.daysUntil > 1) add(Format.shortDate(item.nextOccurrence!!))
                        item.ageTurning?.let { add("turns $it") }
                        item.scheduledMinute?.let { add("✉ ${Format.time(context, it)}") }
                    }.joinToString(" · ")
                },
            )
            if (item.status != null) StatusChip(item.status) else if (item.daysUntil == 0) Text("🎉", style = MaterialTheme.typography.titleLarge)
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
        tab == HomeTab.NO_BIRTHDAY -> "Everyone has a birthday 🎉"
        else -> "No contacts found."
    }
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
