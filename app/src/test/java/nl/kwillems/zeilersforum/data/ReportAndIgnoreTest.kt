package nl.kwillems.zeilersforum.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportAndIgnoreTest {

    /** Het meldformulier zoals Kunena het toont (opbouw van zeilersforum.nl, december 2026). */
    private val reportPage = """
        <html><body>
        <form method="post" action="/index.php/forum-hoofdmenu-37" class="kform-report">
          <input type="hidden" name="view" value="topic">
          <input type="hidden" name="task" value="report">
          <input type="hidden" name="catid" value="116">
          <input type="hidden" name="id" value="611329">
          <input type="hidden" name="mesid" value="1711103">
          <input type="hidden" name="597017dd1ac220c350c90330eae1cbfd" value="1">
          <input type="text" name="reason" class="inputbox" id="kreport-reason">
          <textarea id="kreport-msg" name="text"></textarea>
          <input class="kbutton ks" type="submit" name="Submit" value="Verzend rapport">
        </form>
        </body></html>
    """.trimIndent()

    @Test
    fun reportForm() {
        val (action, fields) = ForumParser.reportForm(reportPage, "https://zeilersforum.nl/index.php/forum-hoofdmenu-37/x/611329-y/report/1711103")!!
        assertEquals("https://zeilersforum.nl/index.php/forum-hoofdmenu-37", action)
        assertEquals("report", fields["task"])
        assertEquals("1711103", fields["mesid"])
        assertEquals("1", fields["597017dd1ac220c350c90330eae1cbfd"])
        // Reden en toelichting vult de app zelf in.
        assertNull(fields["reason"])
        assertNull(fields["text"])
    }

    @Test
    fun reportFormMissing() {
        assertNull(ForumParser.reportForm("<html><body>Geen toegang</body></html>", "https://zeilersforum.nl/"))
    }

    @Test
    fun reportError() {
        assertNull(ForumParser.reportError("<div class=\"alert alert-success\"><div class=\"alert-message\">Verzonden</div></div>"))
        assertEquals("Fout", ForumParser.reportError("<div class=\"alert alert-error\">Fout</div>"))
    }

    @Test
    fun ignoredNames() {
        val a = IgnoredUsers.Ignored("Brambo", 5)
        assertEquals(a, IgnoredUsers.decode(IgnoredUsers.encode(a)))
        assertEquals(IgnoredUsers.Ignored("a|b", 7), IgnoredUsers.decode("7|a|b"))
        assertNull(IgnoredUsers.decode("geen tijd"))
        assertEquals(setOf("brambo"), IgnoredUsers.keys(listOf(a)))
        assertEquals("brambo", IgnoredUsers.key("  BramBo "))
    }

    private fun blocks(html: String) = ForumParser.contentBlocks(org.jsoup.Jsoup.parseBodyFragment(html).body())

    @Test
    fun quoteAuthor() {
        val b = blocks("<b>brambo schreef :</b> <div class=\"kmsgtext-quote\">Eerst dit</div><br>Mijn antwoord")
        assertEquals(2, b.size)
        val q = b[0] as Block.Quote
        assertEquals("brambo", q.author)
        assertEquals(listOf(Block.Text("Eerst dit")), q.blocks)
        assertEquals(Block.Text("Mijn antwoord"), b[1])
    }

    @Test
    fun quoteWithoutAuthor() {
        val b = blocks("Tekst <div class=\"kmsgtext-quote\">Citaat</div>")
        assertNull((b[1] as Block.Quote).author)
    }

    @Test
    fun boldTextIsKept() {
        // Vet zonder citaat erna blijft gewoon tekst, ook als er "schreef :" in staat.
        val b = blocks("<b>Hij schreef :</b> en verder")
        assertEquals(1, b.size)
        assertEquals(true, (b[0] as Block.Text).html.contains("schreef"))
    }
}
