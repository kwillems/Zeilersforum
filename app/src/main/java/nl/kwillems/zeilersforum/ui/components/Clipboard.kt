package nl.kwillems.zeilersforum.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast

/**
 * Zet tekst op het klembord ("Kopieer tekst", zoals in de iOS-app). Vanaf Android 13 toont het systeem zelf een
 * bevestiging; daarvoor een korte melding.
 */
fun copyToClipboard(context: Context, text: String, label: String = "Zeilersforum", sensitive: Boolean = false) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText(label, text)
    // Privé (een privébericht): het systeem toont de tekst dan niet in het voorbeeld na het kopiëren
    // (veiligheidscheck 13 december 2026, V-03). Pas vanaf Android 13 is er zo'n voorbeeld.
    if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) clip.description.extras = android.os.PersistableBundle().apply {
        putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
    clipboard.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Tekst gekopieerd", Toast.LENGTH_SHORT).show()
    }
}
