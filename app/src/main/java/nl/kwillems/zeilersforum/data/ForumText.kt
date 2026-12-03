package nl.kwillems.zeilersforum.data

/**
 * Tekst klaarmaken voor het forum. De database van zeilersforum.nl (utf8mb3) kan geen tekens van 4 bytes
 * opslaan, en daar vallen de meeste emoji onder (👍, 😀, 🌊); de site geeft dan de fout "Illegal mix of
 * collations". Een code als &#128077; helpt niet: die toont het forum letterlijk. Daarom:
 *  - emoji met een eigen smiley van het forum worden die smiley (🙂 → :) ), die de app weer als 🙂 toont;
 *  - de rest wordt weggelaten (met de bijbehorende tekens zoals huidskleur, ZWJ en U+FE0F).
 * Tekens van 3 bytes (☺ ❤ ⛵ ✔) kan het forum wel aan en blijven staan.
 */
object ForumText {

    data class Result(val text: String, val dropped: List<String>)

    /**
     * Emoji naar de codes van de smileys van het forum (codes nagegaan met het voorbeeld van de site,
     * december 2026). Waar geen precieze smiley is, de dichtstbijzijnde.
     */
    private val TO_SMILEY = mapOf(
        "🙂" to ":)", "😀" to ":D", "😃" to ":D", "😆" to ":D", "😄" to ":cheer:", "😁" to ":lol:",
        "😂" to ":lol:", "🤣" to ":lol:", "😊" to ":blush:", "😉" to ";)", "😛" to ":P", "😝" to ":P",
        "😋" to ":P", "😜" to ":silly:", "🤪" to ":silly:", "🙁" to ":(", "😞" to ":(", "😟" to ":(",
        "😢" to ":(", "😭" to ":(", "😠" to ":angry:", "😡" to ":angry:", "😳" to ":blink:", "🙄" to ":blink:",
        "😎" to "B)", "😕" to ":dry:", "😐" to ":dry:", "😑" to ":dry:", "😈" to ":evil:", "👿" to ":evil:",
        "😘" to ":kiss:", "😙" to ":kiss:", "😚" to ":kiss:", "😗" to ":whistle:", "😲" to ":ohmy:",
        "😱" to ":ohmy:", "😮" to ":huh:", "😯" to ":huh:", "🤏" to ":pinch:", "😵" to ":S", "🤢" to ":sick:",
        "🤮" to ":sick:", "🙃" to ":side:", "🤔" to ":unsure:", "🤩" to ":woohoo:", "🥳" to ":woohoo:",
    )

    private const val ZWJ = 0x200D
    private const val VS16 = 0xFE0F

    /** Kan het forum dit teken opslaan? (Alles buiten het basisvlak van Unicode niet.) */
    private fun fits(cp: Int) = cp <= 0xFFFF

    /**
     * [smileys]: emoji omzetten naar smileycodes (berichttekst). Uit voor een titel: daar toont het forum
     * geen smileys, dus dan wordt ook zo'n emoji weggelaten.
     */
    fun forForum(text: String, smileys: Boolean = true): Result {
        if (text.codePoints().allMatch(::fits)) return Result(text, emptyList())
        val out = StringBuilder()
        val dropped = mutableListOf<String>()
        val cps = text.codePoints().toArray()
        var i = 0
        while (i < cps.size) {
            val cp = cps[i]
            if (fits(cp)) { out.appendCodePoint(cp); i++; continue }
            // Een hele emoji: dit teken plus wat erbij hoort (huidskleur, U+FE0F, met ZWJ verbonden delen,
            // het tweede deel van een vlag).
            val start = i
            i++
            while (i < cps.size) {
                val c = cps[i]
                when {
                    c == VS16 || c in 0x1F3FB..0x1F3FF -> i++
                    c == ZWJ && i + 1 < cps.size -> i += 2
                    cp in 0x1F1E6..0x1F1FF && c in 0x1F1E6..0x1F1FF && i == start + 1 -> i++
                    else -> break
                }
            }
            val emoji = String(cps, start, i - start)
            val code = if (smileys) TO_SMILEY[emoji.replace("️", "")] else null
            if (code != null) {
                // Een smileycode werkt alleen los van de woorden eromheen.
                if (out.isNotEmpty() && !out.last().isWhitespace()) out.append(' ')
                out.append(code)
                if (i < cps.size && !Character.isWhitespace(cps[i])) out.append(' ')
            } else {
                if (emoji !in dropped) dropped += emoji
                // Geen dubbele spatie achterlaten waar de emoji tussen twee woorden stond.
                if (out.isNotEmpty() && out.last() == ' ' && i < cps.size && cps[i] == ' '.code) i++
            }
        }
        return Result(out.toString(), dropped)
    }

    /** Emoji die het forum niet kan opslaan en waar geen smiley voor is (voor een waarschuwing vooraf). */
    fun unsupported(vararg texts: Pair<String, Boolean>): List<String> =
        texts.flatMap { (t, smileys) -> forForum(t, smileys).dropped }.distinct()
}
