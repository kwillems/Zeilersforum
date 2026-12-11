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
fun copyToClipboard(context: Context, text: String, label: String = "Zeilersforum") {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Tekst gekopieerd", Toast.LENGTH_SHORT).show()
    }
}
