package nl.kwillems.zeilersforum.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import nl.kwillems.zeilersforum.data.Block
import nl.kwillems.zeilersforum.data.Post
import nl.kwillems.zeilersforum.data.PostOrder
import nl.kwillems.zeilersforum.data.Settings
import nl.kwillems.zeilersforum.ui.components.ErrorPane
import nl.kwillems.zeilersforum.ui.components.PostContent
import nl.kwillems.zeilersforum.ui.components.ReadersCard
import nl.kwillems.zeilersforum.ui.components.ShowPhotoButton
import nl.kwillems.zeilersforum.ui.components.autoLoadImages
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopicScreen(
    vm: TopicViewModel,
    refreshRequest: StateFlow<Boolean>,
    onRefreshHandled: () -> Unit,
    onBack: () -> Unit,
    onOpenImages: (List<String>, Int) -> Unit,
    onReply: (replyUrl: String, title: String, quote: String?) -> Unit,
    onEdit: (editUrl: String, title: String) -> Unit,
    onLogin: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onOpenCategory: (url: String, name: String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle(initialValue = Settings())
    val refresh by refreshRequest.collectAsStateWithLifecycle()
    val autoLoad = autoLoadImages(settings.imageMode)
    val ctx = LocalContext.current
    val unmetered = nl.kwillems.zeilersforum.ui.components.rememberUnmeteredConnection()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    /** Houdt de lijst na "Naar het einde" even onderaan; stopt bij een andere sprong (zoals naar het begin). */
    val stayAtEndJob = remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var menu by remember { mutableStateOf(false) }
    var pagePicker by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        if (refresh) {
            onRefreshHandled()
            // Na reageren of bewerken staat de nieuwe pagina al klaar; anders (bijv. na inloggen) verversen.
            if (!vm.showPosted()) {
                vm.refresh()
                if (state.order == PostOrder.NEWEST_FIRST) listState.scrollToItem(0)
            }
        }
    }
    // Foto's van de komende berichten alvast ophalen, zodat ze klaarstaan als je erbij komt (geen grijze
    // vlakken bij doorscrollen). Alleen als foto's automatisch mogen laden; op mobiele data minder ver vooruit.
    // Ze gaan alleen naar de cache op het toestel (niet in het geheugen); bij verlaten van het onderwerp stopt het.
    val imageLoader = remember(ctx) { coil3.SingletonImageLoader.get(ctx) }
    val prefetchedImages = remember { mutableSetOf<String>() }
    val imageJobs = remember { mutableListOf<coil3.request.Disposable>() }
    DisposableEffect(Unit) { onDispose { imageJobs.forEach { it.dispose() } } }
    LaunchedEffect(listState, autoLoad, unmetered) {
        if (!autoLoad) return@LaunchedEffect
        val ahead = if (unmetered) 5 else 2
        // Beide kanten op: onder het laatste bericht in beeld en boven het eerste (bij omhoog scrollen).
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
                .mapNotNull { (it.key as? String)?.takeIf { k -> k != "readers" && k != "earlier" } }
            Triple(visible.firstOrNull(), visible.lastOrNull(), state.posts.size)
        }.distinctUntilChanged().collect { (firstPost, lastPost, _) ->
            val posts = state.posts
            val i = posts.indexOfFirst { it.id == lastPost }.takeIf { it >= 0 } ?: return@collect
            val j = posts.indexOfFirst { it.id == firstPost }.takeIf { it >= 0 } ?: i
            (posts.drop(i + 1).take(ahead) + posts.subList(maxOf(0, j - ahead), j).asReversed())
                .flatMap { p -> inlineImages(p.blocks) + p.attachments.filter { it.isImage }.map { it.url } }
                .filter { prefetchedImages.add(it) }
                .forEach { url ->
                    imageJobs.removeAll { it.isDisposed }
                    imageJobs += imageLoader.enqueue(
                        coil3.request.ImageRequest.Builder(ctx)
                            .data(url)
                            .size(64, 64) // alleen even klein uitpakken; het gaat om het bestand in de cache
                            .memoryCachePolicy(coil3.request.CachePolicy.DISABLED)
                            .build(),
                    )
                }
        }
    }
    // Naar een bericht scrollen (opgeslagen leespositie, link met #bericht of na "Naar pagina").
    LaunchedEffect(state.scrollTo, state.posts) {
        val target = state.scrollTo ?: return@LaunchedEffect
        if (state.posts.isEmpty()) return@LaunchedEffect
        val offset = if (state.readers.isNotEmpty() && !state.hasEarlier) 1 else 0
        if (target != TopicState.SCROLL_END) stayAtEndJob.value?.cancel()
        if (target == TopicState.SCROLL_TOP) {
            listState.scrollToItem(0)
            // Ook de kop (titel, aantal pagina's, "Leest mee") weer uitklappen: echt bovenaan.
            scroll.state.heightOffset = 0f
        }
        // Voorbij het laatste item: de lijst stopt vanzelf bij het einde. Foto's die daarna nog binnenkomen,
        // maken berichten hoger; daarom nog even onderaan blijven, tot je zelf scrolt.
        else if (target == TopicState.SCROLL_END) {
            listState.scrollToItem(offset + state.posts.size + 1)
            stayAtEndJob.value?.cancel()
            stayAtEndJob.value = scope.launch { stayAtEnd(listState) }
        }
        // Is het het eerste bericht van de lijst, dan helemaal bovenaan (met "Leest mee" erboven in beeld).
        else state.posts.indexOfFirst { it.id == target }.takeIf { it >= 0 }?.let { listState.scrollToItem(if (it == 0) 0 else offset + it) }
        vm.clearScroll()
    }
    LaunchedEffect(state.resumed) {
        if (state.resumed) {
            vm.clearResumed()
            // In een eigen coroutine: het wissen van de vlag start dit effect opnieuw, de melding moet blijven.
            scope.launch {
                val r = snackbar.showSnackbar(
                    "Verder waar je was gebleven",
                    actionLabel = if (state.order == PostOrder.NEWEST_FIRST) "Naar het nieuwste" else "Naar het begin",
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
                if (r == SnackbarResult.ActionPerformed) vm.toBeginning()
            }
        }
    }
    // Het bericht bovenaan het scherm onthouden (na even stilstaan, niet bij elke pixel).
    LaunchedEffect(listState) {
        snapshotFlow {
            // Het bovenste bericht in beeld; is daarvan al meer dan de helft voorbij, dan het volgende.
            val info = listState.layoutInfo.visibleItemsInfo
            val first = info.firstOrNull { it.index == listState.firstVisibleItemIndex }
            val pick = if (first != null && listState.firstVisibleItemScrollOffset > first.size / 2)
                info.firstOrNull { it.index == first.index + 1 } ?: first else first
            fun isPost(k: Any?) = (k as? String)?.let { it != "readers" && it != "earlier" } == true
            // Staat de knop "Eerdere berichten" of "Wie leest er mee?" bovenaan, dan het eerste bericht daaronder.
            (if (isPost(pick?.key)) pick else info.firstOrNull { isPost(it.key) })?.key as String?
        }.distinctUntilChanged().collectLatest { id ->
            if (id != null) {
                vm.setTopPost(id)
                delay(800)
                vm.rememberPosition(id)
            }
        }
    }
    LaunchedEffect(state.notice) {
        state.notice?.let { snackbar.showSnackbar(it); vm.clearNotice() }
    }
    LaunchedEffect(state.error, state.posts.isEmpty()) {
        val err = state.error
        if (err != null && state.posts.isNotEmpty()) {
            snackbar.showSnackbar(err)
            vm.clearError()
        }
    }

    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            // Ruim van tevoren (pagina = 25 berichten), zodat je bij doorscrollen niet hoeft te wachten.
            last >= listState.layoutInfo.totalItemsCount - 10
        }
    }
    LaunchedEffect(nearEnd, state.posts.size, state.refreshing, state.loading) { if (nearEnd) vm.loadMore() }
    // Omhoog net zo: vlak voor het eerste geladen bericht de pagina daarvoor erbij. De lijst houdt het bericht
    // waar je bent vast (op sleutel), dus de nieuwe berichten komen erboven zonder dat je verspringt.
    // Net zo ruim van tevoren als omlaag (10 berichten), zodat je bij vlot scrollen niet hoeft te wachten.
    val nearTop by remember { derivedStateOf { listState.firstVisibleItemIndex < 10 } }
    LaunchedEffect(nearTop, state.hasEarlier, state.posts.size, state.loading, state.scrollTo) {
        if (nearTop && state.hasEarlier && !state.loading && state.scrollTo == null && state.posts.isNotEmpty()) vm.loadPrevious()
    }

    val scrolledDown by remember { derivedStateOf { listState.firstVisibleItemIndex > 4 } }
    // Knop naar het begin: als je ver gescrold bent, of als het begin van het onderwerp nog niet geladen is.
    val showTop by remember { derivedStateOf { scrolledDown || state.hasEarlier } }
    // Knop naar het einde: zolang je daar nog niet bent (of het einde nog niet geladen is).
    val showEnd by remember { derivedStateOf { state.nextPage != null || listState.canScrollForward } }
    // Nieuw → oud: nieuwere berichten die er bij verversen bovenaan bij komen, in beeld houden.
    nl.kwillems.zeilersforum.ui.components.StickToTop(
        listState, state.posts.firstOrNull()?.id,
        enabled = state.order == PostOrder.NEWEST_FIRST && state.scrollTo == null && !state.loadingPrevious && !state.grewAbove,
        isItem = { it != "readers" && it != "earlier" },
    )

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeTopAppBar(
                title = {
                    val collapsed = scroll.state.collapsedFraction > 0.5f
                    Column {
                        if (!collapsed) {
                            Text("Zeilersforum", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            if (state.forumName.isNotBlank()) Text(
                                state.forumName,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = state.forumUrl?.let { u ->
                                    Modifier.clickable(role = Role.Button) { onOpenCategory(u, state.forumName) }
                                } ?: Modifier,
                            )
                        }
                        Text(
                            state.title,
                            style = if (collapsed) LocalTextStyle.current else MaterialTheme.typography.titleLarge,
                            maxLines = if (collapsed) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.totalPages > 1 && !collapsed) Text(
                            "${state.totalPages} pagina's · ${if (state.order == PostOrder.NEWEST_FIRST) "nieuwste eerst" else "oudste eerst"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                expandedHeight = 184.dp,
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Terug") } },
                actions = {
                    IconButton(onClick = vm::toggleOrder) {
                        Icon(Icons.Filled.SwapVert, if (state.order == PostOrder.NEWEST_FIRST) "Oudste eerst tonen" else "Nieuwste eerst tonen")
                    }
                    if (state.totalPages > 1) IconButton(onClick = { pagePicker = true }) { Icon(Icons.Filled.ViewList, "Naar pagina") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Meer") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Openen in browser") },
                                leadingIcon = { Icon(Icons.Filled.OpenInBrowser, null) },
                                onClick = { menu = false; ctx.startActivity(Intent(Intent.ACTION_VIEW, vm.webUrl.toUri())) },
                            )
                            DropdownMenuItem(
                                text = { Text("Delen") },
                                leadingIcon = { Icon(Icons.Filled.Share, null) },
                                onClick = {
                                    menu = false
                                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                        .putExtra(Intent.EXTRA_SUBJECT, state.title)
                                        .putExtra(Intent.EXTRA_TEXT, "${state.title}\n${vm.webUrl}")
                                    ctx.startActivity(Intent.createChooser(send, "Delen"))
                                },
                            )
                        }
                    }
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            val reply = state.replyUrl
            when {
                state.loggedIn && reply != null -> ExtendedFloatingActionButton(
                    onClick = { onReply(reply, state.title, null) },
                    icon = { Icon(Icons.AutoMirrored.Filled.Reply, null) },
                    text = { Text("Reageren") },
                    expanded = !scrolledDown,
                )
                !state.loggedIn && !state.loading -> ExtendedFloatingActionButton(
                    onClick = onLogin,
                    icon = { Icon(Icons.Filled.Login, null) },
                    text = { Text("Inloggen om te reageren") },
                    expanded = !scrolledDown,
                )
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = vm::refresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                state.loading && state.posts.isEmpty() ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.posts.isEmpty() && state.error != null ->
                    ErrorPane(state.error!!, onRetry = { vm.load(initial = true) })
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // "Wie leest er mee?" hoort bovenaan het onderwerp; pas tonen als de eerste pagina er is.
                    if (state.readers.isNotEmpty() && !state.hasEarlier) item(key = "readers") {
                        ReadersCard(state.readers, Modifier.widthIn(max = 960.dp).fillMaxWidth())
                    }
                    items(state.posts, key = { it.id.ifBlank { it.hashCode().toString() } }) { post ->
                        PostCard(
                            post = post,
                            loadImages = autoLoad,
                            canQuote = state.loggedIn && state.replyUrl != null,
                            onQuote = {
                                val quote = "[quote=\"${post.author}\" post=${post.id}]${post.plainText}[/quote]\n"
                                onReply(state.replyUrl!!, state.title, quote)
                            },
                            onEdit = post.editUrl?.let { url -> { onEdit(url, state.title) } },
                            onDelete = post.deleteUrl?.let { { vm.deletePost(post) } },
                            deleting = state.deleting == post.id,
                            onOpenImages = onOpenImages,
                            modifier = Modifier.widthIn(max = 960.dp).fillMaxWidth(),
                        )
                    }
                    if (state.loadingMore) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(28.dp))
                        }
                    }
                    if (state.nextPage == null && state.posts.isNotEmpty()) item {
                        Text(
                            if (state.order == PostOrder.NEWEST_FIRST) "Begin van het onderwerp" else "Einde van het onderwerp",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
            // Eerdere pagina wordt geladen: rondje bovenaan, over de lijst heen (geen item in de lijst, zodat
            // de lijst het bericht waar je bent vasthoudt).
            if (state.loadingPrevious) Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                tonalElevation = 3.dp,
                shadowElevation = 3.dp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            ) { CircularProgressIndicator(Modifier.padding(8.dp).size(24.dp), strokeWidth = 3.dp) }
            if (!state.loading && state.posts.isNotEmpty() && (showTop || showEnd)) Column(
                Modifier.align(Alignment.BottomStart).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showTop) FilledTonalIconButton(
                    onClick = {
                        stayAtEndJob.value?.cancel()
                        if (!state.hasEarlier) scope.launch {
                            // Het begin is al geladen: erheen scrollen (bij een lange weg in één keer), en de kop weer uitklappen.
                            if (listState.firstVisibleItemIndex > 30) listState.scrollToItem(0) else listState.animateScrollToItem(0)
                            scroll.state.heightOffset = 0f
                        } else vm.toBeginning()
                    },
                ) { Icon(Icons.Filled.KeyboardArrowUp, "Naar het begin") }
                if (showEnd) FilledTonalIconButton(
                    onClick = {
                        if (state.nextPage == null) scope.launch {
                            // Het einde is al geladen: erheen scrollen (bij een lange weg in één keer).
                            val last = listState.layoutInfo.totalItemsCount - 1
                            if (last - listState.firstVisibleItemIndex > 30) listState.scrollToItem(last)
                            else listState.animateScrollToItem(last)
                        } else vm.toEnd()
                    },
                ) { Icon(Icons.Filled.KeyboardArrowDown, "Naar het einde") }
            }
        }
    }

    if (pagePicker) {
        AlertDialog(
            onDismissRequest = { pagePicker = false },
            title = { Text("Naar pagina") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items((1..state.totalPages).toList()) { p ->
                        Text(
                            "Pagina $p" + if (p in state.loadedPages) "  ✓" else "",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { pagePicker = false; vm.goToPage(p) }
                                .padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pagePicker = false }) { Text("Sluiten") } },
        )
    }
}

