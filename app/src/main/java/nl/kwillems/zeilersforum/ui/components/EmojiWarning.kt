package nl.kwillems.zeilersforum.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import nl.kwillems.zeilersforum.data.ForumText

/**
 * Versturen met een waarschuwing vooraf als er emoji in staan die het forum niet kan opslaan (zie [ForumText]).
 * Geeft de functie terug die de verstuurknop aanroept; [texts]: tekst en of daar smileys mogen (niet in titels).
 */
@Composable
fun rememberSendWithEmojiCheck(texts: () -> List<Pair<String, Boolean>>, send: () -> Unit): () -> Unit {
    var dropped by remember { mutableStateOf<List<String>>(emptyList()) }
    if (dropped.isNotEmpty()) AlertDialog(
        onDismissRequest = { dropped = emptyList() },
        title = { Text("Emoji worden weggelaten") },
        text = {
            Text(
                "Het forum kan deze emoji niet opslaan: " + dropped.joinToString(" ") + "\n\n" +
                    "Ze worden weggelaten. Emoji waar het forum een smiley voor heeft (zoals 🙂 en 😉) blijven als smiley staan.",
            )
        },
        confirmButton = { TextButton(onClick = { dropped = emptyList(); send() }) { Text("Versturen zonder") } },
        dismissButton = { TextButton(onClick = { dropped = emptyList() }) { Text("Aanpassen") } },
    )
    return {
        val d = ForumText.unsupported(*texts().toTypedArray())
        if (d.isEmpty()) send() else dropped = d
    }
}
