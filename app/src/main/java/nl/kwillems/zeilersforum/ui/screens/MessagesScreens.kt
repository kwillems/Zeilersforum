package nl.kwillems.zeilersforum.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nl.kwillems.zeilersforum.ZfApp
import nl.kwillems.zeilersforum.data.NotLoggedInException
import nl.kwillems.zeilersforum.data.PmBox
import nl.kwillems.zeilersforum.data.PmMessage
import nl.kwillems.zeilersforum.data.PmSummary
import nl.kwillems.zeilersforum.data.PostForm
import nl.kwillems.zeilersforum.ui.components.ErrorPane
import nl.kwillems.zeilersforum.ui.components.PostContent

/** Maximale lengte van een privébericht op de site. */
private const val PM_MAX = 2500

// ---------- Lijst (postvak in / verzonden) ----------

data class PmListState(
    val box: PmBox = PmBox.INBOX,
    val items: List<PmSummary> = emptyList(),
    val page: Int = 0,
    val totalPages: Int = 1,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val needsLogin: Boolean = false,
    val error: String? = null,
)

/** Tekst bij verwijderen: zo werkt de prullenbak van uddeIM op de site. */
const val PM_TRASH_NOTE = "Ze gaan naar de prullenbak op de site en worden daar na 48 uur definitief verwijderd."

class PmListViewModel(val app: ZfApp) : ViewModel() {
    private val _state = MutableStateFlow(PmListState())
    val state: StateFlow<PmListState> = _state
    val ignoredUsers get() = app.ignoredUsers
    private var job: Job? = null

    /**
     * Berichten die je net hebt verwijderd, als "box:id". Ze verdwijnen meteen uit de lijst; pas na een paar
     * seconden (tijd voor "Ongedaan maken") gaat het verwijderen echt naar het forum.
     */
    private val _pending = MutableStateFlow<Set<String>>(emptySet())
    val pending: StateFlow<Set<String>> = _pending
    private var pendingBatch: List<Pair<String, PmBox>> = emptyList()
    /** De sessie waarin [pendingBatch] werd gepland; na uitloggen of wisselen gaat die niet meer door (hertoets 3). */
    private var pendingSession = 0
    private var pendingJob: Job? = null

    fun scheduleDelete(ids: List<String>, box: PmBox) {
        if (ids.isEmpty()) return
        commitPending() // een vorige verwijdering niet laten wachten
        val batch = ids.map { it to box }
        val session = app.forum.currentSession()
        pendingBatch = batch
        pendingSession = session
        _pending.update { it + batch.map { (id, b) -> key(id, b) } }
        pendingJob = viewModelScope.launch {
            kotlinx.coroutines.delay(UNDO_MILLIS)
            commit(batch, session)
        }
    }

