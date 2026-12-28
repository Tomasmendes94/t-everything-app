package io.github.tomasmendes94.everything.feature.passwords.autofill

import io.github.tomasmendes94.everything.core.vault.AppSignature
import io.github.tomasmendes94.everything.core.vault.Login
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GOOD = "aa11"
private const val OTHER = "bb22"

class AskerTest {
    private val shop = Login("Shop", "ana", "secret", sites = listOf("https://shop.example.com/login?x=1"))

    private fun app(packageName: String, vararg certificates: String = arrayOf(GOOD), sha512: String = "hash") =
        AppAsker("An app", AppSignature(packageName, certificates.last()), certificates.toSet(), setOf(sha512))

    private fun ask(packageName: String, certificate: String, origin: String?) = app(packageName, certificate).let { askerOf(it, it.certificates, origin, mapOf("com.browser" to setOf(GOOD))) }

    private fun onSite(origin: String) = ask("com.browser", GOOD, origin)
    private fun fit(origin: String, vararg sites: String) = onSite(origin)?.fit(Login(sites = sites.toList()))

    @Test fun `the exact site`() {
        assertEquals(Fit.YES, onSite("https://shop.example.com")!!.fit(shop))
        assertEquals(Fit.YES, fit("https://SHOP.example.com", "shop.example.com"))
        assertEquals(Fit.YES, fit("https://www.example.com", "https://example.com"))
        assertEquals(Fit.YES, fit("https://example.com", "https://www.example.com/"))
        assertEquals(Fit.YES, fit("https://example.com.", "https://example.com"))
        assertEquals(Fit.YES, fit("https://example.com", "https://example.com."))
        // An old address: the same site has https now.
        assertEquals(Fit.YES, fit("https://example.com", "http://example.com"))
    }

    @Test fun `what only looks like it`() {
        for (other in listOf(
            "https://sh0p.example.com", "https://example.com", "https://login.shop.example.com", "https://shop.example.com.evil.example", "https://evil-shop.example.com",
            "https://shop.example.co", "https://shop-example.com", "https://shopexample.com", "https://www.shop.example.com.evil.example", "https://com", "https://shop.example.com@evil.example",
            "https://evil.example/shop.example.com", "https://evil.example?shop.example.com", "https://evil.example\\@shop.example.com", "https://wwww.shop.example.com",
        )) assertEquals(other, Fit.NO, onSite(other)!!.fit(shop))
    }

    @Test fun `letters of another alphabet are another site`() {
        assertEquals(Fit.NO, fit("https://xn--shp-tna.example", "https://shop.example"))
        assertEquals(Fit.YES, fit("https://xn--bcher-kva.example", "https://bücher.example"))
        // Java and the browsers do not agree on these, so T does not take a guess.
        assertEquals(Fit.NO, fit("https://strasse.example", "https://straße.example"))
    }

    @Test fun `letters that look like a slash or an at-sign make no other site`() {
        for (bad in listOf("https://evil.example\uFF0F.example.com", "https://a\uFF20evil.example", "https://evil.example\uFF1A.example.com", "https://evil.example\uFF1F.example.com", "https://a%2fb.example", "https://a+b.example"))
            assertNull(bad, Address.read(bad))
        assertEquals("a_b-1.example.com", Address.read("https://a_b-1.example.com")?.host)
        assertEquals("[2001:db8::1]", Address.read("https://[2001:DB8::1]/x")?.host)
        assertNull(Address.read("https://[]/"))
    }

    @Test fun `a port`() {
        assertEquals(Fit.YES, fit("https://example.com:8443", "https://example.com"))
        assertEquals(Fit.YES, fit("https://example.com", "https://example.com:443"))
        // Android does not say the port, so T cannot know that this is the right one.
        assertEquals(Fit.MAYBE, fit("https://example.com", "https://example.com:8443"))
    }

    @Test fun `only https`() {
        assertNull(onSite("http://shop.example.com"))
        assertNull(onSite("ftp://shop.example.com"))
        assertNull(onSite("unknown://shop.example.com"))
        assertNull(onSite("http://localhost.example.com"))
        assertNull(onSite("file:///shop.example.com"))
        assertNull(ask("com.browser", GOOD, null))
    }

    @Test fun `this device itself is only for choosing, and T does not remember it`() {
        val local = onSite("http://localhost")!!
        assertEquals(Fit.MAYBE, local.fit(Login(sites = listOf("http://localhost:8080"))))
        assertEquals(Fit.NO, local.fit(shop))
        assertFalse(local.known)
    }

    @Test fun `a login for something else than a site`() {
        assertEquals(Fit.NO, fit("https://example.com", "ftp://example.com", "androidapp://example.com", "", " ", "https://", "a b"))
    }

    @Test fun `a browser with another certificate gets nothing`() {
        assertNull(ask("com.browser", OTHER, "https://shop.example.com"))
        assertNull(ask("com.browser", OTHER, null))
    }

