package nl.kwillems.zeilersforum.data

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "Markeer alles als gelezen" op de forumindex (zoals gezien op 13 december 2026). */
class MarkAllReadTest {
    private val index = "https://zeilersforum.nl/index.php/forum-125/index"

    @Test
    fun formIsFound() {
        val doc = Jsoup.parse("""<div class="klist-markallcatsread"><form action="/index.php/forum-125" name="markAllForumsRead" method="post">
            <input type="hidden" name="view" value="category"><input type="hidden" name="task" value="markread">
            <input type="hidden" name="abc123" value="1"><input type="submit" class="kbutton ks" value="Markeer alles als gelezen"></form></div>""", index)
        val f = ForumParser.markAllReadForm(doc)!!
        assertEquals("https://zeilersforum.nl/index.php/forum-125", f.postUrl)
        assertEquals(linkedMapOf("view" to "category", "task" to "markread", "abc123" to "1"), f.fields)
    }

    @Test
    fun guestOrOtherFormIsNot() {
        assertNull(ForumParser.markAllReadForm(Jsoup.parse("<div>geen knop</div>", index)))
        assertNull(ForumParser.markAllReadForm(Jsoup.parse("""<form name="markAllForumsRead" action="/x"><input type="hidden" name="task" value="delete"></form>""", index)))
    }

    @Test
    fun categoryButton() {
        val cat = "https://zeilersforum.nl/index.php/forum-hoofdmenu-37/fotoboek"
        val html = """<table class="klist-actions"><tr><td class="klist-actions-forum"><div class="kmessage-buttons-row">
            <a class="kicon-button kbuttoncomm btn-left" href="/index.php/forum-hoofdmenu-37/fotoboek/topic/create">Nieuw onderwerp</a>
            <a class="kicon-button kbuttonuser btn-left" href="/index.php/forum-hoofdmenu-37/fotoboek/task-markread?abc123=1"><span class="markread"><span>x</span></span></a>
            </div></td></tr></table>"""
        assertEquals("$cat/task-markread?abc123=1", ForumParser.parseTopics(html, cat).markReadUrl)
        assertNull(ForumParser.parseTopics("<div>geen knop</div>", cat).markReadUrl)
    }
}
