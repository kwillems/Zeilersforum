package nl.kwillems.zeilersforum.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil3.compose.SubcomposeAsyncImage
import nl.kwillems.zeilersforum.data.Block

/** Toont de inhoud van een bericht: tekst, foto's, citaten en video's. */
@Composable
fun PostContent(
    blocks: List<Block>,
    loadImages: Boolean,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Leden die je negeert (kleine letters): hun citaten worden ingeklapt. */
    ignoredAuthors: Set<String> = emptySet(),
    /**
     * Alleen plaatjes van het forum zelf vanzelf laden; andere pas na een tik (privéberichten, veiligheidscheck
     * 13 december 2026, V-01: anders ziet de server van de afzender wanneer en vanaf welk adres je het bericht opent).
     */
    onlyForumImagesAuto: Boolean = false,
) {
    // Tekst selecteren met lang indrukken, zoals op iPhone en iPad; links en foto's blijven gewoon tikbaar.
    androidx.compose.foundation.text.selection.SelectionContainer(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is Block.Text -> HtmlText(block.html)
                    is Block.Image -> PostImage(
                        block.src,
                        loadImages && (!onlyForumImagesAuto || nl.kwillems.zeilersforum.data.ForumUrls.isForum(block.src)),
                        onClick = { onImageClick(block.src) },
                    )
                    is Block.Quote -> QuoteBox(block, loadImages, onImageClick, ignoredAuthors, onlyForumImagesAuto)
                    is Block.Spoiler -> SpoilerBox(block, loadImages, onImageClick, ignoredAuthors, onlyForumImagesAuto)
                    is Block.Video -> VideoCard(block.url)
                    is Block.Table -> TableBox(block)
                }
            }
        }
    }
}

@Composable
fun HtmlText(html: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Links in de accentkleur, behalve in Lime licht: daar is het accent inktzwart, net als de tekst.
    // Dan blauw (zoals op iPhone en iPad); in Lime donker is het accent limoengeel en valt het wel op.
    val primary = MaterialTheme.colorScheme.primary
    val lightBackground = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val linkColor = if (nl.kwillems.zeilersforum.ui.zf.lime && lightBackground) androidx.compose.ui.graphics.Color(0xFF1F5FA8) else primary
    val text = remember(html, linkColor, ctx) {
        AnnotatedString.fromHtml(
            html,
            linkStyles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
            // Alleen https, http en mailto openen; andere soorten links in een bericht niet.
            linkInteractionListener = { link ->
                (link as? androidx.compose.ui.text.LinkAnnotation.Url)?.let { nl.kwillems.zeilersforum.ui.ForumLinks.open(ctx, it.url) }
            },
        )
    }
    Text(
        text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp), modifier = modifier,
        maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    )
}

/**
 * Tabel met randen. Bij weinig kolommen even breed over de hele breedte; bij veel kolommen
 * vaste kolombreedtes en zijwaarts scrollen. Cellen bevatten alleen tekst, dus
 * IntrinsicSize.Min (gelijke rijhoogte) is hier veilig.
 */
