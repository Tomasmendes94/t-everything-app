package io.github.tomasmendes94.everything.feature.passwords.ui

import androidx.compose.runtime.mutableStateOf
import io.github.tomasmendes94.everything.core.vault.VaultResult
import io.github.tomasmendes94.everything.core.vault.VaultState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeptTest {
    private val open = VaultState.Open(checked = true, needsPassword = false, unreadable = 0)
    private val byCode = open.copy(needsPassword = true)
    private val locked = VaultState.Locked(fingerprint = true)

    @Test
    fun `a lock empties what is kept, also in the hands of a screen that is not drawn`() = runTest(UnconfinedTestDispatcher()) {
        val vault = MutableStateFlow<VaultState>(open)
        val kept = Kept()
        kept.follow(vault, backgroundScope)
        val typed = kept.get("typed") { mutableStateOf("") }.apply { value = "Kite" }
        val new = kept.get("new") { NewPassword() }.apply { first = "Kite" }
        val news = kept.lasting("news") { mutableStateOf("") }.apply { value = "no backup" }
        // The logins that came in do not count.
        vault.value = open.copy(checked = false)
        assertEquals("Kite", typed.value)
        // Nor does a master password after the recovery code: the vault was open and stays open.
        vault.value = byCode
        vault.value = open
        assertEquals("Kite", typed.value)
        vault.value = locked
        assertEquals("", typed.value)
        assertEquals("", new.first)
        vault.value = open
        assertNotSame(typed, kept.get("typed") { mutableStateOf("") })
        assertEquals("no backup", news.value)
    }

    @Test
    fun `the end of some work reaches the screen that is there now, but not after a lock`() = runTest(UnconfinedTestDispatcher()) {
        val vault = MutableStateFlow<VaultState>(open)
        val kept = Kept()
        kept.follow(vault, backgroundScope)
        // As in AutofillActivity: the work holds what the screen before the turn had.
        val before = kept.get("result") { mutableStateOf<String?>(null) }
        before.value = "Kite"
        assertEquals("Kite", kept.get("result") { mutableStateOf<String?>(null) }.value)
        vault.value = locked
        before.value = "Kite"
        vault.value = open
        assertEquals(null, kept.get("result") { mutableStateOf<String?>(null) }.value)
    }

    @Test
    fun `later is until the vault locks, and the fingerprint asks once per lock`() = runTest(UnconfinedTestDispatcher()) {
        val vault = MutableStateFlow<VaultState>(byCode)
        val now = ThisTime(vault, backgroundScope)
        now.later.value = true
        vault.value = byCode.copy(checked = false)
        assertTrue(now.later.value)
        vault.value = locked
        assertFalse(now.later.value)
        now.asked = true
        vault.value = locked.copy(fingerprint = false)
        assertTrue(now.asked)
        vault.value = open
        assertFalse(now.asked)
    }

    @Test
    fun `without an answer, both master passwords can be the right one`() {
        assertTrue("Remember both" in VaultResult.NO_CONNECTION.newPasswordProblem()!!)
        assertEquals(null, VaultResult.DONE.newPasswordProblem())
        assertEquals("no", VaultResult.WRONG_SECRET.newPasswordProblem("no"))
    }
}
