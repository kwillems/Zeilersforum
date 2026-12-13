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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Link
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
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind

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
    /** Er staat een schrijfvak open bij dit onderwerp: dan geen knop "Reageren" (er kan er maar één open). */
    composing: Boolean = false,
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
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    /** Houdt de lijst na "Naar het einde" even onderaan; stopt bij een andere sprong (zoals naar het begin). */
    val stayAtEndJob = remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var menu by remember { mutableStateOf(false) }
    var pagePicker by remember { mutableStateOf(false) }
    val ignored by vm.ignoredUsers.items.collectAsStateWithLifecycle()
    val ignoredKeys = remember(ignored) { nl.kwillems.zeilersforum.data.IgnoredUsers.keys(ignored) }
    val me by vm.username.collectAsStateWithLifecycle()
    var reporting by remember { mutableStateOf<Post?>(null) }
    reporting?.let { p ->
        ReportDialog(p, link = vm.postLink(p.id), topicTitle = state.title, onDismiss = { reporting = null }) { reason, text ->
            reporting = null
            vm.reportPost(p, reason, text)
        }
    }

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
    // De lijst pas tonen als hij op de goede plek staat (leesplek, eerste nieuwe bericht): anders zie je
    // tijdens het inschuiven heel even het begin van de pagina en daarna een sprong.
    var positioned by remember { mutableStateOf(false) }
    LaunchedEffect(state.posts.isNotEmpty(), state.scrollTo) {
        if (state.posts.isNotEmpty() && state.scrollTo == null) positioned = true
    }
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
    // De kop van het bericht waar naartoe gesprongen is, licht even op; daarna niet meer (ook niet bij terugscrollen).
    LaunchedEffect(state.highlight) {
        if (state.highlight != null) {
            delay(5_000) // langer dan het labeltje erbij (4,5 s), zodat dat rustig kan vervagen
            vm.clearHighlight()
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
    // Het forum doet een paar seconden over een pagina: bij vlot scrollen ben je die 10 berichten voorbij
    // voordat hij binnen is. Daarom de pagina alvast ophalen (nog niet tonen) zodra je binnen 25 berichten van
    // de rand bent, maar alleen als je die kant op scrolt: bij het openen of als je stil leest gaat er geen
    // extra verzoek naar het forum. Het toevoegen bij 10 berichten pakt die pagina op, zonder tweede verzoek.
    LaunchedEffect(listState) {
        var before = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        snapshotFlow {
            Triple(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, listState.isScrollInProgress)
        }.collect { (index, offset, scrolling) ->
            val up = index < before.first || (index == before.first && offset < before.second)
            val down = index > before.first || (index == before.first && offset > before.second)
            before = index to offset
            if (!scrolling) return@collect
            if (up && index < 25) vm.prefetchPrevious()
            if (down) {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                if (last >= info.totalItemsCount - 25) vm.prefetchMore()
            }
        }
    }
    // Omhoog net zo: vlak voor het eerste geladen bericht de pagina daarvoor erbij. De lijst houdt het bericht
    // waar je bent vast (op sleutel), dus de nieuwe berichten komen erboven zonder dat je verspringt.
    // Net zo ruim van tevoren als omlaag (10 berichten), zodat je bij vlot scrollen niet hoeft te wachten.
    val nearTop by remember { derivedStateOf { listState.firstVisibleItemIndex < 10 } }
    // Ook opnieuw proberen als het verversen klaar is: werd het eerder overgeslagen terwijl je al bovenaan stond,
    // dan zou je anders vastzitten bovenaan de geladen pagina (je moest dan eerst weer omlaag scrollen).
    val canLoadPrevious = nearTop && state.hasEarlier && !state.loading && !state.refreshing && state.scrollTo == null && state.posts.isNotEmpty()
    LaunchedEffect(canLoadPrevious, state.posts.size) { if (canLoadPrevious) vm.loadPrevious() }
    // En bij elke veegbeweging bovenaan, voor het geval het ophalen eerder mislukte (geen verbinding).
    val loadPreviousNow by rememberUpdatedState(canLoadPrevious)
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling -> if (scrolling && loadPreviousNow) vm.loadPrevious() }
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
            // Even hoog als de kopbalk van de lijsten: titel van het onderwerp, daaronder klein de categorie
            // (tik om erheen te gaan) en het aantal pagina's.
            TopAppBar(
                colors = nl.kwillems.zeilersforum.ui.zfTopBarColors(),
                title = {
                    Column {
                        Text(
                            state.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = listOfNotNull(
                            state.forumName.takeIf { it.isNotBlank() },
                            if (state.totalPages > 1) "${state.totalPages} pagina's" else null,
                            if (state.order == PostOrder.NEWEST_FIRST) "nieuwste eerst" else "oudste eerst",
                        ).joinToString(" · ")
                        Text(
                            sub,
                            style = MaterialTheme.typography.labelMedium,
                            color = nl.kwillems.zeilersforum.ui.zf.onBar.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = state.forumUrl?.takeIf { state.forumName.isNotBlank() }?.let { u ->
                                Modifier.clickable(role = Role.Button) { onOpenCategory(u, state.forumName) }
                            } ?: Modifier,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Terug") } },
                actions = {
                    IconButton(onClick = vm::toggleOrder) {
                        Icon(Icons.Filled.SwapVert, if (state.order == PostOrder.NEWEST_FIRST) "Oudste eerst tonen" else "Nieuwste eerst tonen")
                    }
                    if (state.totalPages > 1) IconButton(onClick = { pagePicker = true }) { Icon(Icons.Filled.ViewList, "Naar pagina") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Meer") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            // Favoriet en abonnement: alleen als je bent ingelogd en de site de knoppen geeft.
                            val flags = state.flags
                            if (state.loggedIn && flags.favoriteUrl != null) DropdownMenuItem(
                                text = { Text(if (flags.isFavorite) "Uit favorieten halen" else "Toevoegen aan favorieten") },
                                leadingIcon = { Icon(if (flags.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder, null) },
                                onClick = { menu = false; vm.toggleFavorite() },
                            )
                            if (state.loggedIn && flags.subscribeUrl != null) DropdownMenuItem(
                                text = { Text(if (flags.isSubscribed) "Abonnement opzeggen" else "Abonneren op reacties") },
                                leadingIcon = { Icon(if (flags.isSubscribed) Icons.Outlined.NotificationsOff else Icons.Outlined.Notifications, null) },
                                onClick = { menu = false; vm.toggleSubscription() },
                            )
                            DropdownMenuItem(
                                text = { Text("Openen in browser") },
                                leadingIcon = { Icon(Icons.Filled.OpenInBrowser, null) },
                                onClick = { menu = false; nl.kwillems.zeilersforum.ui.ForumLinks.open(ctx, vm.webUrl, inBrowser = true) },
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
                composing -> Unit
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
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (positioned) 1f else 0f },
                ) {
                    // "Wie leest er mee?" hoort bovenaan het onderwerp; pas tonen als de eerste pagina er is.
                    if (state.readers.isNotEmpty() && !state.hasEarlier) item(key = "readers") {
                        ReadersCard(state.readers, Modifier.widthIn(max = ReadingWidth).fillMaxWidth())
                    }
                    items(state.posts, key = { it.id.ifBlank { it.hashCode().toString() } }) { post ->
                        PostCard(
                            post = post,
                            loadImages = autoLoad,
                            shareLink = vm.postLink(post.id),
                            canQuote = state.loggedIn && state.replyUrl != null,
                            onQuote = {
                                val quote = "[quote=\"${post.author}\" post=${post.id}]${post.plainText}[/quote]\n"
                                onReply(state.replyUrl!!, state.title, quote)
                            },
                            onEdit = post.editUrl?.let { url -> { onEdit(url, state.title) } },
                            onDelete = post.deleteUrl?.let { { vm.deletePost(post) } },
                            // Als gast altijd (dan per e-mail); ingelogd alleen als het forum een meldlink geeft.
                            onReport = if (post.reportUrl != null || !state.loggedIn) { { reporting = post } } else null,
                            ignored = nl.kwillems.zeilersforum.data.IgnoredUsers.key(post.author) in ignoredKeys,
                            ignoredAuthors = ignoredKeys,
                            onIgnore = if (post.author.isBlank() || post.author.equals(me, ignoreCase = true)) null else { on ->
                                if (on) {
                                    vm.ignoredUsers.ignore(post.author)
                                    scope.launch {
                                        snackbar.currentSnackbarData?.dismiss()
                                        val r = snackbar.showSnackbar("${post.author} wordt genegeerd", actionLabel = "Ongedaan maken", duration = androidx.compose.material3.SnackbarDuration.Long)
                                        if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.ignoredUsers.unignore(post.author)
                                    }
                                } else vm.ignoredUsers.unignore(post.author)
                            },
                            deleting = state.deleting == post.id,
                            highlight = state.highlight == post.id,
                            highlightLabel = state.highlightLabel.takeIf { state.highlight == post.id },
                            isNew = state.newFrom?.let { from -> post.id.toLongOrNull()?.let { it >= from } } == true,
                            onOpenImages = onOpenImages,
                            modifier = Modifier.widthIn(max = ReadingWidth).fillMaxWidth(),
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
                // Elke knop op een vaste plek: verdwijnt de ene, dan schuift de andere niet op. Anders tik je net op
                // het moment dat een knop verdwijnt op de verkeerde.
                val topAlpha by androidx.compose.animation.core.animateFloatAsState(if (showTop) 1f else 0f, label = "top")
                val endAlpha by androidx.compose.animation.core.animateFloatAsState(if (showEnd) 1f else 0f, label = "end")
                FilledTonalIconButton(
                    enabled = showTop,
                    modifier = Modifier.alpha(topAlpha).then(if (showTop) Modifier else Modifier.clearAndSetSemantics {}),
                    onClick = {
                        stayAtEndJob.value?.cancel()
                        if (!state.hasEarlier) scope.launch {
                            // Het begin is al geladen: erheen scrollen (bij een lange weg in één keer), en de kop weer uitklappen.
                            if (listState.firstVisibleItemIndex > 30) listState.scrollToItem(0) else listState.animateScrollToItem(0)
                            scroll.state.heightOffset = 0f
                        } else vm.toBeginning()
                    },
                ) { Icon(Icons.Filled.KeyboardArrowUp, "Naar het begin") }
                FilledTonalIconButton(
                    enabled = showEnd,
                    modifier = Modifier.alpha(endAlpha).then(if (showEnd) Modifier else Modifier.clearAndSetSemantics {}),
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
    /** Melden aan de moderators (alleen als de site de link geeft, dus als je bent ingelogd). */
    onReport: (() -> Unit)? = null,
    /** Schrijver negeert (true) of niet meer (false); null bij je eigen berichten. */
    onIgnore: ((Boolean) -> Unit)? = null,
    /** Link naar dit bericht (pagina + berichtnummer), om te delen; null als de pagina niet bekend is. */
    shareLink: String? = null,
    /** Schrijver wordt genegeerd: bericht ingeklapt, met een knop om het toch te tonen. */
    ignored: Boolean = false,
    /** Alle leden die je negeert (kleine letters), voor citaten in dit bericht. */
    ignoredAuthors: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
    /** Even laten oplichten: hier ben je naartoe gesprongen. */
    highlight: Boolean = false,
    /** Waarom het oplicht ("Hier was je", "Eerste nieuwe", …); verschijnt even als labeltje. */
    highlightLabel: String? = null,
    /** Nieuw sinds je vorige bezoek: blijvend labeltje "Nieuw". */
    isNew: Boolean = false,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    // Oplichten: zachte achtergrond in de accentkleur achter de kop, die in anderhalve seconde vervaagt.
    // Staan animaties uit (toegankelijkheid), dan staat de kleur er even zonder beweging.
    val glow = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(highlight) {
        if (!highlight) return@LaunchedEffect
        glow.snapTo(1f)
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            delay(800)
            glow.animateTo(0f, androidx.compose.animation.core.tween(1_500))
        } else {
            delay(2_000)
            glow.snapTo(0f)
        }
    }
    val glowColor = MaterialTheme.colorScheme.primary
    // Het labeltje bij het oplichten: 4 seconden te lezen, dan vervagen.
    val labelAlpha = remember { androidx.compose.animation.core.Animatable(0f) }
    var shownLabel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(highlight, highlightLabel) {
        if (!highlight || highlightLabel == null) return@LaunchedEffect
        shownLabel = highlightLabel
        labelAlpha.snapTo(1f)
        delay(4_000)
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) labelAlpha.animateTo(0f, androidx.compose.animation.core.tween(500))
        else labelAlpha.snapTo(0f)
    }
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
    var reveal by rememberSaveable(post.id) { mutableStateOf(false) }
    if (ignored && !reveal) {
        androidx.compose.material3.OutlinedCard(modifier) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
                Text(
                    "Bericht van ${post.author} verborgen",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp).weight(1f),
                )
                TextButton(onClick = { reveal = true }) { Text("Tonen") }
            }
        }
        return
    }
    val inline = remember(post) { inlineImages(post.blocks) }
    val images = remember(post) { (inline + post.attachments.filter { it.isImage }.map { it.url }).distinct() }
    val extra = remember(post) { post.attachments.filter { it.url !in inline } }
    val ctx = LocalContext.current

    // Verwijderd bericht (alleen moderators zien het nog): grijze achtergrond, zoals op de site, met een labeltje.
    val deletedBg = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) androidx.compose.ui.graphics.Color(0xFF3A3A3C)
        else androidx.compose.ui.graphics.Color(0xFFE2E2E2)
    ElevatedCard(
        modifier,
        colors = if (post.deleted) androidx.compose.material3.CardDefaults.elevatedCardColors(containerColor = deletedBg)
            else androidx.compose.material3.CardDefaults.elevatedCardColors(),
    ) {
        // Verwijderd: een rode streep langs de linkerkant en een rood labeltje, zodat het niet op een (ook grijs) citaat lijkt.
        val deletedRed = MaterialTheme.colorScheme.error
        Column(
            Modifier
                .then(if (post.deleted) Modifier.drawBehind { drawRect(deletedRed, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) } else Modifier)
                .padding(16.dp),
        ) {
            if (post.deleted) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    Icon(Icons.Outlined.Delete, null, Modifier.size(16.dp), tint = deletedRed)
                    Text(
                        "Verwijderd bericht, alleen zichtbaar voor moderators",
                        style = MaterialTheme.typography.labelMedium, color = deletedRed,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.drawBehind {
                    if (glow.value > 0f) {
                        val pad = 8.dp.toPx()
                        drawRoundRect(
                            glowColor.copy(alpha = 0.30f * glow.value),
                            topLeft = androidx.compose.ui.geometry.Offset(-pad, -pad),
                            size = androidx.compose.ui.geometry.Size(size.width + 2 * pad, size.height + 2 * pad),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
                        )
                    }
                },
            ) {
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
                // Rechts, boven het nummer: daar is naast de avatar ruimte, dus de kop wordt niet hoger. Het labeltje
                // bij een sprong vervaagt, maar houdt zijn plek, zodat er bij het verdwijnen niets verspringt.
                Column(Modifier.padding(start = 8.dp), horizontalAlignment = Alignment.End) {
                    val label = shownLabel
                    if (isNew || label != null) Row(
                        Modifier.padding(bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (label != null) PostTag(label, filled = true, modifier = Modifier.graphicsLayer { alpha = labelAlpha.value })
                        if (isNew) PostTag("Nieuw", filled = false)
                    }
                    Text("#${post.id}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
                Box {
                    var postMenu by remember { mutableStateOf(false) }
                    val menuCtx = androidx.compose.ui.platform.LocalContext.current
                    IconButton(onClick = { postMenu = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.MoreVert, "Meer bij dit bericht", tint = MaterialTheme.colorScheme.outline)
                    }
                    DropdownMenu(expanded = postMenu, onDismissRequest = { postMenu = false }) {
                        // Hele bericht als platte tekst, zoals "Kopieer tekst" in de iOS-app.
                        DropdownMenuItem(
                            text = { Text("Kopieer tekst") },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                            onClick = { postMenu = false; nl.kwillems.zeilersforum.ui.components.copyToClipboard(menuCtx, post.plainText, "Bericht") },
                        )
                        // Link naar precies dit bericht, meteen op het klembord (zonder deelscherm), om te plakken.
                        if (shareLink != null) DropdownMenuItem(
                            text = { Text("Kopieer link naar dit bericht") },
                            leadingIcon = { Icon(Icons.Filled.Link, null) },
                            onClick = { postMenu = false; nl.kwillems.zeilersforum.ui.components.copyToClipboard(menuCtx, shareLink, "Link") },
                        )
                        if (onReport != null) DropdownMenuItem(
                            text = { Text("Melden aan moderators") },
                            leadingIcon = { Icon(Icons.Outlined.Flag, null) },
                            onClick = { postMenu = false; onReport() },
                        )
                        if (onIgnore != null) DropdownMenuItem(
                            text = { Text(if (ignored) "${post.author} niet meer negeren" else "${post.author} negeren") },
                            leadingIcon = { Icon(if (ignored) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, null) },
                            onClick = { postMenu = false; onIgnore(!ignored) },
                        )
                    }
                }
            }
            Spacer(Modifier.size(12.dp))
            PostContent(
                blocks = post.blocks,
                loadImages = loadImages,
                onImageClick = { src -> onOpenImages(images, images.indexOf(src).coerceAtLeast(0)) },
                ignoredAuthors = ignoredAuthors,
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
                                onClick = { nl.kwillems.zeilersforum.ui.ForumLinks.open(ctx, a.url) },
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

/**
 * Venster om een bericht te melden: een korte reden (verplicht) en eventueel een toelichting. Geeft het forum geen
 * meldlink (als gast), dan gaat de melding per e-mail naar de beheerders, met de link naar het bericht.
 */
@Composable
private fun ReportDialog(
    post: Post, link: String, topicTitle: String, onDismiss: () -> Unit, onSend: (reason: String, text: String) -> Unit,
) {
    val ctx = LocalContext.current
    var reason by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val byMail = post.reportUrl == null

    fun sendMail() {
        val r = reason.trim()
        val t = text.trim()
        val body = buildString {
            append("Ik meld een bericht van ${post.author} (#${post.id})")
            if (topicTitle.isNotBlank()) append(" in \"$topicTitle\"")
            append(".\n$link\n\nReden: $r\n")
            if (t.isNotEmpty()) append("\nToelichting:\n$t\n")
        }
        if (nl.kwillems.zeilersforum.ui.ForumLinks.mail(ctx, "Melding: bericht van ${post.author}", body)) onDismiss()
        else error = "Er is geen e-mailapp ingesteld. Stuur je melding naar ${nl.kwillems.zeilersforum.ui.ForumLinks.CONTACT_EMAIL}, met de link naar het bericht."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bericht melden") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = reason, onValueChange = { reason = it.take(100) },
                    label = { Text("Reden") }, placeholder = { Text("Bijvoorbeeld: beledigend, spam") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    if (byMail) "Je bent niet ingelogd. Je melding over het bericht van ${post.author} (#${post.id}) gaat daarom per " +
                        "e-mail naar de beheerders (${nl.kwillems.zeilersforum.ui.ForumLinks.CONTACT_EMAIL}). Na Verder opent je " +
                        "e-mailapp, met de link naar het bericht erin."
                    else "Je melding over het bericht van ${post.author} (#${post.id}) gaat naar de moderators van het forum.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.material3.OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("Toelichting (mag leeg)") },
                    minLines = 3, modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                TextButton(
                    onClick = { nl.kwillems.zeilersforum.ui.ForumLinks.open(ctx, nl.kwillems.zeilersforum.ui.ForumLinks.CHILD_SAFETY) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp),
                ) {
                    Icon(Icons.Outlined.PanTool, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Gaat het om misbruik van kinderen? Lees wat je kunt doen", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (byMail) sendMail() else onSend(reason.trim(), text.trim()) },
                enabled = reason.isNotBlank(),
            ) { Text(if (byMail) "Verder" else "Versturen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

/** Foto's in de tekst van een bericht, ook die in citaten (in volgorde). */
private fun inlineImages(blocks: List<Block>): List<String> = blocks.flatMap {
    when (it) {
        is Block.Image -> listOf(it.src)
        is Block.Quote -> inlineImages(it.blocks)
        is Block.Spoiler -> inlineImages(it.blocks)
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

/** Klein labeltje in de kop van een bericht ("Nieuw", "Hier was je", …), in de accentkleur. */
@Composable
private fun PostTag(text: String, filled: Boolean, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = if (filled) c.onPrimary else c.primary,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .then(if (filled) Modifier.background(c.primary) else Modifier.border(1.dp, c.primary, RoundedCornerShape(6.dp)))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/**
 * Breedte van de leeskolom: ongeveer 66 tekens per regel bij de berichtletter (16 sp, gemiddeld ±8 dp per
 * teken) plus de binnenrand van de kaart. Smallere schermen gebruiken gewoon hun hele breedte; in de breedte
 * en op grote tablets staan de berichten als kolom in het midden. Zelfde doel als de iOS-app (±66 tekens).
 */
val ReadingWidth = 568.dp
