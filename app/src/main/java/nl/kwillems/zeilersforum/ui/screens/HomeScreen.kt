package nl.kwillems.zeilersforum.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nl.kwillems.zeilersforum.ZfApp
import nl.kwillems.zeilersforum.data.Category
import nl.kwillems.zeilersforum.data.PmBox
import nl.kwillems.zeilersforum.data.PmSummary
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import nl.kwillems.zeilersforum.data.ForumRepository
import nl.kwillems.zeilersforum.data.RecentPeriod
import nl.kwillems.zeilersforum.data.SearchResult
import nl.kwillems.zeilersforum.data.Section
import nl.kwillems.zeilersforum.data.TopicSummary
import nl.kwillems.zeilersforum.ui.components.ErrorPane
import nl.kwillems.zeilersforum.ui.components.HtmlText

/**
 * Bewaart de viewmodels van de tabbladen per sessie. Bij uitloggen of wisselen van account horen de lijsten
 * (Recent, Mijn onderwerpen, berichten) bij het vorige account; die worden dan weggegooid in plaats van te blijven
 * staan tot iemand ververst. Leeft zelf zo lang als het hoofdscherm in de navigatie, zodat de lijsten bij het
 * openen van een onderwerp en terugkomen gewoon blijven staan.
 */
class AccountViewModels : ViewModel() {
    private var key: String? = null
    private var owner: androidx.lifecycle.ViewModelStoreOwner? = null

    fun ownerFor(account: String): androidx.lifecycle.ViewModelStoreOwner {
        owner?.let { if (account == key) return it }
        owner?.viewModelStore?.clear()
        val store = androidx.lifecycle.ViewModelStore()
        return object : androidx.lifecycle.ViewModelStoreOwner {
            override val viewModelStore = store
        }.also { owner = it; key = account }
    }

    override fun onCleared() {
        owner?.viewModelStore?.clear()
    }
}

private enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    RECENT("Recent", Icons.Outlined.Schedule, Icons.Filled.Schedule),
    FORUM("Forum", Icons.Outlined.Forum, Icons.Filled.Forum),
    SEARCH("Zoeken", Icons.Filled.Search, Icons.Filled.Search),
    MINE("Mijn", Icons.Outlined.Person, Icons.Filled.Person),
    MESSAGES("Berichten", Icons.Outlined.Mail, Icons.Filled.Mail),
}

