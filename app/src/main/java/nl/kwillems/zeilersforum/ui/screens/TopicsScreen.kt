package nl.kwillems.zeilersforum.ui.screens

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Attachment
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Badge
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nl.kwillems.zeilersforum.ZfApp
import nl.kwillems.zeilersforum.data.Category
import nl.kwillems.zeilersforum.data.NotLoggedInException
import nl.kwillems.zeilersforum.data.TopicSummary
import nl.kwillems.zeilersforum.ui.components.ErrorPane

data class TopicListState(
    val title: String = "",
    val topics: List<TopicSummary> = emptyList(),
    val subcategories: List<Category> = emptyList(),
    val createUrl: String? = null,
    /** Categorie als gelezen markeren (knop van de site). */
    val markReadUrl: String? = null,
    /** Sessie waarin [markReadUrl] is opgehaald (de beveiligingscode hoort daarbij). */
    val markReadSession: Int? = null,
    val page: Int = 0,
    val totalPages: Int = 1,
    val perPage: Int = 40,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val needsLogin: Boolean = false,
    val error: String? = null,
)

/** Een lijst met onderwerpen die pagina voor pagina geladen wordt (recent, categorie, mijn onderwerpen). */
class TopicListViewModel(
    val app: ZfApp,
    private var baseUrl: String,
    private val needsLogin: Boolean = false,
) : ViewModel() {
    private val _state = MutableStateFlow(TopicListState())
    val state: StateFlow<TopicListState> = _state
    private var job: Job? = null

    init {
        refresh(initial = true)
        // Net gelezen onderwerp: teller meteen weg, zonder de hele lijst opnieuw op te halen.
        viewModelScope.launch {
            app.topicsRead.collect { id ->
                _state.update { st ->
                    if (st.topics.none { it.id == id && it.newCount > 0 }) st
                    else st.copy(topics = st.topics.map { if (it.id == id) it.copy(newCount = 0) else it })
                }
            }
        }
    }

    /** Andere lijst tonen (bijvoorbeeld "Gestart" ↔ "Deelgenomen"). */
    fun switchTo(url: String) {
        if (url == baseUrl) return
        baseUrl = url
        _state.value = TopicListState()
        refresh(initial = true)
    }

    fun refresh(initial: Boolean = false) {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(refreshing = !initial, loading = initial, error = null, needsLogin = false) }
            // Eerst de bewaarde versie tonen (meteen), dan de nieuwe ophalen.
            if (initial && _state.value.topics.isEmpty()) {
                app.forum.cachedTopicList(baseUrl, 1, _state.value.perPage)?.let { p ->
                    _state.update {
                        TopicListState(
                            title = p.title, topics = p.topics, subcategories = p.subcategories, createUrl = p.createUrl, markReadUrl = p.markReadUrl, markReadSession = p.session ?: it.markReadSession,
                            page = p.page, totalPages = p.totalPages, perPage = p.perPage, refreshing = true,
                        )
                    }
                }
            }
            // Is deze lijst al opgehaald (bij het opstarten of bij de tik), dan pakt topicList dat resultaat op.
            runCatching { app.forum.topicList(baseUrl, 1, _state.value.perPage, needsLogin) }
                .onSuccess { p ->
                    _state.update {
                        TopicListState(
                            title = p.title, topics = p.topics, subcategories = p.subcategories, createUrl = p.createUrl, markReadUrl = p.markReadUrl, markReadSession = p.session ?: it.markReadSession,
                            page = p.page, totalPages = p.totalPages, perPage = p.perPage,
                        )
                    }
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _state.update {
                        it.copy(loading = false, refreshing = false, needsLogin = e is NotLoggedInException,
                            error = if (e is NotLoggedInException) null else e.friendly())
                    }
                }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.refreshing || s.page >= s.totalPages || s.page == 0) return
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            runCatching { app.forum.topicList(baseUrl, s.page + 1, s.perPage, needsLogin) }
                .onSuccess { p ->
                    _state.update { st ->
                        val known = st.topics.map { it.id }.toSet()
                        st.copy(topics = st.topics + p.topics.filter { it.id !in known }, page = p.page, totalPages = p.totalPages, loading = false)
                    }
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _state.update { it.copy(loading = false, error = e.friendly()) }
                }
        }
    }
}

fun Throwable.friendly(): String = when (this) {
    is java.net.UnknownHostException -> "Geen internetverbinding"
    is java.net.SocketTimeoutException -> "Zeilersforum.nl reageert niet"
    is NotLoggedInException -> "Je moet ingelogd zijn"
    else -> message?.let {
        // Ruwe databasefout van het forum (een teken dat het niet kan opslaan, meestal een emoji).
        if ("collation" in it.lowercase()) "Het forum kan een teken in je tekst niet opslaan (waarschijnlijk een emoji)" else it
    } ?: "Er ging iets mis"
}

