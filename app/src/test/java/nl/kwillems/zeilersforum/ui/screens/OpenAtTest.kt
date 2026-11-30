package nl.kwillems.zeilersforum.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nieuwe berichten bij oud → nieuw: openen bij de leesplek of het eerste nieuwe bericht, wat eerst komt. */
class OpenAtTest {
    // 25 berichten per pagina: start=50 is pagina 3.
    @Test fun earlierPageWins() {
        assertTrue(TopicViewModel.resumeComesFirst(resumePage = 2, resumePost = "900", unreadStart = 50, unreadPost = "800"))
        assertFalse(TopicViewModel.resumeComesFirst(resumePage = 4, resumePost = "100", unreadStart = 50, unreadPost = "800"))
    }

    @Test fun samePageLowerNumberWins() {
        // Halverwege de pagina gestopt, nieuwe berichten verderop: bij de leesplek beginnen.
        assertTrue(TopicViewModel.resumeComesFirst(resumePage = 3, resumePost = "1710800", unreadStart = 50, unreadPost = "1710810"))
        // Alles gelezen (leesplek op of na het eerste nieuwe): bij het eerste nieuwe bericht.
        assertFalse(TopicViewModel.resumeComesFirst(resumePage = 3, resumePost = "1710810", unreadStart = 50, unreadPost = "1710810"))
        assertFalse(TopicViewModel.resumeComesFirst(resumePage = 3, resumePost = "1710815", unreadStart = 50, unreadPost = "1710810"))
    }

    @Test fun firstPageAndUnknownNumber() {
        assertTrue(TopicViewModel.resumeComesFirst(resumePage = 1, resumePost = "5", unreadStart = 0, unreadPost = "9"))
        assertFalse(TopicViewModel.resumeComesFirst(resumePage = 1, resumePost = "5", unreadStart = 0, unreadPost = null))
    }
}
