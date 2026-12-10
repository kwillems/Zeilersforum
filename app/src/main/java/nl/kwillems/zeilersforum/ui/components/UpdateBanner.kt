package nl.kwillems.zeilersforum.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Oranje: er staat een nieuwe versie in de Play Store (stipje op het tandwiel). Gelijk aan de iOS-app. */
val UpdateOrange = androidx.compose.ui.graphics.Color(0xFFF28C28)

/** Stipje "er is een nieuwe versie": oranje met een randje in de kleur van wat eronder ligt, zodat het opvalt. */
@Composable
fun UpdateDot(ring: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.layout.Box(
        Modifier
            .size(11.dp)
            .background(ring, androidx.compose.foundation.shape.CircleShape)
            .padding(2.dp)
            .background(UpdateOrange, androidx.compose.foundation.shape.CircleShape),
    )
}

/**
 * Melding bovenaan Recent als er een nieuwere versie in de Play Store staat. "Bijwerken" opent de Play Store;
 * "Later" verbergt de melding tot de app opnieuw start. Gelijk aan de melding in de iOS-app.
 */
@Composable
fun UpdateBanner(onUpdate: () -> Unit, onLater: () -> Unit) {
    OutlinedCard(onClick = onUpdate, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.NewReleases, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("Nieuwe versie van de app", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Bijwerken gaat via de Google Play Store.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                    TextButton(onClick = onLater) { Text("Later") }
                    TextButton(onClick = onUpdate) { Text("Bijwerken") }
                }
            }
        }
    }
}
