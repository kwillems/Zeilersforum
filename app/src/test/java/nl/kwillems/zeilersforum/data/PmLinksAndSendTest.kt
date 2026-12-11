package nl.kwillems.zeilersforum.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Privéberichten: losse adressen klikbaar, en alleen "verzonden" bij een bevestiging van het forum (11 december 2026). */
class PmLinksAndSendTest {
    private fun links(html: String): List<Pair<String, String>> {
        val el = ForumParser.linkifyPlainUrls(Jsoup.parse("<div>$html</div>").selectFirst("div")!!)
        return el.select("a").map { it.attr("href") to it.text() }
    }

    @Test
    fun plainUrlsBecomeLinks() {
        val l = links("Losse links: https://zeilersforum.nl/index.php/forum en www.knmi.nl.")
        assertEquals(listOf(
            "https://zeilersforum.nl/index.php/forum" to "https://zeilersforum.nl/index.php/forum",
            "https://www.knmi.nl" to "www.knmi.nl",
        ), l)
    }

    @Test
    fun punctuationAndExistingLinks() {
        assertEquals(listOf("http://a.nl/x" to "http://a.nl/x"), links("(zie http://a.nl/x), dank"))
        // Een bestaande link blijft zoals hij is, en wordt niet nog eens omgezet.
        assertEquals(listOf("https://b.nl" to "https://b.nl"), links("<a href=\"https://b.nl\">https://b.nl</a>"))
        assertEquals(emptyList<Pair<String, String>>(), links("geen adres, javascript:alert(1) of ftp://x.nl"))
    }

    @Test
    fun textAroundLinksIsKept() {
        val el = ForumParser.linkifyPlainUrls(Jsoup.parse("<div>voor www.a.nl na<br>regel 2</div>").selectFirst("div")!!)
        assertEquals("voor www.a.nl na regel 2", el.text())
        assertEquals(1, el.select("br").size)
    }

    @Test
    fun sendConfirmation() {
        val ok = Jsoup.parse("""<div id="system-message"><div class="alert alert-message"><h4 class="alert-heading">Bericht</h4>
            <div><div class="alert-message">Bericht is verzonden</div></div></div></div><div id="uddeim"></div>""")
        assertNull(ForumParser.pmSendResult(ok, "Hallo"))
        val unknown = Jsoup.parse("<div id=\"uddeim\"><div id=\"uddeim-overview\"></div></div>")
        assertEquals(ForumParser.PM_SEND_UNSURE, ForumParser.pmSendResult(unknown, "Hallo"))
        val form = Jsoup.parse("""<div id="uddeim-m"><b>Gebruiker bestaat niet</b><form name="sendeform">
            <textarea name="pmessage">Hallo daar</textarea></form></div>""")
        assertEquals("Gebruiker bestaat niet", ForumParser.pmSendResult(form, "Hallo daar"))
        assertTrue(ForumParser.pmSendConfirmed(ok))
        // "niet verzonden" en foutmeldingen tellen nooit als bevestiging.
        val notSent = Jsoup.parse("<div id=\"system-message\"><div class=\"alert alert-message\"><div class=\"alert-message\">Bericht is niet verzonden</div></div></div>")
        assertEquals(ForumParser.PM_SEND_UNSURE, ForumParser.pmSendResult(notSent, "Hallo"))
        val error = Jsoup.parse("<div id=\"system-message\"><div class=\"alert alert-error\"><div class=\"alert-message\">Verzonden mislukt</div></div></div>")
        assertEquals(ForumParser.PM_SEND_UNSURE, ForumParser.pmSendResult(error, "Hallo"))
    }
}
