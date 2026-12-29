package io.github.tomasmendes94.everything.feature.passwords.pc

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AgentsTest {
    /** Made by the program on the PC itself. */
    private val vector = JSONObject(File("../../.claude/skills/logins/vector.json").readText())
    private val pair = vector.getString("pair")
    private val pc = checkNotNull(AgentPc.read(pair))
    private val asked = vector.getJSONObject("question").let { all -> all.keys().asSequence().associateWith { all.getString(it) } }
    private val at = asked.getValue("at").toLong()

    @Test
    fun aQuestionOfThePcIsRead() {
        assertEquals("Desk PC", pc.name)
        val question = checkNotNull(pc.question(asked, at + 1_000))
        assertEquals("harbour.example.com", question.site)
        assertEquals("Claude é", question.source)
        assertEquals(asked.getValue("code").split(".")[1], question.code.id)
    }

    @Test
    fun nobodyInBetweenCanChangeIt() {
        val changes = mapOf(
            "site" to "https://bank.example.com", "source" to "Somebody", "at" to "${at + 1}", "signature" to asked.getValue("signature").reversed(),
            "code" to asked.getValue("code").replaceFirst(Regex("\\.[A-Za-z0-9_-]"), ".A").let { if (it == asked["code"]) it.replaceFirst(".A", ".B") else it },
        )
        changes.forEach { (name, value) -> assertNull(name, pc.question(asked + (name to value), at)) }
        asked.keys.forEach { assertNull(it, pc.question(asked - it, at)) }
        assertNull(pc.question(asked + ("signature" to "?"), at))
    }

    @Test
    fun anOldQuestionIsOver() {
        assertNotNull(pc.question(asked, at - 30_000))
        assertNotNull(pc.question(asked, at + ANSWER_WITHIN))
        assertNull(pc.question(asked, at + ANSWER_WITHIN + 1))
        assertNull(pc.question(asked, at - 120_000))
    }

    @Test
    fun onlyTheCodeOfThePcIsRead() {
        val (name, key) = pair.split(".").drop(1)
        listOf("", "https://example.com", "TA2.$name.$key", "TA1.$key", "$pair.", asked.getValue("code"), "TA1.$name.${"A".repeat(87)}").forEach { assertNull(it, AgentPc.read(it)) }
    }
}