/** Startscherm met tabbladen; op een tablet wordt de onderbalk automatisch een zijbalk. */
@Composable
fun HomeScreen(
    app: ZfApp,
    onOpenTopic: (url: String, title: String, lastPageUrl: String?, newCount: Int) -> Unit,
    onOpenCategory: (Category) -> Unit,
    onSettings: () -> Unit,
    onLogin: () -> Unit,
    onOpenMessage: (PmSummary, PmBox) -> Unit,
    onComposeMessage: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val loggedIn by app.forum.loggedIn.collectAsStateWithLifecycle()
    val pmUnread by app.forum.pmUnread.collectAsStateWithLifecycle()
    val avatar by app.forum.avatar.collectAsStateWithLifecycle()
    val username by app.forum.username.collectAsStateWithLifecycle()
    LaunchedEffect(loggedIn) { if (loggedIn) app.forum.ensureAvatar() }
    // Andere sessie of ander account: de tabbladen beginnen opnieuw, zonder de lijsten van het vorige account.
    val sessionNr by app.forum.sessionChanges.collectAsStateWithLifecycle()
    val account = "$sessionNr|${username.orEmpty()}"
    val tabOwner = viewModel<AccountViewModels>(key = "account-viewmodels").ownerFor(account)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Bij openen of terugkomen in de app (hooguit eens per uur) de Play Store vragen of er een nieuwere versie is.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        val job = scope.launch { app.storeUpdates.checkIfDue() }
        onPauseOrDispose { job.cancel() }
    }
    val updateAvailable by app.storeUpdates.available.collectAsStateWithLifecycle()
    val updateDismissed by app.storeUpdates.dismissed.collectAsStateWithLifecycle()
    val homeCtx = androidx.compose.ui.platform.LocalContext.current
    val openTopic: (TopicSummary) -> Unit = { onOpenTopic(it.url, it.title, it.lastPostUrl, it.newCount) }

    val lime = nl.kwillems.zeilersforum.ui.zf.lime
    // "Markeer alles als gelezen" (Recent en Forum): eerst bevestigen, want het is op de site niet terug te draaien.
    var confirmMarkRead by remember { mutableStateOf(false) }
    var markReadDone by remember { mutableIntStateOf(0) }
    // Forum: één tik naar de bevestiging (lang indrukken toont de naam).
    val forumMenu: @Composable () -> Unit = {
        if (loggedIn) nl.kwillems.zeilersforum.ui.components.TipIconButton("Alles als gelezen markeren", { confirmMarkRead = true }) {
            Icon(Icons.Filled.DoneAll, "Alles als gelezen markeren", tint = nl.kwillems.zeilersforum.ui.zf.onBar)
        }
    }
    if (confirmMarkRead) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmMarkRead = false },
        title = { Text("Alles als gelezen markeren?") },
        text = { Text("Alle berichten op het forum tellen dan als gelezen, ook op de website. Dit kun je niet ongedaan maken.") },
        confirmButton = {
            TextButton(onClick = {
                confirmMarkRead = false
                scope.launch {
                    runCatching { app.forum.markAllRead() }
                        .onSuccess {
                            markReadDone++
                            android.widget.Toast.makeText(homeCtx, "Alles is als gelezen gemarkeerd", android.widget.Toast.LENGTH_SHORT).show()
                        }
                        .onFailure { e -> android.widget.Toast.makeText(homeCtx, e.message ?: "Dat lukte niet", android.widget.Toast.LENGTH_LONG).show() }
                }
            }) { Text("Markeren") }
        },
        dismissButton = { TextButton(onClick = { confirmMarkRead = false }) { Text("Annuleren") } },
    )
    // ViewModels worden pas aangemaakt (en laden pas) als het tabblad voor het eerst wordt geopend.
    NavigationSuiteScaffold(
        // Lime: geen gewone menubalk, maar een zwevende pil onderaan (zie FloatingNav).
        layoutType = if (lime) androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType.None
        else androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(
            androidx.compose.material3.adaptive.currentWindowAdaptiveInfo(),
        ),
        navigationSuiteItems = {
            Tab.entries.forEachIndexed { i, t ->
                item(
                    selected = tab == i,
                    onClick = { tab = i },
                    icon = {
                        val unread = if (t == Tab.MESSAGES) pmUnread ?: 0 else 0
                        BadgedBox(badge = { if (unread > 0) Badge { Text(unread.toString()) } }) {
                            Icon(if (tab == i) t.selectedIcon else t.icon, null)
                        }
                    },
                    label = { Text(t.label) },
                )
            }
        },
    ) {
        val actions: @Composable () -> Unit = {
            // Tandwiel en dan de avatar helemaal rechts (zoals in de meeste apps); knoppen van het scherm links ervan.
            IconButton(onClick = onSettings) {
                // Oranje stipje zolang er een nieuwere versie in de Play Store staat (ook na "Later").
                BadgedBox(badge = { if (updateAvailable) nl.kwillems.zeilersforum.ui.components.UpdateDot(ring = nl.kwillems.zeilersforum.ui.zf.bar) }) {
                    Icon(Icons.Filled.Settings, if (updateAvailable) "Instellingen, er is een nieuwe versie" else "Instellingen")
                }
            }
            IconButton(onClick = onLogin) {
                val av = avatar
                if (loggedIn && av != null) {
                    // Eigen avatar, klein en rond; tik = accountscherm.
                    AsyncImage(
                        model = av,
                        contentDescription = "Account" + (username?.let { " ($it)" } ?: ""),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape),
                    )
                } else {
                    Icon(
                        Icons.Filled.AccountCircle, if (loggedIn) "Account" else "Inloggen",
                        tint = nl.kwillems.zeilersforum.ui.zf.onBar.copy(alpha = if (loggedIn) 1f else 0.8f),
                    )
                }
            }
        }
        androidx.compose.runtime.key(account) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides tabOwner) {
        Box(Modifier.fillMaxSize()) {
        when (Tab.entries[tab]) {
            Tab.RECENT -> TabScaffold(
                when {
                    nl.kwillems.zeilersforum.ui.zf.classic -> "ZeilersForum.nl"
                    else -> "Zeilersforum"
                },
                actions, logo = nl.kwillems.zeilersforum.ui.zf.classic,
            ) { mod ->
                // Pas laden als de instellingen bekend zijn, zodat de lijst meteen met de goede periode komt.
                val period = app.settings.settings.collectAsStateWithLifecycle(initialValue = null).value?.recentPeriod
                if (period == null) {
                    Box(mod.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    val url = app.forum.recentUrl(period.sel)
                    val recentVm = viewModel(key = "recent") { TopicListViewModel(app, url) }
                    LaunchedEffect(url) { recentVm.switchTo(url) }
                    LaunchedEffect(markReadDone) { if (markReadDone > 0) recentVm.refresh() }
                    val recentState by recentVm.state.collectAsStateWithLifecycle()
                    // Lime: het gele blok toont nieuwe reacties in de onderwerpen waaraan je hebt meegedaan.
                    val mineTopics: List<TopicSummary>? = if (lime && loggedIn) {
                        val mineVm = viewModel(key = "mine-posted") { TopicListViewModel(app, ForumRepository.MY_POSTED_URL, needsLogin = true) }
                        val mineState by mineVm.state.collectAsStateWithLifecycle()
                        // Bij verversen van Recent (omlaag trekken) ook deze lijst verversen.
                        LaunchedEffect(recentState.refreshing) { if (recentState.refreshing) mineVm.refresh() }
                        if (mineState.topics.isEmpty() && (mineState.loading || mineState.refreshing)) null else mineState.topics
                    } else null
                    TopicListContent(recentVm, onOpenTopic = openTopic, modifier = mod, header = {
                        if (updateAvailable && !updateDismissed) item(key = "update") {
                            nl.kwillems.zeilersforum.ui.components.UpdateBanner(
                                onUpdate = { app.storeUpdates.openStore(homeCtx) },
                                onLater = { app.storeUpdates.dismiss() },
                            )
                        }
                        if (lime) item(key = "hello") {
                            LimeHeader(
                                topics = recentState.topics, period = period, pmUnread = pmUnread ?: 0, loggedIn = loggedIn, mine = mineTopics,
                                onContinue = openTopic, onMessages = { tab = Tab.MESSAGES.ordinal }, onMine = { tab = Tab.MINE.ordinal },
                                onPeriod = { p -> scope.launch { app.settings.setRecentPeriod(p) } },
                                onMarkRead = { confirmMarkRead = true },
                            )
                        } else item {
                            // Classic en Clean: "Markeer als gelezen" rechts naast het kopje, als er iets nieuw is.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SectionLabel(
                                    if (period == RecentPeriod.SINCE_LAST_VISIT) "Recente discussies"
                                    else "Recente discussies · ${period.label.lowercase()}",
                                    first = true, modifier = Modifier.weight(1f),
                                )
                                if (loggedIn && recentState.topics.any { it.newCount > 0 }) {
                                    TextButton(onClick = { confirmMarkRead = true }) { Text("Markeer als gelezen") }
                                }
                            }
                        }
                    })
                }
            }
            Tab.FORUM -> TabScaffold("Forum", { forumMenu(); actions() }) { mod ->
                val indexVm = viewModel(key = "index") { ForumIndexViewModel(app) }
                LaunchedEffect(markReadDone) { if (markReadDone > 0) indexVm.load() }
                ForumIndexContent(indexVm, onOpenCategory, mod)
            }
            Tab.SEARCH -> TabScaffold("Zoeken", actions) { mod ->
                val searchVm = viewModel(key = "search") { SearchViewModel(app) }
                SearchContent(searchVm, onOpen = { r -> onOpenTopic(r.url, r.title, null, 0) }, modifier = mod)
            }
            Tab.MESSAGES -> {
                val pmVm = viewModel(key = "pm") { PmListViewModel(app) }
                val pmSelecting by pmVm.selectMode.collectAsStateWithLifecycle()
                val pmState by pmVm.state.collectAsStateWithLifecycle()
                TabScaffold(
                "Privéberichten",
                // Rechtsboven "Selecteren", zoals "Selecteer" op de iPhone en iPad; lang indrukken kan ook.
                actions = {
                    // Links van tandwiel en avatar, zodat de avatar helemaal rechts blijft.
                    if (loggedIn && !pmSelecting && pmState.box != nl.kwillems.zeilersforum.data.PmBox.TRASH && pmState.items.isNotEmpty()) TextButton(onClick = { pmVm.startSelecting() }) {
                        Text("Selecteren", color = nl.kwillems.zeilersforum.ui.zf.onBar)
                    }
                    actions()
                },
                fab = {
                    if (loggedIn) ExtendedFloatingActionButton(
                        onClick = onComposeMessage,
                        icon = { Icon(Icons.Filled.Edit, null) },
                        text = { Text("Nieuw bericht") },
                    )
                },
            ) { mod ->
                PmListContent(pmVm, loggedIn, onOpen = onOpenMessage, onLogin = onLogin, modifier = mod)
            }
            }
            Tab.MINE -> TabScaffold("Mijn onderwerpen", actions) { mod ->
                MyTopicsContent(app, loggedIn, openTopic, onLogin, mod)
            }
        }
        if (lime) FloatingNav(
            selected = tab, pmUnread = pmUnread ?: 0, onSelect = { tab = it },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        }
        }
        }
    }
}

