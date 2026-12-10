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
        override fun getAll() = map
        override fun getString(key: String?, defValue: String?) = map[key] as String? ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String?, defValue: Int) = defValue
        override fun getLong(key: String?, defValue: Long) = defValue
        override fun getFloat(key: String?, defValue: Float) = defValue
        override fun getBoolean(key: String?, defValue: Boolean) = defValue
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
            override fun putBoolean(key: String, value: Boolean) = this
            override fun remove(key: String) = apply { removes += key }
            override fun clear() = apply { removes += map.keys }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() { removes.forEach { map.remove(it) }; map.putAll(puts) }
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
}
