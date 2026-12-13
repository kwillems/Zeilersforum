package nl.kwillems.zeilersforum.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Opmaak in privéberichten (uddeIM), met de echte opbouw van een testbericht (13 december 2026): uddeIM schrijft
 * vet/cursief/onderstreept als span style, grootte als font size (met een losse "), smileys als emoticon_*.gif, en
 * maakt van [img]https://… "http://https://…".
 */
class PmFormattingTest {
    private val body = """
        <div class="uddeim-messagebody">
         1 <span style="font-weight: bold">vet</span> <span style="font-style: italic">cursief</span> <span style="text-decoration: underline">onderstreept</span>
         <br>
         3 <span style="color: #FF0000">rood-hex</span>
         <br>
         4 <font size="1&quot;">size1</font> <font size="3&quot;">size3</font> <font size="5&quot;">size5</font>
         <br>
         8 <img src="http://https://www.zeilersforum.nl/images/site_layout/ZF-logo-header.png" border="0">
         <br>
         10 smiley <img src="https://zeilersforum.nl/components/com_uddeim/templates/default/images/emoticon_smile.gif" alt="" border="0" align="middle"> einde
        </div>
    """.trimIndent()

    private fun blocks() = ForumParser.contentBlocks(
        ForumParser.normalizePmBody(Jsoup.parse(body, "https://zeilersforum.nl/").selectFirst("div.uddeim-messagebody")!!),
    )

    @Test
    fun boldItalicUnderlineAndSizes() {
        val html = blocks().filterIsInstance<Block.Text>().joinToString(" ") { it.html }
        assertTrue(html, "<b>vet</b>" in html)
        assertTrue(html, "<i>cursief</i>" in html)
        assertTrue(html, "<u>onderstreept</u>" in html)
        assertTrue("kleur blijft", "color: #FF0000" in html)
        assertTrue(html, "<small>size1</small>" in html)
        assertTrue(html, "<big>size5</big>" in html)
        assertFalse("normale grootte zonder font", "size3</" in html.replace(" size3 ", ""))
    }

    @Test
    fun smileyIsEmojiAndImageIsRepaired() {
        val b = blocks()
        val text = b.filterIsInstance<Block.Text>().joinToString(" ") { it.html }
        assertTrue(text, "smiley 🙂 einde" in text)
        val images = b.filterIsInstance<Block.Image>().map { it.src }
        assertEquals(listOf("https://zeilersforum.nl/images/site_layout/ZF-logo-header.png"), images)
    }

    @Test
    fun pmFormsHaveTheUddeimSmileys() {
        assertEquals(13, ForumParser.PM_SMILEYS.size)
        assertTrue(ForumParser.PM_SMILEYS.any { it.code == ":)" && it.image.endsWith("/emoticon_smile.gif") })
    }

    @Test
    fun numberedListShowsNumbers() {
        val root = Jsoup.parse("<div>6 <ul><li>punt</li></ul><ol><li>een</li><li>twee</li></ol></div>").selectFirst("div")!!
        val html = ForumParser.contentBlocks(root).filterIsInstance<Block.Text>().joinToString(" ") { it.html }
        assertTrue(html, "<li>punt</li>" in html)
        assertTrue(html, "1. een" in html && "2. twee" in html)
        assertFalse(html, "<ol" in html)
    }

    @Test
    fun pmImageWithoutHttpsAndShownAsHttps() {
        val v = androidx.compose.ui.text.input.TextFieldValue("")
        assertEquals("[img]zeilersforum.nl/a.png[/img]", nl.kwillems.zeilersforum.ui.editor.BbEditor.pmImage(v, "https://zeilersforum.nl/a.png").text)
        assertEquals("[img]www.x.nl/a.png[/img]", nl.kwillems.zeilersforum.ui.editor.BbEditor.pmImage(v, "www.x.nl/a.png").text)
        // Alleen https: ook een http-adres gaat zonder schema de tekst in (en wordt dus via https getoond).
        assertEquals("[img]x.nl/a.png[/img]", nl.kwillems.zeilersforum.ui.editor.BbEditor.pmImage(v, "http://x.nl/a.png").text)
        // Wat uddeIM ervan maakt (test 2, 13 december 2026), wordt in de app via https getoond.
        val body = Jsoup.parse("<div><img src=\"http://www.x.nl/a.png\"></div>", "https://zeilersforum.nl/").selectFirst("div")!!
        assertEquals("https://www.x.nl/a.png", ForumParser.normalizePmBody(body).selectFirst("img")!!.attr("src"))
        // [img]//x.nl/a.png op de site: uddeIM maakt er "http:////x.nl/a.png" van.
        val d = Jsoup.parse("<div><img src=\"http:////x.nl/a.png\"></div>", "https://zeilersforum.nl/").selectFirst("div")!!
        assertEquals("https://x.nl/a.png", ForumParser.normalizePmBody(d).selectFirst("img")!!.attr("src"))
    }
}
