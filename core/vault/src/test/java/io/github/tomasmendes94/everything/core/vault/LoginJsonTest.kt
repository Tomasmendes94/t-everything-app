package io.github.tomasmendes94.everything.core.vault

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginJsonTest {
    private val full = Login(
        title = "Shop / \"é\" </b>", username = "ana@example.com", password = "  p\\ä\n$  ", sites = listOf("https://example.com"),
        apps = listOf(AppSignature("com.example", "ab".repeat(32))), note = "two\nlines", neverToPc = true,
        oldPasswords = listOf(OldPassword("old", 5), OldPassword("older", 4)),
        passkeys = listOf(Passkey("id1", "example.com", "u", "ana", "Ana", "key", 7)), passwordAt = 9, extra = mapOf("PIN" to "1234"),
    )

    private fun Content.reread() = checkNotNull(Content.read(bytes()))

    private fun content(login: Login?, before: JSONObject? = null) = Content.make("r", mapOf("a" to 1L), "Phone", 3, login, before)

    @Test
    fun everythingComesBack() {
        assertEquals(full, content(full).reread().login)
        assertEquals(Login(), content(Login()).reread().login)
        assertNull(content(null).reread().login)
        assertEquals(content(full), content(full).reread())
    }

    @Test
    fun whatANewerTWroteIsKept() {
        val newer = full.toJson(null).put("totp", JSONObject().put("secret", "x")).put("colour", "red")
        newer.getJSONArray("passkeys").getJSONObject(0).put("signCount", 3)
        val changed = full.copy(title = "New", passkeys = listOf(Passkey("id0", "example.org", "", "", "", "", 0)) + full.passkeys)
        val json = checkNotNull(content(changed, newer).reread().json)
        assertEquals("x", json.getJSONObject("totp").getString("secret"))
        assertEquals("red", json.getString("colour"))
        assertEquals("New", json.getString("title"))
        assertFalse(json.getJSONArray("passkeys").getJSONObject(0).has("signCount"))
        assertEquals(3, json.getJSONArray("passkeys").getJSONObject(1).getInt("signCount"))
        assertEquals(changed, json.toLogin())
        assertFalse(content(full).saysTheSameAs(content(full, newer)))
    }

    @Test
    fun theSizeSaysLittle() {
        assertEquals(1024, content(null).bytes().size)
        assertEquals(1024, content(Login(password = "x".repeat(300))).bytes().size)
        assertEquals(4096, content(Login(note = "é".repeat(1100))).bytes().size)
    }

    @Test
    fun nonsenseIsNotReadAndNotQuoted() {
        assertNull(Content.read("hello".toByteArray()))
        assertNull(Content.read(JSONObject().put("record", "r").toString().toByteArray()))
        val wrong = JSONObject(content(full).bytes().decodeToString())
        wrong.getJSONObject("login").put("sites", JSONArray().put(5))
        assertNull(Content.read(wrong.toString().toByteArray()))
        assertEquals("Content Login", "${content(full)} $full")
    }

    @Test
    fun whenAPasswordWasChangedIsNoDifference() {
        assertTrue(content(full).saysTheSameAs(content(full.copy(passwordAt = 1, oldPasswords = full.oldPasswords.map { it.copy(until = 1) }))))
        assertFalse(content(full).saysTheSameAs(content(full.copy(password = "p"))))
        assertFalse(content(full).saysTheSameAs(content(null)))
    }
}
