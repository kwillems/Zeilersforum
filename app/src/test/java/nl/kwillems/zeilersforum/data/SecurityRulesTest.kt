package nl.kwillems.zeilersforum.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

/** De veiligheidsregels uit de review van 3.1.0 (H-01, M-01, M-04): ze moeten blijven gelden. */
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
            "https://zeilersforum.nl/index.php/forum-125/1-x?start=25#123",
            ForumUrls.deepLink("https://zeilersforum.nl/index.php/forum-125/1-x?start=25#123"),
        )
        for (bad in listOf(
            "https://example.com/index.php/forum-125/1-x",
            "https://zeilersforum.nl.evil.example/index.php/forum-1",
            "https://user@zeilersforum.nl/index.php/forum-1",
            "https://zeilersforum.nl:8443/index.php/forum-1",
            "https://zeilersforum.nl/administrator/",
            "javascript:alert(1)",
            "file:///data/data/x",
            null,
        )) assertNull(bad.toString(), ForumUrls.deepLink(bad))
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
}