    @Test fun `a browser that got a new certificate, which the old owner signed for`() {
        assertTrue(app("com.browser", GOOD, OTHER).let { askerOf(it, it.certificates, "https://shop.example.com", mapOf("com.browser" to setOf(GOOD))) } is SiteAsker)
    }

    @Test fun `an app or a browser that T does not know cannot claim a site`() {
        for (origin in listOf("https://shop.example.com", "http://shop.example.com")) {
            val asker = ask("com.unknown", GOOD, origin)!!
            assertEquals(Fit.NO, asker.fit(shop))
            assertFalse(asker.known)
        }
    }

    @Test fun `an app by its certificate`() {
        val login = shop.copy(apps = listOf(AppSignature("com.shop", GOOD.uppercase())))
        assertEquals(Fit.YES, app("com.shop").fit(login))
        assertEquals(Fit.NO, app("com.shop2").fit(login))
        assertEquals(Fit.MAYBE, app("com.shop", OTHER).fit(login))
        assertTrue(app("com.shop", OTHER).isOtherThanIn(listOf(login)))
        assertFalse(app("com.shop").isOtherThanIn(listOf(login)))
        assertFalse(app("com.other").isOtherThanIn(listOf(login)))
        // The right owner took a new certificate.
        assertEquals(Fit.YES, app("com.shop", GOOD, OTHER).fit(login))
    }

    @Test fun `a page inside the right app has to be the right site too`() {
        val login = shop.copy(apps = listOf(AppSignature("com.shop", GOOD)))
        assertEquals(Fit.YES, ask("com.shop", GOOD, "https://shop.example.com")!!.fit(login))
        assertEquals(Fit.MAYBE, ask("com.shop", GOOD, "https://evil.example")!!.fit(login))
        assertEquals(Fit.MAYBE, ask("com.shop", GOOD, "http://shop.example.com")!!.fit(login))
    }

    @Test fun `an app from another password manager`() {
        fun imported(vararg extra: Pair<String, String>) = Login(extra = mapOf(*extra))
        assertEquals(Fit.MAYBE, app("com.shop").fit(imported("AndroidApp" to "com.shop")))
        assertEquals(Fit.YES, app("com.shop").fit(imported("AndroidApp" to "com.shop", "Android certificate SHA-512" to "hash==")))
        assertEquals(Fit.MAYBE, app("com.shop", sha512 = "another").fit(imported("AndroidApp" to "com.shop", "Android certificate SHA-512" to "hash")))
        assertEquals(Fit.NO, app("com.fake").fit(imported("AndroidApp" to "com.shop", "Android certificate SHA-512" to "hash")))
        assertEquals(Fit.YES, app("com.shop").fit(imported("AndroidApp" to "com.a", "AndroidApp_1" to "com.shop", "Android certificate SHA-512" to "x", "Android certificate SHA-512_1" to "hash")))
    }

    @Test fun `each imported app goes with its own certificate`() {
        val two = Login(extra = mapOf("AndroidApp" to "com.a", "AndroidApp_1" to "com.b", "Android certificate SHA-512" to "one", "Android certificate SHA-512_1" to "two"))
        assertEquals(Fit.YES, app("com.a", sha512 = "one").fit(two))
        assertEquals(Fit.YES, app("com.b", sha512 = "two").fit(two))
        assertEquals(Fit.MAYBE, app("com.a", sha512 = "two").fit(two))
        assertEquals(Fit.MAYBE, app("com.b", sha512 = "one").fit(two))
    }

    @Test fun `an imported app that somebody else signed may be a fake`() {
        val imported = Login(extra = mapOf("AndroidApp" to "com.shop", "Android certificate SHA-512" to "hash=="))
        assertFalse(app("com.shop").isOtherThanIn(listOf(imported)))
        assertTrue(app("com.shop", sha512 = "another").isOtherThanIn(listOf(imported)))
        assertFalse(app("com.other", sha512 = "another").isOtherThanIn(listOf(imported)))
        // Without a certificate, nothing says who signed the right one.
        assertFalse(app("com.shop").isOtherThanIn(listOf(Login(extra = mapOf("AndroidApp" to "com.shop")))))
        // Another login knows this one.
        assertFalse(app("com.shop", sha512 = "another").isOtherThanIn(listOf(imported, Login(apps = listOf(AppSignature("com.shop", GOOD))))))
    }

    @Test fun `what is remembered fits the next time`() {
        val site = onSite("https://www.other.example")!!
        assertEquals(Fit.YES, site.fit(site.rememberedIn(shop)))
        val app = app("com.new", GOOD, OTHER)
        assertEquals(Fit.YES, app("com.new", OTHER).fit(app.rememberedIn(shop)))
        assertEquals(Fit.MAYBE, app("com.new", "cc33").fit(app.rememberedIn(shop)))
    }

    @Test fun `the list of browsers is whole`() {
        assertEquals(9, BROWSERS.size)
        assertTrue(BROWSERS.values.all { it.isNotEmpty() && it.all(Regex("[0-9a-f]{64}")::matches) })
    }
}
