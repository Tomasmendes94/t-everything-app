package io.github.tomasmendes94.everything.feature.passwords.passkeys

import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Passkey
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.core.vault.Version
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PasskeysTest {
    /** Only the vault makes these, so this goes around it. Null: deleted on that device. */
    private fun saved(id: String, vararg versions: Login?): Saved {
        val content = Class.forName("io.github.tomasmendes94.everything.core.vault.Content").declaredConstructors.first { it.parameterCount == 6 }
        val version = Version::class.java.declaredConstructors.first { it.parameterCount == 1 }
        val all = versions.map { version.newInstance(content.newInstance(id, emptyMap<String, Long>(), "Phone", 1L, it, "{}")) as Version }
        return Saved::class.java.declaredConstructors.first { it.parameterCount == 3 }.newInstance(id, all, emptySet<String>()) as Saved
    }

    private fun login(user: String, vararg sites: String) = Login("Shop", user, "one", sites.toList())
    private fun passkey(id: String, rpId: String = "example.com", user: String = "ana") = Passkey(id, rpId, "AA", user, "", "", 1)

    @Test fun `the passkeys of exactly this site, also when only one version of a login has them`() {
        val logins = listOf(
            saved("a", login("ana").copy(passkeys = listOf(passkey("2", user = "zoe"), passkey("9", "login.example.com"), passkey("8", "example.org")))),
            saved("b", login("ben").copy(passkeys = listOf(passkey("1", user = "ben"))), login("ben")),
            saved("c", null, login("eva").copy(passkeys = listOf(passkey("3", user = "eva")))),
            saved("d", login("ben").copy(passkeys = listOf(passkey("1", user = "ben"))), login("ben").copy(passkeys = listOf(passkey("1", user = "ben")))),
        )
        assertEquals(listOf("1", "3", "2"), logins.passkeysOf("example.com").map { it.passkey.credentialId })
        assertEquals(listOf("9"), logins.passkeysOf("login.example.com").map { it.passkey.credentialId })
        assertEquals(emptyList<Found>(), logins.passkeysOf("com"))
    }

    @Test fun `the logins of a site`() {
        val logins = listOf(
            saved("host", login("ana", "https://www.example.com/in")), saved("inside", login("ana", "accounts.example.com")), saved("two", login("ana"), login("ana", "example.com")),
            saved("other", login("ana", "https://notexample.com", "example.com.evil.org")), saved("none", login("ana")),
        )
        assertEquals(listOf("host", "inside", "two"), logins.loginsOf("example.com").map { it.id })
        assertEquals("www is another name for a passkey, but the same site", listOf("host", "two"), logins.loginsOf("www.example.com").map { it.id })
        assertEquals(listOf("inside"), logins.loginsOf("accounts.example.com").map { it.id })
    }

    @Test fun `where a new passkey goes by itself`() {
        val ana = saved("ana", login("Ana@example.com "))
        val ben = saved("ben", login("ben@example.com"))
        assertEquals("ana", homeOf(listOf(ana, ben), "ana@example.com")?.id)
        assertNull("Nobody of that name", homeOf(listOf(ana, ben), "eva@example.com"))
        assertNull("Two of that name", homeOf(listOf(ana, saved("again", login("ana@example.com"))), "ana@example.com"))
        assertNull("The site does not say who it is", homeOf(listOf(saved("nobody", login(""))), ""))
        val twice = saved("twice", login("ana@example.com"), login("ana@example.com").copy(password = "two"))
        assertNull("Two versions: the owner settles that first", homeOf(listOf(twice), "ana@example.com"))
        assertNull(homeOf(listOf(ana, twice), "ana@example.com"))
    }

    @Test fun `a new login`() {
        val key = passkey("1")
        assertEquals(Login("example.com", "ana", sites = listOf("https://example.com"), passkeys = listOf(key)), newLogin("example.com", key))
        assertEquals(listOf("http://localhost"), newLogin("localhost", key).sites)
    }
}