/** De lijst zelf, met verversen door omlaag te trekken en automatisch verder laden. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopicListContent(
    vm: TopicListViewModel,
    onOpenTopic: (TopicSummary) -> Unit,
    onOpenCategory: (Category) -> Unit = {},
    modifier: Modifier = Modifier,
    emptyText: String = "Geen onderwerpen",
    loginPrompt: @Composable () -> Unit = {},
    header: LazyListScope.() -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val hideEnabled = vm.app.settings.settings.collectAsStateWithLifecycle(initialValue = null).value?.hideTopics == true
    val hidden by vm.app.hiddenTopics.items.collectAsStateWithLifecycle()
    val ignored by vm.app.ignoredUsers.items.collectAsStateWithLifecycle()
    val topics = remember(state.topics, hidden, hideEnabled, ignored) {
        val visible = if (!hideEnabled || hidden.isEmpty()) state.topics
        else hidden.mapTo(HashSet()) { it.id }.let { ids -> state.topics.filter { it.id !in ids } }
        // Onderwerpen gestart door leden die je negeert, weglaten.
        if (ignored.isEmpty()) visible
        else nl.kwillems.zeilersforum.data.IgnoredUsers.keys(ignored).let { keys ->
            visible.filter { nl.kwillems.zeilersforum.data.IgnoredUsers.key(it.author) !in keys }
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val hide: (TopicSummary) -> Unit = { topic ->
        vm.app.hiddenTopics.hide(topic.id, topic.title)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar("Thread verborgen", actionLabel = "Ongedaan maken", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.app.hiddenTopics.show(topic.id)
        }
    }
    val listState = rememberLazyListState()
    // Nieuwe onderwerpen bovenaan na verversen (ook na het tonen van de bewaarde versie) in beeld houden.
    nl.kwillems.zeilersforum.ui.components.StickToTop(listState, topics.firstOrNull()?.id, isItem = { (it as? String)?.startsWith("c") != true })
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            // Ruim van tevoren (pagina = 40 onderwerpen).
            last >= listState.layoutInfo.totalItemsCount - 15
        }
    }
    LaunchedEffect(nearEnd, state.topics.size, state.refreshing, state.loading) { if (nearEnd) vm.loadMore() }
    // Lime: onderwerpen als tegels, in rijen naast elkaar.
    val tiles = nl.kwillems.zeilersforum.ui.zf.lime

    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize()) {
        // Tegels: zoveel kolommen als er van minstens 220 dp breed passen (rechtop op de tablet 2, in de breedte 3).
        val columns = if (tiles) ((maxWidth - 24.dp + 8.dp) / 228.dp).toInt().coerceAtLeast(1) else 1
        PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
            when {
                state.needsLogin -> loginPrompt()
                state.topics.isEmpty() && state.subcategories.isEmpty() && state.loading ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.topics.isEmpty() && state.subcategories.isEmpty() && state.error != null ->
                    ErrorPane(state.error!!, onRetry = { vm.refresh(initial = true) })
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                    // Classic: een doorlopende lijst met lijntjes ertussen, zoals op de site. Clean: losse kaarten.
                    verticalArrangement = if (nl.kwillems.zeilersforum.ui.zf.classic) Arrangement.Top else Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    header()
                    if (state.subcategories.isNotEmpty()) {
                        items(state.subcategories, key = { "c" + it.url }) { c -> CategoryCard(c, onClick = { onOpenCategory(c) }) }
                        if (state.topics.isNotEmpty()) item { SectionLabel("Onderwerpen") }
                    }
                    if (tiles) {
                        // Even hoge tegels per rij, zodat je van links naar rechts en dan omlaag leest: van nieuw naar oud.
                        items(topics.chunked(columns), key = { row -> "r" + row.first().id }) { row ->
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).animateItem(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { topic ->
                                    TopicTile(
                                        topic, onClick = { onOpenTopic(topic) },
                                        onHide = if (hideEnabled) { { hide(topic) } } else null,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else items(topics, key = { it.id }) { topic ->
                        TopicCard(
                            topic, onClick = { onOpenTopic(topic) },
                            onHide = if (hideEnabled) { { hide(topic) } } else null,
                            modifier = Modifier.animateItem(),
                        )
                    }
                    if (state.loading) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(28.dp))
                        }
                    }
                    if (!state.loading && topics.isEmpty() && state.subcategories.isEmpty()) item {
                        Text(
                            if (state.topics.isNotEmpty()) "Alle threads hier zijn verborgen" else emptyText,
                            color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
    }
}

/**
 * Lime: een onderwerp als tegel. Met nieuwe berichten zachtlimoen met een groot "+N", anders wit met een
 * dun randje. In een rij worden alle tegels even hoog ([modifier] met fillMaxHeight).
 */