    /** Prullenbak: een bericht terugzetten in postvak in of verzonden. */
    fun restore(id: String) {
        _pending.update { it + key(id, PmBox.TRASH) }
        viewModelScope.launch {
            val r = runCatching { app.forum.pmRestore(id) }
            runCatching { app.forum.pmList(_state.value.box, 1) }.onSuccess { p ->
                _state.update { it.copy(items = p.items, page = p.page, totalPages = p.totalPages) }
            }
            _pending.update { it - key(id, PmBox.TRASH) }
            r.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(error = "Terugzetten is niet gelukt: " + e.friendly()) }
            }
        }
    }

    /** "Ongedaan maken": de laatst verwijderde berichten terug in de lijst, er gaat niets naar het forum. */
    fun undoDelete() {
        pendingJob?.cancel(); pendingJob = null
        val batch = pendingBatch; pendingBatch = emptyList()
        _pending.update { it - batch.map { (id, b) -> key(id, b) }.toSet() }
    }

    private fun commitPending() {
        val batch = pendingBatch
        if (batch.isEmpty()) return
        pendingJob?.cancel(); pendingJob = null
        val session = pendingSession
        viewModelScope.launch { commit(batch, session) }
    }

    private suspend fun commit(batch: List<Pair<String, PmBox>>, session: Int) {
        if (pendingBatch == batch) pendingBatch = emptyList()
        var failed: Throwable? = null
        for ((id, b) in batch) {
            runCatching { app.forum.pmDelete(id, b, session) }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                failed = it
            }
        }
        // Ververs de lijst (ook het aantal ongelezen) en laat de berichten daarna los.
        runCatching { app.forum.pmList(_state.value.box, 1) }.onSuccess { p ->
            _state.update { it.copy(items = p.items, page = p.page, totalPages = p.totalPages) }
        }
        _pending.update { it - batch.map { (id, b) -> key(id, b) }.toSet() }
        failed?.let { e -> _state.update { it.copy(error = "Verwijderen is niet gelukt: " + e.friendly()) } }
    }

    override fun onCleared() {
        // Scherm weg voordat de tijd om was: toch verwijderen, op de achtergrond van de app.
        val batch = pendingBatch
        val session = pendingSession
        if (batch.isNotEmpty()) app.appScope.launch { batch.forEach { (id, b) -> runCatching { app.forum.pmDelete(id, b, session) } } }
        super.onCleared()
    }

    /** Meerdere berichten selecteren: aan via "Selecteren" rechtsboven of door lang indrukken. */
    val selectMode = MutableStateFlow(false)
    val selected = MutableStateFlow<Set<String>>(emptySet())
    fun startSelecting() { selectMode.value = true }
    fun stopSelecting() { selectMode.value = false; selected.value = emptySet() }
    fun toggle(id: String) {
        selectMode.value = true
        selected.update { if (id in it) it - id else it + id }
    }

    companion object {
        const val UNDO_MILLIS = 5_000L
        fun key(id: String, box: PmBox) = "${box.name}:$id"
    }

    fun setBox(box: PmBox) {
        if (box == _state.value.box && _state.value.page > 0) return
        _state.value = PmListState(box = box)
        refresh(initial = true)
    }

    fun refresh(initial: Boolean = false) {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = initial, refreshing = !initial, error = null, needsLogin = false) }
            runCatching { app.forum.pmList(_state.value.box, 1) }
                .onSuccess { p -> _state.update { it.copy(items = p.items, page = p.page, totalPages = p.totalPages, loading = false, refreshing = false) } }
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
        if (s.loading || s.refreshing || s.page == 0 || s.page >= s.totalPages) return
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            runCatching { app.forum.pmList(s.box, s.page + 1) }
                .onSuccess { p ->
                    _state.update { st ->
                        val known = st.items.map { it.id }.toSet()
                        st.copy(items = st.items + p.items.filter { it.id !in known }, page = p.page, totalPages = p.totalPages, loading = false)
                    }
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _state.update { it.copy(loading = false, error = e.friendly()) }
                }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PmListContent(
    vm: PmListViewModel,
    loggedIn: Boolean,
    onOpen: (PmSummary, PmBox) -> Unit,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    // Postvak in: berichten van leden die je negeert weglaten.
    val ignored by vm.ignoredUsers.items.collectAsStateWithLifecycle()
    // Net verwijderd (wacht nog op "Ongedaan maken"): niet tonen.
    val pending by vm.pending.collectAsStateWithLifecycle()
    val shown = remember(state.items, state.box, ignored, pending) {
        val visible = if (pending.isEmpty()) state.items
        else state.items.filter { PmListViewModel.key(it.id, state.box) !in pending }
        if (state.box != PmBox.INBOX || ignored.isEmpty()) visible
        else nl.kwillems.zeilersforum.data.IgnoredUsers.keys(ignored).let { keys ->
            visible.filter { nl.kwillems.zeilersforum.data.IgnoredUsers.key(it.partner) !in keys }
        }
    }
    // Meerdere berichten selecteren (lang indrukken): de ids die zijn aangevinkt.
    val selected by vm.selected.collectAsStateWithLifecycle()
    val selectMode by vm.selectMode.collectAsStateWithLifecycle()
    val selecting = selectMode || selected.isNotEmpty()
    LaunchedEffect(state.box) { vm.stopSelecting() }
    var confirmBulk by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val delete: (List<String>, PmBox) -> Unit = { ids, box ->
        vm.scheduleDelete(ids, box)
        vm.stopSelecting()
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(
                if (ids.size == 1) "Bericht verwijderd" else "${ids.size} berichten verwijderd",
                actionLabel = "Ongedaan maken", duration = androidx.compose.material3.SnackbarDuration.Short,
            )
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.undoDelete()
        }
    }
    // Verwijderd in het geopende bericht: hier afhandelen, met "Ongedaan maken".
    val app = vm.app
    val request by app.pmDeleteRequest.collectAsStateWithLifecycle()
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        app.pmDeleteRequest.value = null
        delete(listOf(r.first), r.second)
    }
    LaunchedEffect(state.error) {
        val e = state.error
        if (e != null && (e.startsWith("Verwijderen") || e.startsWith("Terugzetten"))) snackbar.showSnackbar(e)
    }
    androidx.activity.compose.BackHandler(enabled = selecting) { vm.stopSelecting() }
    val listState = rememberLazyListState()
    // Bij terugkeren (na lezen, beantwoorden of verwijderen) de lijst stil verversen.
    LifecycleResumeEffect(Unit) {
        if (vm.state.value.page == 0) vm.refresh(initial = true) else vm.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(loggedIn) { if (loggedIn && vm.state.value.needsLogin) vm.refresh(initial = true) }
    val nearEnd by remember {
        derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 10 }
    }
    LaunchedEffect(nearEnd, state.items.size) { if (nearEnd) vm.loadMore() }

    Box(modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            // Selectiebalk: hoeveel geselecteerd, alles selecteren, verwijderen.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.stopSelecting() }) { Icon(Icons.Filled.Close, "Stoppen met selecteren") }
                Text("${selected.size} geselecteerd", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                val all = shown.isNotEmpty() && selected.size == shown.size
                TextButton(onClick = { vm.selected.value = if (all) emptySet() else shown.map { it.id }.toSet() }) {
                    Text(if (all) "Niets selecteren" else "Alles selecteren")
                }
                IconButton(onClick = { confirmBulk = true }, enabled = selected.isNotEmpty()) { Icon(Icons.Filled.Delete, "Verwijderen") }
            }
        } else {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                listOf(PmBox.INBOX to "Postvak in", PmBox.OUTBOX to "Verzonden", PmBox.TRASH to "Prullenbak").forEachIndexed { i, (box, label) ->
                    SegmentedButton(
                        selected = state.box == box,
                        onClick = { vm.setBox(box) },
                        shape = SegmentedButtonDefaults.itemShape(i, 3),
                    ) { Text(label) }
                }
            }
        }
        PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
            when {
                state.needsLogin -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.AccountCircle, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Log in om je privéberichten te zien.", modifier = Modifier.padding(top = 12.dp))
                    Button(onClick = onLogin, modifier = Modifier.padding(top = 16.dp)) { Text("Inloggen") }
                }
                state.items.isEmpty() && state.loading ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.items.isEmpty() && state.error != null ->
                    ErrorPane(state.error!!, onRetry = { vm.refresh(initial = true) })
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (state.box == PmBox.TRASH) {
                        item(key = "trash-note") {
                            Text(
                                "Verwijderde berichten blijven hier 48 uur staan. Om een bericht te lezen, zet je het terug.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        }
                        items(shown, key = { it.id }) { m ->
                            TrashRow(m, onRestore = {
                                vm.restore(m.id)
                                scope.launch {
                                    snackbar.currentSnackbarData?.dismiss()
                                    snackbar.showSnackbar(if (m.sent) "Teruggezet in verzonden" else "Teruggezet in postvak in")
                                }
                            })
                        }
                    } else items(shown, key = { it.id }) { m ->
                        val isSelected = m.id in selected
                        val toggle = { vm.toggle(m.id) }
                        // Naar links vegen = verwijderen (met "Ongedaan maken"); niet tijdens het selecteren.
                        val swipe = androidx.compose.material3.rememberSwipeToDismissBoxState()
                        androidx.compose.material3.SwipeToDismissBox(
                            state = swipe,
                            enableDismissFromStartToEnd = false,
                            gesturesEnabled = !selecting,
                            onDismiss = { delete(listOf(m.id), state.box) },
                            backgroundContent = {
                                Box(
                                    Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium)
                                        .background(MaterialTheme.colorScheme.errorContainer)
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) { Icon(Icons.Filled.Delete, "Verwijderen", tint = MaterialTheme.colorScheme.onErrorContainer) }
                            },
                        ) {
                            PmRow(
                                m, state.box, selecting = selecting, selected = isSelected,
                                onClick = { if (selecting) toggle() else onOpen(m, state.box) },
                                onLongClick = { toggle() },
                            )
                        }
                    }
                    if (state.loading) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
                    }
                    if (!state.loading && shown.isEmpty()) item {
                        Text(if (state.box == PmBox.TRASH) "De prullenbak is leeg" else "Geen berichten",
                            color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(16.dp))
                    }
                }
            }
        }
    }
    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
    }

    if (confirmBulk) AlertDialog(
        onDismissRequest = { confirmBulk = false },
        title = { Text(if (selected.size == 1) "Bericht verwijderen?" else "${selected.size} berichten verwijderen?") },
        text = { Text(PM_TRASH_NOTE) },
        confirmButton = { TextButton(onClick = { confirmBulk = false; delete(selected.toList(), state.box) }) { Text("Verwijderen") } },
        dismissButton = { TextButton(onClick = { confirmBulk = false }) { Text("Annuleren") } },
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PmRow(
    m: PmSummary,
    box: PmBox,
    selecting: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    val bold = box == PmBox.INBOX && m.unread
    ElevatedCard(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Selecteren"),
        colors = if (selected) androidx.compose.material3.CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ) else androidx.compose.material3.CardDefaults.elevatedCardColors(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selecting) Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.padding(end = 4.dp))
            else Box(Modifier.size(10.dp).clip(CircleShape).background(if (bold) MaterialTheme.colorScheme.primary else Color.Transparent))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (box == PmBox.OUTBOX) "Aan " else "") + m.partner,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(m.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    m.preview,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (box == PmBox.OUTBOX && m.unread) Text(
                    "Nog niet gelezen", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

/** Eén regel in de prullenbak: van of aan wie, de eerste woorden, wanneer verwijderd, en "Terugzetten". */
@Composable
private fun TrashRow(m: PmSummary, onRestore: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    (if (m.sent) "Aan " else "Van ") + m.partner,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    m.preview, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text("Verwijderd ${m.date}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
            TextButton(onClick = onRestore) { Text("Terugzetten") }
        }
    }
}

// ---------- Eén bericht lezen en beantwoorden ----------

data class PmState(
    val message: PmMessage? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val reply: String = "",
    val sending: Boolean = false,
    val sent: Boolean = false,
    val deleted: Boolean = false,
    val info: String? = null,
)

class PmViewModel(private val app: ZfApp, private val id: String, val box: PmBox) : ViewModel() {
    val settings = app.settings.settings
    private val _state = MutableStateFlow(PmState())
    val state: StateFlow<PmState> = _state

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { app.forum.pmMessage(id, box) }
                .onSuccess { m -> _state.update { it.copy(message = m, loading = false) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.friendly()) } }
        }
    }

    fun setReply(t: String) = _state.update { it.copy(reply = t.take(PM_MAX)) }

    fun send() {
        val s = _state.value
        val form = s.message?.replyForm ?: return
        if (s.reply.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(sending = true) }
            runCatching { app.forum.pmSend(form, s.reply, toName = null, copyToMe = false) }
                .onSuccess { _state.update { it.copy(sending = false, reply = "", sent = true, info = "Antwoord verzonden") } }
                .onFailure { e -> _state.update { it.copy(sending = false, info = e.friendly()) } }
        }
    }

    /** Terug naar de lijst; die verwijdert het bericht, met "Ongedaan maken" (zoals bij vegen). */
    fun delete() {
        app.pmDeleteRequest.value = id to box
        _state.update { it.copy(deleted = true) }
    }

    fun clearInfo() = _state.update { it.copy(info = null) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PmScreen(vm: PmViewModel, partner: String, onBack: () -> Unit, onOpenImages: (List<String>, Int) -> Unit) {
    val stateForSend by vm.state.collectAsStateWithLifecycle()
    val sendReply = nl.kwillems.zeilersforum.ui.components.rememberSendWithEmojiCheck(
        texts = { listOf(stateForSend.reply to true) }, send = vm::send,
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
    LaunchedEffect(state.info) { state.info?.let { snackbar.showSnackbar(it); vm.clearInfo() } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = nl.kwillems.zeilersforum.ui.zfTopBarColors(),
                title = {
                    Column {
                        Text(if (vm.box == PmBox.INBOX) "Bericht van" else "Bericht aan", style = MaterialTheme.typography.labelMedium)
                        Text(state.message?.partner?.ifBlank { null } ?: partner, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Terug") } },
                actions = {
                    state.message?.partnerUrl?.let { url ->
                        IconButton(onClick = { nl.kwillems.zeilersforum.ui.ForumLinks.open(ctx, url) }) { Icon(Icons.Filled.Person, "Profiel") }
                    }
                    state.message?.let { m ->
                        IconButton(onClick = { nl.kwillems.zeilersforum.ui.components.copyToClipboard(ctx, m.plainText, "Privébericht", sensitive = true) }) {
                            Icon(Icons.Outlined.ContentCopy, "Kopieer tekst")
                        }
                    }
                    if (state.message != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Verwijderen") }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            val m = state.message
            when {
                state.loading && m == null -> CircularProgressIndicator(Modifier.padding(32.dp))
                m == null -> ErrorPane(state.error ?: "Bericht niet gevonden", onRetry = vm::load)
                else -> Column(
                    Modifier.widthIn(max = 840.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (m.avatar != null) AsyncImage(
                            model = m.avatar, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(40.dp).clip(CircleShape),
                        ) else Box(
                            Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.Person, null) }
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(m.partner, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(m.date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val images = remember(m) { m.blocks.filterIsInstance<nl.kwillems.zeilersforum.data.Block.Image>().map { it.src } }
                    PostContent(
                        m.blocks, loadImages = true,
                        onImageClick = { src -> onOpenImages(images, images.indexOf(src).coerceAtLeast(0)) },
                        onlyForumImagesAuto = true,
                    )

                    if (m.replyForm != null) {
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        if (state.sent) Text("✓ Antwoord verzonden", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        var reply by rememberPmField(state.reply)
                        // Instelling "Opmaakbalk": bovenaan = boven het antwoordvak, onderaan = eronder.
                        val toolbarTop = vm.settings.collectAsStateWithLifecycle(initialValue = null).value?.editorToolbarTop ?: false
                        val replyToolbar: @Composable () -> Unit = {
                            PmToolbar(m.replyForm.smileys, { reply }, { reply = it.limited(); vm.setReply(reply.text) }, enabled = !state.sending, atTop = toolbarTop)
                        }
                        if (toolbarTop) replyToolbar()
                        OutlinedTextField(
                            value = reply,
                            onValueChange = { reply = it.limited(); vm.setReply(reply.text) },
                            label = { Text("Antwoord aan ${m.partner}") },
                            minLines = 4,
                            enabled = !state.sending,
                            supportingText = { Text("${PM_MAX - state.reply.length} tekens over") },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!toolbarTop) replyToolbar()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(onClick = sendReply, enabled = !state.sending && state.reply.isNotBlank()) {
                                if (state.sending) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Verstuur")
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Bericht verwijderen?") },
        text = { Text("Het bericht gaat naar de prullenbak op de site en wordt daar na 48 uur definitief verwijderd.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete() }) { Text("Verwijderen") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuleren") } },
    )
}

// ---------- Nieuw bericht ----------

data class PmComposeState(
    val to: String = "",
    val text: String = "",
    val copyToMe: Boolean = false,
    val form: PostForm? = null,
    val loading: Boolean = true,
    val sending: Boolean = false,
    val needsLogin: Boolean = false,
    val error: String? = null,
    val sent: Boolean = false,
)

class PmComposeViewModel(private val app: ZfApp, to: String?) : ViewModel() {
    val settings = app.settings.settings
    private val _state = MutableStateFlow(PmComposeState(to = to.orEmpty()))
    val state: StateFlow<PmComposeState> = _state

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, needsLogin = false) }
            runCatching { app.forum.pmNewForm() }
                .onSuccess { f -> _state.update { it.copy(form = f, loading = false) } }
                .onFailure { e -> _state.update { it.copy(loading = false, needsLogin = e is NotLoggedInException, error = e.friendly()) } }
        }
    }

    fun setTo(v: String) = _state.update { it.copy(to = v) }
    fun setText(v: String) = _state.update { it.copy(text = v.take(PM_MAX)) }
    fun setCopy(v: Boolean) = _state.update { it.copy(copyToMe = v) }
    fun clearError() = _state.update { it.copy(error = null) }

    fun send() {
        val s = _state.value
        val form = s.form ?: return
        if (s.to.isBlank() || s.text.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(sending = true, error = null) }
            runCatching { app.forum.pmSend(form, s.text, toName = s.to, copyToMe = s.copyToMe) }
                .onSuccess { _state.update { it.copy(sending = false, sent = true) } }
                .onFailure { e ->
                    // Een formulier is na een poging verbruikt; een vers formulier ophalen voor de volgende poging.
                    _state.update { it.copy(sending = false, error = e.friendly()) }
                    runCatching { app.forum.pmNewForm() }.onSuccess { f -> _state.update { it.copy(form = f) } }
                }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PmComposeScreen(vm: PmComposeViewModel, onBack: () -> Unit, onSent: () -> Unit, onLogin: () -> Unit) {
    val stateForSend by vm.state.collectAsStateWithLifecycle()
    val sendNew = nl.kwillems.zeilersforum.ui.components.rememberSendWithEmojiCheck(
        texts = { listOf(stateForSend.text to true) }, send = vm::send,
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.sent) { if (state.sent) onSent() }
    LaunchedEffect(state.error, state.form) {
        if (state.form != null) state.error?.let { snackbar.showSnackbar(it); vm.clearError() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = nl.kwillems.zeilersforum.ui.zfTopBarColors(),
                title = { Text("Nieuw bericht") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.Close, "Annuleren") } },
                actions = {
                    if (state.sending) CircularProgressIndicator(Modifier.padding(end = 16.dp).size(24.dp), color = nl.kwillems.zeilersforum.ui.zf.onBar)
                    else IconButton(
                        onClick = sendNew,
                        enabled = state.form != null && state.to.isNotBlank() && state.text.isNotBlank(),
                    ) { Icon(Icons.AutoMirrored.Filled.Send, "Versturen") }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.padding(32.dp))
                state.needsLogin -> Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Je moet ingelogd zijn om berichten te sturen.")
                    Button(onClick = onLogin, modifier = Modifier.padding(top = 16.dp)) { Text("Inloggen") }
                }
                state.form == null -> ErrorPane(state.error ?: "Formulier niet gevonden", onRetry = vm::load)
                else -> Column(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                var text by rememberPmField(state.text)
                // Instelling "Opmaakbalk": bovenaan het scherm, of onderaan boven het toetsenbord (zoals bij een forumbericht).
                val toolbarTop = vm.settings.collectAsStateWithLifecycle(initialValue = null).value?.editorToolbarTop ?: false
                val toolbar: @Composable () -> Unit = {
                    PmToolbar(state.form?.smileys.orEmpty(), { text }, { text = it.limited(); vm.setText(text.text) }, enabled = !state.sending, atTop = toolbarTop)
                }
                if (toolbarTop) toolbar()
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = state.to, onValueChange = vm::setTo,
                        label = { Text("Aan (gebruikersnaam)") },
                        singleLine = true, enabled = !state.sending,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = text, onValueChange = { text = it.limited(); vm.setText(text.text) },
                        label = { Text("Bericht") },
                        minLines = 8, enabled = !state.sending,
                        supportingText = { Text("${PM_MAX - state.text.length} tekens over") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { vm.setCopy(!state.copyToMe) }) {
                        Checkbox(checked = state.copyToMe, onCheckedChange = vm::setCopy)
                        Text("Kopie naar mijzelf")
                    }
                }
                if (!toolbarTop) toolbar()
                }
            }
        }
    }
}

/**
 * Tekstvak van een privébericht met cursor en selectie (nodig voor de opmaakbalk). Het tekstvak is de bron; het
 * ViewModel krijgt elke wijziging. Alleen als het ViewModel de tekst leegmaakt (na verzenden) volgt het tekstvak.
 * Niet bij elk verschil: tijdens snel typen loopt de tekst van het ViewModel een toetsaanslag achter, en dan zou
 * het tekstvak letters kwijtraken.
 */
@Composable
private fun rememberPmField(text: String): androidx.compose.runtime.MutableState<TextFieldValue> {
    val field = remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    LaunchedEffect(text) {
        if (text.isEmpty() && field.value.text.isNotEmpty()) field.value = TextFieldValue("")
    }
    return field
}

/** Hooguit [PM_MAX] tekens, zoals het ViewModel. */
private fun TextFieldValue.limited() = if (text.length <= PM_MAX) this else copy(text = text.take(PM_MAX))

/** De opmaakbalk met alleen wat de privéberichten (uddeIM) kennen. */
@Composable
private fun PmToolbar(
    smileys: List<nl.kwillems.zeilersforum.data.Smiley>,
    value: () -> TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    enabled: Boolean,
    atTop: Boolean,
) {
    nl.kwillems.zeilersforum.ui.editor.EditorToolbar(
        smileys = smileys,
        selectedText = {
            val v = value()
            v.text.substring(minOf(v.selection.start, v.selection.end), maxOf(v.selection.start, v.selection.end))
        },
        onFormat = { f -> onChange(f(value())) },
        enabled = enabled,
        atTop = atTop,
        pm = true,
    )
}
