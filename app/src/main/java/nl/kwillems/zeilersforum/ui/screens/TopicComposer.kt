package nl.kwillems.zeilersforum.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/** Een open schrijfvak bij een onderwerp: reageren (eventueel met citaat) of een eigen bericht bewerken. */
data class ComposeRequest(val url: String, val title: String, val quote: String?, val edit: Boolean, val key: Long)

private val ComposeRequestSaver = listSaver<ComposeRequest?, Any>(
    save = { r -> if (r == null) emptyList() else listOf(r.url, r.title, r.quote ?: "", r.edit, r.key) },
    restore = { l ->
        if (l.isEmpty()) null
        else ComposeRequest(l[0] as String, l[1] as String, (l[2] as String).ifEmpty { null }, l[3] as Boolean, l[4] as Long)
    },
)

/**
 * Een onderwerp met het schrijfvak erbij (instelling "Schrijfvak bij reageren: Bij het onderwerp"), zodat je tijdens
 * het schrijven kunt blijven lezen en scrollen. Telefoon en tablet rechtop: het onderwerp boven, het schrijfvak onder,
 * met een greep om de verdeling te verslepen. Brede tablet (liggend): het schrijfvak ernaast, met een greep op de
 * scheidslijn en de knop "Breder"/"Smaller" (niet iedereen weet dat je kunt slepen), zoals op de iPad.
 *
 * Het onderwerp blijft steeds op dezelfde plek in de opbouw (eerste vak van één [Layout]), zodat het zijn
 * scrollpositie houdt als het schrijfvak opent of sluit.
 *
 * [topic] krijgt: of er een schrijfvak open is, en de functies om er een te openen (reageren/citeren, bewerken).
 * [composer] tekent het schrijfvak bij een verzoek, met een functie om het te sluiten.
 */
