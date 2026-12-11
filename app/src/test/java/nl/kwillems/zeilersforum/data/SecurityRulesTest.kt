package nl.kwillems.zeilersforum.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

/** De veiligheidsregels uit de review van 3.1.0 (H-01, M-01, M-03, M-04, N-01, extra): ze moeten blijven gelden. */
class SecurityRulesTest {

    @Test fun onlyTheForumOverHttps() {
        assertTrue(ForumUrls.isForum("https://zeilersforum.nl/index.php/forum-125/index"))
        assertTrue(ForumUrls.isForum("https://www.zeilersforum.nl/index.php"))
        for (bad in listOf(
            "http://zeilersforum.nl/index.php",              // onversleuteld
            "https://zeilersforum.nl.evil.example/",          // lijkt erop
            "https://evilzeilersforum.nl/",
            "https://user:pw@zeilersforum.nl/",               // gebruikersnaam in het adres
            "https://example.com/?u=https://zeilersforum.nl",
            "ftp://zeilersforum.nl/",
        )) assertFalse(bad, ForumUrls.isForum(bad))
    }

    @Test fun deepLinksOnlyToForumPages() {
        assertEquals(
            "https://zeilersforum.nl/index.php/forum-hoofdmenu-37/82-x/611296-y",
            ForumUrls.deepLink("http://www.zeilersforum.nl/index.php/forum-hoofdmenu-37/82-x/611296-y"),
        )
        assertEquals(
            "https://zeilersforum.nl/index.php/forum-125/fotoboek/1-x?start=25#123",
            ForumUrls.deepLink("https://zeilersforum.nl/index.php/forum-125/fotoboek/1-x?start=25#123"),
        )
        for (bad in listOf(
            "https://example.com/index.php/forum-125/1-x",
            "https://zeilersforum.nl.evil.example/index.php/forum-1",
            "https://user@zeilersforum.nl/index.php/forum-1",
            "https://zeilersforum.nl:8443/index.php/forum-1",
            "https://zeilersforum.nl/administrator/",
            "javascript:alert(1)",
            "file:///data/data/x",
            // Hertoets 3: alleen onderwerpen om te lezen, geen acties of andere pagina's.
            "https://zeilersforum.nl/index.php/privateberichten?task=restore&messageid=5",
            "https://zeilersforum.nl/index.php/forum-hoofdmenu-37/82-x/611296-y/reply",
            "https://zeilersforum.nl/index.php/forum-hoofdmenu-37/82-x",
            "https://zeilersforum.nl/index.php/cb-logout",
            null,
        )) assertNull(bad.toString(), ForumUrls.deepLink(bad))
        // Andere parameters gaan weg; alleen de pagina (start) en een berichtnummer blijven.
        assertEquals(
            "https://zeilersforum.nl/index.php/forum-hoofdmenu-37/82-x/611296-y?start=25#1712097",
            ForumUrls.deepLink("https://zeilersforum.nl/index.php/forum-hoofdmenu-37/82-x/611296-y?task=delete&start=25&id=9#1712097"),
        )
        assertEquals(
            "https://zeilersforum.nl/index.php/forum-hoofdmenu-37/82-x/611296-y/unread",
            ForumUrls.deepLink("https://zeilersforum.nl/index.php/forum-hoofdmenu-37/82-x/611296-y/unread?x=1#abc"),
        )
    }

    @Test fun loginFormOnlyToTheForum() {
        val fallback = "https://zeilersforum.nl/index.php/cb-login"
        assertEquals("https://zeilersforum.nl/index.php/cb-login?x=1", ForumUrls.formAction("https://zeilersforum.nl/index.php/cb-login?x=1", fallback))
        assertEquals(fallback, ForumUrls.formAction("https://evil.example/steal", fallback))
        assertEquals(fallback, ForumUrls.formAction("http://zeilersforum.nl/index.php/cb-login", fallback))
    }

    @Test fun mediaIsFetchedOverHttps() {
        assertEquals("https://img.example/a.jpg", ForumUrls.secureMedia("http://img.example/a.jpg".toHttpUrl()).toString())
        assertEquals("https://img.example/a.jpg", ForumUrls.secureMedia("https://img.example/a.jpg".toHttpUrl()).toString())
    }

