package nl.kwillems.zeilersforum.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Favorieten en abonnementen: knoppen op een onderwerp en de lijsten (zoals gezien op 12 december 2026). */
class FavoritesAndSubscriptionsTest {
    private val topic = "https://zeilersforum.nl/index.php/forum-hoofdmenu-37/reisvoorbereiding-en-veiligheid/610877-gentlemen-never-sail-to-windward-maar"

    private fun buttons(fav: String, sub: String) = """
        <table><tr><td class="klist-actions-forum"><div class="kmessage-buttons-row">
        <a class="kicon-button kbuttonuser btn-left" href="/index.php/forum-hoofdmenu-37/reisvoorbereiding-en-veiligheid/610877-gentlemen-never-sail-to-windward-maar/$sub?abc123=1" rel="nofollow"><span class="subscribe"><span>x</span></span></a>
        <a class="kicon-button kbuttonuser btn-left" href="/index.php/forum-hoofdmenu-37/reisvoorbereiding-en-veiligheid/610877-gentlemen-never-sail-to-windward-maar/$fav?abc123=1" rel="nofollow"><span class="favorite"><span>x</span></span></a>
        </div></td></tr></table>
    """

    @Test
    fun notYetChosen() {
        val f = ForumParser.topicFlags(Jsoup.parse(buttons("task-favorite", "task-subscribe"), topic))
        assertFalse(f.isFavorite)
        assertFalse(f.isSubscribed)
        assertEquals("$topic/task-favorite?abc123=1", f.favoriteUrl)
        assertEquals("$topic/task-subscribe?abc123=1", f.subscribeUrl)
    }

    @Test
    fun alreadyChosen() {
        val f = ForumParser.topicFlags(Jsoup.parse(buttons("task-unfavorite", "task-unsubscribe"), topic))
        assertTrue(f.isFavorite)
        assertTrue(f.isSubscribed)
        assertEquals("$topic/task-unfavorite?abc123=1", f.favoriteUrl)
        assertEquals("$topic/task-unsubscribe?abc123=1", f.subscribeUrl)
    }

    @Test
    fun guestHasNoButtons() {
        val f = ForumParser.topicFlags(Jsoup.parse("<div>geen knoppen</div>", topic))
        assertNull(f.favoriteUrl)
        assertNull(f.subscribeUrl)
        assertFalse(f.hasAny)
    }

    @Test
    fun filledListHasTheTopic() {
        val html = """<form name="ktopicsform"><div class="kblock kflat"><div class="kheader"><h2><span>Favoriete onderwerpen</span></h2></div>
            <table class="kblocktable" id="kflattable"><tbody><tr class="krow2">
            <td class="kcol-first kcol-ktopicreplies"><strong>114</strong> Reacties</td>
            <td class="kcol-mid kcol-ktopictitle"><div class="ktopic-title-cover">
              <a href="/index.php/forum-hoofdmenu-37/reisvoorbereiding-en-veiligheid/610877-gentlemen-never-sail-to-windward-maar" class="ktopic-title km" rel="follow">Gentlemen never sail to windward... maar</a><span class="kicon kfavoritestar" title="Favoriet"></span>
            </div><div class="ktopic-details"><span class="ktopic-category"> Categorie: <a href="/index.php/forum-hoofdmenu-37/reisvoorbereiding-en-veiligheid">Reisvoorbereiding en veiligheid</a></span></div>
            <div class="ktopic-details-kcategory"><span class="ktopic-posted-time" title="3 maanden 1 week geleden">x</span> <span class="ktopic-by ks">door <a class="kwho-user" href="https://zeilersforum.nl/index.php/mijn-gegevens-mijn-menu-21/bape">bape</a></span></div>
            </td></tr></tbody></table></div></form>
            <table class="klist-actions"><tbody><tr><td class="klist-actions-info-all"><strong>1</strong> Onderwerpen</td></tr></tbody></table>"""
        val page = ForumParser.parseTopics(html, ForumRepository.MY_FAVORITES_URL)
        assertEquals(1, page.topics.size)
        assertEquals("Gentlemen never sail to windward... maar", page.topics[0].title)
        assertEquals(topic, page.topics[0].url)
    }

    @Test
    fun linkInAPostIsNotAButton() {
        // Veiligheidscheck V-02: een link in een bericht met hetzelfde adres telt niet als knop.
        val html = """<div class="kmsgtext"><a href="/index.php/forum-hoofdmenu-37/x/1-y/task-unfavorite?evil=1">klik</a>
            <a class="kicon-button" href="/index.php/forum-hoofdmenu-37/x/1-y/task-unsubscribe?evil=1">klik</a></div>"""
        val f = ForumParser.topicFlags(Jsoup.parse(html, topic))
        assertFalse(f.hasAny)
    }
}
