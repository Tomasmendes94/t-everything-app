package io.github.tomasmendes94.everything.feature.passwords.autofill

import io.github.tomasmendes94.everything.core.vault.AppSignature
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.VaultState
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val CREDS = "delegate_permission/common.get_login_creds"

@OptIn(ExperimentalCoroutinesApi::class)
class VouchersTest {
    private fun links(relation: String = CREDS, app: String = "com.example.shop", certificate: String = "AA:11", namespace: String = "android_app") =
        """[{"relation":["x","$relation"],"target":{"namespace":"$namespace","package_name":"$app","sha256_cert_fingerprints":["00:00","$certificate"]}}]"""

    private fun ok(text: String) = vouches(text, "com.example.shop", setOf("aa11"))

    @Test fun `the site says that the app is its own`() = assertTrue(ok(links()))

    @Test fun `it says something else`() {
        assertFalse(ok(links(certificate = "BB:22")))
        assertFalse(ok(links(relation = "delegate_permission/common.handle_all_urls")))
        assertFalse(ok(links(app = "com.example.other")))
        assertFalse(ok(links(namespace = "web")))
        for (nonsense in listOf("", "{}", "[]", "[1,null,{}]", "<html>", """[{"relation":"$CREDS"}]""", """[{"include":"https://evil.example/links.json"}]""", "[".repeat(100_000))) assertFalse(nonsense.take(40), ok(nonsense))
    }

    @Test fun `only sites that can belong to the app are asked`() {
        fun may(site: String, app: String) = Address.read(site)!!.mayBelongTo(app)
        assertTrue(may("https://accounts.example.com", "com.example.shop"))
        assertTrue(may("https://harbour.pt", "com.harbour.mobile"))
        assertTrue(may("https://www.harbour.co.uk", "uk.co.harbour"))
        for (site in listOf("https://bank.other.org", "https://localhost", "https://192.168.1.1", "https://example.com:8443", "https://shop.pt")) assertFalse(site, may(site, "com.example.shop"))
    }

    @Test fun `an ending of two parts says nothing about whose it is`() {
        fun may(site: String, app: String) = Address.read(site)!!.mayBelongTo(app)
        assertFalse(may("https://mybank.co.uk", "uk.co.other"))
        assertFalse(may("https://mybank.com.br", "br.com.other"))
        assertFalse(may("https://mybank.com.pt", "pt.com.other"))
        assertFalse(may("https://ana.github.io", "io.github.ben"))
        assertTrue(may("https://accounts.shop.co.uk", "uk.co.shop"))
        assertTrue(may("https://ana.github.io", "io.github.ana"))
        assertTrue(may("https://ing.com", "com.ing.bank"))
    }

    private val asker = AppAsker("Shop", AppSignature("com.example.shop", "aa11"), setOf("aa11"))
    private val mine = Login("Mine", sites = listOf("https://example.com"))
    private val other = Login("Other", sites = listOf("https://bank.other.org"))
    private val open = VaultState.Open(checked = true, needsPassword = false, unreadable = 0)

    @Test fun `each site is asked once, and again after a lock`() = runTest {
        val states = MutableStateFlow<VaultState>(open)
        val asked = mutableListOf<String>()
        val vouchers = Vouchers(states, backgroundScope) { asked += it; links() }
        repeat(2) { assertEquals(setOf(mine), vouchers.vouched(asker, listOf(mine, other))) }
        assertEquals(listOf("example.com"), asked)
        states.value = VaultState.Locked(fingerprint = false)
        runCurrent()
        states.value = open
        vouchers.vouched(asker, listOf(mine))
        assertEquals(2, asked.size)
    }

    @Test fun `after a lock nothing is asked or kept, and what is under way stops`() = runTest {
        val states = MutableStateFlow<VaultState>(open)
        val slow = CompletableDeferred<Unit>()
        val asked = mutableListOf<String>()
        val vouchers = Vouchers(states, backgroundScope) { host ->
            asked += host
            if (asked.size == 1) runBlocking { withTimeoutOrNull(5_000) { slow.await() } }
            links()
        }
        val first = async { vouchers.vouched(asker, listOf(mine)) }
        while (asked.isEmpty()) {
            runCurrent()
            Thread.sleep(5)
        }
        states.value = VaultState.Locked(fingerprint = false)
        // Without waiting for the site.
        assertEquals(emptySet<Login>(), first.await())
        assertEquals(emptySet<Login>(), vouchers.vouched(asker, listOf(mine)))
        assertEquals(1, asked.size)
        slow.complete(Unit)
        states.value = open
        assertEquals(setOf(mine), vouchers.vouched(asker, listOf(mine)))
        assertEquals(2, asked.size)
    }

    @Test fun `no answer is no, and is not kept`() = runTest {
        var answer: String? = null
        val vouchers = Vouchers(MutableStateFlow(open), backgroundScope) { answer }
        assertEquals(emptySet<Login>(), vouchers.vouched(asker, listOf(mine)))
        answer = links()
        assertEquals(setOf(mine), vouchers.vouched(asker, listOf(mine)))
    }

    @Test fun `a page inside the app is not vouched for`() = runTest {
        val vouchers = Vouchers(MutableStateFlow(open), backgroundScope) { error("must not be asked") }
        assertEquals(emptySet<Login>(), vouchers.vouched(asker.copy(page = AppAsker.Page("example.com", "example.com")), listOf(mine)))
    }

    @Test fun `what is read - no redirect, nothing large, and no word about the phone`() {
        val pages = mapOf(
            "/good" to ("200 OK\r\n" to links()), "/away" to ("302 Found\r\nLocation: /good\r\n" to "x"),
            "/none" to ("404 Not Found\r\n" to links()), "/large" to ("200 OK\r\n" to " ".repeat(MOST_ASSET_LINKS + 1)),
            "/broken" to ("503 Service Unavailable\r\n" to links()), "/busy" to ("429 Too Many Requests\r\n" to links()),
        )
        val asked = mutableListOf<String>()
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { socket ->
                    val head = socket.getInputStream().bufferedReader().let { input -> generateSequence { input.readLine()?.ifEmpty { null } }.toList() }
                    asked += head.joinToString("\n")
                    val (status, text) = pages.getValue(head.first().split(' ')[1])
                    socket.getOutputStream().write("HTTP/1.1 ${status}Content-Length: ${text.length}\r\nConnection: close\r\n\r\n$text".toByteArray())
                }
            }
        }
        try {
            fun get(path: String) = read(URL("http://127.0.0.1:${server.localPort}$path").openConnection() as HttpURLConnection)
            assertEquals(links(), get("/good"))
            // An answer, but not one that vouches for anything.
            listOf("/away", "/none", "/large").forEach { assertEquals("", get(it)) }
            // The site has a problem of its own, so T does not know.
            listOf("/broken", "/busy").forEach { assertNull(get(it)) }
            // The redirect was not followed.
            assertEquals(6, asked.size)
            assertTrue(asked.all { "User-Agent: Mozilla/5.0" in it && "Cookie" !in it })
        } finally {
            server.close()
        }
    }

    @Test fun `an address that is no host`() = assertNull(fetchAssetLinks("a b"))
}