@Composable
private fun TopicTile(topic: TopicSummary, onClick: () -> Unit, onHide: (() -> Unit)?, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val fresh = topic.newCount > 0
    val dark = cs.surface.luminance() < 0.5f
    val bg = if (fresh) (if (dark) Color(0xFF262C12) else Color(0xFFEEF5C6)) else cs.surfaceContainerLowest
    val fg = if (fresh) (if (dark) Color(0xFFE6F7A0) else Color(0xFF2C3410)) else cs.onSurface
    val sub = if (fresh) fg.copy(alpha = 0.75f) else cs.onSurfaceVariant
    androidx.compose.material3.Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = bg, contentColor = fg),
        border = if (fresh) null else androidx.compose.foundation.BorderStroke(0.5.dp, cs.outlineVariant),
    ) {
        Column(Modifier.fillMaxSize().heightIn(min = 112.dp).padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    topic.category, style = MaterialTheme.typography.labelSmall, color = sub,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(
                    shortAgo(topic.lastPostAgo.ifBlank { topic.lastPostAt }), style = MaterialTheme.typography.labelSmall, color = sub,
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp),
                )
                if (topic.sticky) StickyBadge()
            }
            if (fresh) Text(
                "+${topic.newCount}",
                style = androidx.compose.ui.text.TextStyle(
                    fontSize = 28.sp, lineHeight = 30.sp,
                    fontWeight = FontWeight.Medium, letterSpacing = (-1.5).sp,
                ),
                color = fg,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                topic.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.sp, lineHeight = 19.sp, letterSpacing = (-0.2).sp,
                ),
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, end = 6.dp),
            )
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ChatBubbleOutline, "Reacties", tint = sub, modifier = Modifier.size(12.dp))
                Text(
                    topic.repliesText.ifBlank { topic.replies.toString() }, style = MaterialTheme.typography.labelSmall, color = sub,
                    modifier = Modifier.padding(start = 3.dp, end = 10.dp),
                )
                if (topic.hasAttachment) Icon(Icons.Filled.Attachment, "Bijlage", tint = sub, modifier = Modifier.size(13.dp))
                Spacer(Modifier.weight(1f))
                if (onHide != null) IconButton(onClick = onHide, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.VisibilityOff, "Thread verbergen", tint = sub, modifier = Modifier.size(16.dp))
                } else Spacer(Modifier.height(28.dp))
            }
        }
    }
}

/**
 * Kopje in een grijze balk, zoals de tabbladen van de site ("Recente discussies"). [first]: bovenaan de lijst,
 * dan zonder extra ruimte erboven (de lijst heeft zelf al een klein beetje).
 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, first: Boolean = false) {
    // Lime: vet kopje in de tekstkleur.
    if (nl.kwillems.zeilersforum.ui.zf.lime) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = modifier.padding(start = 6.dp, top = if (first) 0.dp else 12.dp, bottom = 2.dp),
        )
        return
    }
    // Clean: gewone blauwe tekst, zoals tot en met 3.0.16.
    if (!nl.kwillems.zeilersforum.ui.zf.classic) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = modifier.padding(start = 4.dp, top = if (first) 0.dp else 8.dp, bottom = 4.dp),
        )
        return
    }
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = nl.kwillems.zeilersforum.ui.zf.onTab,
        modifier = modifier
            .padding(top = if (first) 0.dp else 8.dp)
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
            .background(nl.kwillems.zeilersforum.ui.zf.tab)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/**
 * Een onderwerp als regel in de lijst, zoals op de site: links groot het aantal reacties, rechts de titel in
 * forumblauw met categorie en laatste bericht. Vastgezette onderwerpen lichtgeel.
 */
