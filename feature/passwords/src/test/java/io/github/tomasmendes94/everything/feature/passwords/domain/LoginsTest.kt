package io.github.tomasmendes94.everything.feature.passwords.domain

import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.OldPassword
import io.github.tomasmendes94.everything.core.vault.Passkey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginsTest {
    private val bank = Login(title = "Câmbio", username = "ana", password = "secret", sites = listOf("https://www.bank.example.com/login"))
    private val mail = Login(title = "mail", username = "ana@example.com", password = "other", sites = listOf("https://mail.example.org"))
    private val bare = Login(sites = listOf("https://www.shop.example.net:8443/a?b"), note = "blue")

    private fun List<Login>.found(query: String) = searched(query, { listOf(it) }, { it.name })

    @Test
    fun `search looks in title, username and site, without accents or capitals`() {
        val all = listOf(mail, bare, bank)
        assertEquals(listOf(bank), all.found("cambio"))
        assertEquals(listOf(bank), all.found("ANA bank"))
        assertEquals(listOf(bare), all.found(" shop "))
        assertEquals(listOf(bank, mail, bare), all.found(""))
    }

    @Test
    fun `search does not look in the password or the note`() {
        assertEquals(emptyList<Login>(), listOf(bank, bare).found("secret"))
        assertEquals(emptyList<Login>(), listOf(bank, bare).found("blue"))
    }

    @Test
    fun `a login without a title is called after its site, then its username`() {
        assertEquals("shop.example.net:8443", bare.name)
        assertEquals("ana", Login(username = "ana").name)
        assertEquals("Without a name", Login(title = " ").name)
    }

    @Test
    fun `only what differs is shown, and passwords are marked`() {
        val found = differences(listOf(bank, bank.copy(password = "new", extra = mapOf("PIN" to "1"))))
        assertEquals(listOf("Password", "PIN"), found.map { it.what })
        assertEquals(listOf("", "1"), found[1].values)
        assertTrue(found.all { it.secret })
    }

    @Test
    fun `a deleted version has no values, and nothing differs from it`() {
        assertEquals(emptyList<Difference>(), differences(listOf(bank, null)))
        val found = differences(listOf(bank, null, bank.copy(username = "eva"))).single()
        assertEquals(listOf("ana", null, "eva"), found.values)
    }

    @Test
    fun `taking the login of the file adds what only the file has, and its fields win`() {
        val key = Passkey("id", "example.com", "", "ana", "", "", 1)
        val mine = bank.copy(note = "mine", extra = mapOf("PIN" to "1"), oldPasswords = listOf(OldPassword("older", 1)))
        val theirs = bank.copy(title = "Other", password = "new", note = "theirs", sites = listOf("https://bank.example.com"), neverToPc = true, passkeys = listOf(key), extra = mapOf("PIN" to "2", "otp" to "x"))
        val both = takeTheirs(mine, theirs)
        assertEquals("new", both.password)
        assertEquals("Câmbio", both.title)
        assertEquals("mine\n\ntheirs", both.note)
        assertEquals(mine.sites + theirs.sites, both.sites)
        assertEquals(mapOf("PIN" to "2", "otp" to "x"), both.extra)
        assertEquals(listOf(key), both.passkeys)
        assertTrue(both.neverToPc)
        assertEquals("mine, theirs", takeTheirs(mine, theirs.copy(note = "mine, theirs")).note)
    }

    @Test
    fun `what taking the login of the file loses is said`() {
        val mine = bank.copy(extra = mapOf("PIN" to "1", "same" to "x"), oldPasswords = listOf(OldPassword("older", 1)))
        assertEquals(emptyList<String>(), lostByTakingTheirs(mine, bank.copy(password = "new", extra = mapOf("same" to "x", "otp" to "y"), oldPasswords = listOf(OldPassword("older", 2), OldPassword("secret", 3)))))
        val lost = lostByTakingTheirs(mine, bank.copy(extra = mapOf("PIN" to "2"), oldPasswords = listOf(OldPassword("oldest", 1))))
        assertEquals(listOf("What your vault has under PIN is replaced, and T does not keep it.", "One old password in the file stays behind."), lost)
    }

    @Test
    fun `an import asks about another password, once per content, and says whose login it is`() {
        val changed = bank.copy(password = "new")
        val import = Import.of(listOf("1" to mail, "2" to bank), listOf(mail, changed, changed, changed.copy(note = "more"), bare), listOf("left out"))
        assertEquals(listOf(bare), import.new)
        assertEquals(1, import.alreadyThere)
        assertEquals(1, import.twice)
        assertEquals(listOf("2" to "new", "2" to "new"), import.compare.map { it.id to it.theirs.password })
        assertEquals(listOf("left out"), import.leftOut)
    }

    @Test
    fun `an imported app keeps its own certificate`() {
        val mine = Login(title = "Bank", extra = mapOf("AndroidApp" to "com.example.a", "Android certificate SHA-512" to "A", "PIN" to "1"))
        val theirs = Login(title = "Bank", extra = mapOf("AndroidApp" to "com.example.b", "AndroidApp_1" to "com.example.a", "Android certificate SHA-512_1" to "A"))
        assertEquals(mine.extra + ("AndroidApp_1" to "com.example.b"), takeTheirs(mine, theirs).extra)
        assertEquals(emptyList<String>(), lostByTakingTheirs(mine, theirs))
    }

    /** The letters that [differing] marks, in both. */
    private fun marked(one: String, other: String) = differing(one, other).let { (here, there) -> here.joinToString("") { "${one[it]}" } to there.joinToString("") { "${other[it]}" } }

    @Test
    fun `the letters that differ in a look-alike are found`() {
        assertEquals(setOf(4) to setOf(4), differing("harb0ur.example.com", "harbour.example.com"))
        assertEquals("01" to "ol", marked("harb0ur.examp1e.com", "harbour.example.com"))
        assertEquals("rn" to "m", marked("rnarket.example.com", "market.example.com"))
        assertEquals("" to "u", marked("harbor.example.com", "harbour.example.com"))
    }

    @Test
    fun `what a host has more or a whole other name is all marked, and nothing of the same one`() {
        assertEquals("login." to "", marked("login.harbour.example.com", "harbour.example.com"))
        assertEquals("" to ":8443", marked("harbour.example.com", "harbour.example.com:8443"))
        assertEquals("bank" to "harbour", marked("bank.example.com", "harbour.example.com"))
        assertEquals("" to "", marked("harbour.example.com", "harbour.example.com"))
        assertEquals("" to "a", marked("aa.com", "aaa.com"))
    }
}
