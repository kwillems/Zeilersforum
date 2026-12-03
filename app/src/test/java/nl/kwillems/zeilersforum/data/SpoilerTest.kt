package nl.kwillems.zeilersforum.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpoilerTest {
    private fun blocks(html: String) = ForumParser.contentBlocks(org.jsoup.Jsoup.parseBodyFragment(html).body())

    /** Zoals de site een spoiler opbouwt (voorbeeld van zeilersforum.nl, december 2026). */
    private fun spoiler(title: String, content: String) =
        "<div class=\"kspoiler\"><div class=\"kspoiler-header\"><span class=\"kspoiler-title\">$title</span> " +
            "<span class=\"kspoiler-hide\">[ Click to hide ]</span></div><div class=\"kspoiler-wrapper\">" +
            "<div class=\"kspoiler-content\">$content</div></div></div>"

    @Test
    fun defaultTitle() {
        val b = blocks("Voor " + spoiler("Waarschuwing: Spoiler!", "Geheime tekst") + " na")
        assertEquals(3, b.size)
        assertEquals(Block.Text("Voor"), b[0])
        val s = b[1] as Block.Spoiler
        assertNull(s.title)
        assertEquals(listOf(Block.Text("Geheime tekst")), s.blocks)
        assertEquals(Block.Text("na"), b[2])
    }

    @Test
    fun ownTitle() {
        val s = blocks(spoiler("Oplossing", "Geheim met <b>vet</b>"))[0] as Block.Spoiler
        assertEquals("Oplossing", s.title)
        assertEquals(listOf(Block.Text("Geheim met <b>vet</b>")), s.blocks)
    }

    @Test
    fun plainTextKeepsSpoiler() {
        val root = org.jsoup.Jsoup.parseBodyFragment("Kijk " + spoiler("Oplossing", "het antwoord")).body()
        assertEquals("Kijk [spoiler=Oplossing]het antwoord[/spoiler]", ForumParser.plainText(root))
    }
}
