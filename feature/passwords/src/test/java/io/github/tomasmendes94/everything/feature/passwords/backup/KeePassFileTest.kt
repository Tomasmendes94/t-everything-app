package io.github.tomasmendes94.everything.feature.passwords.backup

import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.cryptography.format.BaseCiphers
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.decode
import app.keemobile.kotpass.database.encode
import app.keemobile.kotpass.database.header.DatabaseInnerHeader
import app.keemobile.kotpass.database.header.KdfParameters
import app.keemobile.kotpass.models.BinaryData
import app.keemobile.kotpass.models.BinaryReference
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.EntryFields
import app.keemobile.kotpass.models.EntryValue
import app.keemobile.kotpass.models.Group
import app.keemobile.kotpass.models.Meta
import app.keemobile.kotpass.models.TimeData
import io.github.tomasmendes94.everything.core.vault.AppSignature
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.OldPassword
import io.github.tomasmendes94.everything.core.vault.Passkey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

class KeePassFileTest {

    private val password = "test password ÄÖ €".toCharArray()

    private fun url(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun key(curve: String = "secp256r1"): String {
        val generator = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(curve)) }
        return url(generator.generateKeyPair().private.encoded)
    }

    private fun passkey(n: Int) = Passkey(
        credentialId = url(ByteArray(32) { (it + n).toByte() }),
        rpId = "example.com",
        userHandle = url(ByteArray(16) { (it * n).toByte() }),
        userName = "user$n@example.com",
        userDisplayName = " User <$n> & \"co\"\r\n",
        privateKey = key(),
        createdAt = 1_700_000_000_123 + n,
    )

    private fun written(logins: List<Login>): ByteArray =
        ByteArrayOutputStream().also { KeePassFile.write(logins, password, it) }.toByteArray()

    private fun read(bytes: ByteArray) = KeePassFile.read(bytes.inputStream(), password)

    private val full = Login(
        title = "  Example <&> \"quoted\" 😀  ",
        username = " user@example.com ",
        password = " pass word\t\r\n\u0000\u000B]]> ",
        sites = listOf("https://accounts.example.com", "https://example.org/?a=1&b=2,3", "https://example.net"),
        apps = listOf(AppSignature("com.example.one", "0a".repeat(32)), AppSignature("com.example.two", "ff".repeat(32))),
        note = "line 1\nline 2\r\nline 3\rend  \n",
        neverToPc = true,
        oldPasswords = listOf(OldPassword("second ", 1_700_000_002_345), OldPassword("first", 1_600_000_001_234)),
        passkeys = listOf(passkey(1), passkey(2), passkey(3)),
        passwordAt = 1_700_000_002_345,
        extra = mapOf(
            "otp" to "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP",
            "PIN" to "1234",
            "Title" to "a column of that name",
            "URL_1" to "not a site",
            "KP2A_URL" to "not a site either",
            "T.extra:Title" to "nested",
            "AndroidApp" to "com.example.nocertificate",
            "KPEX_PASSKEY_PRF" to "prf one",
            "KPEX_PASSKEY_PRF ${passkey(2).credentialId}" to "prf two",
            "KPEX_PASSKEY_FLAG_BS" to "0",
            "empty" to "",
            "blank" to "   ",
        ),
    )

    @Test
    fun everythingSurvivesTheRoundTrip() {
        val logins = listOf(
            full,
            Login(),
            Login(title = "only a title"),
            Login(title = "\n", username = "\t", note = " "),
            Login(title = "one passkey", passkeys = listOf(passkey(4))),
            full.copy(title = "no extra", extra = emptyMap(), passwordAt = 0, neverToPc = false),
        )
        val bytes = written(logins)
        val back = read(bytes).logins
        assertEquals(logins.size, back.size)
        logins.zip(back).forEachIndexed { i, (a, b) ->
            assertEquals("title $i", a.title, b.title)
            assertEquals("username $i", a.username, b.username)
            assertEquals("password $i", a.password, b.password)
            assertEquals("sites $i", a.sites, b.sites)
            assertEquals("apps $i", a.apps, b.apps)
            assertEquals("note $i", a.note, b.note)
            assertEquals("old $i", a.oldPasswords, b.oldPasswords)
            assertEquals("passkeys $i", a.passkeys, b.passkeys)
            assertEquals("extra $i", a.extra, b.extra)
            assertEquals("login $i", a, b)
        }
        assertTrue(KeePassFile.verify(bytes.inputStream(), password, logins))
        assertFalse(KeePassFile.verify(bytes.inputStream(), password, logins.dropLast(1)))
        assertFalse(KeePassFile.verify(bytes.inputStream(), password, listOf(full.copy(neverToPc = false)) + logins.drop(1)))
        assertFalse(KeePassFile.verify("wrong".byteInputStream(), password, logins))
    }

    @Test
    fun fieldsWithTheNamesThatTUsesItselfSurviveToo() {
        val one = passkey(1)
        val two = passkey(2)
        val logins = listOf(
            // The number 1 is taken by half a pair, so the second app gets 2.
            Login(title = "a", apps = full.apps, extra = mapOf("AndroidApp Signature_1" to "not one")),
            Login(title = "b", passkeys = listOf(one, two), extra = mapOf("KPEX_PASSKEY_FLAG_BE" to "1", "KPEX_PASSKEY_FLAG_BS ${two.credentialId}" to "1")),
        )
        assertEquals(logins, read(written(logins)).logins)
    }

    @Test
    fun writesKdbx41WithArgon2idAndTheNamesOfKeePassApps() {
        val database = KeePassDatabase.decode(written(listOf(full)).inputStream(), credentials()) as KeePassDatabase.Ver4x
        assertEquals(4, database.header.version.major.toInt())
        assertEquals(1, database.header.version.minor.toInt())
        assertEquals(BaseCiphers.ChaCha20.uuid, database.header.cipherId)
        val kdf = database.header.kdfParameters as KdfParameters.Argon2
        assertEquals(KdfParameters.Argon2.Variant.Argon2id, kdf.variant)
        assertEquals((64L * 1024 * 1024).toULong(), kdf.memory)
        assertEquals(3UL, kdf.iterations)

        val (main, second) = database.content.group.entries
        assertEquals(2, main.history.size)
        assertEquals("first", main.history[0].fields["Password"]!!.content)
        assertEquals("https://accounts.example.com", main.fields["URL"]!!.content)
        assertEquals("https://example.org/?a=1&b=2,3", main.fields["KP2A_URL"]!!.content)
        assertEquals("https://example.net", main.fields["KP2A_URL_1"]!!.content)
        // Position 0 is taken by the app without a certificate.
        assertEquals("com.example.one", main.fields["AndroidApp_1"]!!.content)
        assertEquals(List(32) { "0A" }.joinToString(":"), main.fields["AndroidApp Signature_1"]!!.content)
        assertTrue(main.fields["Password"] is EntryValue.Encrypted)
        for (entry in listOf(main, second)) {
            val pem = entry.fields["KPEX_PASSKEY_PRIVATE_KEY_PEM"]!!
            assertTrue(pem is EntryValue.Encrypted)
            assertTrue(pem.content.startsWith("-----BEGIN PRIVATE KEY-----\n"))
            assertTrue(pem.content.endsWith("\n-----END PRIVATE KEY-----\n"))
            assertEquals("1", entry.fields["KPEX_PASSKEY_FLAG_BE"]!!.content)
            assertEquals("example.com", entry.fields["KPEX_PASSKEY_RELYING_PARTY"]!!.content)
            assertEquals(listOf("Passkey"), entry.tags)
        }
        assertEquals("0", main.fields["KPEX_PASSKEY_FLAG_BS"]!!.content)
        assertEquals("prf two", second.fields["KPEX_PASSKEY_PRF"]!!.content)
    }

    private fun credentials(value: CharArray = password) =
        Credentials.from(EncryptedValue.fromString(String(value)))

    private fun entry(vararg fields: Pair<String, String>, time: Long = 0, history: List<Entry> = emptyList()) = Entry(
        uuid = UUID.randomUUID(),
        times = TimeData.create(Instant.ofEpochMilli(time)),
        fields = EntryFields(fields.associate { it.first to EntryValue.Plain(it.second) }),
        history = history,
    )

    // The hash is of a type from a library that only kotpass compiles against.
    private fun hashOf(data: BinaryData) = BinaryData::class.java.getMethod("getHash").invoke(data)!!

    private fun foreign(bin: UUID? = null, attached: BinaryData? = null, root: Group.() -> Group): ByteArray {
        val new = KeePassDatabase.Ver4x.create("Passwords", Meta(recycleBinEnabled = bin != null, recycleBinUuid = bin), credentials())
        val database = new.copy(content = new.content.copy(group = new.content.group.root()))
        attached?.let {
            val binaries = DatabaseInnerHeader::class.java.getMethod("getBinaries").invoke(database.innerHeader)
            @Suppress("UNCHECKED_CAST")
            (binaries as MutableMap<Any, Any>)[hashOf(it)] = it
        }
        return ByteArrayOutputStream().also { database.encode(it) }.toByteArray()
    }

    @Test
    fun readsAFileOfAnotherApp() {
        val bin = UUID.randomUUID()
        val data = BinaryData.Uncompressed(false, byteArrayOf(1, 2, 3))
        val attachment = BinaryReference::class.java.constructors.single { it.parameterCount == 2 }
            .newInstance(hashOf(data), "a.txt") as BinaryReference
        val p384 = "-----BEGIN PRIVATE KEY-----\n" +
            Base64.getEncoder().encodeToString(Base64.getUrlDecoder().decode(key("secp384r1"))) +
            "\n-----END PRIVATE KEY-----"
        val es256 = key()
        // Without line breaks, as KeePassXC writes it after a Bitwarden import.
        val oneLine = "-----BEGIN PRIVATE KEY-----" +
            Base64.getEncoder().encodeToString(Base64.getUrlDecoder().decode(es256)) + "-----END PRIVATE KEY-----"
        val bytes = foreign(bin, data) {
            copy(
                entries = listOf(
                    entry(
                        "UserName" to "me", "Password" to "new", "URL_1" to "https://b.example.com",
                        "URL" to "https://a.example.com", "AndroidApp" to "com.example",
                        "AndroidApp Signature" to "${"AB:".repeat(31)}AB##SIG##${"cd".repeat(32)}",
                        time = 3_000,
                        history = listOf(
                            entry("Password" to "older", time = 1_000),
                            entry("Password" to "new", time = 2_000),
                        ),
                    ).copy(tags = listOf("work", "Passkey"), binaries = listOf(attachment)),
                    entry("Password" to "{REF:P@I:0123}"),
                ),
                groups = listOf(
                    Group(
                        uuid = UUID.randomUUID(), name = "Mail",
                        entries = listOf(
                            entry(
                                "Title" to "key", "KPEX_PASSKEY_USERNAME" to "me", "KPEX_PASSKEY_CREDENTIAL_ID" to "abc",
                                "KPEX_PASSKEY_PRIVATE_KEY_PEM" to oneLine, "KPEX_PASSKEY_RELYING_PARTY" to "example.com",
                                "KPEX_PASSKEY_USER_HANDLE" to "dXNlcg", time = 5_000,
                            ),
                            entry(
                                "KPEX_PASSKEY_CREDENTIAL_ID" to "def", "KPEX_PASSKEY_PRIVATE_KEY_PEM" to p384,
                                "KPEX_PASSKEY_RELYING_PARTY" to "example.com",
                            ),
                        ),
                    ),
                    Group(uuid = bin, name = "Recycle Bin", entries = listOf(entry("Title" to "gone"))),
                ),
            )
        }

        val content = read(bytes)
        assertEquals(1, content.attachmentsLeftOut)
        assertEquals(1, content.withReferences)
        val (web, reference, passkey, other) = content.logins
        assertEquals(4, content.logins.size)
        assertEquals(listOf("https://a.example.com", "https://b.example.com"), web.sites)
        assertEquals(
            listOf(AppSignature("com.example", "ab".repeat(32)), AppSignature("com.example", "cd".repeat(32))),
            web.apps,
        )
        assertEquals(listOf(OldPassword("older", 2_000)), web.oldPasswords)
        assertEquals(2_000, web.passwordAt)
        assertEquals(mapOf("Tags" to "work"), web.extra)
        assertEquals("", web.title)
        assertEquals("{REF:P@I:0123}", reference.password)
        assertEquals(es256, passkey.passkeys.single().privateKey)
        assertEquals("dXNlcg", passkey.passkeys.single().userHandle)
        assertEquals(5_000, passkey.passkeys.single().createdAt)
        assertEquals(mapOf("Group" to "Mail"), passkey.extra)
        assertTrue(other.passkeys.isEmpty())
        assertEquals(p384, other.extra["KPEX_PASSKEY_PRIVATE_KEY_PEM"])
        assertEquals("def", other.extra["KPEX_PASSKEY_CREDENTIAL_ID"])
    }

    @Test
    fun aPasswordChangedInAnotherAppIsSeen() {
        val login = Login(title = "a", password = "b", oldPasswords = listOf(OldPassword("a", 1_000)), passwordAt = 1_000)
        val database = KeePassDatabase.decode(written(listOf(login)).inputStream(), credentials()) as KeePassDatabase.Ver4x
        val before = database.content.group.entries.single()
        // What KeePassXC does on a change: a copy into the history, then the new value and time.
        val changed = before.copy(
            fields = EntryFields(before.fields + ("Password" to EntryValue.Plain("c"))),
            times = TimeData.create(Instant.ofEpochMilli(9_000)),
            history = before.history + before.copy(history = emptyList()),
        )
        val edited = database.copy(content = database.content.copy(group = database.content.group.copy(entries = listOf(changed))))
        val back = read(ByteArrayOutputStream().also { edited.encode(it) }.toByteArray()).logins.single()
        assertEquals("c", back.password)
        assertEquals(listOf(OldPassword("b", 9_000), OldPassword("a", 1_000)), back.oldPasswords)
        assertEquals(9_000, back.passwordAt)
    }

    @Test
    fun wrongPasswordAndBadFilesHaveTheirOwnErrors() {
        val bytes = written(listOf(full))
        val wrong = assertThrows(WrongPasswordException::class.java) {
            KeePassFile.read(bytes.inputStream(), "nope".toCharArray())
        }
        assertEquals("Wrong password", wrong.message)
        assertEquals(null, wrong.cause)
        assertThrows(UnreadableBackupException::class.java) { read("not a database".toByteArray()) }
        assertThrows(UnreadableBackupException::class.java) { read(bytes.copyOf(bytes.size / 2)) }
        assertThrows(IllegalArgumentException::class.java) {
            KeePassFile.write(emptyList(), CharArray(0), ByteArrayOutputStream())
        }
    }

    @Test
    fun thePasswordOfTheCallerIsNotChanged() {
        val copy = password.copyOf()
        read(written(listOf(full)))
        assertArrayEquals(copy, password)
    }

    /** Not a limit, only a number for the report. */
    @Test
    fun timeForFiveHundredLogins() {
        val key = passkey(1)
        val logins = List(500) {
            Login("Site $it", "user$it@example.com", "password-$it", listOf("https://$it.example.com"), note = "note",
                oldPasswords = listOf(OldPassword("old-$it", 1_000)),
                passkeys = if (it % 10 == 0) listOf(key) else emptyList())
        }
        var start = System.nanoTime()
        val bytes = written(logins)
        println("write 500: ${(System.nanoTime() - start) / 1_000_000} ms, ${bytes.size} bytes")
        start = System.nanoTime()
        assertTrue(KeePassFile.verify(bytes.inputStream(), password, logins))
        println("verify 500: ${(System.nanoTime() - start) / 1_000_000} ms")
    }
}
