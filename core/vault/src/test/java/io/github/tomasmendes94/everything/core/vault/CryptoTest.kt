package io.github.tomasmendes94.everything.core.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoTest {
    /** From phc-winner-argon2, src/test.c, version 0x13, Argon2id: t=2, m=2^16 KiB, p=1. */
    @Test
    fun argon2idGivesThePublishedResult() {
        val hash = argon2id("password".toByteArray(), "somesalt".toByteArray(), 65536, 2, 1)
        assertEquals("09316115d5cf24ed5a15a31a3ba326e5cf32edc24702987c02b6566f61913cf7", hash.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun whatIsEncryptedOnlyOpensWithTheSameKeyForTheSameThing() {
        val key = VaultKey.random()
        val encrypted = key.encrypt("secret".toByteArray(), "a", "bc")
        assertArrayEquals("secret".toByteArray(), key.decrypt(encrypted, "a", "bc"))
        assertNull(key.decrypt(encrypted, "ab", "c"))
        assertNull(key.decrypt(encrypted, "a", "bc", ""))
        assertNull(VaultKey.random().decrypt(encrypted, "a", "bc"))
        assertNull(key.decrypt("not base64!", "a", "bc"))
        assertNull(key.decrypt("", "a", "bc"))
        assertNotEquals(encrypted, key.encrypt("secret".toByteArray(), "a", "bc"))
    }

    @Test
    fun aRecoveryCodeSurvivesHowPeopleWrite() {
        repeat(200) {
            val code = RecoveryCode.random()
            assertTrue(code.text.matches(Regex("([0-9A-HJKMNP-TV-Z]{4}-){8}[0-9A-HJKMNP-TV-Z]{4}")))
            val typed = " " + code.text.lowercase().replace("-", " ").replace('0', 'o').replace('1', if (it % 2 == 0) 'l' else 'I') + "\n"
            assertArrayEquals(code.bytes, RecoveryCode.read(typed)?.bytes)
        }
        assertEquals("RecoveryCode", "${RecoveryCode.random()}")
    }

    @Test
    fun aTypingMistakeInTheRecoveryCodeIsNoticed() {
        val text = RecoveryCode.random().text
        text.indices.filter { text[it] != '-' }.forEach { at ->
            assertNull(RecoveryCode.read(text.replaceRange(at, at + 1, if (text[at] == '7') "8" else "7")))
        }
        val at = (0..3).first { text[it] != text[it + 5] }
        val swapped = text.toCharArray().also { it[at] = text[at + 5]; it[at + 5] = text[at] }.concatToString()
        assertNull(RecoveryCode.read(swapped))
        assertNull(RecoveryCode.read(text.dropLast(1)))
        assertNull(RecoveryCode.read(text.replaceRange(0, 1, "U")))
        assertNull(RecoveryCode.read(""))
    }

    @Test
    fun aKeyDocumentThatWasAlteredDoesNotOpen() {
        val key = VaultKey.random()
        val code = RecoveryCode.random()
        val password = passwordBytes("correct horse")
        val keys = KeyDocument.new(key, password, code.bytes)
        assertEquals(keys, KeyDocument.read(keys.fields()))
        assertArrayEquals(key.bytes, keys.open(Secret.PASSWORD, password)?.bytes)
        assertArrayEquals(key.bytes, keys.open(Secret.RECOVERY, code.bytes)?.bytes)
        assertNull(keys.open(Secret.PASSWORD, passwordBytes("correct horse!")))
        assertNull(keys.open(Secret.RECOVERY, password))

        // The seal covers what the wraps do not.
        assertNull(keys.copy(change = 9).open(Secret.PASSWORD, password))
        assertNull(keys.copy(signInsAfter = 9).open(Secret.PASSWORD, password))
        assertNull(keys.copy(older = mapOf("0" to "x")).open(Secret.PASSWORD, password))
        assertNull(keys.copy(keyId = 2).open(Secret.PASSWORD, password))
        assertNull(keys.copy(vaultId = "other").open(Secret.PASSWORD, password))
        assertNull(keys.copy(recovery = keys.password).open(Secret.PASSWORD, password))
        assertNull(keys.copy(password = keys.recovery).open(Secret.PASSWORD, code.bytes))
        assertNull(KeyDocument.read(keys.fields() + ("keyId" to "1")))
        assertNull(KeyDocument.read(keys.fields() - "seal"))
        assertNull(KeyDocument.read(keys.fields() + ("password" to null)))
    }

    @Test
    fun weakOrAbsurdSettingsAreRefusedEvenWhenTheyAreRight() {
        val key = VaultKey.random()
        val salt = randomBytes(16)
        fun wrap(memoryKb: Int, passes: Int) = Wrap(
            salt.base64(), memoryKb.toLong(), passes.toLong(), 1,
            VaultKey(argon2id("x".toByteArray(), salt, memoryKb, passes, 1)).encrypt(key.bytes, "T vault 1 password", "v", "1"),
        )
        assertNotNull(wrap(65536, 3).open(Secret.PASSWORD, "x".toByteArray(), "v", 1))
        assertNull(wrap(65536, 2).open(Secret.PASSWORD, "x".toByteArray(), "v", 1))
        assertNull(wrap(32768, 3).open(Secret.PASSWORD, "x".toByteArray(), "v", 1))
        val good = wrap(65536, 3)
        assertNull(good.copy(memoryKb = Long.MAX_VALUE).open(Secret.PASSWORD, "x".toByteArray(), "v", 1))
        assertNull(good.copy(passes = 1_000_000).open(Secret.PASSWORD, "x".toByteArray(), "v", 1))
        assertNull(good.copy(lanes = 0).open(Secret.PASSWORD, "x".toByteArray(), "v", 1))
        assertNull(good.copy(salt = "!").open(Secret.PASSWORD, "x".toByteArray(), "v", 1))
    }

    @Test
    fun theSamePasswordFromAnotherKeyboard() {
        assertArrayEquals(passwordBytes("Jos\u00e9"), passwordBytes("Jose\u0301"))
        assertFalse(Vault.longEnough("e\u0301".repeat(11)))
        assertTrue(Vault.longEnough("twelve chars"))
    }

    @Test
    fun aNewKeyLeavesAWayToAllOlderOnes() {
        val (first, second, third) = List(3) { VaultKey.random() }
        val password = "p".toByteArray()
        val one = KeyDocument.new(first, password, password)
        val two = one.withNewKey(first, second, password, password, signInsAfter = 50).sealedBy(second)
        val three = two.withNewKey(second, third, password, password, signInsAfter = 40).sealedBy(third)
        assertArrayEquals(first.bytes, three.olderKey(1, third)?.bytes)
        assertArrayEquals(second.bytes, three.olderKey(2, third)?.bytes)
        assertNull(three.olderKey(1, second))
        assertNull(three.olderKey(3, third))
        assertEquals(listOf(3L, 3L, 50L), listOf(three.keyId, three.change, three.signInsAfter))
    }
}
