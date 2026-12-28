package io.github.tomasmendes94.everything.feature.passwords.backup

import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.cryptography.format.BaseCiphers
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.decode
import app.keemobile.kotpass.database.encode
import app.keemobile.kotpass.database.header.KdfParameters
import app.keemobile.kotpass.errors.CryptoError
import app.keemobile.kotpass.models.CustomDataValue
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
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.UUID

/** No message carries a cause: the library's errors may quote what is in the file. */
class WrongPasswordException : Exception("Wrong password")

class UnreadableBackupException : Exception("This is not a KeePass file that T can read")

/** What was in a KeePass file, and what T had no place for. */
class BackupContent(
    val logins: List<Login>,
    val attachmentsLeftOut: Int,
    /** Logins with a KeePass reference ("{REF:...}") that is kept as text. */
    val withReferences: Int,
)

/**
 * The backup outside Google: KDBX 4.1 that KeePassXC and KeePassDX open. Field names are theirs.
 * What only T knows of is in each entry's custom data, which they keep.
 */
object KeePassFile {

    const val ARGON_MEMORY = 64L * 1024 * 1024
    const val ARGON_PASSES = 3L

    fun write(logins: List<Login>, password: CharArray, out: OutputStream) {
        require(password.isNotEmpty()) { "A backup needs a password" }
        val random = SecureRandom()
        val new = KeePassDatabase.Ver4x.create(
            rootName = "T",
            meta = Meta(
                generator = "T",
                name = "T passwords",
                recycleBinEnabled = true,
                // No limit: another app would otherwise drop old passwords when it saves.
                historyMaxItems = -1,
                historyMaxSize = -1,
            ),
            credentials = credentials(password),
            random = random,
        )
        // The library's own random salt stays; encoding draws it and the IV anew.
        val kdf = new.header.kdfParameters as KdfParameters.Argon2
        val database = new.copy(
            header = new.header.copy(
                cipherId = BaseCiphers.ChaCha20.uuid,
                kdfParameters = kdf.copy(
                    variant = KdfParameters.Argon2.Variant.Argon2id,
                    parallelism = 2u,
                    memory = ARGON_MEMORY.toULong(),
                    iterations = ARGON_PASSES.toULong(),
                    version = 0x13u,
                ),
            ),
            content = new.content.copy(group = new.content.group.copy(entries = logins.flatMap { entries(it.normal()) })),
        )
        // Into memory first, so that a failure leaves no half a file behind.
        val bytes = ByteArrayOutputStream().also { database.encode(it, random = random) }.toByteArray()
        out.write(bytes)
        out.flush()
    }

    fun read(input: InputStream, password: CharArray): BackupContent {
        val bytes = input.readBytes()
        val database = try {
            KeePassDatabase.decode(bytes.inputStream(), credentials(password))
        } catch (e: CryptoError.InvalidKey) {
            throw WrongPasswordException()
        } catch (e: Exception) {
            throw UnreadableBackupException()
        } catch (e: OutOfMemoryError) {
            // Another app may ask more of Argon2 than a phone has.
            throw UnreadableBackupException()
        }
        return content(database)
    }

    /** Reads the file back and says whether everything is in it. */
    fun verify(input: InputStream, password: CharArray, logins: List<Login>): Boolean = try {
        read(input, password).logins == logins.map { it.normal() }
    } catch (e: WrongPasswordException) {
        false
    } catch (e: UnreadableBackupException) {
        false
    }

    /** A blank address says nothing and is not kept. */
    private fun Login.normal() = copy(sites = sites.filter { it.isNotBlank() })

    private fun credentials(password: CharArray): Credentials {
        val encoded = Charsets.UTF_8.encode(java.nio.CharBuffer.wrap(password))
        val bytes = ByteArray(encoded.remaining()).also { encoded.get(it) }
        return Credentials.from(EncryptedValue.fromBinary(bytes))
    }

    // Writing