@Composable
private fun TableBox(table: Block.Table) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val headBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val columns = table.rows.first().size
    // Kopregel: th-cellen, of anders een eerste rij die geheel vetgedrukt is.
    val firstIsHeader = table.rows.size > 1 && table.rows.first().all {
        it.header || it.html.isBlank() || Regex("^\\s*<(b|strong)>.*</(b|strong)>\\s*$", RegexOption.DOT_MATCHES_ALL).matches(it.html)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minCell = 120.dp
        val scroll = maxWidth < minCell * columns
        Column(
            Modifier
                .then(if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth())
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, line, RoundedCornerShape(8.dp)),
        ) {
            table.rows.forEachIndexed { r, row ->
                if (r > 0) HorizontalDivider(color = line, modifier = if (scroll) Modifier.width(minCell * columns) else Modifier)
                val head = r == 0 && firstIsHeader
                Row(
                    Modifier
                        .then(if (scroll) Modifier else Modifier.fillMaxWidth())
                        .height(IntrinsicSize.Min)
                        .then(if (head) Modifier.background(headBg) else Modifier),
                ) {
                    row.forEachIndexed { c, cell ->
                        if (c > 0) VerticalDivider(color = line)
                        val cellMod = if (scroll) Modifier.width(minCell) else Modifier.weight(1f)
                        Box(cellMod.fillMaxHeight().padding(horizontal = 8.dp, vertical = 6.dp)) {
                            if (cell.html.isNotBlank()) {
                                HtmlText(if (cell.header || head) "<b>${cell.html}</b>" else cell.html)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuoteBox(quote: Block.Quote, loadImages: Boolean, onImageClick: (String) -> Unit, ignoredAuthors: Set<String>, onlyForumImagesAuto: Boolean) {
    // De streep links wordt getekend in plaats van gemeten: IntrinsicSize kan niet met foto's
    // (SubcomposeAsyncImage) in het citaat en liet de app dan crashen.
    val bar = MaterialTheme.colorScheme.primary
    val author = quote.author
    // Citaat van iemand die je negeert: ingeklapt, met een knop om het toch te lezen.
    var reveal by rememberSaveable(quote.hashCode()) { mutableStateOf(false) }
    val hidden = author != null && !reveal && nl.kwillems.zeilersforum.data.IgnoredUsers.key(author) in ignoredAuthors
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .drawBehind { drawRect(bar, size = Size(4.dp.toPx(), size.height)) },
    ) {
        if (hidden) Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Citaat van $author verborgen",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { reveal = true }) { Text("Tonen") }
        } else Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 12.dp, bottom = 12.dp)) {
            if (author != null) Text(
                "$author schreef:",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            PostContent(quote.blocks, loadImages, onImageClick, ignoredAuthors = ignoredAuthors, onlyForumImagesAuto = onlyForumImagesAuto)
        }
    }
}

/** Spoiler: een balk met de titel; de inhoud pas na een tik, net als op de site. */
@Composable
private fun SpoilerBox(spoiler: Block.Spoiler, loadImages: Boolean, onImageClick: (String) -> Unit, ignoredAuthors: Set<String>, onlyForumImagesAuto: Boolean) {
    var open by rememberSaveable(spoiler.hashCode()) { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp)),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (open) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, null,
                tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp),
            )
            Text(
                spoiler.title ?: "Spoiler",
                style = MaterialTheme.typography.titleSmall, color = cs.onSurface,
                modifier = Modifier.padding(start = 10.dp).weight(1f),
            )
            TextButton(onClick = { open = !open }) { Text(if (open) "Verbergen" else "Tonen") }
        }
        if (open) PostContent(
            spoiler.blocks, loadImages, onImageClick,
            Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), ignoredAuthors, onlyForumImagesAuto,
        )
    }
}

@Composable
fun PostImage(src: String, loadImages: Boolean, onClick: () -> Unit) {
    // Bij "niet automatisch laden": eerst een knop; een tik laadt de foto hier in het bericht.
    var revealed by rememberSaveable(src) { mutableStateOf(false) }
    if (!loadImages && !revealed) {
        ShowPhotoButton(src, onClick = { revealed = true })
        return
    }
    SubcomposeAsyncImage(
        model = src,
        contentDescription = "Foto",
        contentScale = ContentScale.FillWidth,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 720.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        loading = {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 160.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Image, null, tint = MaterialTheme.colorScheme.outline) }
        },
        error = {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.BrokenImage, null, tint = MaterialTheme.colorScheme.outline)
                    Text(
                        "Foto niet beschikbaar",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        },
    )
}

/** Knop "Foto bekijken", met de naam van de site als de foto van elders komt. */
@Composable
fun ShowPhotoButton(src: String, onClick: () -> Unit, label: String = "Foto bekijken") {
    val host = remember(src) { runCatching { src.toUri().host }.getOrNull()?.removePrefix("www.") }
    OutlinedCard(onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Image, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 12.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                if (host != null && host != "zeilersforum.nl") Text(
                    host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun VideoCard(url: String) {
    val ctx = LocalContext.current
    OutlinedCard(onClick = { nl.kwillems.zeilersforum.ui.ForumLinks.open(ctx, url) }, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.PlayCircle, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(32.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text("Video bekijken", style = MaterialTheme.typography.titleSmall)
                Text(url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
fun ErrorPane(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.errorContainer) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
                Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) {
                    Icon(Icons.Filled.Refresh, null)
                    Text("Opnieuw", Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}
