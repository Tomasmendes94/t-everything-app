package io.github.tomasmendes94.everything.feature.passwords.backup

import io.github.tomasmendes94.everything.core.vault.Login
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

class NotAPasswordCsvException : Exception("This is not a password export that T can read")

/** The logins of a CSV file, and the rows that could not be read, by the line they start on. */
class CsvContent(val logins: List<Login>, val unreadableLines: List<Int>)

/**
 * The CSV export of another password manager. Columns are found by the names in the first line: those of
 * Chrome and Google, Firefox, Bitwarden, 1Password and LastPass. Values are taken as they are, spaces too.
 */
object ReadCsv {

    fun read(input: InputStream): CsvContent {
        val rows = rows(text(input.readBytes()))
        val header = rows.firstOrNull()?.takeIf { it.ok }?.values?.map { it.trim() } ?: throw NotAPasswordCsvException()
        val names = header.map { it.lowercase() }
        fun column(vararg aliases: String) = aliases.firstNotNullOfOrNull { alias -> names.indexOf(alias).takeIf { it >= 0 } }

        val password = column("password", "login_password") ?: throw NotAPasswordCsvException()
        val title = column("name", "title")
        val url = column("url", "website", "login_uri", "origin", "hostname")
        val username = column("username", "login_username", "login", "user", "account")
        // LastPass calls its note "extra".
        val note = column("note", "notes", "comment", "comments", "extra")
        val changed = column("timepasswordchanged")
        val used = setOfNotNull(password, title, url, username, note, changed)

        val logins = mutableListOf<Login>()
        val unreadable = mutableListOf<Int>()
        for (row in rows.drop(1)) {
            val values = row.values
            if (row.ok && values.all { it.isEmpty() }) continue
            // A row with another number of values would put them in the wrong columns.
            if (!row.ok || values.size < header.size || values.drop(header.size).any { it.isNotEmpty() }) {
                unreadable += row.line
                continue
            }
            fun value(column: Int?) = column?.let { values[it] }.orEmpty()

            val extra = LinkedHashMap<String, String>()
            fun keep(name: String, value: String): String {
                var free = name
                var n = 1
                while (free in extra) free = "${name}_${n++}"
                extra[free] = value
                return free
            }

            val sites = mutableListOf<String>()
            // Bitwarden puts several addresses in one value, with commas between.
            val addresses = if (url != null && names[url] == "login_uri") value(url).split(MORE_URIS) else listOf(value(url))
            for (address in addresses) {
                val android = ANDROID.matchEntire(address)
                when {
                    // An app without the SHA-256 of its certificate: T does not fill it in, only keeps it.
                    // Google's hash is a SHA-512 (Chromium, affiliation_utils.h), which cannot be turned into one.
                    android != null -> {
                        // Both get the same number, so that it stays clear which belongs to which.
                        val number = keep("AndroidApp", android.groupValues[2]).removePrefix("AndroidApp")
                        android.groupValues[1].takeIf { it.isNotEmpty() }?.let { extra["Android certificate SHA-512$number"] = it }
                    }
                    // LastPass's address for a note without a site.
                    address == "http://sn" -> Unit
                    address.isNotBlank() -> sites += address
                }
            }

            header.forEachIndexed { i, name ->
                val value = values[i]
                if (i in used || value.isEmpty()) return@forEachIndexed
                when (names[i]) {
                    "guid", "timecreated", "timelastused", "reprompt" -> Unit
                    "favorite", "fav", "archived" -> if (value != "0" && value != "false") keep(name, value)
                    "type" -> if (value != "login") keep(name, value)
                    "formactionorigin" -> if (value != value(url)) keep(name, value)
                    "folder", "grouping" -> keep("Group", value)
                    // "otp" is where KeePassXC looks for a one-time password.
                    "totp", "otpauth", "login_totp", "one-time password" ->
                        keep(if (value.startsWith("otpauth://")) "otp" else name, value)
                    else -> keep(name.ifEmpty { "Column ${i + 1}" }, value)
                }
            }

            logins += Login(
                title = value(title),
                username = value(username),
                password = value(password),
                sites = sites,
                note = value(note),
                passwordAt = value(changed).toLongOrNull() ?: 0,
                extra = extra,
            )
        }
        return CsvContent(logins, unreadable)
    }

    /** Strict: a file in another encoding would otherwise change passwords without anyone noticing. */
    private fun text(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    } catch (e: CharacterCodingException) {
        throw NotAPasswordCsvException()
    }

    private class Row(val line: Int, val values: List<String>, val ok: Boolean)

    /** RFC 4180. A quote inside a value without quotes is a plain character. */
    private fun rows(text: String): List<Row> {
        val rows = mutableListOf<Row>()
        var values = mutableListOf<String>()
        val value = StringBuilder()
        var line = 1
        var start = 1
        var quoted = false
        var closed = false
        var ok = true
        var i = 0

        fun endValue() {
            values += value.toString()
            value.clear()
            closed = false
        }

        fun endRow() {
            endValue()
            rows += Row(start, values, ok)
            values = mutableListOf()
            ok = true
        }

        while (i < text.length) {
            val c = text[i]
            val crlf = c == '\r' && text.getOrNull(i + 1) == '\n'
            if (quoted) {
                if (c == '"' && text.getOrNull(i + 1) == '"') {
                    value.append('"')
                    i++
                } else if (c == '"') {
                    quoted = false
                    closed = true
                } else {
                    if (c == '\n' || (c == '\r' && !crlf)) line++
                    value.append(c)
                }
            } else if (c == ',') {
                endValue()
            } else if (c == '\n' || c == '\r') {
                if (crlf) i++
                endRow()
                line++
                start = line
            } else if (c == '"' && value.isEmpty() && !closed) {
                quoted = true
            } else {
                // Something after a closing quote: the row is broken.
                if (closed) ok = false
                value.append(c)
            }
            i++
        }
        if (quoted) ok = false
        if (quoted || closed || value.isNotEmpty() || values.isNotEmpty()) endRow()
        return rows
    }

    private val ANDROID = Regex("(?:android|androidapp)://(?:([^@/]*)@)?([A-Za-z0-9_.]+)/?")

    /** A comma that another address follows; a comma inside an address stays. */
    private val MORE_URIS = Regex(",(?=[a-z][a-z0-9+.-]*://|[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+(?:[/:,]|$))")
}
