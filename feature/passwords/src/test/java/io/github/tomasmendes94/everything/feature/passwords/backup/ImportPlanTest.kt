package io.github.tomasmendes94.everything.feature.passwords.backup

import io.github.tomasmendes94.everything.core.vault.AppSignature
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.OldPassword
import io.github.tomasmendes94.everything.core.vault.Passkey
import org.junit.Assert.assertEquals
import org.junit.Test

class ImportPlanTest {

    private fun login(site: String, user: String, password: String) =
        Login(username = user, password = password, sites = listOf(site))

    @Test
    fun saysWhatIsNewThereOrDifferent() {
        val vault = listOf(login("https://www.example.com/login", "me", "one"))
        val same = login("https://EXAMPLE.com", "me", "one")
        val other = login("https://example.com/x", "me", "two")
        val user = login("https://example.com", "you", "one")
        val site = login("https://login.example.org", "me", "one")
        val app = Login(username = "me", password = "1", extra = mapOf("AndroidApp" to "com.example"))
        val plan = ImportPlan.of(vault, listOf(same, other, user, site, site, app))
        assertEquals(listOf(user, site, app), plan.new)
        assertEquals(listOf(same), plan.alreadyThere)
        assertEquals(listOf(site), plan.twice)
        assertEquals(other, plan.different.single().read)
        assertEquals(vault[0], plan.different.single().inVault)
    }

    private val mine = Login(
        title = "Bank", username = "me", password = "one", sites = listOf("https://bank.example.com", "https://card.example.com"), note = "blue door",
        apps = listOf(AppSignature("com.example", "aa")), neverToPc = true, oldPasswords = listOf(OldPassword("zero", 1)),
        passkeys = listOf(Passkey("id", "bank.example.com", "", "", "", "", 0)), extra = mapOf("PIN" to "1"),
    )

    @Test
    fun aLoginThatHasSomethingTheVaultDoesNotHaveIsNotAlreadyThere() {
        assertEquals(1, ImportPlan.of(listOf(mine), listOf(mine.copy(title = "Other", sites = listOf("http://www.bank.example.com/x"), note = " blue ", neverToPc = false, passwordAt = 5))).alreadyThere.size)
        val more = listOf(
            mine.copy(sites = mine.sites + "https://new.example.com"), mine.copy(apps = listOf(AppSignature("com.example", "bb"))), mine.copy(note = "red"),
            mine.copy(extra = mapOf("PIN" to "2")), mine.copy(extra = mapOf("otp" to "x")), mine.copy(oldPasswords = listOf(OldPassword("minus one", 1))),
            mine.copy(passkeys = listOf(Passkey("id2", "bank.example.com", "", "", "", "", 0))),
        )
        for (login in more) assertEquals(login, ImportPlan.of(listOf(mine), listOf(login)).different.single().read)
        val open = mine.copy(neverToPc = false)
        assertEquals(1, ImportPlan.of(listOf(open), listOf(mine)).different.size)
    }

    @Test
    fun aBackupWithTwoVersionsOfALoginComesBackWhole() {
        val versions = listOf(mine, mine.copy(note = "red door", extra = mapOf("PIN" to "2")))
        val notes = listOf(Login(title = "Note", note = "a"), Login(title = "Note", note = "b"))
        assertEquals(versions + notes, ImportPlan.of(emptyList(), versions + notes).new)
        // And once more.
        val again = ImportPlan.of(versions + notes, versions + notes)
        assertEquals(4, again.alreadyThere.size)
        assertEquals(0, again.new.size + again.different.size)
    }

    @Test
    fun comparesWithTheLoginOfTheSameTitle() {
        val vault = listOf(login("https://bank.example.com", "", "one").copy(title = "Personal"), login("https://bank.example.com", "", "two").copy(title = "Joint"))
        val read = login("https://bank.example.com", "", "three").copy(title = "joint ")
        assertEquals(vault[1], ImportPlan.of(vault, listOf(read)).different.single().inVault)
    }
}