@Composable
fun TopicWithComposer(
    topic: @Composable (composing: Boolean, reply: (url: String, title: String, quote: String?) -> Unit, edit: (url: String, title: String) -> Unit) -> Unit,
    composer: @Composable (request: ComposeRequest, pendingQuote: String?, quoteHandled: () -> Unit, close: () -> Unit, controls: ComposerControls) -> Unit,
    /** Zoals de vorige keer: volledig scherm, hoogte en breedte (null = nog niet geladen). */
    remembered: Triple<Boolean, Float, Float>? = null,
    /** Na een wijziging (volledig scherm, slepen, Breder/Smaller): onthouden voor de volgende keer. */
    onLayoutChange: (full: Boolean, height: Float, width: Float) -> Unit = { _, _, _ -> },
) {
    var request by rememberSaveable(stateSaver = ComposeRequestSaver) { mutableStateOf<ComposeRequest?>(null) }
    var pendingQuote by rememberSaveable { mutableStateOf<String?>(null) }
    /** Deel van de hoogte voor het schrijfvak (onder elkaar); versleepbaar. */
    var fraction by rememberSaveable { mutableFloatStateOf(0.5f) }
    /** Deel van de breedte voor het schrijfvak (naast elkaar); versleepbaar. */
    var widthFraction by rememberSaveable { mutableFloatStateOf(0.45f) }
    /** Het schrijfvak over het hele scherm (knop "Volledig scherm"); het onderwerp blijft eronder staan. */
    var full by rememberSaveable { mutableStateOf(false) }
    // De onthouden keuze overnemen zodra die geladen is (één keer per onderwerp).
    var adopted by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(remembered) {
        if (!adopted && remembered != null) {
            full = remembered.first; fraction = remembered.second; widthFraction = remembered.third; adopted = true
        }
    }
    androidx.compose.runtime.LaunchedEffect(full, fraction, widthFraction) {
        if (adopted) onLayoutChange(full, fraction, widthFraction)
    }

    val open = request != null
    BoxWithConstraints(Modifier.fillMaxSize().then(if (open) Modifier.imePadding() else Modifier)) {
        // Naast elkaar alleen als er echt ruimte is voor beide (brede tablet, liggend).
        val sideBySide = maxWidth >= 840.dp && maxWidth > maxHeight
        val density = LocalDensity.current
        val totalPx = with(density) { maxHeight.toPx() }
        val totalWidthPx = with(density) { maxWidth.toPx() }
        // Naast elkaar: het onderwerp houdt minstens 30% en 300dp, het schrijfvak minstens 30% en 320dp.
        val wLo = maxOf(0.3f, with(density) { 320.dp.toPx() } / totalWidthPx)
        val wHi = maxOf(wLo, minOf(0.75f, 1f - maxOf(0.3f, with(density) { 300.dp.toPx() } / totalWidthPx)))
        val widthNow = widthFraction.coerceIn(wLo, wHi)
        // Verandert alleen bij loslaten van de greep of een tik op Breder/Smaller; dan kort animeren.
        val shownWidth by androidx.compose.animation.core.animateFloatAsState(widthNow, label = "breedte")
        val shownHeight by androidx.compose.animation.core.animateFloatAsState(fraction, label = "hoogte")
        Layout(
            contents = listOf(
                {
                    Box(
                        Modifier.fillMaxSize().then(
                            // Het onderwerp raakt de rand met de navigatiebalk niet (onder elkaar de onderrand, liggend de
                            // rechterrand, waar Android de balk dan zet), dus daar geen ruimte voor vrijhouden.
                            if (open) Modifier.consumeWindowInsets(
                                if (sideBySide) WindowInsets.navigationBars.only(androidx.compose.foundation.layout.WindowInsetsSides.End)
                                else WindowInsets.navigationBars,
                            ) else Modifier,
                        ),
                    ) {
                        topic(
                            open,
                            { url, title, quote ->
                                if (request == null) request = ComposeRequest(url, title, quote, edit = false, key = System.nanoTime())
                                // Al een schrijfvak open: een citaat komt bij de lopende tekst, de rest gebeurt niet.
                                else if (quote != null) pendingQuote = quote
                            },
                            { url, title ->
                                if (request == null) request = ComposeRequest(url, title, null, edit = true, key = System.nanoTime())
                            },
                        )
                    }
                },
                {
                    val r = request
                    if (r != null) Box(
                        Modifier.fillMaxSize().then(
                            // Onder elkaar: het schrijfvak raakt de bovenrand niet, dus geen ruimte voor de statusbalk.
                            if (!sideBySide && !full) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier,
                        ).background(MaterialTheme.colorScheme.surface),
                    ) {
                        val content: @Composable () -> Unit = {
                            composer(
                                r, pendingQuote, { pendingQuote = null }, { request = null; pendingQuote = null },
                                ComposerControls(
                                    // Knop: smal (45%) of breed (60%); slepen kan elke breedte daartussen en erbuiten.
                                    wide = if (sideBySide && !full) widthNow >= 0.55f else null,
                                    toggleWide = { widthFraction = (if (widthNow >= 0.55f) 0.45f else 0.6f).coerceIn(wLo, wHi) },
                                    full = full,
                                    toggleFull = { full = !full },
                                ),
                            )
                        }
                        // Ruimte voor de greep (die zelf als apart vak bovenop ligt, zie hieronder).
                        if (full) content()
                        else if (sideBySide) androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
                            androidx.compose.foundation.layout.Spacer(Modifier.width(HandleThickness).fillMaxHeight())
                            Box(Modifier.weight(1f).fillMaxHeight()) { content() }
                        } else androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                            androidx.compose.foundation.layout.Spacer(Modifier.height(HandleThickness).fillMaxWidth())
                            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                        }
                    }
                },
                {
                    // De greep: een smalle streep om te zien, maar een ruim grijpvlak (44dp) dat over de rand van
                    // onderwerp en schrijfvak heen valt, zodat hij ook "pakt" als je er net naast tikt.
                    if (request != null && !full) {
                        if (sideBySide) Handle(
                            vertical = false,
                            minOffset = (widthNow - wHi) * totalWidthPx,
                            maxOffset = (widthNow - wLo) * totalWidthPx,
                        ) { dx -> widthFraction = (widthNow - dx / totalWidthPx).coerceIn(wLo, wHi) }
                        else Handle(
                            vertical = true,
                            minOffset = (fraction - 0.9f) * totalPx,
                            maxOffset = (fraction - 0.25f) * totalPx,
                        ) { dy -> fraction = (fraction - dy / totalPx).coerceIn(0.25f, 0.9f) }
                    }
                },
            ),
        ) { (topicMeasurables, composeMeasurables, handleMeasurables), constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val c = composeMeasurables.firstOrNull()
            if (c == null) {
                val p = topicMeasurables.first().measure(Constraints.fixed(w, h))
                layout(w, h) { p.place(0, 0) }
            } else if (full) {
                // Het onderwerp houdt zijn maat (geen opnieuw opmaken), het schrijfvak ligt eroverheen.
                val tp = if (sideBySide) topicMeasurables.first().measure(Constraints.fixed(w - (w * shownWidth).toInt(), h))
                else topicMeasurables.first().measure(Constraints.fixed(w, h - (h * shownHeight).toInt()))
                val cp = c.measure(Constraints.fixed(w, h))
                layout(w, h) { tp.place(0, 0); cp.place(0, 0) }
            } else if (sideBySide) {
                val cw = (w * shownWidth).toInt()
                val tp = topicMeasurables.first().measure(Constraints.fixed(w - cw, h))
                val cp = c.measure(Constraints.fixed(cw, h))
                val grab = HandleGrab.roundToPx()
                val hp = handleMeasurables.firstOrNull()?.measure(Constraints.fixed(grab, h))
                // Midden van het grijpvlak op het midden van de ruimte voor de greep.
                val hx = w - cw + HandleThickness.roundToPx() / 2 - grab / 2
                layout(w, h) { tp.place(0, 0); cp.place(w - cw, 0); hp?.place(hx, 0) }
            } else {
                val ch = (h * shownHeight).toInt()
                val tp = topicMeasurables.first().measure(Constraints.fixed(w, h - ch))
                val cp = c.measure(Constraints.fixed(w, ch))
                val grab = HandleGrab.roundToPx()
                val hp = handleMeasurables.firstOrNull()?.measure(Constraints.fixed(w, grab))
                val hy = h - ch + HandleThickness.roundToPx() / 2 - grab / 2
                layout(w, h) { tp.place(0, 0); cp.place(0, h - ch); hp?.place(0, hy) }
            }
        }
    }
}

