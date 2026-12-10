package nl.kwillems.zeilersforum.data

import nl.kwillems.zeilersforum.data.ForumParser.url
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** De snelle varianten (zonder hele pagina's opnieuw in te lezen) moeten hetzelfde opleveren als voorheen. */
class FastParsingTest {
    private val base = "https://zeilersforum.nl/index.php/forum-125/index"
    private val guestBox = """<div class="kcontainer" id="kprofilebox"><div class="k_guest"> Welkom, <b>Gasten</b> </div></div>"""
    private val memberBox = """<div class="kcontainer" id="kprofilebox"><table class="kprofilebox"><tr><td class="kprofileboxcnt">
        <img src="/images/comprofiler/tn123.jpg"><a href="/index.php/component/uddeim/">Persoonlijke berichten (2 nieuw)</a>
        Welkom, <a href="/index.php/mijn-gegevens-mijn-menu-21/kwillems">kwillems</a></td></tr></table></div>"""

    @Test fun quickLoginCheckMatchesFullCheck() {
        for (html in listOf(guestBox, memberBox, guestBox + "<form></form>", memberBox + """<div class="kmsg-header"></div>""")) {
            assertEquals(ForumParser.isLoggedIn(Jsoup.parse(html)), ForumParser.quickLoggedIn(html))
        }
        assertEquals(false, ForumParser.quickLoggedIn(guestBox))
        assertEquals(true, ForumParser.quickLoggedIn(memberBox))
        // Zonder profielblok (privéberichten, voorpagina) kan het zo niet: dan de volledige regel.
        assertNull(ForumParser.quickLoggedIn("""<form><input name="passwd"></form>"""))
        assertNull(ForumParser.quickLoggedIn("""<div data-id="kprofilebox"></div>"""))
        assertFalse(ForumParser.isLoggedIn("""<form><input name="passwd"></form>"""))
    }

    @Test fun guestWordInTextIsNotAGuestBox() {
        // "k_guest" als gewone tekst (bijvoorbeeld in een bericht) maakt je niet uitgelogd.
        assertEquals(true, ForumParser.quickLoggedIn(memberBox + "<p>class k_guest</p>"))
    }

    @Test fun sessionInfoFromOneDocument() {
        val info = ForumParser.sessionInfo(ForumParser.document(memberBox))
        assertTrue(info.loggedIn)
        assertEquals(2, info.pmUnread)
        assertEquals("https://zeilersforum.nl/images/comprofiler/tn123.jpg", info.avatar)
        val guest = ForumParser.sessionInfo(ForumParser.document(guestBox))
        assertFalse(guest.loggedIn)
        assertNull(guest.pmUnread)
        assertNull(guest.avatar)
    }

    @Test fun fastUrlsMatchJsoup() {
        val doc = Jsoup.parse(
            """<a id="a" href="https://zeilersforum.nl/x?y=1&amp;z=2">a</a>
               <a id="b" href="/index.php/forum-125/topic/12-x">b</a>
               <a id="c" href="//uploads.example.com/f.jpg">c</a>
               <a id="d" href="index.php?option=com_kunena">d</a>
               <a id="e" href="http://www.zeilersforum.nl/media/x.png">e</a>
               <a id="f" href="">f</a>""",
            base,
        )
        for (id in listOf("a", "b", "c", "d", "e", "f")) {
            val el = doc.getElementById(id)!!
            assertEquals(id, el.absUrl("href"), el.url("href"))
        }
        assertEquals("https://zeilersforum.nl/index.php/forum-125/topic/12-x", doc.getElementById("b")!!.url("href"))
    }

    @Test fun newTopicAndReplyLinks() {
        val list = ForumParser.parseTopics(
            """<table id="kflattable"></table><a href="/index.php/x">x</a><a href="/index.php/forum/topic/create?catid=3">Nieuw</a>""", base,
        )
        assertEquals("https://zeilersforum.nl/index.php/forum/topic/create?catid=3", list.createUrl)
        val topic = ForumParser.parseTopic(
            """<table class="klist-actions"><tr><td><a href="/t/reply/quote/5">c</a><a href="/t/topic/reply/9">r</a></td></tr></table>
               <div class="kmsg-header"><span class="kmsg-id-x"><a id="5">#5</a></span></div><table class="kmsg"><tr><td><div class="kmsgtext">Hoi</div></td></tr></table>""",
            base,
        )
        assertEquals("https://zeilersforum.nl/t/topic/reply/9", topic.replyUrl)
    }

    @Test fun textCheck() {
        assertFalse(ForumParser.hasText("<br>"))
        assertFalse(ForumParser.hasText("&nbsp; <br/>"))
        assertTrue(ForumParser.hasText("<b>Hoi</b>"))
        assertTrue(ForumParser.hasText("&amp;"))
    }

    @Test fun loginLandsOnRequestedPage() {
        val url = "https://zeilersforum.nl/index.php/forum-hoofdmenu-37/recente-onderwerpen?sel=24&tmpl=component"
        val ret = ForumRepository.cbReturn(url)
        assertTrue(ret.startsWith("B:"))
        assertEquals(url, String(java.util.Base64.getDecoder().decode(ret.removePrefix("B:"))))
        // Zelfde vorm als het formulier van de site zelf: "B:" + base64 van "https://zeilersforum.nl/".
        assertEquals("B:aHR0cHM6Ly96ZWlsZXJzZm9ydW0ubmwv", ForumRepository.cbReturn("https://zeilersforum.nl/"))
        assertTrue(ForumRepository.landedOn("$url#1710804", url))
        assertFalse(ForumRepository.landedOn("https://zeilersforum.nl/", url))
    }

    @Test fun abbreviatedCounts() {
        assertEquals(82, ForumParser.count("82"))
        assertEquals(10_100, ForumParser.count("10.1K"))
        assertEquals(1_200_000, ForumParser.count("1,2M"))
        assertEquals(3_890_000, ForumParser.count("3.89m"))  // aantal keer bekeken, kleine m op de site
        assertEquals(1_234, ForumParser.count("1.234"))
        assertEquals(0, ForumParser.count("?"))
        assertEquals(0, ForumParser.count(null))
    }

    /** Moderators zien verwijderde berichten nog; het forum geeft die tabel de klasse kdeleted. */
    @Test fun deletedPostIsMarked() {
        val html = """<div class="kmsg-header"><span class="kmsg-id-left"><a id="1">#1</a></span></div>
            <table class="kmsg"><tr><td><div class="kmsgtext">Gewoon</div></td></tr></table>
            <div class="kmsg-header"><span class="kmsg-id-left"><a id="2">#2</a></span></div>
            <table class="kmsg kdeleted"><tr><td><div class="kmsgtext">Weg</div></td></tr></table>"""
        val posts = ForumParser.parseTopic(html, "https://zeilersforum.nl/index.php/x/1-y").posts
        org.junit.Assert.assertEquals(listOf(false, true), posts.map { it.deleted })
    }
    /** Prullenbak van uddeIM, nagebootst met dezelfde opbouw als de echte pagina (zonder echte namen). */
    @Test fun pmTrashIsParsed() {
        val pm = "https://zeilersforum.nl/index.php/component/uddeim/"
        val html = """<div id="uddeim"><div id="uddeim-overview"><table>
            <tr><th>&nbsp;</th><th>Van / Aan</th><th>Bericht</th><th>Verwijderd</th><th>&nbsp;</th></tr>
            <tr class="sectiontableentry1"><td><img src="/images/nonew_im.gif"></td>
              <td><a href="/index.php/mijn-gegevens-mijn-menu-21/lid-a">&lt; LidA</a>&nbsp;<img src="/x/icon_offline.gif"></td>
              <td>Eerste woorden van...</td><td>10 Dec 26, 12:03</td>
              <td><a href="${pm}?task=restore&amp;Itemid=0&amp;limit=20&amp;messageid=111&amp;start=0"><img alt="terug zetten"></a></td></tr>
            <tr class="sectiontableentry2"><td><img src="/images/nonew_im.gif"></td>
              <td><a href="/index.php/mijn-gegevens-mijn-menu-21/lid-b">&gt; LidB</a>&nbsp;<img src="/x/icon_online.gif"></td>
              <td>Graag gedaan!</td><td>10 Dec 26, 14:49</td>
              <td><a href="${pm}?task=restore&amp;Itemid=0&amp;limit=20&amp;messageid=222&amp;start=0"><img alt="terug zetten"></a></td></tr>
            </table></div><div id="uddeim-bottomlines"><p>Berichten in de prullenbak worden na 48 uur automatisch gewist.</p></div></div>"""
        val p = ForumParser.parsePmTrash(html, "${pm}?task=trashcan")
        assertEquals(listOf("111", "222"), p.items.map { it.id })
        assertEquals(listOf("LidA", "LidB"), p.items.map { it.partner })
        assertEquals(listOf(false, true), p.items.map { it.sent })
        assertEquals(listOf(false, true), p.items.map { it.partnerOnline })
        assertEquals("Graag gedaan!", p.items[1].preview)
        assertEquals("10 Dec 26, 12:03", p.items[0].date)
        assertTrue(p.items[0].partnerUrl!!.endsWith("/lid-a"))
    }
}
