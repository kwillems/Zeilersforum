package nl.kwillems.zeilersforum.data

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hertoets 2 (10 december 2026): uitloggen (M-05), forumgrens vóór de verbinding (H-01), cookiemigratie (M-02). */
class SessionAndRedirectTest {

    private class MemoryJar : CookieJar {
        val saved = mutableListOf<Cookie>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) { saved += cookies }
        override fun loadForRequest(url: HttpUrl) = saved.toList()
    }

    private val forum = "https://zeilersforum.nl/".toHttpUrl()
    private fun cookie(name: String) = Cookie.parse(forum, "$name=x; Path=/")!!

    @Test fun lateResponseAfterLogoutCannotStoreCookies() {
        val guard = SessionGuard()
        val jar = MemoryJar()
        val gated = guard.cookieJar(jar)
        val before = guard.current()
        guard.during(before) { gated.saveFromResponse(forum, listOf(cookie("voor"))) }
        guard.invalidate { jar.saved.clear() }
        // Een antwoord van een verzoek dat vóór het uitloggen vertrok, komt pas nu binnen.
        guard.during(before) { gated.saveFromResponse(forum, listOf(cookie("laat"))) }
        assertTrue(jar.saved.isEmpty())
        // Een nieuw verzoek (nieuwe sessie) mag wel.
        guard.during(guard.current()) { gated.saveFromResponse(forum, listOf(cookie("nieuw"))) }
        assertEquals(listOf("nieuw"), jar.saved.map { it.name })
    }

    @Test fun lateResultAfterLogoutCannotStorePagesOrStatus() {
        val guard = SessionGuard()
        val stored = mutableListOf<String>()
        val epoch = guard.current()
        guard.ifCurrent(epoch) { stored += "voor" }
        guard.invalidate { stored.clear() }
        assertNull(guard.ifCurrent(epoch) { stored += "laat" })
        assertTrue(stored.isEmpty())
    }

    @Test fun forumOnlyOnStandardPort() {
        assertTrue(ForumUrls.isForum("https://zeilersforum.nl/index.php".toHttpUrl()))
        assertTrue(ForumUrls.isForum("https://www.zeilersforum.nl/index.php".toHttpUrl())) // www hoort bewust bij het forum
        assertTrue(ForumUrls.isForum("https://zeilersforum.nl:443/index.php".toHttpUrl()))
        assertFalse(ForumUrls.isForum("https://zeilersforum.nl:8443/index.php".toHttpUrl()))
        assertFalse(ForumUrls.isForum("https://www.zeilersforum.nl:444/".toHttpUrl()))
        assertFalse(ForumUrls.isForum("http://zeilersforum.nl/".toHttpUrl()))
    }

    @Test fun forumDnsOnlyResolvesTheForum() {
        val fake = okhttp3.Dns { listOf(java.net.InetAddress.getByName("1.2.3.4")) }
        val dns = ForumOnlyDns(fake)
        assertEquals(1, dns.lookup("zeilersforum.nl").size)
        assertEquals(1, dns.lookup("www.zeilersforum.nl").size)
        for (h in listOf("evil.example", "zeilersforum.nl.evil.example", "evilzeilersforum.nl")) {
            assertTrue(h, runCatching { dns.lookup(h) }.exceptionOrNull() is java.net.UnknownHostException)
        }
    }

    private fun redirect(req: Request, code: Int, location: String) =
        Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("").header("Location", location).build()

    @Test fun redirectsAreCheckedBeforeFollowing() {
        val get = Request.Builder().url("https://zeilersforum.nl/index.php/a").build()
        assertEquals("https://zeilersforum.nl/index.php/b", ForumRedirects.nextRequest(get, redirect(get, 302, "/index.php/b"))!!.url.toString())
        assertEquals("https://www.zeilersforum.nl/x", ForumRedirects.nextRequest(get, redirect(get, 301, "https://www.zeilersforum.nl/x"))!!.url.toString())
        for (bad in listOf("https://evil.example/", "http://zeilersforum.nl/", "https://zeilersforum.nl:8443/", "https://u:p@zeilersforum.nl/")) {
            assertTrue(bad, runCatching { ForumRedirects.nextRequest(get, redirect(get, 302, bad)) }.exceptionOrNull() is java.io.IOException)
        }
        // Geen doorverwijzing: niets volgen.
        val ok = Response.Builder().request(get).protocol(Protocol.HTTP_1_1).code(200).message("").build()
        assertNull(ForumRedirects.nextRequest(get, ok))
    }

    @Test fun formIsNeverResentToANewAddress() {
        val post = Request.Builder().url("https://zeilersforum.nl/index.php/cb-login")
            .post("username=a&passwd=b".toRequestBody()).build()
        // 303 (zoals na inloggen): gewone GET, zonder het formulier.
        val next = ForumRedirects.nextRequest(post, redirect(post, 303, "/index.php/recent"))!!
        assertEquals("GET", next.method)
        assertNull(next.body)
        // 307/308 zou het formulier opnieuw versturen: dan niet volgen.
        assertNull(ForumRedirects.nextRequest(post, redirect(post, 307, "/index.php/elders")))
    }

    /** Eenvoudige SharedPreferences in het geheugen, voor de cookietest. */
    private class MemoryPrefs : android.content.SharedPreferences {
        val map = mutableMapOf<String, Any?>()
        /** Opslag die faalt: commit geeft false en verandert niets. */
        var broken = false
        override fun getAll() = map
        override fun getString(key: String?, defValue: String?) = map[key] as String? ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String?, defValue: Int) = defValue
        override fun getLong(key: String?, defValue: Long) = defValue
        override fun getFloat(key: String?, defValue: Float) = defValue
        override fun getBoolean(key: String?, defValue: Boolean) = map[key] as Boolean? ?: defValue
        override fun contains(key: String?) = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun edit(): android.content.SharedPreferences.Editor = object : android.content.SharedPreferences.Editor {
            val puts = mutableMapOf<String, Any?>(); val removes = mutableSetOf<String>()
            override fun putString(key: String, value: String?) = apply { puts[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?) = this
            override fun putInt(key: String, value: Int) = this
            override fun putLong(key: String, value: Long) = this
            override fun putFloat(key: String, value: Float) = this
            override fun putBoolean(key: String, value: Boolean) = apply { puts[key] = value }
            override fun remove(key: String) = apply { removes += key }
            override fun clear() = apply { removes += map.keys }
            override fun commit(): Boolean { if (broken) return false; apply(); return true }
            override fun apply() { if (broken) return; removes.forEach { map.remove(it) }; map.putAll(puts) }
        }
    }

    private class FakeCipher(val works: Boolean) : TextCipher {
        override fun encrypt(plain: String): String = if (works) "enc:" + plain.reversed() else error("Keystore niet beschikbaar")
        override fun decrypt(encoded: String): String = encoded.removePrefix("enc:").reversed()
    }

    private val legacyJson =
        """[{"name":"sess","value":"geheim","expiresAt":9999999999999,"domain":"zeilersforum.nl","path":"/","secure":true,"httpOnly":true,"hostOnly":true,"persistent":true}]"""

    @Test fun oldReadableCookiesAreAlwaysRemoved() {
        for (works in listOf(true, false)) {
            val prefs = MemoryPrefs().apply { map["cookies"] = legacyJson }
            val jar = PersistentCookieJar(prefs, FakeCipher(works))
            jar.loadForRequest(forum) // eerste gebruik: omzetten
            assertFalse("leesbaar weg (versleutelen ${if (works) "lukt" else "mislukt"})", prefs.map.containsKey("cookies"))
            assertFalse(prefs.map.values.any { (it as? String)?.contains("geheim") == true })
            assertEquals(works, prefs.map.containsKey("cookies_enc"))
        }
    }

    @Test fun cookieClearIsConfirmed() {
        // Broncodereview 13 december 2026, A4: wissen met controle.
        val prefs = MemoryPrefs().apply { map["cookies_enc"] = "enc:x" }
        assertTrue(PersistentCookieJar(prefs, FakeCipher(true)).clear())
        assertFalse(prefs.map.containsKey("cookies_enc"))
        val stuck = MemoryPrefs().apply { map["cookies_enc"] = "enc:x"; broken = true }
        assertFalse("mislukt wissen wordt gemeld", PersistentCookieJar(stuck, FakeCipher(true)).clear())
    }

    @Test fun blockedJarUsesNoStoredCookies() {
        val enc = "enc:" + legacyJson.reversed()
        val prefs = MemoryPrefs().apply { map["cookies_enc"] = enc }
        val jar = PersistentCookieJar(prefs, FakeCipher(true)) { true }
        assertTrue("geen cookies na een onbevestigd uitloggen", jar.loadForRequest(forum).isEmpty())
        assertFalse(prefs.map.containsKey("cookies_enc"))
        // Zonder blokkade worden ze wel gebruikt.
        val normal = PersistentCookieJar(MemoryPrefs().apply { map["cookies_enc"] = enc }, FakeCipher(true))
        assertEquals("geheim", normal.loadForRequest(forum).single().value)
    }

    @Test fun logoutGuardBlocksUntilLift() {
        val guard = LogoutGuard(MemoryPrefs())
        assertFalse(guard.blocked)
        guard.block(); assertTrue(guard.blocked)
        guard.lift(); assertFalse(guard.blocked)
    }

    @Test fun logoutFormIsFoundForMembersOnly() {
        // Review 3: bij uitloggen ook het forum laten uitloggen. Het formulier zoals Community Builder het toont.
        val member = """
            <form action="https://zeilersforum.nl/index.php/cb-logout" method="post" id="login-form" class="cbLogoutForm">
              <input type="hidden" name="option" value="com_comprofiler" />
              <input type="hidden" name="view" value="logout" />
              <input type="hidden" name="op2" value="logout" />
              <input type="hidden" name="return" value="B:aHR0cHM6Ly96ZWlsZXJzZm9ydW0ubmwv" />
              <input type="hidden" name="cbsecuritym3" value="cbm_1234" />
              <button type="submit">Uitloggen</button>
            </form>"""
        val (action, fields) = ForumParser.logoutForm(member)!!
        assertEquals("https://zeilersforum.nl/index.php/cb-logout", action)
        assertEquals("logout", fields["op2"])
        assertEquals("cbm_1234", fields["cbsecuritym3"])
        // Joomla-variant zonder CB-klasse.
        val joomla = """<form action="/index.php" method="post"><input type="hidden" name="task" value="user.logout"/>
            <input type="hidden" name="abc123" value="1"/></form>"""
        assertEquals("1", ForumParser.logoutForm(joomla)!!.second["abc123"])
        // Gast: alleen het inlogformulier, dus niets.
        val guest = java.io.File("../../Zeilersforum-iOS/ZeilersforumKit/Fixtures/loginform.html").takeIf { it.exists() }?.readText()
            ?: """<form class="cbLoginForm"><input type="hidden" name="op2" value="login"/><input name="passwd"/></form>"""
        assertNull(ForumParser.logoutForm(guest))
    }

    @Test fun oldRequestGetsNoCookies() {
        // Hertoets 3: een verzoek van een eerdere sessie krijgt geen cookies van de huidige mee.
        val guard = SessionGuard()
        val jar = MemoryJar().apply { saved += cookie("sessie") }
        val gated = guard.cookieJar(jar)
        val old = guard.current()
        guard.invalidate { }
        assertTrue(guard.during(old) { gated.loadForRequest(forum) }.isEmpty())
        assertEquals(1, guard.during(guard.current()) { gated.loadForRequest(forum) }.size)
    }

    @Test fun pageCacheHasAgeAndSizeLimits() {
        val dir = java.nio.file.Files.createTempDirectory("pages").toFile()
        try {
            val key = javax.crypto.spec.SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
            // Te oud: weg.
            val cache = PageCache(dir) { key }
            cache.put("oud", "<html>oud</html>")
            dir.listFiles()!!.single().setLastModified(System.currentTimeMillis() - 31L * 24 * 60 * 60 * 1000)
            assertNull(cache.get("oud"))
            assertTrue(dir.listFiles()!!.isEmpty())
            // Te groot samen: de oudste gaan eerst weg.
            val small = PageCache(dir, maxBytes = 3_000) { key }
            val rnd = java.util.Random(1)
            for (i in 1..5) {
                small.put("p$i", (1..2000).map { ('a' + rnd.nextInt(26)) }.joinToString(""))
                dir.listFiles()!!.forEach { f -> if (f.lastModified() == 0L) f.setLastModified(1) }
                Thread.sleep(15)
            }
            assertTrue(dir.listFiles()!!.sumOf { it.length() } <= 3_000)
            assertTrue(small.get("p5") != null)
            assertNull(small.get("p1"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