/**
 * Knoppen in de kop van het schrijfvak bij het onderwerp: "Breder"/"Smaller" (alleen naast elkaar; [wide] null = niet
 * tonen) en volledig scherm aan of uit.
 */
class ComposerControls(val wide: Boolean?, val toggleWide: () -> Unit, val full: Boolean, val toggleFull: () -> Unit)

/**
 * Greep van het schrijfvak: boven het vak (onder elkaar, [vertical]) of op de scheidslijn links ervan (naast elkaar).
 * Tijdens het slepen schuift alleen de greep mee; pas bij loslaten gaat [onRelease] (met hoe ver er is gesleept) naar
 * de nieuwe verdeling. Anders worden alle berichten bij elke beweging opnieuw opgemaakt, en dat schokt.
 */
@Composable
private fun Handle(vertical: Boolean, minOffset: Float, maxOffset: Float, onRelease: (Float) -> Unit) {
    var offset by androidx.compose.runtime.remember { mutableFloatStateOf(0f) }
    var dragging by androidx.compose.runtime.remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    // Het hele vak (HandleGrab) is grijpbaar; alleen de streep in het midden (HandleThickness) is te zien.
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { if (vertical) translationY = offset else translationX = offset }
            .draggable(
                rememberDraggableState { d -> offset = (offset + d).coerceIn(minOffset, maxOffset) },
                if (vertical) Orientation.Vertical else Orientation.Horizontal,
                onDragStarted = { dragging = true },
                onDragStopped = { dragging = false; onRelease(offset); offset = 0f },
            )
            .semantics {
                contentDescription = if (vertical) "Sleep om het schrijfvak groter of kleiner te maken"
                else "Sleep om het schrijfvak breder of smaller te maken"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .then(if (vertical) Modifier.fillMaxWidth().height(HandleThickness) else Modifier.width(HandleThickness).fillMaxHeight())
                .background(if (dragging) cs.surfaceContainerHighest else cs.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.then(if (vertical) Modifier.width(36.dp).height(4.dp) else Modifier.width(4.dp).height(36.dp))
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (dragging) cs.primary else cs.outline),
            )
        }
    }
}

/** Zichtbare dikte van de greep. */
private val HandleThickness = 20.dp
/** Grijpvlak van de greep: ruim voor een vinger, maar zonder de knoppen in de kop van het schrijfvak te bedekken. */
private val HandleGrab = 44.dp

/**
 * Sluiten van een schrijfvak bij het onderwerp: met de terugknop of het kruisje. Staat er tekst, dan eerst vragen
 * (anders ben je die met één veeg kwijt, terwijl je nog in het onderwerp zit).
 */
@Composable
fun rememberComposerCloseGuard(hasText: Boolean, close: () -> Unit): () -> Unit {
    var ask by rememberSaveable { mutableStateOf(false) }
    val tryClose = { if (hasText) ask = true else close() }
    BackHandler(onBack = tryClose)
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("Weggooien wat je hebt geschreven?") },
        confirmButton = { TextButton(onClick = { ask = false; close() }) { Text("Weggooien") } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Verder schrijven") } },
    )
    return tryClose
}
