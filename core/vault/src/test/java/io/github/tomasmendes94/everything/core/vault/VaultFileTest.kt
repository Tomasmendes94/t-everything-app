package io.github.tomasmendes94.everything.core.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VaultFileTest {
    @get:Rule val folder = TemporaryFolder()

    private val own = Own(
        keys = KeyDocument("v", 2, 3, Wrap("s", 1, 2, 3, "k"), Wrap("s2", 1, 2, 3, "k2"), mapOf("1" to "x"), 5, "seal"),
        versions = mapOf("a" to Held(Sealed("a", "r", 2, "data"), true), "b" to Held(Sealed("b", "r", 2, "data2"), false)),
        old = mapOf("c" to "r"), fingerprint = FingerprintWrap(2, "iv", "key"), warnings = setOf(Warning.CLOUD_WENT_BACK), backupAt = 12,
    )

    @Test
    fun everythingComesBack() {
        val file = File(folder.root, "sub/vault.json")
        assertTrue(VaultFile(file).read().versions.isEmpty())
        VaultFile(file).write(Own())
        VaultFile(file).write(own)
        assertEquals(own, VaultFile(file).read())
    }

    @Test
    fun aWriteThatWasCutOffChangesNothing() {
        val file = File(folder.root, "vault.json")
        VaultFile(file).write(own)
        File(folder.root, "vault.json.new").writeText(file.readText().take(100))
        assertEquals(own, VaultFile(file).read())
        VaultFile(file).write(own.copy(backupAt = 13))
        assertEquals(13, VaultFile(file).read().backupAt)
    }

    @Test
    fun aDamagedFileIsKeptApartAndTheOwnerIsTold() {
        val file = File(folder.root, "vault.json")
        VaultFile(file).write(own)
        val half = file.readText().let { it.take(it.length / 2) }
        file.writeText(half)
        val read = VaultFile(file).read()
        assertEquals(setOf(Warning.FILE_DAMAGED), read.warnings)
        assertTrue(read.device != own.device)
        assertEquals(half, File(folder.root, "vault.json.damaged").readText())
    }
}