    @Test fun readStopsAtTheLimit() {
        val small = ByteArray(1000) { it.toByte() }
        assertArrayEquals(small, readAtMost(ByteArrayInputStream(small), 1000))
        assertNull(readAtMost(ByteArrayInputStream(ByteArray(1001)), 1000))
        // Een "oneindige" bron wordt niet helemaal gelezen.
        val endless = object : java.io.InputStream() { override fun read() = 0; override fun read(b: ByteArray, off: Int, len: Int) = len }
        assertNull(readAtMost(endless, 10_000_000))
    }

    @Test fun onlySafeLinksAreOpened() {
        // Gelijk aan zfcheck "Veiligheid: links en thuisnetwerk" in de iOS-app.
        for (ok in listOf("https://example.com/a", "HTTP://example.com", "mailto:app@zeilersforum.nl")) assertTrue(ok, ForumUrls.isSafeLink(ok))
        for (bad in listOf(
            "intent://scan/#Intent;scheme=zxing;package=com.example;end", "tel:0612345678", "sms:0612345678",
            "javascript:alert(1)", "file:///data/data/x", "content://x/y", "market://details?id=x", "whatsapp://send", "", "geen-link",
        )) assertFalse(bad, ForumUrls.isSafeLink(bad))
    }

    @Test fun noMediaFromTheHomeNetwork() {
        for (ip in listOf(
            "127.0.0.1", "10.0.0.1", "172.16.5.4", "172.31.255.255", "192.168.1.1", "169.254.169.254", "100.64.0.1",
            "0.0.0.0", "224.0.0.1", "::1", "::", "fe80::1", "fd00::1", "::ffff:192.168.1.1",
        )) assertTrue(ip, PrivateAddresses.isPrivate(java.net.InetAddress.getByName(ip)))
        for (ip in listOf("8.8.8.8", "172.32.0.1", "192.169.1.1", "100.128.0.1", "2a00:1450:4001::1", "::ffff:8.8.8.8"))
            assertFalse(ip, PrivateAddresses.isPrivate(java.net.InetAddress.getByName(ip)))
        // Een naam die alleen naar het eigen netwerk wijst, wordt geweigerd; gemengd: alleen de openbare adressen.
        val fake = okhttp3.Dns { host ->
            when (host) {
                "router.example" -> listOf(java.net.InetAddress.getByName("192.168.1.1"))
                else -> listOf(java.net.InetAddress.getByName("10.0.0.1"), java.net.InetAddress.getByName("8.8.8.8"))
            }
        }
        val dns = PublicOnlyDns(fake)
        assertTrue(runCatching { dns.lookup("router.example") }.exceptionOrNull() is java.net.UnknownHostException)
        assertEquals(listOf(java.net.InetAddress.getByName("8.8.8.8")), dns.lookup("mixed.example"))
    }

    @Test fun pageCacheIsEncrypted() {
        val dir = java.nio.file.Files.createTempDirectory("pages").toFile()
        try {
            val key = javax.crypto.spec.SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
            val cache = PageCache(dir) { key }
            val html = "<html>Clubhuis: geheim bericht</html>"
            cache.put("https://zeilersforum.nl/x", html)
            assertEquals(html, cache.get("https://zeilersforum.nl/x"))
            // Op schijf staat de tekst nergens leesbaar, ook niet ingepakt.
            val bytes = dir.listFiles()!!.single().readBytes()
            assertFalse(String(bytes, Charsets.ISO_8859_1).contains("geheim"))
            assertFalse(bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte())
            // Met een andere sleutel (of geen sleutel) is er niets te lezen, en zonder sleutel wordt niets bewaard.
            assertNull(PageCache(dir) { javax.crypto.spec.SecretKeySpec(ByteArray(32), "AES") }.get("https://zeilersforum.nl/x"))
            assertNull(PageCache(dir) { null }.get("https://zeilersforum.nl/x"))
            PageCache(dir) { null }.put("https://zeilersforum.nl/y", html)
            assertEquals(1, dir.listFiles()!!.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun mediaStopsAtTheLimitWithoutKnownSize() {
        // Hertoets R-01: ook als de server geen grootte opgeeft (-1), stopt het lezen bij de grens.
        fun body(n: Int) = object : okhttp3.ResponseBody() {
            override fun contentType() = null
            override fun contentLength() = -1L
            override fun source(): okio.BufferedSource = okio.Buffer().write(ByteArray(n))
        }
        assertEquals(1000, MaxSizeInterceptor.limitBody(body(1000), 1000).bytes().size)
        val tooBig = runCatching { MaxSizeInterceptor.limitBody(body(5000), 1000).bytes() }.exceptionOrNull()
        assertTrue(tooBig.toString(), tooBig is java.io.IOException)
    }
}