    private fun entries(login: Login): List<Entry> {
        val id = UUID.randomUUID()
        val others = login.passkeys.drop(1)
        val fields = linkedMapOf<String, EntryValue>()
        fields["Title"] = plain(login.title)
        fields["UserName"] = plain(login.username)
        fields["Password"] = secret(login.password)
        fields["URL"] = plain(login.sites.firstOrNull().orEmpty())
        fields["Notes"] = plain(login.note)
        login.sites.drop(1).forEachIndexed { i, site -> fields["KP2A_URL" + suffix(i)] = plain(site) }

        // KeePassDX stops at the first missing number, so fields in `extra` keep theirs and the apps take the rest.
        val free = generateSequence(0) { it + 1 }
            .filter { APP + suffix(it) !in login.extra && SIGNATURE + suffix(it) !in login.extra }
            .iterator()
        for (app in login.apps) {
            val position = suffix(free.next())
            fields[APP + position] = plain(app.packageName)
            fields[SIGNATURE + position] = secret(app.certificate.uppercase().chunked(2).joinToString(":"))
        }

        login.passkeys.firstOrNull()?.let { fields.putAll(passkeyFields(it)) }
        val secondary = others.flatMap { key -> login.extra.keys.filter { it.isFor(key) } }.toSet()
        for ((name, value) in login.extra) {
            if (name in secondary) continue
            val taken = isReserved(name) || (login.passkeys.isNotEmpty() && name in PASSKEY_FIELDS)
            // A flag in `extra` is what the file said, so it wins over the usual "1". A "1" of its own would be lost in that.
            fields[if (taken || login.passkeys.isNotEmpty() && isUsualFlag(name, value)) ESCAPE + name else name] = secret(value)
        }

        val data = linkedMapOf<String, CustomDataValue>()
        if (login.neverToPc) data[NEVER_TO_PC] = CustomDataValue("1")
        if (login.passwordAt != 0L) data[PASSWORD_AT] = CustomDataValue(login.passwordAt.toString())
        login.passkeys.firstOrNull()?.let { data.putAll(passkeyData(it)) }

        val now = Instant.now()
        val oldestFirst = login.oldPasswords.asReversed()
        val history = oldestFirst.mapIndexed { i, old ->
            Entry(
                uuid = id,
                // It was set when the one before it stopped.
                times = times(oldestFirst.getOrNull(i - 1)?.until ?: old.until, now),
                fields = EntryFields(fields + ("Password" to secret(old.password))),
                customData = mapOf(UNTIL to CustomDataValue(old.until.toString())),
            )
        }
        val main = Entry(
            uuid = id,
            times = times(login.passwordAt, now),
            fields = EntryFields(fields),
            tags = if (login.passkeys.isEmpty()) emptyList() else listOf(PASSKEY_TAG),
            history = history,
            customData = data,
        )

        return listOf(main) + others.map { key ->
            val own = linkedMapOf<String, EntryValue>()
            own["Title"] = plain(login.title)
            own["UserName"] = plain(key.userName)
            own["Password"] = secret("")
            own["URL"] = plain("")
            own["Notes"] = plain("")
            own.putAll(passkeyFields(key))
            for ((name, value) in login.extra) if (name.isFor(key)) {
                val field = name.substringBefore(' ')
                own[if (isUsualFlag(field, value)) ESCAPE + field else field] = secret(value)
            }
            Entry(
                uuid = UUID.randomUUID(),
                times = times(key.createdAt, now),
                fields = EntryFields(own),
                tags = listOf(PASSKEY_TAG),
                customData = passkeyData(key) + (PASSKEY_OF to CustomDataValue(id.toString())),
            )
        }
    }

    private fun times(millis: Long, now: Instant): TimeData {
        val time = if (millis > 0) Instant.ofEpochMilli(millis) else now
        return TimeData.create(time)
    }

    private fun passkeyFields(key: Passkey): Map<String, EntryValue> = linkedMapOf(
        USERNAME to plain(key.userName),
        CREDENTIAL_ID to secret(key.credentialId),
        PRIVATE_KEY to secret(pem(key.privateKey)),
        RELYING_PARTY to plain(key.rpId),
        USER_HANDLE to secret(key.userHandle),
        // Backup eligible and backed up: T's passkeys are on more than one device.
        FLAG_BE to plain("1"),
        FLAG_BS to plain("1"),
    )