@Composable
private fun PostCard(
    post: Post,
    loadImages: Boolean,
    canQuote: Boolean,
    onQuote: () -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    deleting: Boolean,
    onOpenImages: (List<String>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Bericht verwijderen?") },
            text = { Text("Je bericht wordt van het forum gehaald. Dit kun je niet ongedaan maken.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Verwijderen", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuleren") } },
        )
    }
    val inline = remember(post) { inlineImages(post.blocks) }
    val images = remember(post) { (inline + post.attachments.filter { it.isImage }.map { it.url }).distinct() }
    val extra = remember(post) { post.attachments.filter { it.url !in inline } }
    val ctx = LocalContext.current

    ElevatedCard(modifier) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    if (post.avatar != null) {
                        AsyncImage(
                            model = post.avatar, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        )
                    } else {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                    }
                    if (post.online) Box(
                        Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface).padding(2.dp).clip(CircleShape)
                            .background(androidx.compose.ui.graphics.Color(0xFF2E7D32)),
                    )
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(post.author, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOf(post.date, post.dateAgo).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("#${post.id}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
            Spacer(Modifier.size(12.dp))
            PostContent(
                blocks = post.blocks,
                loadImages = loadImages,
                onImageClick = { src -> onOpenImages(images, images.indexOf(src).coerceAtLeast(0)) },
            )
            if (extra.isNotEmpty()) {
                Text(
                    "Bijlagen", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                )
                val imageAttachments = extra.count { it.isImage }
                var showAttachments by rememberSaveable(post.id) { mutableStateOf(false) }
                if (!loadImages && !showAttachments && imageAttachments > 0) {
                    ShowPhotoButton(
                        src = extra.first { it.isImage }.url,
                        onClick = { showAttachments = true },
                        label = if (imageAttachments == 1) "Bijlage bekijken" else "$imageAttachments bijlagen bekijken",
                    )
                    Spacer(Modifier.size(8.dp))
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(extra.filter { !it.isImage || loadImages || showAttachments }) { a ->
                        if (a.isImage) {
                            AsyncImage(
                                model = a.url, contentDescription = a.name, contentScale = ContentScale.Crop,
                                modifier = Modifier.size(96.dp).clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable { onOpenImages(images, images.indexOf(a.url).coerceAtLeast(0)) },
                            )
                        } else {
                            AssistChip(
                                onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, a.url.toUri())) },
                                label = { Text(a.name, maxLines = 1) },
                            )
                        }
                    }
                }
            }
            if (canQuote || onEdit != null || onDelete != null) Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canQuote) TextButton(onClick = onQuote) {
                    Icon(Icons.Filled.FormatQuote, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Citeren")
                }
                if (onEdit != null) TextButton(onClick = onEdit, enabled = !deleting) {
                    Icon(Icons.Filled.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Bewerken")
                }
                if (deleting) CircularProgressIndicator(Modifier.padding(horizontal = 12.dp).size(20.dp))
                else if (onDelete != null) TextButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("Verwijderen", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** Foto's in de tekst van een bericht, ook die in citaten (in volgorde). */
private fun inlineImages(blocks: List<Block>): List<String> = blocks.flatMap {
    when (it) {
        is Block.Image -> listOf(it.src)
        is Block.Quote -> inlineImages(it.blocks)
        else -> emptyList()
    }
}

/** Houdt de lijst een paar seconden helemaal onderaan (terwijl foto's laden), tot je zelf met je vinger scrolt. */
private suspend fun stayAtEnd(listState: androidx.compose.foundation.lazy.LazyListState) = kotlinx.coroutines.coroutineScope {
    val stay = launch {
        kotlinx.coroutines.withTimeoutOrNull(5_000) {
            snapshotFlow { listState.canScrollForward }
                .collect { more -> if (more) listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1) }
        }
    }
    val watch = launch {
        listState.interactionSource.interactions.first { it is androidx.compose.foundation.interaction.DragInteraction.Start }
        stay.cancel()
    }
    stay.join()
    watch.cancel()
}
