package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomasmendes94.everything.core.module.Line
import io.github.tomasmendes94.everything.core.ui.GroupRow
import io.github.tomasmendes94.everything.core.ui.IconBadge
import io.github.tomasmendes94.everything.core.ui.SectionHeader
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.ui.TwoLines
import io.github.tomasmendes94.everything.core.ui.groupShape
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultState
import io.github.tomasmendes94.everything.core.vault.Warning
import io.github.tomasmendes94.everything.feature.passwords.Memory
import io.github.tomasmendes94.everything.feature.passwords.R
import io.github.tomasmendes94.everything.feature.passwords.domain.BackupTimes
import java.time.LocalDate
import java.time.ZoneId

/** Anyone can look at this screen: never the name of a site or a username here. */
@Composable
internal fun TodayPasswords(vault: Vault, memory: Memory, onOpen: () -> Unit, onBackup: () -> Unit) {
    val state by vault.state.collectAsStateWithLifecycle()
    val logins by vault.logins.collectAsStateWithLifecycle()
    val warnings by vault.warnings.collectAsStateWithLifecycle()
    val times by memory.times.collectAsStateWithLifecycle()

    val twice = logins.count { it.versions.size > 1 }
    val notes = buildList {
        if (twice > 0) add(Triple("${count(twice, "login")} with two versions", "Choose which one to keep", onOpen))
        warnings.forEach { add(Triple(it.title, "Open for more", onOpen)) }
        if (times.isDue()) add(Triple("Time for a backup", times.lastText(), onBackup))
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionHeader("Passwords", "Open", onOpen)
        GroupRow(groupShape(0, notes.size + 1), onOpen) {
            IconBadge(painterResource(R.drawable.ic_key), Tone.Indigo)
            when (state) {
                is VaultState.Open -> TwoLines("Open", count(logins.size, "login"))
                is VaultState.Locked -> TwoLines("Locked", null)
                VaultState.None -> TwoLines("Not set up yet", "Keep your passwords in T")
                VaultState.Looking -> TwoLines("Looking for your vault…", null)
                VaultState.SignedOut -> TwoLines("No vault on this device", "Sign in to get it")
            }
        }
        notes.forEachIndexed { i, (title, detail, onClick) ->
            GroupRow(groupShape(i + 1, notes.size + 1), onClick, color = Tone.Amber.soft) { TwoLines(title, detail, maxLines = 2) }
        }
    }
}

/** Like the card: never the name of a site or a username. */
@Composable
internal fun passwordsLine(vault: Vault, memory: Memory, backup: String): Line? {
    val state by vault.state.collectAsStateWithLifecycle()
    val logins by vault.logins.collectAsStateWithLifecycle()
    val warnings by vault.warnings.collectAsStateWithLifecycle()
    val times by memory.times.collectAsStateWithLifecycle()
    val twice = logins.count { it.versions.size > 1 }
    return when {
        twice > 0 -> Line("${count(twice, "login")} with two versions", isNeeded = true)
        warnings.isNotEmpty() -> Line(warnings.first().title, isNeeded = true)
        times.isDue() -> Line("Time for a backup", isNeeded = true, backup)
        else -> when (state) {
            is VaultState.Open -> Line("Open · ${count(logins.size, "login")}")
            is VaultState.Locked -> Line("Locked")
            VaultState.None -> Line("Not set up yet")
            VaultState.Looking -> null
            VaultState.SignedOut -> Line("No vault on this device")
        }
    }
}

internal fun BackupTimes.isDue() = due(ZoneId.systemDefault())?.let { it <= LocalDate.now() } == true

internal fun BackupTimes.lastText() = if (lastBackup == 0L) "There is no backup yet" else "The last one is from ${date(lastBackup)}"

internal val Warning.title: String get() = when (this) {
    Warning.CLOUD_WENT_BACK -> "The cloud showed an older state"
    Warning.OLD_VERSION_CAME_BACK -> "An old login came back"
    Warning.NEWER_KEYS -> "Another device changed the keys"
    Warning.KEYS_UNREADABLE -> "T cannot read the keys in the cloud"
    Warning.OTHER_VAULT -> "There is another vault in the cloud"
    Warning.FILE_DAMAGED -> "The copy on this device was damaged"
}

internal val Warning.explained: String get() = when (this) {
    Warning.CLOUD_WENT_BACK ->
        "Something that was in the cloud was missing or older than before. T put it back from this device, so nothing is lost. If you see this more than once, somebody may have access to T’s data."
    Warning.OLD_VERSION_CAME_BACK ->
        "The cloud showed a login as it was before you changed it. T did not use it. If you see this more than once, somebody may have access to T’s data."
    Warning.NEWER_KEYS ->
        "The master password was changed on another device, or the other devices were taken out there. Lock the vault and open it with the newest master password. Until then nothing is synced here. If you did not change anything, somebody may have access to T’s data."
    Warning.KEYS_UNREADABLE -> "Update T on this device first. Until then nothing is synced here. If T is up to date, somebody may have changed T’s data."
    Warning.OTHER_VAULT ->
        "This device has a vault, and the cloud now has a different one. Nothing is synced here. Make a backup on this device before you do anything else, so that nothing gets lost."
    Warning.FILE_DAMAGED -> "T started again from the cloud. A change that you made on this device just before may be missing."
}