    /** KeePass has no field for these two. */
    private fun passkeyData(key: Passkey) = mapOf(
        DISPLAY_NAME to CustomDataValue(Base64.getEncoder().encodeToString(key.userDisplayName.toByteArray())),
        CREATED to CustomDataValue(key.createdAt.toString()),
    )

    private fun secret(value: String) = EntryValue.Encrypted(EncryptedValue.fromString(value))

    /**
     * XML loses some characters, and kotpass's reader trims what is not protected. Such a value is written
     * like a secret one, which is kept byte by byte.
     */
    private fun plain(value: String): EntryValue {
        val safe = value == value.trim() && value.all { it == '\n' || it == '\t' || (it >= ' ' && it < '\uFFFE') }
        return if (safe) EntryValue.Plain(value) else secret(value)
    }

    private fun pem(base64Url: String): String {
        val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(Base64.getUrlDecoder().decode(base64Url))
        return "$PEM_START\n$body\n$PEM_END\n"
    }

    // Reading

    private class Read(val login: Login, val id: UUID, val passkeyOf: String?)

    private fun content(database: KeePassDatabase): BackupContent {
        val meta = database.content.meta
        val skipped = setOfNotNull(meta.recycleBinUuid, meta.entryTemplatesGroup)
        var attachments = 0
        val read = mutableListOf<Read>()

        fun walk(group: Group, path: String) {
            for (entry in group.entries) {
                attachments += entry.binaries.size
                read += Read(login(entry, path), entry.uuid, entry.customData[PASSKEY_OF]?.value)
            }
            for (child in group.groups) {
                if (child.uuid in skipped) continue
                walk(child, if (path.isEmpty()) child.name else "$path/${child.name}")
            }
        }
        walk(database.content.group, "")

        // A further passkey goes back into its login, unless someone has made more of its entry since.
        val mains = read.filter { it.passkeyOf == null }.associate { it.id.toString() to it.login }.toMutableMap()
        val alone = mutableSetOf<UUID>()
        for (part in read.filter { it.passkeyOf != null }) {
            val main = mains[part.passkeyOf]
            if (main != null && part.login.isOnlyPasskey()) {
                val key = part.login.passkeys.single()
                val extra = part.login.extra.mapKeys { "${it.key} ${key.credentialId}" }
                mains[part.passkeyOf!!] = main.copy(passkeys = main.passkeys + key, extra = main.extra + extra)
            } else {
                alone += part.id
            }
        }
        val logins = read.mapNotNull {
            when {
                it.passkeyOf == null -> mains[it.id.toString()]
                it.id in alone -> it.login
                else -> null
            }
        }
        val references = logins.count { login ->
            (listOf(login.title, login.username, login.password, login.note) + login.sites + login.extra.values)
                .any { "{REF:" in it.uppercase() }
        }
        return BackupContent(logins, attachments, references)
    }

    private fun Login.isOnlyPasskey() = passkeys.size == 1 && password.isEmpty() && note.isEmpty() &&
        sites.isEmpty() && apps.isEmpty() && oldPasswords.isEmpty() && extra.keys.all { it.startsWith("KPEX_PASSKEY_") }

