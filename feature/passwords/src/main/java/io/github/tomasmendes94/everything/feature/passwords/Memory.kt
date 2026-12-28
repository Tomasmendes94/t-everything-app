package io.github.tomasmendes94.everything.feature.passwords

import android.content.Context
import androidx.core.content.edit
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultState
import io.github.tomasmendes94.everything.feature.passwords.domain.BackupTimes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** The little that this device keeps outside the vault, readable: two dates and a choice. */
internal class Memory(context: Context, vault: Vault, scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("passwords", Context.MODE_PRIVATE)
    private val _times = MutableStateFlow(BackupTimes(prefs.getLong(FIRST_LOGIN, 0), prefs.getLong(LAST_BACKUP, 0)))
    val times: StateFlow<BackupTimes> = _times.asStateFlow()

    /** You said that you do not want the fingerprint on this device. */
    var noFingerprint: Boolean
        get() = prefs.getBoolean(NO_FINGERPRINT, false)
        set(value) = prefs.edit { putBoolean(NO_FINGERPRINT, value) }

    init {
        scope.launch {
            combine(vault.state, vault.logins, vault.backupAt) { state, logins, backup ->
                val first = logins.minOfOrNull { saved -> saved.versions.minOf { it.at } }
                when (state) {
                    VaultState.Looking -> null
                    VaultState.None, VaultState.SignedOut -> BackupTimes()
                    // Locked, it says nothing about the logins: then what is known stays.
                    else -> BackupTimes(listOfNotNull(first, times.value.firstLogin.takeIf { it > 0 }).minOrNull() ?: 0, backup)
                }
            }.distinctUntilChanged().collectLatest { new ->
                if (new == null || new == times.value) return@collectLatest
                // On a new device the logins can come in before the date of the last backup.
                delay(3_000)
                prefs.edit { putLong(FIRST_LOGIN, new.firstLogin).putLong(LAST_BACKUP, new.lastBackup) }
                _times.value = new
            }
        }
    }

    private companion object {
        const val FIRST_LOGIN = "first_login"
        const val LAST_BACKUP = "last_backup"
        const val NO_FINGERPRINT = "no_fingerprint"
    }
}
