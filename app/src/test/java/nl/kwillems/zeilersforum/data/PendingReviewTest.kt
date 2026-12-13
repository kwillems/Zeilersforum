package nl.kwillems.zeilersforum.data

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bericht dat op goedkeuring door een moderator wacht (bijvoorbeeld in "Te koop aangeboden"), 13 december 2026. */
class PendingReviewTest {
    @Test
    fun reviewMessageIsFound() {
        val html = """<div id="system-message-container"><div class="alert alert-message"><div class="alert-message">
            Bericht succesvol geplaatst. Het moet eerst door een moderator worden goedgekeurd.</div></div></div>"""
        val msg = ForumParser.pendingReview(html)
        assertNotNull(msg)
        assertTrue(msg!!, msg.contains("moderator"))
        assertTrue(ForumParser.replySucceeded(html))
    }

    @Test
    fun realForumMessageWithoutCloseAndHeading() {
        // Zo toont het forum het (13 december 2026): een meldvak met sluitkruisje en kop "Bericht".
        val html = """<div id="system-message-container"><div class="alert alert-message"><a class="close" data-dismiss="alert">×</a>
            <h4 class="alert-heading">Bericht</h4><div><div class="alert-message">Bericht succesvol geplaatst. Het wordt beoordeeld
            door een moderator voordat het wordt gepubliceerd op het forum.</div></div></div></div>"""
        assertTrue(ForumParser.pendingReview(html)!!.startsWith("Bericht succesvol geplaatst. Het wordt beoordeeld"))
    }

    @Test
    fun normalPostIsNotPending() {
        assertNull(ForumParser.pendingReview("""<div class="alert-message">Bericht succesvol geplaatst</div>"""))
    }
}