    private fun login(entry: Entry, group: String): Login {
        val left = LinkedHashMap<String, String>()
        for ((name, value) in entry.fields) left[name] = value.content

        val title = left.remove("Title").orEmpty()
        val username = left.remove("UserName").orEmpty()
        val password = left.remove("Password").orEmpty()
        val note = left.remove("Notes").orEmpty()

        val sites = mutableListOf(left.remove("URL").orEmpty())
        for (pattern in listOf(KP2A_URL, DX_URL)) {
            left.keys.filter { pattern.matches(it) }
                .sortedBy { it.takeLastWhile(Char::isDigit).toIntOrNull() ?: -1 }
                .forEach { sites += left.remove(it)!! }
        }

        val apps = mutableListOf<AppSignature>()
        // All of them: a number can be missing, because a field in `extra` has it.
        left.keys.filter { APP_FIELD.matches(it) }.sortedBy { it.takeLastWhile(Char::isDigit).toIntOrNull() ?: -1 }.forEach { name ->
            val signature = SIGNATURE + name.removePrefix(APP)
            val hex = left[signature]?.split("##SIG##")?.map { it.trim().replace(":", "").lowercase() }
            if (hex != null && hex.all { HEX_64.matches(it) }) {
                val packageName = left.remove(name)!!
                hex.forEach { apps += AppSignature(packageName, it) }
                left.remove(signature)
            }
        }

        val passkey = passkey(entry, left)

        val extra = LinkedHashMap<String, String>()
        for ((name, value) in left) extra[name.removePrefix(ESCAPE)] = value
        fun keep(name: String, value: String) {
            var free = name
            var n = 2
            while (free in extra) free = "$name (${n++})"
            extra[free] = value
        }
        // What another app has and T has no field for.
        val tags = entry.tags.filter { it.isNotBlank() && !it.equals(PASSKEY_TAG, ignoreCase = true) }
        if (tags.isNotEmpty()) keep("Tags", tags.joinToString(";"))
        if (group.isNotEmpty()) keep("Group", group)
        val expiry = entry.times?.takeIf { it.expires }?.expiryTime
        if (expiry != null) keep("Expires", expiry.toString())

        // Old passwords: T's own entries in the history say until when; another app's say what was there before a change.
        val versions = entry.history
        val old = mutableListOf<OldPassword>()
        var changedAt: Long? = null
        versions.forEachIndexed { i, version ->
            val before = version.fields["Password"]?.content.orEmpty()
            val until = version.customData[UNTIL]?.value?.toLongOrNull()
            if (until != null) {
                old += OldPassword(before, until)
                return@forEachIndexed
            }
            val next = versions.getOrNull(i + 1) ?: entry
            if (before == next.fields["Password"]?.content.orEmpty()) return@forEachIndexed
            val time = next.times?.lastModificationTime?.toEpochMilli() ?: 0
            if (before.isNotEmpty()) old += OldPassword(before, time)
            changedAt = time
        }

        return Login(
            title = title,
            username = username,
            password = password,
            sites = sites.filter { it.isNotBlank() },
            apps = apps,
            note = note,
            neverToPc = entry.customData[NEVER_TO_PC]?.value == "1",
            oldPasswords = old.asReversed().toList(),
            passkeys = listOfNotNull(passkey),
            passwordAt = changedAt ?: entry.customData[PASSWORD_AT]?.value?.toLongOrNull() ?: 0,
            extra = extra,
        )
    }

    /** Takes the passkey out of [fields]. One that T cannot use (not ES256, or damaged) stays there as it is. */
    private fun passkey(entry: Entry, fields: MutableMap<String, String>): Passkey? {
        // The second names are older ones that KeePassXC still reads.
        val idName = if (GENERATED_ID in fields) GENERATED_ID else CREDENTIAL_ID
        val userName = if (OLD_USERNAME in fields) OLD_USERNAME else USERNAME
        val id = fields[idName]?.takeIf { it.isNotEmpty() } ?: return null
        val rpId = fields[RELYING_PARTY]?.takeIf { it.isNotEmpty() } ?: return null
        val key = fields[PRIVATE_KEY]?.let(::es256) ?: return null
        val passkey = Passkey(
            credentialId = id,
            rpId = rpId,
            userHandle = fields[USER_HANDLE].orEmpty(),
            userName = fields[userName].orEmpty(),
            userDisplayName = entry.customData[DISPLAY_NAME]?.value
                ?.let { runCatching { String(Base64.getDecoder().decode(it)) }.getOrNull() }.orEmpty(),
            privateKey = key,
            createdAt = entry.customData[CREATED]?.value?.toLongOrNull()
                ?: entry.times?.creationTime?.toEpochMilli() ?: 0,
        )
        listOf(idName, userName, RELYING_PARTY, PRIVATE_KEY, USER_HANDLE).forEach(fields::remove)
        // "1" is what T writes anyway; anything else is kept.
        listOf(FLAG_BE, FLAG_BS).forEach { if (isUsualFlag(it, fields[it])) fields.remove(it) }
        return passkey
    }

