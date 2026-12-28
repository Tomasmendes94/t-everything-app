package io.github.tomasmendes94.everything.feature.passwords.autofill

import io.github.tomasmendes94.everything.core.vault.Login
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OffersTest {
    @Test fun `how many suggestions`() {
        assertEquals("a list under the field", 5 to true, roomFor(9, null))
        assertEquals(0 to true, roomFor(0, null))
        assertEquals(1 to false, roomFor(3, 1))
        assertEquals(0 to true, roomFor(0, 1))
        assertEquals(1 to true, roomFor(3, 2))
        assertEquals(5 to true, roomFor(9, 9))
    }

    private val site = SiteAsker("example.com")
    private val ana = Login("Shop", "ana@example.com", "one")
    private val ben = Login("Shop", "ben@example.com", "two")
    private val nobody = Login("Shop", "", "three")

    @Test fun `a new password never turns one account into another`() {
        assertEquals(ana.copy(password = "new"), ana.changedTo("new", "ben@example.com"))
        assertEquals(ana.copy(password = "new"), ana.changedTo("new", ""))
        assertEquals(Login("Shop", "ben@example.com", "new"), nobody.changedTo("new", " ben@example.com "))
    }

    @Test fun `which login a typed one is for`() {
        assertSame(ben, Typed(site, "BEN@example.com", "new").meant(listOf(ana, ben, nobody)))
        assertNull(Typed(site, "eva@example.com", "new").meant(listOf(ana)))
        assertSame(nobody, Typed(site, "eva@example.com", "three").meant(listOf(ana, nobody)))
        assertSame(ana, Typed(site, "", "new").meant(listOf(ana)))
        assertNull(Typed(site, "", "new").meant(listOf(ana, ben)))
    }

    @Test fun `what T has already`() {
        assertTrue(Typed(site, "", "one").isIn(ana))
        assertTrue(Typed(site, "ANA@example.com", "one").isIn(ana))
        assertFalse(Typed(site, "ben@example.com", "one").isIn(ana))
        assertFalse(Typed(site, "ana@example.com", "new").isIn(ana))
    }
}
