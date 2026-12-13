package nl.kwillems.zeilersforum.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nl.kwillems.zeilersforum.ZfApp
import nl.kwillems.zeilersforum.data.ForumParser
import nl.kwillems.zeilersforum.data.TopicFlags
import nl.kwillems.zeilersforum.data.OnlineMember
import nl.kwillems.zeilersforum.data.Post
import nl.kwillems.zeilersforum.data.PostOrder
import nl.kwillems.zeilersforum.data.TopicPage

data class TopicState(
    val title: String = "",
    val posts: List<Post> = emptyList(),
    val order: PostOrder = PostOrder.OLDEST_FIRST,
    val totalPages: Int = 1,
    /** Pagina's die al geladen zijn (1-gebaseerd). */
    val loadedPages: Set<Int> = emptySet(),
    /** Volgende pagina om te laden in de gekozen richting, of null als alles er is. */
    val nextPage: Int? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
    /** Korte melding voor de gebruiker (bijvoorbeeld "Bericht verwijderd"). */
    val notice: String? = null,
    /** Id van het bericht dat nu wordt verwijderd. */
    val deleting: String? = null,
    val replyUrl: String? = null,
    val loggedIn: Boolean = false,
    /** "Wie leest er mee?" (alleen als je bent ingelogd). */
    val readers: List<OnlineMember> = emptyList(),
    /** Favoriet en abonnement van dit onderwerp (knoppen van de site). */
    val flags: TopicFlags = TopicFlags(),
    /** Forum (categorie) van het onderwerp. */
    val forumName: String = "",
    val forumUrl: String? = null,
    /** Bericht waar de lijst naartoe moet scrollen ([SCROLL_TOP] = bovenaan); daarna weer null. */
    val scrollTo: String? = null,
    val loadingPrevious: Boolean = false,
    /** De laatste wijziging was een eerdere pagina bovenaan erbij (niet verversen): niet naar boven schuiven. */
    val grewAbove: Boolean = false,
    /** Bericht waar naartoe gesprongen is (leesplek, eerste nieuwe bericht, link): de kop licht even op. */
    val highlight: String? = null,
    /** Waarom (bij [highlight]): "Hier was je", "Eerste nieuwe", "Jouw bericht" of "Gelinkt bericht". */
    val highlightLabel: String? = null,
    /** Berichten met dit nummer of hoger zijn nieuw (sinds je vorige bezoek); null = niet bekend. */
    val newFrom: Long? = null,
) {
    /** Laagste geladen pagina; bij oud → nieuw kunnen de pagina's daarvoor nog worden geladen. */
    val firstLoadedPage: Int get() = loadedPages.minOrNull() ?: 1
    val lastLoadedPage: Int get() = loadedPages.maxOrNull() ?: 1

    /**
     * Pagina die boven de lijst hoort maar nog niet geladen is: bij oud → nieuw de pagina vóór
     * de eerste geladen pagina, bij nieuw → oud de pagina ná de laatste. null = niets meer.
     */
    val pageAbove: Int? get() = when (order) {
        PostOrder.OLDEST_FIRST -> (firstLoadedPage - 1).takeIf { it >= 1 }
        PostOrder.NEWEST_FIRST -> (lastLoadedPage + 1).takeIf { it <= totalPages }
    }.takeIf { loadedPages.isNotEmpty() }
    val hasEarlier: Boolean get() = pageAbove != null

    companion object {
        const val SCROLL_TOP = "#top"
        /** Helemaal onderaan de lijst (het einde van het onderwerp). */
        const val SCROLL_END = "#end"
    }
}

/**
 * Laadt een onderwerp pagina voor pagina. Bij "nieuw → oud" wordt eerst de laatste
 * pagina geladen (berichten omgedraaid) en daarna steeds de pagina ervoor.
 */
