package io.github.tomasmendes94.everything.feature.passwords.passkeys

import io.github.tomasmendes94.everything.core.vault.AppSignature
import io.github.tomasmendes94.everything.feature.passwords.autofill.AppAsker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallerTest {
    private val certificate = "0f".repeat(32)
    private val app = AppAsker("Quay", AppSignature("com.example.quay", certificate), setOf(certificate))

    private fun links(packageName: String = "com.example.quay", hash: String = certificate, relation: String = "delegate_permission/common.get_login_creds") =
        """[{"relation":["$relation"],"target":{"namespace":"android_app","package_name":"$packageName","sha256_cert_fingerprints":["${hash.uppercase().chunked(2).joinToString(":")}"]}}]"""

    @Test fun `a page may use the passkeys of its own host and of the domain that it is in`() {
        assertTrue(fits("https://example.com", "example.com"))
        assertTrue(fits("https://example.com:8443", "example.com"))
        assertTrue(fits("https://accounts.shop.example.com", "example.com"))
        assertTrue(fits("https://www.example.com", "www.example.com"))
        assertTrue(fits("https://shop.example.co.uk", "example.co.uk"))
        assertTrue(fits("https://ana.github.io", "ana.github.io"))
        assertTrue(fits("https://xn--bcher-kva.example", "xn--bcher-kva.example"))
        assertTrue(fits("http://localhost:8123", "localhost"))
        assertTrue(fits("https://localhost", "localhost"))
    }

    @Test fun `and of nothing else`() {
        listOf(
            "https://example.com" to "other.com", "https://example.com" to "accounts.example.com", "https://notexample.com" to "example.com",
            "https://example.com.evil.org" to "example.com", "https://examp1e.com" to "example.com", "https://a.example.com" to "b.example.com",
            // everybody's
            "https://example.com" to "com", "https://example.co.uk" to "co.uk", "https://example.com.pt" to "com.pt", "https://ana.github.io" to "github.io", "https://ana.web.app" to "web.app",
            // no names of sites
            "https://192.168.1.20" to "192.168.1.20", "https://192.168.1.20" to "1.20", "https://[::1]" to "::1", "https://[::1]" to "[::1]", "https://intranet" to "intranet",
            "https://example.com" to "", "https://example.com" to ".example.com", "https://example.com" to "example.com.", "https://example.com" to "EXAMPLE.com", "https://bücher.example" to "bücher.example",
            // not safe on the way, or not the web
            "http://example.com" to "example.com", "http://192.168.1.20" to "192.168.1.20", "file://" to "", "null" to "null", "android:apk-key-hash:AAAA" to "example.com",
            // tricks with the address
            "https://example.com@evil.org" to "example.com", "https://evil.org/.example.com" to "example.com", "https://evil.org#.example.com" to "example.com", "https://evil.org\\.example.com" to "example.com",
            "https://example.com\n" to "example.com", "https://example.com\"" to "example.com",
            // this device itself
            "http://localhost:8123" to "example.com", "https://example.com" to "localhost", "http://localhost.evil.org" to "localhost", "https://evil.localhost" to "localhost", "http://127.0.0.1" to "localhost",
        ).forEach { (origin, rpId) -> assertFalse("$origin, $rpId", fits(origin, rpId)) }
    }

    @Test fun `a browser - no site is asked, and without a name it is the host`() = runTest {
        suspend fun verdict(origin: String, rpId: String?) = Caller(app, origin).verdict(rpId) { error("must not be asked") }
        assertEquals(Verdict.Good("example.com", "https://login.example.com", null), verdict("https://login.example.com", "example.com"))
        assertEquals(Verdict.Good("login.example.com", "https://login.example.com", null), verdict("https://login.example.com", null))
        assertEquals(Verdict.Good("localhost", "http://localhost:8123", null), verdict("http://localhost:8123", null))
        assertEquals(Verdict.Refused, verdict("https://login.example.com", "example.org"))
        assertEquals(Verdict.Refused, verdict("null", null))
    }

    @Test fun `an app - only when the site says that it is its own`() = runTest {
        val asked = mutableListOf<String>()
        suspend fun verdict(answer: String?, rpId: String? = "example.com") = Caller(app, null).verdict(rpId) { asked += it; answer }
        assertEquals(Verdict.Good("example.com", "android:apk-key-hash:Dw8PDw8PDw8PDw8PDw8PDw8PDw8PDw8PDw8PDw8PDw8", app), verdict(links()))
        assertEquals(listOf("example.com"), asked)
        assertEquals("No file", Verdict.Refused, verdict(""))
        assertEquals("Another app", Verdict.Refused, verdict(links(packageName = "com.example.other")))
        assertEquals("Another key", Verdict.Refused, verdict(links(hash = "aa".repeat(32))))
        assertEquals("For something else", Verdict.Refused, verdict(links(relation = "delegate_permission/common.handle_all_urls")))
        assertEquals("No connection", Verdict.NoAnswer("example.com"), verdict(null))
        asked.clear()
        listOf(null, "localhost", "com", "co.uk", "192.168.1.20", "example.com/x", "example.com:444").forEach { assertEquals("$it", Verdict.Refused, verdict(links(), it)) }
        assertEquals(emptyList<String>(), asked)
    }
}
