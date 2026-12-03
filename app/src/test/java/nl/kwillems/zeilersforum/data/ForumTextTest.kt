package nl.kwillems.zeilersforum.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ForumTextTest {
    private fun f(s: String, smileys: Boolean = true) = ForumText.forForum(s, smileys)

    @Test
    fun plainTextUnchanged() {
        assertEquals(ForumText.Result("Gewoon ☺ ❤ ⛵ ✔ tekst", emptyList()), f("Gewoon ☺ ❤ ⛵ ✔ tekst"))
    }

    @Test
    fun emojiBecomesSmiley() {
        assertEquals("Mooi :) zo", f("Mooi 🙂 zo").text)
        assertEquals("Mooi :) zo", f("Mooi🙂zo").text)
        assertEquals("Ha ;) ", f("Ha 😉 ").text)
        assertEquals("B)", f("😎").text)
    }

    @Test
    fun unsupportedEmojiDropped() {
        val r = f("👍+1")
        assertEquals("+1", r.text)
        assertEquals(listOf("👍"), r.dropped)
        assertEquals("Goed idee", f("Goed 👍 idee").text)
    }

    @Test
    fun wholeSequencesDropped() {
        // Huidskleur, ZWJ-reeks (familie) en vlag gaan in één keer weg.
        val r = f("a 👍🏽 b 👨‍👩‍👧 c 🇳🇱 d")
        assertEquals("a b c d", r.text)
        assertEquals(listOf("👍🏽", "👨‍👩‍👧", "🇳🇱"), r.dropped)
    }

    @Test
    fun titleWithoutSmileys() {
        val r = f("Leuk 🙂", smileys = false)
        assertEquals("Leuk ", r.text)
        assertEquals(listOf("🙂"), r.dropped)
    }

    @Test
    fun unsupportedList() {
        assertEquals(listOf("👍", "🌊"), ForumText.unsupported("👍 🙂" to true, "🌊" to false))
    }
}
