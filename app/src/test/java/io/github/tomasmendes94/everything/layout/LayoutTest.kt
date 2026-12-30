package io.github.tomasmendes94.everything.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutTest {
    private val first = Layout.first(listOf("diet", "money", "passwords", "audiobooks", "books", "birthdays"))
    private val money = Tab.Module("money")

    @Test
    fun `it survives being saved`() {
        val layout = first.resized("money", CardSize.NEEDED).chosen("money", "bills", 5).hiding("books", true)
            .copy(bubble = BubbleWhere.EVERYWHERE)
        assertEquals(layout, Layout.from(layout.toJson()))
        assertEquals(first, Layout.from(first.toJson()))
    }

    @Test
    fun `what is not a layout is none`() {
        assertNull(Layout.from("nonsense"))
        assertNull(Layout.from("{}"))
    }

    @Test
    fun `what only a newer version knows is left out`() {
        val json = first.toJson().replace("\"module:money\"", "\"action:money\"").replace("\"bubble\":\"OFF\"", "\"bubble\":\"ON_THE_WATCH\"")
        val read = Layout.from(json)!!
        assertEquals(first.tabs - money, read.tabs)
        assertEquals(BubbleWhere.OFF, read.bubble)
    }

    @Test
    fun `hiding takes a module out of the bar and the bubble, and showing it again brings back its size`() {
        val hidden = first.resized("money", CardSize.LINE).hiding("money", true)
        assertEquals(CardSize.OFF, hidden.shown("money"))
        assertTrue(money !in hidden.tabs && hidden.bubbleItems.none { it.module == "money" })
        assertEquals(CardSize.LINE, hidden.hiding("money", false).shown("money"))
    }

    @Test
    fun `a module in the bar or the bubble is not hidden`() {
        assertTrue("birthdays" !in first.hiding("birthdays", true).withTab(money, false).withTab(Tab.Module("birthdays"), true).hidden)
        assertTrue("birthdays" !in first.hiding("birthdays", true).offered(BubbleItem("birthdays"), true).hidden)
    }

    @Test
    fun `the bar has room for three`() {
        assertEquals(first, first.withTab(Tab.Module("birthdays"), true))
        assertEquals(listOf(money, Tab.Module("diet"), Tab.OfGroup("g1")), first.movedTab(money, -1).tabs)
        assertEquals(first, first.movedTab(Tab.Module("diet"), -1))
    }

    @Test
    fun `a module is in one group at most, and a group that goes leaves the bar`() {
        val two = first.withGroup("Admin").grouped("books", "g2")
        assertEquals(listOf(Group("g1", "Reading", listOf("audiobooks")), Group("g2", "Admin", listOf("books"))), two.groups)
        val one = two.without("g1")
        assertTrue(Tab.OfGroup("g1") !in one.tabs)
        assertEquals("g1", one.withGroup("New").groups.last().id)
        assertNull(two.grouped("books", null).groupOf("books"))
    }

    @Test
    fun `a new module comes last, and a card that is not on the screen keeps its place in the order`() {
        assertEquals(listOf("money", "diet", "new"), first.reordered(listOf("money", "diet")).sorted(listOf("new", "diet", "money")) { it })
        assertEquals(listOf("books", "diet", "money", "passwords", "audiobooks", "birthdays"), first.reordered(listOf("books")).order)
    }
}