@Composable
fun TopicCard(topic: TopicSummary, onClick: () -> Unit, modifier: Modifier = Modifier, onHide: (() -> Unit)? = null) {
    val zf = nl.kwillems.zeilersforum.ui.zf
    if (zf.lime) return LimeTopicCard(topic, onClick, modifier, onHide)
    if (!zf.classic) return CleanTopicCard(topic, onClick, modifier, onHide)
    Column(
        modifier
            .fillMaxWidth()
            .background(if (topic.sticky) zf.sticky else MaterialTheme.colorScheme.surfaceContainerLowest)
            .clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)) {
            Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // Zoals de site het toont, ook afgekort ("10.1K"); lange getallen iets kleiner zodat ze passen.
                val replies = topic.repliesText.ifBlank { topic.replies.toString() }
                Text(
                    replies,
                    style = if (replies.length > 4) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                    color = zf.count, maxLines = 1,
                )
                Text(if (topic.replies == 1) "reactie" else "reacties", style = MaterialTheme.typography.labelSmall, color = zf.count)
                // Vastgezet: een speldje onder het aantal reacties, in het gele vak.
                if (topic.sticky) Icon(Icons.Filled.PushPin, "Vastgezet", tint = zf.count, modifier = Modifier.padding(top = 4.dp).size(15.dp))
            }
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                // Titel met rechts "N nieuw", paperclip en verbergen op één regel.
                Row {
                    Text(
                        topic.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = zf.title,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
                        if (topic.newCount > 0) {
                            Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                                Text("${topic.newCount} nieuw")
                            }
                        }
                        if (topic.hasAttachment) Icon(
                            Icons.Filled.Attachment, "Bijlage", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 6.dp).size(16.dp),
                        )
                        if (onHide != null) {
                            // Klein houden: de regel zelf blijft het tikdoel om het onderwerp te openen.
                            IconButton(onClick = onHide, modifier = Modifier.padding(start = 2.dp).size(28.dp)) {
                                Icon(
                                    Icons.Outlined.VisibilityOff, "Thread verbergen",
                                    tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                // Categorie, met rechts klein het aantal keer bekeken (direct onder de pictogrammen).
                val views = topic.viewsText.ifBlank { if (topic.views > 0) topic.views.toString() else "" }
                if (topic.category.isNotBlank() || views.isNotEmpty()) Row(Modifier.padding(top = 2.dp)) {
                    Text(
                        topic.category,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (views.isNotEmpty()) Text(
                        "$views bekeken",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Text(
                    buildString {
                        append("Laatste bericht")
                        if (topic.lastPostBy.isNotBlank()) append(" door ").append(topic.lastPostBy)
                        append(" · ").append(topic.lastPostAgo.ifBlank { topic.lastPostAt })
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * Stijl "Lime": kaart met grote ronde hoeken; bovenaan de categorie met rechts de
 * tijd, dan de titel groot, onderaan wie het laatst schreef met rechts reacties, bekeken en "+N" in limoengeel.
 */
@Composable
private fun LimeTopicCard(topic: TopicSummary, onClick: () -> Unit, modifier: Modifier, onHide: (() -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    androidx.compose.material3.Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cs.surfaceContainerLowest),
        border = androidx.compose.foundation.BorderStroke(0.5.dp, cs.outlineVariant),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 13.dp, bottom = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    topic.category,
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (topic.hasAttachment) Icon(Icons.Filled.Attachment, "Bijlage", tint = cs.onSurfaceVariant, modifier = Modifier.padding(start = 5.dp).size(14.dp))
              }
                Text(shortAgo(topic.lastPostAgo.ifBlank { topic.lastPostAt }), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                if (topic.sticky) StickyBadge(Modifier.padding(start = 6.dp))
            }
            Text(
                topic.title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp),
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    topic.lastPostBy,
                    style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Icon(Icons.Outlined.ChatBubbleOutline, "Reacties", tint = cs.onSurfaceVariant, modifier = Modifier.size(13.dp))
                Text(
                    topic.repliesText.ifBlank { topic.replies.toString() },
                    style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(start = 3.dp, end = 10.dp),
                )
                val views = topic.viewsText.ifBlank { if (topic.views > 0) topic.views.toString() else "" }
                if (views.isNotEmpty()) {
                    Icon(Icons.Outlined.BarChart, "Bekeken", tint = cs.onSurfaceVariant, modifier = Modifier.size(13.dp))
                    Text(views, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 3.dp, end = 8.dp))
                }
                if (topic.newCount > 0) Text(
                    "+${topic.newCount}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = nl.kwillems.zeilersforum.ui.OnVolt,
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(nl.kwillems.zeilersforum.ui.Volt)
                        .padding(horizontal = 9.dp, vertical = 2.dp),
                )
                if (onHide != null) IconButton(onClick = onHide, modifier = Modifier.padding(start = 2.dp).size(28.dp)) {
                    Icon(Icons.Outlined.VisibilityOff, "Thread verbergen", tint = cs.outline, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

/** Korte tijd voor rechtsboven: "23 minuten geleden" → "23 min", "1 uur 29 minuten geleden" → "1 u". */
private fun shortAgo(ago: String): String {
    val m = Regex("""^(\d+)\s+(\w+)""").find(ago.trim()) ?: return ago
    val (n, unit) = m.destructured
    val u = when {
        unit.startsWith("minu") -> "min"
        unit.startsWith("uur") || unit.startsWith("uren") -> "u"
        unit.startsWith("dag") -> "d"
        unit.startsWith("wee") -> "w"
        unit.startsWith("maand") -> "mnd"
        unit.startsWith("jaar") -> "j"
        unit.startsWith("sec") -> "s"
        else -> return ago
    }
    return "$n $u"
}

/**
 * Stijl "Clean" (zoals tot en met 3.0.16): een losse kaart met bovenaan de categorie in blauw, rechts
 * "N nieuw", paperclip en het aantal reacties; daaronder de titel en het laatste bericht.
 */
@Composable
private fun CleanTopicCard(topic: TopicSummary, onClick: () -> Unit, modifier: Modifier, onHide: (() -> Unit)?) {
    ElevatedCard(modifier = modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    topic.category,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (topic.newCount > 0) {
                    Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                        Text("${topic.newCount} nieuw")
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (topic.hasAttachment) {
                    Icon(Icons.Filled.Attachment, "Bijlage", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                }
                // Vastgezet: een labeltje met een speldje in het accent, naast dat met het aantal reacties.
                if (topic.sticky) {
                    Badge(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.primary) {
                        Icon(Icons.Filled.PushPin, "Vastgezet", Modifier.size(12.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Badge(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(topic.repliesText.ifBlank { topic.replies.toString() })
                }
                if (onHide != null) {
                    // Klein houden: de kaart zelf blijft het tikdoel om het onderwerp te openen.
                    IconButton(onClick = onHide, modifier = Modifier.padding(start = 4.dp).size(28.dp)) {
                        Icon(
                            Icons.Outlined.VisibilityOff, "Thread verbergen",
                            tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Text(
                topic.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            // Laatste bericht, met rechts klein het aantal keer bekeken.
            val views = topic.viewsText.ifBlank { if (topic.views > 0) topic.views.toString() else "" }
            Row(Modifier.padding(top = 6.dp)) {
                Text(
                    buildString {
                        append("Laatste bericht")
                        if (topic.lastPostBy.isNotBlank()) append(" door ").append(topic.lastPostBy)
                        append(" · ").append(topic.lastPostAgo.ifBlank { topic.lastPostAt })
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (views.isNotEmpty()) Text(
                    "$views bekeken",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
fun CategoryCard(c: Category, onClick: () -> Unit) {
    // Al ophalen zodra je de categorie aanraakt, niet pas bij loslaten (scheelt 0,1-0,3 s). Voor een lijst mag
    // dat: die markeert niets als gelezen. In een lijst die scrolt, telt een aanraking pas als je niet gaat vegen.
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as nl.kwillems.zeilersforum.ZfApp
    val interactions = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    LaunchedEffect(interactions, c.url) {
        interactions.interactions.collect { if (it is androidx.compose.foundation.interaction.PressInteraction.Press) app.prefetchCategory(c.url) }
    }
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), interactionSource = interactions) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            leadingContent = { Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary) },
            headlineContent = { Text(c.name, style = MaterialTheme.typography.titleMedium) },
            supportingContent = {
                Column {
                    if (c.description.isNotBlank()) Text(c.description, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val stats = listOfNotNull(
                        c.topics.takeIf { it.isNotBlank() }?.let { "$it onderwerpen" },
                        c.lastAgo.takeIf { it.isNotBlank() }?.let { "laatste $it" },
                    ).joinToString(" · ")
                    if (stats.isNotBlank()) Text(stats, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                    if (c.children.isNotEmpty()) Text(
                        "Met: " + c.children.joinToString { it.first },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        )
    }
}

/**
 * Lime: een vastgezet onderwerp krijgt rechtsboven een limoengeel speldje op een zwart rondje (in het donker
 * andersom), net als het logo. Het valt op op een witte en op een gele tegel.
 */
@Composable
private fun StickyBadge(modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Box(
        modifier.size(22.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (dark) nl.kwillems.zeilersforum.ui.Volt else nl.kwillems.zeilersforum.ui.OnVolt),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.PushPin, "Vastgezet",
            tint = if (dark) nl.kwillems.zeilersforum.ui.OnVolt else nl.kwillems.zeilersforum.ui.Volt,
            modifier = Modifier.size(13.dp),
        )
    }
}