    private fun es256(pem: String): String? {
        if (PEM_START !in pem) return null
        val body = pem.substringAfter(PEM_START).substringBefore(PEM_END).filterNot { it.isWhitespace() }
        val der = runCatching { Base64.getDecoder().decode(body) }.getOrNull() ?: return null
        val hex = der.joinToString("") { "%02x".format(it) }
        if (EC_KEY !in hex || P_256 !in hex) return null
        return Base64.getUrlEncoder().withoutPadding().encodeToString(der)
    }

    private fun suffix(position: Int) = if (position == 0) "" else "_$position"

    private fun isUsualFlag(name: String, value: String?) = (name == FLAG_BE || name == FLAG_BS) && value == "1"

    private fun String.isFor(key: Passkey) = startsWith("KPEX_PASSKEY_") && endsWith(" ${key.credentialId}")

    private fun isReserved(name: String) =
        name in STANDARD || KP2A_URL.matches(name) || DX_URL.matches(name) || name.startsWith(ESCAPE)

    private val STANDARD = setOf("Title", "UserName", "Password", "URL", "Notes")
    private val KP2A_URL = Regex("KP2A_URL(_?\\d+)?")
    private val DX_URL = Regex("URL_\\d+")
    private val APP_FIELD = Regex("AndroidApp(_\\d+)?")
    private val HEX_64 = Regex("[0-9a-f]{64}")

    /** KeePassDX's names (AppOriginEntryField.kt). */
    private const val APP = "AndroidApp"
    private const val SIGNATURE = "AndroidApp Signature"

    /** KeePassXC's names (EntryAttributes.cpp), which KeePassDX also uses. */
    private const val USERNAME = "KPEX_PASSKEY_USERNAME"
    private const val CREDENTIAL_ID = "KPEX_PASSKEY_CREDENTIAL_ID"
    private const val PRIVATE_KEY = "KPEX_PASSKEY_PRIVATE_KEY_PEM"
    private const val RELYING_PARTY = "KPEX_PASSKEY_RELYING_PARTY"
    private const val USER_HANDLE = "KPEX_PASSKEY_USER_HANDLE"
    private const val FLAG_BE = "KPEX_PASSKEY_FLAG_BE"
    private const val FLAG_BS = "KPEX_PASSKEY_FLAG_BS"
    private const val GENERATED_ID = "KPEX_PASSKEY_GENERATED_USER_ID"
    private const val OLD_USERNAME = "KPXC_PASSKEY_USERNAME"
    private val PASSKEY_FIELDS = setOf(USERNAME, CREDENTIAL_ID, PRIVATE_KEY, RELYING_PARTY, USER_HANDLE, GENERATED_ID, OLD_USERNAME)
    private const val PASSKEY_TAG = "Passkey"
    private const val PEM_START = "-----BEGIN PRIVATE KEY-----"
    private const val PEM_END = "-----END PRIVATE KEY-----"

    /** The object identifiers of an EC key and of the curve P-256, as they stand in a PKCS #8 key. */
    private const val EC_KEY = "06072a8648ce3d0201"
    private const val P_256 = "06082a8648ce3d030107"

    /** T's own names: entry custom data, and a mark for an `extra` name that means something else in KeePass. */
    private const val NEVER_TO_PC = "T.neverToPc"
    private const val PASSWORD_AT = "T.passwordAt"
    private const val UNTIL = "T.until"
    private const val PASSKEY_OF = "T.passkeyOf"
    private const val DISPLAY_NAME = "T.passkeyDisplayName"
    private const val CREATED = "T.passkeyCreated"
    private const val ESCAPE = "T.extra:"
}