class TopicViewModel(
    private val app: ZfApp,
    url: String,
    title: String,
    private val lastPageUrl: String?,
    /** Aantal nieuwe berichten volgens de lijst waaruit je kwam; dan openen bij het eerste nieuwe bericht. */
    private val newCount: Int = 0,
) : ViewModel() {

    private val baseUrl = ForumParser.baseTopicUrl(url)
    private var linkStart = ForumParser.startOf(url)
    private val topicId = ForumParser.topicId(url)
    /** Berichtnummer uit de link (#1710580), om daar naartoe te springen. */
    /** Het eerste nieuwe bericht, als daar bij het openen naartoe is gesprongen. */
    private var unreadAnchor: String? = null
    private var anchor = url.substringAfter('#', "").takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
    /** Op welke pagina elk geladen bericht staat, voor het onthouden van de leespositie. */
    private val postPage = mutableMapOf<String, Int>()
    private var firstLoad = true
    /** Bericht dat nu bovenaan het scherm staat (ook als het niet wordt opgeslagen). */
    private var topPost: String? = null
    private var perPage = DEFAULT_PER_PAGE
    private var job: Job? = null

    private val _state = MutableStateFlow(TopicState(title = title))
    val state: StateFlow<TopicState> = _state

    val settings = app.settings.settings

    init {
        viewModelScope.launch {
            app.settings.settings.map { it.postOrder }.distinctUntilChanged().collect { order ->
                _state.update { it.copy(order = order) }
                val first = firstLoad
                firstLoad = false
                // Nieuwe berichten bij oud → nieuw: openen bij het eerste nieuwe bericht (adres van het forum zelf).
                // Bij nieuw → oud staan die al bovenaan; dan gewoon bovenaan beginnen.
                if (first && newCount > 0 && order == PostOrder.OLDEST_FIRST && linkStart == 0 && anchor == null) {
                    app.forum.firstUnread(url)?.let { target ->
                        val unreadId = target.substringAfter('#', "").takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                        unreadAnchor = unreadId
                        // Geen melding: het label "Eerste nieuwe" en de labels "Nieuw" laten het zien.
                        if (unreadId != null) _state.update { it.copy(newFrom = unreadId.toLongOrNull()) }
                        // Met "verder waar je was": komt je leesplek eerder, dan daar beginnen (zie [resumeComesFirst]).
                        val pos = if (app.settings.settings.first().resumesFor(order)) app.readingPositions.get(topicId) else null
                        if (pos == null || !resumeComesFirst(pos.page, pos.postId, ForumParser.startOf(target), unreadId)) {
                            linkStart = ForumParser.startOf(target)
                            anchor = unreadId
                        }
                    }
                }
                // Bij de eerste keer openen (gewone link): verder waar je was gebleven, als dat is ingesteld.
                val wanted = app.settings.settings.first().resumesFor(order)
                val resume = if (first && wanted && linkStart == 0 && anchor == null)
                    app.readingPositions.get(topicId) else null
                load(
                    order,
                    initial = _state.value.posts.isEmpty(),
                    startPage = resume?.page,
                    scrollTo = resume?.postId ?: anchor.takeIf { first },
                    resuming = resume != null,
                )
            }
        }
    }

    private fun pageUrl(page: Int) = ForumParser.pageUrl(baseUrl, page, perPage)

    private fun ordered(page: TopicPage, order: PostOrder) =
        if (order == PostOrder.NEWEST_FIRST) page.posts.reversed() else page.posts

    /** Sessie van de laatst vers opgehaalde pagina: daarin horen de knoppen (favoriet, abonnement, verwijderen). */
    private var pageSession: Int? = null

    private fun apply(page: TopicPage) {
        perPage = page.perPage
        page.session?.let { pageSession = it }
        _state.update {
            it.copy(
                title = page.title.ifBlank { it.title },
                totalPages = page.totalPages,
                replyUrl = page.replyUrl ?: it.replyUrl,
                loggedIn = page.loggedIn,
                forumName = page.forumName.ifBlank { it.forumName },
                forumUrl = page.forumUrl ?: it.forumUrl,
                readers = page.readers ?: if (page.loggedIn) it.readers else emptyList(),
                flags = if (page.flags.hasAny) page.flags else if (page.loggedIn) it.flags else TopicFlags(),
            )
        }
    }

    /** Favoriet aan of uit (knop van de site). */
    fun toggleFavorite() {
        val f = _state.value.flags
        toggle(f.favoriteUrl, if (f.isFavorite) "Uit favorieten gehaald" else "Toegevoegd aan favorieten")
    }

    /** Abonnement aan of uit; het forum mailt bij nieuwe reacties. */
    fun toggleSubscription() {
        val f = _state.value.flags
        toggle(f.subscribeUrl, if (f.isSubscribed) "Abonnement opgezegd" else "Geabonneerd: je krijgt een mail bij nieuwe reacties")
    }

    /**
     * Klikt de knop van de site aan. Stuurt de site de onderwerppagina terug, dan komt de nieuwe stand daaruit;
     * anders (doorverwijzing, tussenpagina) wordt het onderwerp opnieuw geladen, met de echte stand.
     */
    private fun toggle(actionUrl: String?, message: String) {
        actionUrl ?: return
        viewModelScope.launch {
            runCatching { app.forum.toggleTopicFlag(actionUrl, pageSession) }
                .onSuccess { f ->
                    _state.update { it.copy(flags = f ?: it.flags, notice = message) }
                    if (f == null) refresh()
                }
                .onFailure { e -> _state.update { it.copy(error = e.friendly()) } }
        }
    }

    /**
     * Laadt vanaf het begin in de gekozen volgorde. [startPage] = specifieke pagina,
     * [scrollTo] = bericht (of [TopicState.SCROLL_TOP]) om na het laden naartoe te scrollen.
     */
    fun load(
        order: PostOrder = _state.value.order,
        initial: Boolean = false,
        startPage: Int? = null,
        scrollTo: String? = null,
        resuming: Boolean = false,
    ) {
        job?.cancel()
        job = viewModelScope.launch {
            val fresh = _state.value.posts.isEmpty()
            _state.update { it.copy(loading = initial, refreshing = !initial, error = null) }
            // Eerst de bewaarde versie tonen (meteen), dan de nieuwe ophalen.
            var shownTarget: String? = null
            if (initial && fresh) {
                val cachedPage = when {
                    startPage != null -> app.forum.cachedTopicPage(pageUrl(startPage))
                    linkStart > 0 -> app.forum.cachedTopicPage("$baseUrl?start=$linkStart")
                    order == PostOrder.OLDEST_FIRST -> app.forum.cachedTopicPage(baseUrl)
                    else -> app.forum.cachedLastTopicPage(baseUrl)
                }
                // Staat het bericht waar je heen gaat niet in de bewaarde versie (zoals het eerste nieuwe bericht, dat er
                // bij je vorige bezoek nog niet was), dan die niet tonen maar op de nieuwe versie wachten en meteen op de
                // goede plek beginnen. Anders bleef de lijst bovenaan de bewaarde pagina staan (zoals iOS ae9a4d6).
                val missing = scrollTo != null && scrollTo != TopicState.SCROLL_TOP && scrollTo != TopicState.SCROLL_END &&
                    cachedPage?.posts?.none { it.id == scrollTo } == true
                if (cachedPage != null && !missing) {
                    show(cachedPage, order, startPage, scrollTo, resuming, refreshing = true, highlight = true)
                    shownTarget = _state.value.scrollTo ?: TopicState.SCROLL_TOP
                }
            }
            runCatching {
                val first: TopicPage = when {
                    startPage != null -> app.forum.topicPage(pageUrl(startPage))
                    // Link naar een bepaalde pagina/bericht: die pagina, in beide volgordes.
                    linkStart > 0 && fresh ->
                        app.forum.topicPage("$baseUrl?start=$linkStart")
                    order == PostOrder.OLDEST_FIRST -> app.forum.topicPage(baseUrl)
                    else -> {
                        // Nieuwste eerst: laatste pagina nodig.
                        val hint = lastPageUrl?.substringBefore('#')
                        val candidate = app.forum.topicPage(if (initial && hint != null) hint else baseUrl)
                        if (candidate.page >= candidate.totalPages) candidate
                        else {
                            perPage = candidate.perPage
                            app.forum.topicPage(pageUrl(candidate.totalPages))
                        }
                    }
                }
                first
            }.onSuccess { page ->
                if (page.loggedIn) app.topicsRead.tryEmit(topicId)
                if (shownTarget == null) show(page, order, startPage, scrollTo, resuming, refreshing = false, highlight = initial)
                else {
                    // De bewaarde versie stond er al (en er is al gescrold): alleen bijwerken, niet opnieuw springen.
                    val stillThere = shownTarget == TopicState.SCROLL_TOP || page.posts.any { it.id == shownTarget }
                    show(page, order, startPage, scrollTo.takeIf { !stillThere }, resuming = false, refreshing = false)
                }
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(loading = false, refreshing = false, error = e.friendly()) }
            }
        }
    }

    /** Zet een geladen (of bewaarde) pagina in de lijst, met scrollen en (bij een sprong) het oplichten van het bericht. */
    private fun show(
        page: TopicPage, order: PostOrder, startPage: Int?, scrollTo: String?, resuming: Boolean, refreshing: Boolean,
        /** Bij een sprong naar een bericht de kop even laten oplichten (niet bij verversen). */
        highlight: Boolean = false,
        /** Eigen uitleg bij het oplichten; anders afgeleid (leesplek, eerste nieuwe, link). */
        label: String? = null,
    ) {
        apply(page)
        remember(page)
        val next = if (order == PostOrder.NEWEST_FIRST) page.page - 1 else page.page + 1
        val target = scrollTo?.takeIf { t -> t == TopicState.SCROLL_TOP || t == TopicState.SCROLL_END || page.posts.any { p -> p.id == t } }
        val jumpedTo = target?.takeIf { t -> highlight && t != TopicState.SCROLL_TOP && t != TopicState.SCROLL_END }
        _state.update {
            it.copy(
                posts = ordered(page, order),
                loadedPages = setOf(page.page),
                grewAbove = false,
                nextPage = next.takeIf { n -> n in 1..page.totalPages },
                loading = false,
                refreshing = refreshing,
                scrollTo = target ?: if (startPage != null && scrollTo != null) TopicState.SCROLL_TOP else null,
                highlight = jumpedTo ?: it.highlight,
                highlightLabel = if (jumpedTo != null) label ?: when {
                    resuming -> "Hier was je"
                    jumpedTo == unreadAnchor -> "Eerste nieuwe"
                    else -> "Gelinkt bericht"
                } else it.highlightLabel,
            )
        }
        updateNewFrom()
    }

    fun loadMore() {
        val s = _state.value
        val next = s.nextPage ?: return
        if (s.loading || s.loadingMore || s.refreshing || next in s.loadedPages) return
        job = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            runCatching { fetchPage(next) }
                .onSuccess { page ->
                    apply(page)
                    remember(page)
                    val order = _state.value.order
                    val known = _state.value.posts.map { it.id }.toSet()
                    val after = if (order == PostOrder.NEWEST_FIRST) page.page - 1 else page.page + 1
                    _state.update {
                        it.copy(
                            posts = it.posts + ordered(page, order).filter { p -> p.id !in known },
                            loadedPages = it.loadedPages + page.page,
                            nextPage = after.takeIf { n -> n in 1..page.totalPages },
                            loadingMore = false,
                        )
                    }
                    updateNewFrom()
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _state.update { it.copy(loadingMore = false, error = e.friendly()) }
                }
        }
    }

    private fun remember(page: TopicPage) = page.posts.forEach { postPage[it.id] = page.page }

    /**
     * Pagina's die alvast worden opgehaald terwijl je naar de rand van de lijst scrolt (nog niet getoond), op URL.
     * Het scherm houdt ze zelf vast tot [loadMore] of [loadPrevious] ze oppakt, zonder houdbaarheid: zo wordt
     * een pagina nooit twee keer opgevraagd, ook niet als je eerst een tijd leest voordat je verder scrolt.
     */
    private val pending = mutableMapOf<String, Deferred<TopicPage?>>()

    private fun prefetch(page: Int) {
        val url = pageUrl(page)
        if (url in pending) return
        pending[url] = viewModelScope.async {
            try {
                app.forum.topicPage(url)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    /** De alvast opgehaalde pagina, of anders nu ophalen. Mislukte het vooraf ophalen, dan gewoon opnieuw. */
    private suspend fun fetchPage(page: Int): TopicPage {
        val url = pageUrl(page)
        return pending.remove(url)?.await() ?: app.forum.topicPage(url)
    }

    /** Je scrolt naar het einde van de lijst: de volgende pagina alvast ophalen. */
    fun prefetchMore() {
        val s = _state.value
        val next = s.nextPage ?: return
        if (s.loading || s.scrollTo != null || next in s.loadedPages) return
        prefetch(next)
    }

    /** Je scrolt naar het begin van de lijst: de pagina erboven alvast ophalen. */
    fun prefetchPrevious() {
        val s = _state.value
        val prev = s.pageAbove ?: return
        if (s.loading || s.scrollTo != null || prev in s.loadedPages) return
        prefetch(prev)
    }

    /** Laadt de pagina die boven de lijst hoort (eerdere bij oud → nieuw, nieuwere bij nieuw → oud). */
    fun loadPrevious() {
        val s = _state.value
        val prev = s.pageAbove ?: return
        if (s.loading || s.loadingPrevious || s.refreshing) return
        viewModelScope.launch {
            _state.update { it.copy(loadingPrevious = true) }
            runCatching { fetchPage(prev) }
                .onSuccess { page ->
                    apply(page)
                    remember(page)
                    _state.update {
                        val known = it.posts.map { p -> p.id }.toSet()
                        it.copy(
                            posts = ordered(page, it.order).filter { p -> p.id !in known } + it.posts,
                            loadedPages = it.loadedPages + page.page,
                            loadingPrevious = false,
                            grewAbove = true,
                        )
                    }
                    updateNewFrom()
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _state.update { it.copy(loadingPrevious = false, error = e.friendly()) }
                }
        }
    }

    /** Het bericht bovenaan het scherm; wordt onthouden als leespositie van dit onderwerp. */
    fun setTopPost(postId: String) { topPost = postId }

    fun rememberPosition(postId: String) {
        topPost = postId
        val s = _state.value
        if (s.loading || s.refreshing || s.scrollTo != null) return
        val page = postPage[postId] ?: return
        app.readingPositions.save(topicId, page, postId)
    }

    /**
     * Na reageren of bewerken: de pagina die het forum terugstuurde meteen tonen en naar je
     * bericht springen, zonder opnieuw op te halen. false = niets klaar, dan gewoon verversen.
     */
    fun showPosted(): Boolean {
        val p = app.forum.takePosted(baseUrl) ?: return false
        job?.cancel()
        val order = _state.value.order
        // Wacht het bericht op goedkeuring, dan naar het einde (waar het later komt), zonder "Jouw bericht", met de
        // melding van het forum.
        val target = p.focusPost ?: if (p.pendingReview != null) TopicState.SCROLL_END else TopicState.SCROLL_TOP
        show(p.page, order, startPage = null, scrollTo = target, resuming = false, refreshing = false, highlight = true, label = "Jouw bericht")
        p.pendingReview?.let { msg -> _state.update { it.copy(notice = msg) } }
        return true
    }

    fun clearScroll() = _state.update { it.copy(scrollTo = null) }
    fun clearHighlight() = _state.update { it.copy(highlight = null, highlightLabel = null) }

    /**
     * Nieuw → oud: de nieuwe berichten zijn de [newCount] nieuwste. Zodra die geladen zijn (vanaf de laatste
     * pagina), weet de app vanaf welk nummer ze "Nieuw" zijn.
     */
    private fun updateNewFrom() {
        val s = _state.value
        if (newCount <= 0 || s.order != PostOrder.NEWEST_FIRST || s.newFrom != null || s.totalPages !in s.loadedPages) return
        val ids = s.posts.mapNotNull { it.id.toLongOrNull() }.sortedDescending()
        if (ids.size >= newCount) _state.update { it.copy(newFrom = ids[newCount - 1]) }
    }

    /** "Naar het begin" (oud → nieuw) of "Naar het nieuwste" (nieuw → oud): bovenaan de gewone startpagina. */
    fun toBeginning() {
        val order = _state.value.order
        if (order == PostOrder.NEWEST_FIRST) load(order, initial = true, scrollTo = TopicState.SCROLL_TOP)
        else load(order, initial = true, startPage = 1, scrollTo = TopicState.SCROLL_TOP)
    }

    /**
     * Naar het einde van het onderwerp: bij oud → nieuw de laatste pagina (het nieuwste bericht), bij nieuw → oud
     * de eerste (het oudste). Staat het einde al in de lijst, dan scrolt alleen het scherm (zie TopicScreen).
     */
    fun toEnd() {
        val s = _state.value
        if (s.nextPage == null) return
        val endPage = if (s.order == PostOrder.NEWEST_FIRST) 1 else s.totalPages
        load(s.order, initial = true, startPage = endPage, scrollTo = TopicState.SCROLL_END)
    }

    /**
     * Opnieuw laden. Bij oud → nieuw vanaf de pagina waar je bent, en je blijft bij hetzelfde bericht;
     * anders zou je na vernieuwen weer op pagina 1 staan.
     */
    fun refresh() {
        val s = _state.value
        val top = topPost?.takeIf { id -> s.posts.any { it.id == id } }
        if (s.order == PostOrder.OLDEST_FIRST && top != null) {
            load(s.order, initial = false, startPage = postPage[top] ?: s.firstLoadedPage, scrollTo = top)
        } else load(s.order, initial = false)
    }

    fun goToPage(page: Int) = load(_state.value.order, initial = true, startPage = page, scrollTo = TopicState.SCROLL_TOP)

    fun toggleOrder() {
        viewModelScope.launch {
            val newOrder = if (_state.value.order == PostOrder.OLDEST_FIRST) PostOrder.NEWEST_FIRST else PostOrder.OLDEST_FIRST
            app.settings.setPostOrder(newOrder)
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }
    fun clearNotice() = _state.update { it.copy(notice = null) }

    /** Verwijdert een eigen bericht en laadt het onderwerp opnieuw. */
    fun deletePost(post: Post) {
        val url = post.deleteUrl ?: return
        viewModelScope.launch {
            _state.update { it.copy(deleting = post.id) }
            runCatching { app.forum.deletePost(url, pageSession) }
                .onSuccess {
                    _state.update { it.copy(deleting = null, notice = "Bericht verwijderd") }
                    refresh()
                }
                .onFailure { e -> _state.update { it.copy(deleting = null, error = e.friendly()) } }
        }
    }

    /** Meldt een bericht aan de moderators. */
    fun reportPost(post: Post, reason: String, text: String) {
        val url = post.reportUrl ?: return
        viewModelScope.launch {
            runCatching { app.forum.reportPost(url, reason, text) }
                .onSuccess { _state.update { it.copy(notice = "Melding verstuurd naar de moderators") } }
                .onFailure { e -> _state.update { it.copy(error = e.friendly()) } }
        }
    }

    /** Link naar een bericht op het forum: de pagina waarop het staat, met #nummer. */
    fun postLink(postId: String): String = pageUrl(postPage[postId] ?: _state.value.firstLoadedPage) + "#" + postId

    val ignoredUsers get() = app.ignoredUsers
    val username get() = app.forum.username

    val webUrl: String get() = baseUrl

    companion object {
        /**
         * De pagina die het topicscherm als eerste zal ophalen (dezelfde keuzes als in [load]),
         * zodat die al kan worden opgehaald zodra je een onderwerp aanraakt.
         */
        /**
         * Nieuwe berichten en "verder waar je was" aan (oud → nieuw): open bij wat het eerst komt. Verliet je het
         * onderwerp halverwege, dan sla je zo niet over wat je nog niet gelezen had (het forum telt alleen berichten
         * van na je vorige bezoek als nieuw); had je alles gelezen, dan is het eerste nieuwe bericht eerder.
         * Eerst telt de pagina, op dezelfde pagina het berichtnummer (lager = eerder).
         */
        fun resumeComesFirst(resumePage: Int, resumePost: String, unreadStart: Int, unreadPost: String?): Boolean {
            val unreadPage = unreadStart / DEFAULT_PER_PAGE + 1
            if (resumePage != unreadPage) return resumePage < unreadPage
            val a = resumePost.toLongOrNull() ?: return false
            val b = unreadPost?.toLongOrNull() ?: return false
            return a < b
        }

        suspend fun plannedFirstUrl(app: ZfApp, url: String, lastPageUrl: String?, newCount: Int = 0): String {
            val base = ForumParser.baseTopicUrl(url)
            val start = ForumParser.startOf(url)
            if (start > 0) return "$base?start=$start"
            val hasAnchor = url.substringAfter('#', "").let { it.isNotEmpty() && it.all(Char::isDigit) }
            val s = app.settings.settings.first()
            // Zelfde keuze als het scherm: bij nieuwe berichten (oud → nieuw) de pagina van het eerste nieuwe bericht.
            if (!hasAnchor && newCount > 0 && s.postOrder == PostOrder.OLDEST_FIRST) {
                app.forum.firstUnread(url)?.let { target ->
                    val unreadStart = ForumParser.startOf(target)
                    val unreadId = target.substringAfter('#', "").takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
                    val pos = if (s.resumesFor(PostOrder.OLDEST_FIRST)) app.readingPositions.get(ForumParser.topicId(url)) else null
                    if (pos != null && resumeComesFirst(pos.page, pos.postId, unreadStart, unreadId)) {
                        return ForumParser.pageUrl(base, pos.page, DEFAULT_PER_PAGE)
                    }
                    return if (unreadStart > 0) "$base?start=$unreadStart" else base
                }
            }
            if (!hasAnchor && s.resumesFor(s.postOrder)) {
                app.readingPositions.get(ForumParser.topicId(url))?.let { return ForumParser.pageUrl(base, it.page, DEFAULT_PER_PAGE) }
            }
            return if (s.postOrder == PostOrder.NEWEST_FIRST) lastPageUrl?.substringBefore('#') ?: base else base
        }

        const val DEFAULT_PER_PAGE = 25
    }
}