/**
 * Bovenaan Recent in "Lime": begroeting met het aantal nieuwe berichten, tegels (verder lezen,
 * privéberichten, mijn onderwerpen) en de periodekeuze.
 */
@Composable
private fun LimeHeader(
    topics: List<TopicSummary>,
    period: RecentPeriod,
    pmUnread: Int,
    loggedIn: Boolean,
    /** Onderwerpen waaraan je hebt meegedaan; null zolang ze nog laden. */
    mine: List<TopicSummary>?,
    onContinue: (TopicSummary) -> Unit,
    onMessages: () -> Unit,
    onMine: () -> Unit,
    onPeriod: (RecentPeriod) -> Unit,
    /** "Markeer als gelezen" naast de tellers (alleen ingelogd en als er iets nieuw is). */
    onMarkRead: () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val hello = when (hour) { in 6..11 -> "Goedemorgen"; in 12..17 -> "Goedemiddag"; in 18..23 -> "Goedenavond"; else -> "Goedenacht" }
    val withNew = topics.filter { it.newCount > 0 }
    val newTotal = withNew.sumOf { it.newCount }
    Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 4.dp)) {
        Text(hello, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        // Op één regel, zodat de onderwerpen hoger op het scherm beginnen.
        val big = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (newTotal > 0) androidx.compose.ui.text.buildAnnotatedString {
                    append("$newTotal nieuw")
                    withStyle(androidx.compose.ui.text.SpanStyle(color = cs.onSurfaceVariant)) {
                        append(" in ${withNew.size} " + (if (withNew.size == 1) "onderwerp" else "onderwerpen"))
                    }
                } else androidx.compose.ui.text.AnnotatedString("Alles gelezen"),
                style = big, color = cs.onSurface, modifier = Modifier.padding(top = 2.dp).weight(1f),
            )
            // Precies waar je de tellers ziet: alles in één keer als gelezen markeren (met bevestiging).
            if (loggedIn && newTotal > 0) TextButton(onClick = onMarkRead) { Text("Markeer als gelezen") }
        }

        // Tegels: groot geel blok met nieuwe reacties in jouw onderwerpen (niet ingelogd: de drukste categorie),
        // rechts twee kleine.
        val mineNew = mine.orEmpty().filter { it.newCount > 0 }
        val busiest = if (loggedIn) null else topics.groupBy { it.category }.filterKeys { it.isNotBlank() }.maxByOrNull { it.value.size }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(132.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1.3f).fillMaxSize()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .background(nl.kwillems.zeilersforum.ui.Volt)
                    .then(if (loggedIn && mineNew.isEmpty()) Modifier.clickable(onClick = onMine) else Modifier),
            ) {
            // De zeilen groot en vaag rechts in de tegel, als watermerk.
            Icon(
                androidx.compose.ui.res.painterResource(nl.kwillems.zeilersforum.R.drawable.ic_splash_sails), null,
                tint = nl.kwillems.zeilersforum.ui.OnVolt.copy(alpha = 0.12f),
                // Het plaatje heeft veel lege rand: een vierkant zo hoog als de tegel, flink vergroot; de tegel snijdt het af.
                modifier = Modifier.align(Alignment.CenterEnd).size(132.dp)
                    .graphicsLayer { scaleX = 2.6f; scaleY = 2.6f; translationX = 22.dp.toPx(); translationY = 6.dp.toPx() },
            )
            val on = nl.kwillems.zeilersforum.ui.OnVolt
            val small = MaterialTheme.typography.labelMedium
            val ellipsis = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            when {
                loggedIn && mineNew.isNotEmpty() -> Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 6.dp)) {
                    Text("Nieuw in jouw onderwerpen", style = small, color = on, modifier = Modifier.padding(bottom = 4.dp))
                    mineNew.take(3).forEach { t ->
                        Row(
                            Modifier.fillMaxWidth().weight(1f, fill = false).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                .clickable { onContinue(t) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "+${t.newCount}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = on,
                                modifier = Modifier.widthIn(min = 34.dp),
                            )
                            Text(
                                t.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = on,
                                maxLines = 1, overflow = ellipsis,
                            )
                        }
                    }
                }
                else -> Column(Modifier.fillMaxSize().padding(14.dp)) {
                    Text(if (loggedIn) "Jouw onderwerpen" else "Drukst · ${period.label.lowercase()}", style = small, color = on)
                    Spacer(Modifier.weight(1f))
                    Text(
                        when {
                            !loggedIn -> busiest?.key ?: "Nog niets"
                            mine == null -> "Even kijken…"
                            else -> "Geen nieuwe reacties"
                        },
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = on,
                        maxLines = 2, overflow = ellipsis,
                    )
                    val sub = when {
                        !loggedIn -> busiest?.let { "${it.value.size} " + (if (it.value.size == 1) "onderwerp" else "onderwerpen") + " met nieuwe berichten" }
                        mine == null -> null
                        else -> "Tik voor Mijn onderwerpen"
                    }
                    if (sub != null) Text(sub, style = small, color = on, maxLines = 1, overflow = ellipsis)
                }
            }
            }
            Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LimeTile(
                    if (loggedIn) pmUnread.toString() else "–",
                    if (pmUnread == 1) "privébericht" else "privéberichten",
                    container = cs.primary, content = cs.onPrimary, onClick = onMessages, modifier = Modifier.weight(1f),
                )
                LimeTile(
                    "Mijn", "onderwerpen", container = cs.surfaceContainerHigh, content = cs.onSurface,
                    onClick = onMine, modifier = Modifier.weight(1f),
                )
            }
        }

        // "Recent" met rechts de periode als keuzemenu.
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Recent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = cs.onSurface, modifier = Modifier.weight(1f))
            var open by remember { mutableStateOf(false) }
            Box {
                Row(
                    Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).clickable { open = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(period.label, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    Icon(Icons.Filled.KeyboardArrowDown, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    RecentPeriod.entries.forEach { p ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(p.label) },
                            onClick = { open = false; onPeriod(p) },
                            trailingIcon = if (p == period) { { Icon(Icons.Filled.Check, null) } } else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LimeTile(
    value: String, label: String, container: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit, modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = content)
        Text(label, style = MaterialTheme.typography.labelSmall, color = content.copy(alpha = 0.75f))
    }
}

/** Zwevende menubalk van "Lime": donkere pil met pictogrammen; het gekozen tabblad limoengeel met naam. */
@Composable
private fun FloatingNav(selected: Int, pmUnread: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color = if (dark) androidx.compose.ui.graphics.Color(0xFF1C1C1C) else androidx.compose.ui.graphics.Color(0xFF111111),
        shadowElevation = 6.dp,
        modifier = modifier.navigationBarsPadding().padding(bottom = 12.dp),
    ) {
        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEachIndexed { i, t ->
                val sel = i == selected
                Row(
                    Modifier
                        .height(44.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(if (sel) nl.kwillems.zeilersforum.ui.Volt else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable(role = androidx.compose.ui.semantics.Role.Tab) { onSelect(i) }
                        .padding(horizontal = if (sel) 14.dp else 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (sel) nl.kwillems.zeilersforum.ui.OnVolt else androidx.compose.ui.graphics.Color(0xFF9A9A9A)
                    val unread = if (t == Tab.MESSAGES) pmUnread else 0
                    BadgedBox(badge = { if (unread > 0) Badge { Text(unread.toString()) } }) {
                        Icon(if (sel) t.selectedIcon else t.icon, t.label, tint = tint, modifier = Modifier.size(22.dp))
                    }
                    if (sel) Text(
                        t.label, color = tint, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabScaffold(
    title: String,
    actions: @Composable () -> Unit,
    fab: @Composable () -> Unit = {},
    /** Het witte zeillogo voor de titel, zoals in de kop van de website. */
    logo: Boolean = false,
    content: @Composable (Modifier) -> Unit,
) {
    // Lime: op elk tabblad een smalle balk met de zeilen in een rondje en "zeilersforum"; welk tabblad
    // open is, staat al in het zwevende menu.
    val superLogo = nl.kwillems.zeilersforum.ui.zf.lime
    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val floatingNav = superLogo
    Scaffold(
        // Bij het zwevende menu (Lime) de knop erboven zetten.
        floatingActionButton = { Box(Modifier.padding(bottom = if (floatingNav) 68.dp else 0.dp)) { fab() } },
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                colors = nl.kwillems.zeilersforum.ui.zfTopBarColors(),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (superLogo) {
                            // Limoengele zeilen op een zwart rondje (in het donker andersom), zoals het zwevende menu.
                            val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                            Box(
                                Modifier.padding(end = 10.dp).size(34.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(if (dark) nl.kwillems.zeilersforum.ui.Volt else nl.kwillems.zeilersforum.ui.OnVolt),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    androidx.compose.ui.res.painterResource(nl.kwillems.zeilersforum.R.drawable.ic_splash_sails), null,
                                    tint = if (dark) nl.kwillems.zeilersforum.ui.OnVolt else nl.kwillems.zeilersforum.ui.Volt,
                                    modifier = Modifier.size(34.dp).graphicsLayer { scaleX = 1.5f; scaleY = 1.5f },
                                )
                            }
                        } else if (logo) Icon(
                            androidx.compose.ui.res.painterResource(nl.kwillems.zeilersforum.R.drawable.ic_splash_sails), null,
                            // Het zeilenplaatje heeft veel lege rand; groot tekenen en die rand wegsnijden.
                            modifier = Modifier.padding(end = 6.dp).size(36.dp).clip(androidx.compose.ui.graphics.RectangleShape)
                                .graphicsLayer { scaleX = 1.9f; scaleY = 1.9f },
                        )
                        Text(if (superLogo) "zeilersforum" else title, fontWeight = FontWeight.SemiBold)
                    }
                },
                actions = { actions() },
                scrollBehavior = scroll,
            )
        },
    ) { padding -> content(Modifier.padding(padding)) }
}

// ---------- Forum (categorieën) ----------

data class IndexState(val sections: List<Section> = emptyList(), val loading: Boolean = true, val refreshing: Boolean = false, val error: String? = null)

class ForumIndexViewModel(private val app: ZfApp) : ViewModel() {
    private val _state = MutableStateFlow(IndexState())
    val state: StateFlow<IndexState> = _state

    init { load(initial = true) }

    fun load(initial: Boolean = false) {
        viewModelScope.launch {
            _state.update { it.copy(loading = initial, refreshing = !initial, error = null) }
            if (initial && _state.value.sections.isEmpty()) {
                app.forum.cachedForumIndex()?.let { s -> _state.value = IndexState(s, loading = false, refreshing = true) }
            }
            runCatching { app.forum.forumIndex() }
                .onSuccess { s -> _state.value = IndexState(s, loading = false) }
                .onFailure { e -> _state.update { it.copy(loading = false, refreshing = false, error = e.friendly()) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForumIndexContent(vm: ForumIndexViewModel, onOpenCategory: (Category) -> Unit, modifier: Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = { vm.load() }, modifier = modifier.fillMaxSize()) {
        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.sections.isEmpty() && state.error != null -> ErrorPane(state.error!!, onRetry = { vm.load(initial = true) })
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                state.sections.forEachIndexed { i, section ->
                    item(key = "s" + section.url) { SectionLabel(section.name, first = i == 0) }
                    items(section.categories, key = { it.url }) { c -> CategoryCard(c, onClick = { onOpenCategory(c) }) }
                }
            }
        }
    }
}

// ---------- Zoeken ----------

data class SearchState(
    val query: String = "",
    val titleOnly: Boolean = false,
    val period: nl.kwillems.zeilersforum.data.SearchPeriod = nl.kwillems.zeilersforum.data.SearchPeriod.YEAR,
    val results: List<SearchResult> = emptyList(),
    val page: Int = 0,
    val totalPages: Int = 0,
    val total: Int = 0,
    val loading: Boolean = false,
    val error: String? = null,
    val searched: Boolean = false,
)

class SearchViewModel(private val app: ZfApp) : ViewModel() {
    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state

    init {
        // De laatst gekozen periode (standaard het afgelopen jaar).
        viewModelScope.launch {
            val p = app.settings.settings.first().searchPeriod
            _state.update { it.copy(period = p) }
        }
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q) }

    fun setPeriod(p: nl.kwillems.zeilersforum.data.SearchPeriod) {
        if (p == _state.value.period) return
        _state.update { it.copy(period = p) }
        viewModelScope.launch { app.settings.setSearchPeriod(p) }
        if (_state.value.searched) search()
    }
    fun setTitleOnly(v: Boolean) {
        _state.update { it.copy(titleOnly = v) }
        if (_state.value.searched) search()
    }

    fun search() {
        val q = _state.value.query.trim()
        if (q.length < 3) {
            _state.update { it.copy(error = "Typ minstens 3 tekens") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, results = emptyList(), page = 0, searched = true) }
            runCatching { app.forum.search(q, _state.value.titleOnly, "", 1, _state.value.period) }
                .onSuccess { p -> _state.update { it.copy(results = p.results, page = p.page, totalPages = p.totalPages, total = p.total, loading = false) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.friendly()) } }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.page == 0 || s.page >= s.totalPages) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            runCatching { app.forum.search(s.query.trim(), s.titleOnly, "", s.page + 1, s.period) }
                .onSuccess { p -> _state.update { it.copy(results = it.results + p.results, page = p.page, totalPages = p.totalPages, loading = false) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.friendly()) } }
        }
    }
}

@Composable
private fun SearchContent(vm: SearchViewModel, onOpen: (SearchResult) -> Unit, modifier: Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 10 }
    }
    LaunchedEffect(nearEnd, state.results.size) { if (nearEnd) vm.loadMore() }

    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = vm::setQuery,
            placeholder = { Text("Zoek in het hele forum") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Filled.Close, "Wissen") }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.search() }),
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        )
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = !state.titleOnly, onClick = { vm.setTitleOnly(false) }, label = { Text("Hele bericht") })
            FilterChip(selected = state.titleOnly, onClick = { vm.setTitleOnly(true) }, label = { Text("Alleen titels") })
            if (state.searched && !state.loading) Text(
                "${state.total} resultaten", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline,
            )
        }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            nl.kwillems.zeilersforum.data.SearchPeriod.entries.forEach { p ->
                FilterChip(selected = state.period == p, onClick = { vm.setPeriod(p) }, label = { Text(p.label) })
            }
        }
        if (state.period == nl.kwillems.zeilersforum.data.SearchPeriod.ALL) Text(
            "Alles doorzoeken duurt op het forum zo'n 20 seconden.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(state.results, key = { it.url }) { r -> SearchResultCard(r, onClick = { onOpen(r) }) }
            if (state.loading) item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    if (state.period == nl.kwillems.zeilersforum.data.SearchPeriod.ALL && state.results.isEmpty()) Text(
                        "Zoeken in alle berichten…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
            if (state.searched && !state.loading && state.results.isEmpty() && state.error == null) item {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (state.period == nl.kwillems.zeilersforum.data.SearchPeriod.YEAR) "Niets gevonden in het afgelopen jaar" else "Niets gevonden",
                        color = MaterialTheme.colorScheme.outline,
                    )
                    if (state.period == nl.kwillems.zeilersforum.data.SearchPeriod.YEAR) TextButton(
                        onClick = { vm.setPeriod(nl.kwillems.zeilersforum.data.SearchPeriod.ALL) },
                        contentPadding = PaddingValues(0.dp),
                    ) { Text("Zoek in alles (duurt zo'n 20 seconden)") }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(r: SearchResult, onClick: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (r.avatar != null) AsyncImage(
                    model = r.avatar, contentDescription = null,
                    modifier = Modifier.size(28.dp).clip(androidx.compose.foundation.shape.CircleShape),
                )
                Text(
                    "${r.author} · ${r.dateAgo.ifBlank { r.date }}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(r.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
            if (r.category.isNotBlank()) Text(r.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            if (r.snippetHtml.isNotBlank()) Box(Modifier.padding(top = 6.dp)) {
                HtmlText(r.snippetHtml, maxLines = 5)
            }
        }
    }
}

// ---------- Mijn onderwerpen ----------

@Composable
private fun MyTopicsContent(
    app: ZfApp,
    loggedIn: Boolean,
    onOpenTopic: (TopicSummary) -> Unit,
    onLogin: () -> Unit,
    modifier: Modifier,
) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val urls = listOf(
        ForumRepository.MY_POSTED_URL, ForumRepository.MY_STARTED_URL,
        ForumRepository.MY_FAVORITES_URL, ForumRepository.MY_SUBSCRIPTIONS_URL,
    )
    val vm = viewModel(key = "mine") { TopicListViewModel(app, urls[mode], needsLogin = true) }
    // Houd de getoonde lijst gelijk aan de gekozen knop (ook na terugkeren naar dit tabblad).
    LaunchedEffect(mode) { vm.switchTo(urls[mode]) }
    LaunchedEffect(loggedIn) { if (loggedIn && vm.state.value.needsLogin) vm.refresh(initial = true) }

    Column(modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            listOf("Meegedaan", "Zelf gestart", "Favorieten", "Abonnementen").forEachIndexed { i, label ->
                SegmentedButton(
                    selected = mode == i,
                    onClick = { mode = i },
                    shape = SegmentedButtonDefaults.itemShape(i, 4),
                    // Vier knoppen: zonder vinkje, zodat de namen ook op een telefoon passen.
                    icon = {},
                ) { Text(label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium) }
            }
        }
        TopicListContent(
            vm = vm,
            onOpenTopic = onOpenTopic,
            emptyText = when (mode) { 2 -> "Nog geen favorieten"; 3 -> "Nog geen abonnementen"; else -> "Nog geen onderwerpen" },
            loginPrompt = {
                Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.AccountCircle, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Log in om je eigen onderwerpen te zien.", modifier = Modifier.padding(top = 12.dp))
                    Button(onClick = onLogin, modifier = Modifier.padding(top = 16.dp)) { Text("Inloggen") }
                }
            },
        )
    }
}

