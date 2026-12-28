package io.github.tomasmendes94.everything.feature.passwords.domain

import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.feature.passwords.backup.BackupContent
import io.github.tomasmendes94.everything.feature.passwords.backup.ImportPlan
import io.github.tomasmendes94.everything.feature.passwords.backup.KeePassFile
import io.github.tomasmendes94.everything.feature.passwords.backup.WrongPasswordException
import java.text.Normalizer

/** A login of the file that has something else than [id] in the vault. */
internal class ToCompare(val id: String, val theirs: Login)

/** What a file would bring to this vault. */
internal class Import(
    val new: List<Login>,
    val alreadyThere: Int,
    /** Rows that say nothing that an earlier row of the file does not say. */
    val twice: Int,
    val compare: List<ToCompare>,
    /** What T could not take, in words. */
    val leftOut: List<String>,
) {
    companion object {
        fun of(vault: List<Saved>, read: List<Login>, leftOut: List<String>) = of(vault.flatMap { saved -> saved.versions.mapNotNull { it.login }.map { saved.id to it } }, read, leftOut)

        /** [vault]: each login with its ID. One with two versions is there twice. */
        @JvmName("ofLogins")
        fun of(vault: List<Pair<String, Login>>, read: List<Login>, leftOut: List<String>): Import {
            val plan = ImportPlan.of(vault.map { it.second }, read)
            val compare = plan.different.map { one -> ToCompare(vault.first { it.second === one.inVault }.first, one.read) }
            return Import(plan.new, plan.alreadyThere.size, plan.twice.size, compare, leftOut)
        }
    }
}

/** A KeePass file. A password with an accent can be typed in two ways that look the same, and T writes its backups with the usual one (NFC). */
internal fun readKeePass(file: ByteArray, password: String): BackupContent = try {
    KeePassFile.read(file.inputStream(), password.toCharArray())
} catch (e: WrongPasswordException) {
    val usual = usual(password)
    if (usual == password) throw e
    KeePassFile.read(file.inputStream(), usual.toCharArray())
}

/** As the vault does it, so that it opens with whatever keyboard. */
internal fun usual(password: String): String = Normalizer.normalize(password, Normalizer.Form.NFC)
