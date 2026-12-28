package io.github.tomasmendes94.everything.feature.passwords.generator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordGeneratorTest {

    @Test
    fun hasTheLengthAndEveryChosenKindAndNothingElse() {
        val choices = (1..15).map {
            PasswordRules(8, it and 1 != 0, it and 2 != 0, it and 4 != 0, it and 8 != 0)
        }
        for (rules in choices.flatMap { listOf(it, it.copy(noLookAlikes = true), it.copy(length = 64)) }) {
            val kinds = PasswordGenerator.kinds(rules)
            repeat(300) {
                val password = PasswordGenerator.generate(rules)
                assertEquals(rules.length, password.length)
                assertTrue(kinds.all { kind -> password.any { it in kind } })
                assertTrue(password.all { c -> kinds.any { c in it } })
                if (rules.noLookAlikes) assertTrue(password.none { it in "Il1O0o" })
            }
        }
        assertEquals(20, PasswordGenerator.generate().length)
    }

    @Test
    fun charactersOfAKindAreEquallyLikely() {
        val counts = HashMap<Char, Int>()
        repeat(20_000) { PasswordGenerator.generate(PasswordRules(length = 64)).forEach { counts.merge(it, 1, Int::plus) } }
        for (kind in PasswordGenerator.kinds(PasswordRules())) {
            val mean = kind.sumOf { counts.getValue(it) }.toDouble() / kind.length
            // About 14,000 of each, so 5% is some six standard deviations.
            for (c in kind) assertTrue(counts.getValue(c) in (mean * 0.95).toInt()..(mean * 1.05).toInt())
        }
    }

    @Test
    fun refusesRulesOutsideTheLimits() {
        assertThrows(IllegalArgumentException::class.java) { PasswordRules(length = 7) }
        assertThrows(IllegalArgumentException::class.java) { PasswordRules(length = 65) }
        assertThrows(IllegalArgumentException::class.java) {
            PasswordRules(upperCase = false, lowerCase = false, digits = false, symbols = false)
        }
    }
}
