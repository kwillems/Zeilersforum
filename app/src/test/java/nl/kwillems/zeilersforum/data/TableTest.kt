package nl.kwillems.zeilersforum.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TableTest {
    @Test fun tableBecomesOwnBlock() {
        val html = """<b>Overzicht</b> <table class="kmsgtext-table"><tbody>
            <tr><th>Fase</th><th>RVS</th><th>Dyneema</th></tr>
            <tr><td><b>Start</b></td><td>Steil</td><td>Holle <a href="/x">curve</a></td></tr>
            <tr><td colspan="2">Breed</td></tr>
            </tbody></table>Na de tabel"""
        val blocks = ForumParser.previewBlocks(html)
        assertEquals(3, blocks.size)
        assertTrue((blocks[0] as Block.Text).html.contains("Overzicht"))
        val t = blocks[1] as Block.Table
        assertEquals(3, t.rows.size)
        assertTrue(t.rows.all { it.size == 3 })
        assertEquals(Block.Cell("Fase", true), t.rows[0][0])
        assertEquals("<b>Start</b>", t.rows[1][0].html)
        assertTrue(t.rows[1][2].html.contains("https://zeilersforum.nl/x"))
        assertEquals("Breed", t.rows[2][0].html)
        assertEquals("", t.rows[2][1].html)
        assertEquals("Na de tabel", (blocks[2] as Block.Text).html)
    }
}
