package nl.kwillems.zeilersforum.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Alle communicatie met zeilersforum.nl. */
class ForumRepository(
    private val client: OkHttpClient,
    private val cookies: PersistentCookieJar,
    private val credentials: CredentialStore,
    private val profilePrefs: android.content.SharedPreferences,
    /** Laatst opgehaalde pagina's, om ze meteen te kunnen tonen (zie [PageCache]). */
    private val pageCache: PageCache? = null,
    /** Sessiebewaking bij uitloggen; dezelfde als in de cookie-opslag van [client]. */
    private val session: SessionGuard = SessionGuard(),
) {
    private val _loggedIn = MutableStateFlow(false)
    val loggedIn: StateFlow<Boolean> = _loggedIn

    // Zonder ontsleutelen (de sleutelkluis van Android is traag), zodat het opstarten niet hoeft te wachten.
    private val _username = MutableStateFlow(credentials.username())
    val username: StateFlow<String?> = _username

    private val loginMutex = Mutex()

    /** Aantal ongelezen privéberichten (uit de zijmodule op elke pagina), null = onbekend/niet ingelogd. */
    private val _pmUnread = MutableStateFlow<Int?>(null)
    val pmUnread: StateFlow<Int?> = _pmUnread

    /** Eigen avatar (URL), bewaard zodat hij meteen zichtbaar is bij het openen van de app. */
    private val _avatar = MutableStateFlow(profilePrefs.getString(KEY_AVATAR, null))
    val avatar: StateFlow<String?> = _avatar

    private fun setAvatar(url: String?) {
        if (url == _avatar.value) return
        _avatar.value = url
        profilePrefs.edit().apply { if (url == null) remove(KEY_AVATAR) else putString(KEY_AVATAR, url) }.apply()
    }

    /**
     * Werkt ingelogd, ongelezen privéberichten en avatar bij vanuit een al ingelezen pagina. Alleen als er sinds
     * het ophalen ([epoch]) niet is uitgelogd.
     */
    private fun track(info: ForumParser.SessionInfo, epoch: Int) = session.ifCurrent(epoch) {
        _loggedIn.value = info.loggedIn
        _pmUnread.value = if (info.loggedIn) info.pmUnread ?: _pmUnread.value else null
        if (info.loggedIn) {
            sessionAlive()
            info.avatar?.let(::setAvatar)
        }
    }

    /**
     * Leest een opgehaalde pagina één keer in (op de achtergrond), werkt daaruit de sessiegegevens bij
     * en haalt er met [parse] de inhoud uit. Vroeger werd elke pagina vier à vijf keer ingelezen.
     */
    private suspend fun <T> parsed(html: String, url: String, epoch: Int, parse: (org.jsoup.nodes.Document) -> T): T =
        withContext(Dispatchers.Default) {
            val doc = ForumParser.document(html, url)
            track(ForumParser.sessionInfo(doc), epoch)
            parse(doc)
        }

    /** Zorgt dat de avatar bekend is (bijvoorbeeld na een update van de app). */
    suspend fun ensureAvatar() {
        val user = _username.value ?: return
        if (_avatar.value == null && _loggedIn.value) lookupAvatar(user)
    }

    /** Reserve: avatar opzoeken via een bericht van jezelf in de zoekfunctie. */
    private suspend fun lookupAvatar(username: String) {
        val epoch = session.current()
        runCatching {
            val url = SEARCH_URL.toHttpUrl().newBuilder()
                .addQueryParameter("query", "")
                .addQueryParameter("searchuser", username)
                .addQueryParameter("exactname", "1")
                .addQueryParameter("titleonly", "0")
                .addQueryParameter("searchdate", "all")
                .addQueryParameter("sortby", "lastpost")
                .addQueryParameter("order", "dec")
                .addQueryParameter("limit", "5")
                .build().toString()
            ForumParser.avatarOf(get(url), username)
        }.getOrNull()?.let { a -> session.ifCurrent(epoch) { setAvatar(a) } }
    }

    /** Alleen in de ontwikkelversie: bewaart opgehaalde HTML lokaal om de opbouw van de site te bekijken. */
    var debugDump: ((name: String, html: String) -> Unit)? = null

    /**
     * Alleen in de ontwikkelversie, en alleen als je het in de instellingen aanzet: ook onderweg pagina's bewaren
     * (onderwerp, bewerken, versturen). Standaard uit (hertoets 3).
     */
    @Volatile var debugDumpAuto = false

    /** Een testkopie onderweg: alleen als [debugDumpAuto] aan staat, en altijd weggepoetst. */
    private suspend fun dumpAuto(name: String, html: String, url: String) {
        val dump = debugDump ?: return
        if (!debugDumpAuto) return
        dump(name, withContext(Dispatchers.Default) { redact(html, url) })
    }

    /**
     * Alleen testversie: haalt pagina's op en bewaart ze lokaal met weggepoetste lange teksten,
     * zodat de opbouw te bekijken is zonder de inhoud van berichten.
     */
    suspend fun debugSavePages(pages: Map<String, String>): Int {
        var n = 0
        for ((name, url) in pages) {
            val html = runCatching { get(url) }.getOrNull() ?: continue
            debugDump?.invoke(name, withContext(Dispatchers.Default) { redact(html, url) })
            n++
        }
        return n
    }

    suspend fun debugFirstReadMessageId(inboxUrl: String): String? {
        val doc = org.jsoup.Jsoup.parse(get(inboxUrl), inboxUrl)
        return doc.select("#uddeim-overview tr").firstOrNull { it.selectFirst("img[src*=nonew_im]") != null }
            ?.selectFirst("input[name=arcmes[]]")?.attr("value")?.takeIf { it.isNotBlank() }
    }

    /**
     * Poetst een pagina weg voor een testkopie: lange teksten, beveiligingstokens en verborgen velden, en je eigen
     * gebruikersnaam (hertoets 3). De opbouw van de site blijft zichtbaar, de inhoud niet.
     */
    private fun redact(html: String, url: String): String {
        val doc = org.jsoup.Jsoup.parse(html, url)
        doc.select("script, style").remove()
        doc.traverse { node, _ ->
            if (node is org.jsoup.nodes.TextNode && node.text().trim().length > 30) node.text("[tekst]")
            if (node is org.jsoup.nodes.Element) {
                for (attr in listOf("title", "alt", "value", "content")) {
                    val v = node.attr(attr)
                    if (v.length > 30) node.attr(attr, "[tekst]")
                }
            }
        }
        // Verborgen velden: tokens (ook als naam, zoals bij Joomla) en lange waarden weg; korte vaste waarden
        // (option, view, task) blijven, die zijn nodig om de opbouw te begrijpen.
        doc.select("input[type=hidden]").forEach { input ->
            if (Regex("[0-9a-f]{32}").matches(input.attr("name"))) input.attr("name", "[token]")
            if (input.attr("value").length > 20 || input.attr("name").contains("security", true)) input.attr("value", "[verborgen]")
        }
        doc.select("textarea").forEach { it.text("") }
        // Inhoud van berichten en privéberichten helemaal weg, ook korte; namen van leden (links naar profielen) en
        // alle adressen zonder query (daar kunnen codes en namen in staan). De opbouw blijft (review 13 december, A3).
        doc.select("div.kmsgtext, div.kmsgsignature, div.uddeim-messagebody, div.kmsgtext-quote, blockquote").forEach {
            it.empty(); it.appendText("[bericht]")
        }
        doc.select("a[href*=/user/], a[href*=profile], a[href*=userid], a[href*=task=new&recip], a[href*=recip=]")
            .forEach { if (it.text().isNotBlank()) it.text("[naam]") }
        doc.select("[title], [alt]").forEach { el ->
            if (el.attr("title").isNotBlank()) el.attr("title", "[tekst]")
            if (el.attr("alt").isNotBlank()) el.attr("alt", "[tekst]")
        }
        doc.select("[href], [src], [action]").forEach { el ->
            for (a in listOf("href", "src", "action")) {
                val v = el.attr(a)
                if ('?' in v) el.attr(a, v.substringBefore('?') + "?[weg]")
            }
        }
        val out = doc.outerHtml()
        val me = _username.value
        return if (me.isNullOrBlank()) out else out.replace(me, "[gebruiker]")
    }

    // ---------- HTTP ----------

    /**
     * "Onthoud mij": is de sessie bij de site verlopen, dan logt de site je bij het volgende verzoek weer
     * in met het onthoud-cookie en geeft ze een nieuw cookie mee. Komen er dan twee verzoeken tegelijk met
     * hetzelfde oude cookie, dan ziet Joomla dat als gestolen cookie en wist het álle onthoud-cookies van het
     * account (ook die van de browser); daarna moest de app met het wachtwoord inloggen (3-4 s).
     * Daarom gaat na een stilte eerst één verzoek alleen; de rest wacht tot dat met een vers cookie terug is.
     */
    private val sessionGate = Mutex()
    @Volatile private var lastAlive = 0L

    private fun sessionAlive() { lastAlive = System.currentTimeMillis() }

    private fun sessionMayHaveExpired() =
        System.currentTimeMillis() - lastAlive > SESSION_QUIET_MS && credentials.has()

    private suspend fun <T> oneAtATimeAfterQuiet(block: suspend () -> T): T {
        if (!sessionMayHaveExpired()) return block()
        sessionGate.lock()
        if (!sessionMayHaveExpired()) {
            sessionGate.unlock()
            return block()
        }
        try {
            return block()
        } finally {
            sessionGate.unlock()
        }
    }

    /** Antwoord van een forumpagina: ingelogd terug, dan is de sessie (weer) goed. */
    private fun noteSession(html: String) {
        if (ForumParser.quickLoggedIn(html) == true) sessionAlive()
    }

    /** GET; bij een tijdelijke serverfout (5xx) wordt het na een korte pauze nog één keer geprobeerd. */
    private suspend fun get(url: String, sessionEpoch: Int = session.current()): String = withContext(Dispatchers.IO) {
        // Oude forumlinks (http, www) eerst naar https://zeilersforum.nl; andere adressen weigert de client.
        val req = Request.Builder().url(ForumParser.fixUrl(url)).header("User-Agent", USER_AGENT).build()
        val epoch = sessionEpoch
        // Hoort het verzoek bij een eerdere sessie (bijvoorbeeld een uitgestelde actie), dan niet versturen.
        checkEpoch(epoch)
        repeat(2) { attempt ->
            val html = oneAtATimeAfterQuiet {
                session.during(epoch) { client.newCall(req).execute() }.use { resp ->
                    when {
                        resp.isSuccessful -> resp.body.string().also { checkEpoch(epoch); noteSession(it) }
                        resp.code < 500 || attempt == 1 -> throw IOException("Server gaf ${resp.code}")
                        else -> null
                    }
                }
            }
            if (html != null) return@withContext html
            delay(800)
        }
        error("onbereikbaar")
    }

    /**
     * Een actie via een link van de site (favoriet, abonnement, categorie als gelezen, bericht verwijderen; de link
     * bevat de beveiligingscode van de sessie). Anders dan [get]: alleen in de sessie [epoch] waarin de link is
     * opgehaald, gecontroleerd vlak vóór het versturen, en hooguit één keer: geen herhaling bij een serverfout (de
     * eerste kan al verwerkt zijn), en na opnieuw inloggen niet opnieuw versturen (de code hoort bij de oude sessie).
     * Bij twijfel haalt de aanroeper de stand opnieuw op (broncodereview 13 december 2026, A1).
     */
    private suspend fun action(url: String, epoch: Int?): String = withContext(Dispatchers.IO) {
        if (epoch == null) throw ForumException("Even wachten tot de pagina is ververst, en probeer het dan nog eens")
        val target = ForumParser.fixUrl(url)
        if (!ForumUrls.isForum(target)) throw ForumException("Alleen het forum")
        val req = Request.Builder().url(target).header("User-Agent", USER_AGENT).build()
        checkEpoch(epoch)
        val html = oneAtATimeAfterQuiet {
            checkEpoch(epoch)
            session.during(epoch) { client.newCall(req).execute() }.use { resp ->
                if (!resp.isSuccessful) throw IOException("Server gaf ${resp.code}")
                resp.body.string().also { checkEpoch(epoch); noteSession(it) }
            }
        }
        if (!ForumParser.isLoggedIn(html)) {
            // Sessie op het forum verlopen: opnieuw inloggen voor wat hierna komt, maar deze actie niet herhalen.
            if (credentials.has()) runCatching { tryAutoLogin(null) }
            throw ForumException("Je was even uitgelogd op het forum. Probeer het nog eens.")
        }
        html
    }

    private suspend fun post(url: String, body: okhttp3.RequestBody, epoch: Int = session.current()): String =
        postWithUrl(url, body, epoch).first

    /**
     * POST; geeft de HTML en de uiteindelijke URL (na doorverwijzingen) terug. [epoch]: de sessie waarin het formulier
     * is opgehaald; hoort dat bij een eerdere sessie, dan wordt er niets verstuurd.
     */
    private suspend fun postWithUrl(url: String, body: okhttp3.RequestBody, epoch: Int = session.current()): Pair<String, String> = withContext(Dispatchers.IO) {
        val target = ForumParser.fixUrl(url)
        val req = Request.Builder().url(target).header("User-Agent", USER_AGENT).header("Referer", target).post(body).build()
        checkEpoch(epoch)
        oneAtATimeAfterQuiet {
            // Vlak vóór het versturen, ook na wachten in de rij: een wijziging op het forum is niet terug te draaien.
            checkEpoch(epoch)
            session.during(epoch) { client.newCall(req).execute() }.use { resp ->
                if (!resp.isSuccessful && resp.code !in 300..399) throw IOException("Server gaf ${resp.code}")
                val html = resp.body.string()
                checkEpoch(epoch)
                noteSession(html)
                html to resp.request.url.toString()
            }
        }
    }

    // ---------- Lezen ----------

    suspend fun recentTopics(page: Int): TopicsPage = topicList(RECENT_URL, page, 40)

    /** Adres van "Recente discussies" voor een periode (sel = waarde uit de keuzelijst van de site). */
    fun recentUrl(sel: Int): String = if (sel == 0) RECENT_URL else "$RECENT_URL?sel=$sel"

    /** Een lijst met onderwerpen: recent, een categorie of "mijn onderwerpen". */
    suspend fun topicList(baseUrl: String, page: Int, perPage: Int, needsLogin: Boolean = false): TopicsPage {
        val url = listUrl(baseUrl, page, perPage)
        if (!needsLogin) listPrefetch.take(url)?.let { return it }
        return fetchTopicList(url, needsLogin)
    }

    /** Begint alvast met de eerste pagina van een lijst (bij een tik op een categorie, of bij het opstarten). */
    fun prefetchTopicList(url: String) = listPrefetch.start(url, prefetchScope) { fetchTopicList(url, needsLogin = false) }

    private suspend fun fetchTopicList(url: String, needsLogin: Boolean): TopicsPage {
        val epoch = session.current()
        val html = forumPage(url)
        val page = parsed(html, url, epoch) { doc ->
            if (needsLogin && !ForumParser.isLoggedIn(doc)) throw NotLoggedInException()
            ForumParser.parseTopics(doc, url)
        }
        store(url, html, epoch)
        return page.copy(session = epoch)
    }

    // ---------- Bewaarde pagina's (eerst tonen, dan verversen) ----------

    /** Per account apart, zodat je na uitloggen niet ziet wat alleen voor leden is. */
    private fun cacheKey(url: String) = (_username.value ?: "-") + "|" + url.substringBefore('#')

    /**
     * Bewaart een pagina, maar alleen als er sinds het ophalen ([epoch]) niet is uitgelogd (hertoets M-05).
     * Ook ledenpagina's (zoals het Clubhuis) worden bewaard: versleuteld, per account, gewist bij uitloggen, niet in
     * de back-up, en hooguit 50 MB en 30 dagen (zie [PageCache]). Bewuste keuze (hertoets 3).
     */
    private suspend fun store(url: String, html: String, epoch: Int) {
        val cache = pageCache ?: return
        withContext(Dispatchers.IO) { session.ifCurrent(epoch) { cache.put(cacheKey(url), html) } }
    }

    private suspend fun cached(url: String): String? {
        val cache = pageCache ?: return null
        return withContext(Dispatchers.IO) { cache.get(cacheKey(url)) }
    }

    private fun listUrl(baseUrl: String, page: Int, perPage: Int) =
        if (page <= 1) baseUrl else baseUrl + (if ('?' in baseUrl) "&" else "?") + "start=${(page - 1) * perPage}"

    /** Bewaarde versie van een lijst met onderwerpen, of null. */
    suspend fun cachedTopicList(baseUrl: String, page: Int, perPage: Int): TopicsPage? {
        val url = listUrl(baseUrl, page, perPage)
        val html = cached(url) ?: return null
        return withContext(Dispatchers.Default) { runCatching { ForumParser.parseTopics(html, url) }.getOrNull() }
    }

    suspend fun cachedForumIndex(): List<Section>? {
        val html = cached(INDEX_URL) ?: return null
        return withContext(Dispatchers.Default) { runCatching { ForumParser.parseIndex(html, INDEX_URL) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }
    }

    /** Bewaarde pagina van een onderwerp, of null. */
    suspend fun cachedTopicPage(url: String): TopicPage? {
        val html = cached(url) ?: return null
        return withContext(Dispatchers.Default) { runCatching { ForumParser.parseTopic(html, url) }.getOrNull() }
            ?.takeIf { it.posts.isNotEmpty() }
    }

    /** Bewaarde laatste pagina van een onderwerp (voor nieuw → oud), of null. */
    suspend fun cachedLastTopicPage(baseUrl: String): TopicPage? {
        val html = cached(lastPageKey(baseUrl)) ?: return null
        return withContext(Dispatchers.Default) { runCatching { ForumParser.parseTopic(html, baseUrl) }.getOrNull() }
            ?.takeIf { it.posts.isNotEmpty() }
    }

    private fun lastPageKey(baseUrl: String) = ForumParser.baseTopicUrl(baseUrl) + "?laatste"

    suspend fun forumIndex(): List<Section> {
        val epoch = session.current()
        val html = forumPage(INDEX_URL)
        val sections = parsed(html, INDEX_URL, epoch) { ForumParser.parseIndex(it, INDEX_URL) }
        store(INDEX_URL, html, epoch)
        return sections
    }

    suspend fun search(query: String, titleOnly: Boolean, user: String, page: Int, period: SearchPeriod = SearchPeriod.ALL): SearchPage {
        val url = searchUrl(query, titleOnly, user, page, period)
        val epoch = session.current()
        return parsed(forumPage(url), url, epoch) { ForumParser.parseSearch(it, url) }
    }

    // ---------- Vooraf ophalen (bij een tik, vóórdat het volgende scherm er is) ----------
    // Alleen bij een echte tik: het forum markeert een geopend onderwerp of privébericht als gelezen.

    private val prefetchScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val topicPrefetch = Prefetched<TopicPage>()
    private val listPrefetch = Prefetched<TopicsPage>()
    private val pmPrefetch = Prefetched<PmMessage>()

    // ---------- Eerste ongelezen bericht ----------

    /**
     * Wordt aangeroepen (onder het sessieslot) als een sessie eindigt: bij uitloggen en bij wisselen van account.
     * De app wist dan ook de opgeslagen foto's en breekt lopende foto-verzoeken af (hertoets 3).
     */
    @Volatile var onSessionWipe: (() -> Unit)? = null

    /** Zonder doorverwijzingen te volgen (ook niet die van [ForumRedirects]). */
    private val noRedirects by lazy {
        client.newBuilder().followRedirects(false).apply { interceptors().removeAll { it is ForumRedirects } }.build()
    }
    private val unreadLookups = mutableMapOf<String, Pair<Long, kotlinx.coroutines.Deferred<String?>>>()

    /**
     * Adres van het eerste ongelezen bericht van een onderwerp volgens het forum, zoals
     * "…/609339-x?start=925#1711013", of null. Het forum stuurt ".../unread" daarnaartoe door; de app
     * vraagt alleen die doorverwijzing op (±0,2 s), niet de pagina zelf. Gedeeld tussen de tik en het scherm.
     */
    suspend fun firstUnread(topicUrl: String): String? {
        val base = ForumParser.baseTopicUrl(topicUrl)
        val lookup = synchronized(unreadLookups) {
            val now = System.currentTimeMillis()
            unreadLookups.entries.removeAll { now - it.value.first > 20_000 }
            unreadLookups.getOrPut(base) {
                now to prefetchScope.async { runCatching { fetchFirstUnread(base) }.getOrNull() }
            }.second
        }
        return lookup.await()
    }

    private suspend fun fetchFirstUnread(base: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$base/unread").header("User-Agent", USER_AGENT).build()
        val epoch = session.current()
        val location = oneAtATimeAfterQuiet {
            session.during(epoch) { noRedirects.newCall(req).execute() }.use { resp -> if (resp.code in 300..399) resp.header("Location") else null }
        } ?: return@withContext null
        req.url.resolve(location)?.toString()?.let(ForumParser::fixUrl)
            ?.takeIf { ForumParser.topicId(it) == ForumParser.topicId(base) }
    }

    /** Begint alvast met een pagina van een onderwerp; [topicPage] pakt het resultaat op. */
    fun prefetchTopicPage(url: String) = topicPrefetch.start(url, prefetchScope) { fetchTopicPage(url) }

    /**
     * Haalt een pagina van een onderwerp op. Logt eerst automatisch (opnieuw) in
     * als er gegevens zijn opgeslagen maar de sessie verlopen is.
     */
    suspend fun topicPage(url: String): TopicPage = topicPrefetch.take(url) ?: fetchTopicPage(url)

    private suspend fun fetchTopicPage(url: String): TopicPage {
        val epoch = session.current()
        val html = forumPage(url)
        val page = parsed(html, url, epoch) { ForumParser.parseTopic(it, url) }
        if (page.posts.isNotEmpty()) {
            store(url, html, epoch)
            if (page.page >= page.totalPages) store(lastPageKey(url), html, epoch)
        }
        dumpAuto(if (page.loggedIn) "topic_ingelogd" else "topic_gast", html, url)
        return page.copy(session = epoch)
    }

    // ---------- Inloggen ----------

    /** De pagina waar de site na het inloggen naartoe stuurde. */
    class LoginResult(val html: String, val url: String)

    /**
     * Logt in; gooit een [ForumException] met de melding van de site als het mislukt.
     * Na het inloggen stuurt de site je door naar [landing] (alleen het forumgedeelte); die pagina komt
     * terug in het resultaat, zodat hij niet nog een keer opgehaald hoeft te worden.
     */
    suspend fun login(username: String, password: String, landing: String = componentUrl(RECENT_URL)): LoginResult = loginMutex.withLock {
        // Van account wisselen: het werk van het vorige account afbreken en zijn pagina's wissen, net als bij
        // uitloggen (review 3). Automatisch opnieuw inloggen met hetzelfde account laat lopend werk staan.
        val previous = _username.value
        if (previous != null && previous != username.trim()) {
            session.invalidate {
                client.dispatcher.cancelAll()
                topicPrefetch.clear(); listPrefetch.clear(); pmPrefetch.clear()
                prefetchScope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
                pageCache?.clear()
                posted = null
                onSessionWipe?.invoke()
            }
        }
        // Wordt er uitgelogd terwijl deze inlog loopt, dan bewaart hij aan het eind niets (review 3).
        val epoch = session.current()
        // Schone sessie, zodat altijd met het opgegeven account wordt ingelogd.
        cookies.clear()
        if (username.trim() != _username.value) pageCache?.clear()
        // Het losse inlogformulier (2 kB) in plaats van de voorpagina van de website (90 kB).
        val (action, hidden) = ForumParser.loginForm(get(LOGIN_FORM_URL))
            ?: ForumParser.loginForm(get("$BASE/"))
            ?: throw ForumException("Inlogformulier niet gevonden op de website")
        hidden["return"] = cbReturn(landing)
        // Het wachtwoord gaat alleen naar het forum, ook als de pagina een ander adres zou noemen.
        val safeAction = ForumUrls.formAction(action, "$BASE/index.php/cb-login")
        val form = FormBody.Builder().apply {
            hidden.forEach { (k, v) -> add(k, v) }
            add("username", username.trim())
            add("passwd", password)
            add("remember", "yes")
            add("Submit", "")
        }.build()
        val (result, finalUrl) = postWithUrl(safeAction, form, epoch)
        val ok = ForumParser.isLoggedIn(result) || ForumParser.isLoggedIn(get("$BASE/"))
        if (!ok) {
            _loggedIn.value = false
            throw ForumException(ForumParser.loginError(result) ?: "Inloggen mislukt")
        }
        session.ifCurrent(epoch) {
            credentials.save(CredentialStore.Credentials(username.trim(), password))
            if (_username.value != username.trim()) setAvatar(null)
            _username.value = username.trim()
            _loggedIn.value = true
        } ?: throw ForumException("Uitgelogd tijdens het inloggen")
        sessionAlive()
        // De avatar komt ook mee met elke volgende pagina; alleen bij de allereerste keer hier zoeken.
        if (_avatar.value == null) {
            withContext(Dispatchers.Default) { ForumParser.myAvatar(ForumParser.document(result)) }
                ?.let { a -> session.ifCurrent(epoch) { setAvatar(a) } }
            if (_avatar.value == null) prefetchScope.launch { lookupAvatar(username.trim()) }
        }
        LoginResult(result, finalUrl)
    }

    /**
     * GET als lid: is de sessie verlopen terwijl er inloggegevens zijn opgeslagen, dan eerst
     * opnieuw inloggen. Anders mist de pagina alles wat alleen voor leden is (zoals het Clubhuis).
     */
    /**
     * Een forumpagina (lijst, onderwerp, index, zoeken, formulier) als alleen het forumgedeelte (tmpl=component).
     * Ingelogd bouwt Joomla dan niet de hele website eromheen op (menu, modules): ~0,35-0,5 s in plaats van
     * ~0,9 s. Of je ingelogd bent en hoeveel privéberichten er zijn, staat in het profielblok van het forum.
     */
    private suspend fun forumPage(url: String): String = ForumParser.withoutComponent(getAsMember(componentUrl(url)))

    /**
     * [landHere]: na opnieuw inloggen meteen op [url] laten uitkomen (één verzoek minder). Niet voor
     * adressen die iets doen (zoals verwijderen).
     */
    private suspend fun getAsMember(url: String, landHere: Boolean = true): String {
        val html = get(url)
        if (ForumParser.isLoggedIn(html) || !credentials.has()) return html
        return when (val r = tryAutoLogin(url.takeIf { landHere })) {
            is Relogin.Done -> r.page ?: get(url)
            Relogin.Failed -> html
        }
    }

    private sealed interface Relogin {
        /** Opnieuw ingelogd; [page] is de gevraagde pagina als die meteen meekwam, anders null. */
        data class Done(val page: String?) : Relogin
        data object Failed : Relogin
    }

    private val autoLoginMutex = Mutex()
    private var lastAutoLogin = 0L
    private var lastAutoLoginFailure = 0L

    /**
     * Opnieuw inloggen; laden er meerdere schermen tegelijk, dan logt er maar één in.
     * Na een mislukte poging (wachtwoord gewijzigd, geen verbinding) wordt het even niet opnieuw geprobeerd.
     * Met [landing] stuurt de site je na het inloggen meteen door naar die pagina.
     */
    private suspend fun tryAutoLogin(landing: String? = null): Relogin {
        if (!credentials.has()) return Relogin.Failed
        val asked = System.currentTimeMillis()
        return autoLoginMutex.withLock {
            if (lastAutoLogin >= asked) return@withLock Relogin.Done(null)
            if (asked - lastAutoLoginFailure < 2 * 60_000) return@withLock Relogin.Failed
            val c = credentials.load() ?: return@withLock Relogin.Failed
            runCatching { login(c.username, c.password, landing ?: componentUrl(RECENT_URL)) }.fold(
                onSuccess = { r ->
                    lastAutoLogin = System.currentTimeMillis()
                    Relogin.Done(r.html.takeIf { landing != null && landedOn(r.url, landing) && ForumParser.quickLoggedIn(r.html) == true })
                },
                onFailure = {
                    lastAutoLoginFailure = System.currentTimeMillis()
                    Relogin.Failed
                },
            )
        }
    }

    /** Gooit als er sinds [epoch] is uitgelogd; dan mag dit antwoord niets meer bijwerken (M-05). */
    private fun checkEpoch(epoch: Int) {
        if (session.current() != epoch) throw IOException("Uitgelogd tijdens het ophalen")
    }

    /**
     * Uitloggen, in twee stappen (review 3, hertoets 3):
     * 1. meteen alles op het toestel wissen ([logout]), zodat de app direct uitgelogd is;
     * 2. daarna, met een kopie van de cookies van zojuist, ook op het forum uitloggen, zodat de sessie en het
     *    "onthoud mij"-token daar ongeldig worden. Met een harde grens van 6 seconden; lukt het niet, dan blijft
     *    het bij stap 1.
     * Geeft terug wat er op het forum gebeurde: "gelukt" alleen als het forum daarna het inlogformulier toont.
     */
    suspend fun logoutEverywhere(): String {
        val hadSession = _loggedIn.value || credentials.has()
        val snapshot = cookies.snapshot()
        logout()
        if (!hadSession || snapshot.isEmpty()) return "niet ingelogd"
        return withContext(Dispatchers.IO) { runCatching { logoutOnServer(snapshot) }.getOrElse { "fout: " + it.javaClass.simpleName } }
    }

    /** Stap 2 van [logoutEverywhere]: een eigen, kortlevende verbinding met alleen de kopie van de cookies. */
    private fun logoutOnServer(snapshot: List<Cookie>): String {
        val jar = object : okhttp3.CookieJar {
            private val list = snapshot.toMutableList()
            @Synchronized override fun loadForRequest(url: okhttp3.HttpUrl) = list.filter { it.matches(url) }
            @Synchronized override fun saveFromResponse(url: okhttp3.HttpUrl, cookies: List<Cookie>) {
                for (c in cookies) { list.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }; list += c }
            }
        }
        // Dezelfde regels als de forumverbinding (alleen het forum, doorverwijzingen gecontroleerd, 10 MB), maar
        // met de kopie van de cookies en een harde tijdsgrens voor het geheel.
        val http = client.newBuilder().cookieJar(jar).callTimeout(6, java.util.concurrent.TimeUnit.SECONDS).build()
        fun fetch(req: Request): String = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Server gaf ${resp.code}")
            resp.body.string()
        }
        val page = fetch(Request.Builder().url(LOGIN_FORM_URL).header("User-Agent", USER_AGENT).build())
        val (action, fields) = ForumParser.logoutForm(page) ?: return "geen uitlogformulier gevonden"
        val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val target = ForumUrls.formAction(action, "$BASE/index.php/cb-login")
        val result = fetch(Request.Builder().url(target).header("User-Agent", USER_AGENT).header("Referer", LOGIN_FORM_URL).post(form).build())
        // Alleen "gelukt" als het forum ons daarna duidelijk als gast ziet: het inlogformulier staat er weer.
        val after = if (ForumParser.loginForm(result) != null) result
            else fetch(Request.Builder().url(LOGIN_FORM_URL).header("User-Agent", USER_AGENT).build())
        return if (ForumParser.loginForm(after) != null && !ForumParser.isLoggedIn(after)) "gelukt" else "verstuurd, maar niet bevestigd"
    }

    /**
     * Uitloggen (veiligheidsreview M-05, hertoets 2). Eerst krijgt de sessie een nieuw nummer en worden alle
     * lopende verzoeken afgebroken; daarna wordt onder hetzelfde slot alles gewist. Een antwoord van een oud
     * verzoek kan daardoor geen cookies, pagina's, status of avatar meer terugzetten.
     */
    fun logout() {
        session.invalidate {
            client.dispatcher.cancelAll()
            // Vooruit ophalen stoppen en wat al klaarstond vergeten.
            topicPrefetch.clear(); listPrefetch.clear(); pmPrefetch.clear()
            prefetchScope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
            // Wissen met controle: lukt het niet, dan blokkeert de app automatisch inloggen en de bewaarde cookies
            // tot je zelf weer inlogt (broncodereview 13 december 2026, A4).
            val cookiesGone = cookies.clear()
            pageCache?.clear()
            if (!credentials.clear() || !cookiesGone) credentials.guard.block()
            _username.value = null
            _loggedIn.value = false
            _pmUnread.value = null
            setAvatar(null)
            posted = null
            onSessionWipe?.invoke()
        }
    }

    // ---------- Privéberichten (uddeIM) ----------

    /**
     * Een pagina waarvoor je ingelogd moet zijn, één keer ingelezen (op de achtergrond); logt zo nodig
     * eerst automatisch in. [parse] haalt de inhoud uit het ingelezen document.
     */
    private suspend fun <T> memberPage(url: String, epoch: Int = session.current(), parse: (org.jsoup.nodes.Document) -> T): T {
        suspend fun load() = withContext(Dispatchers.Default) { ForumParser.document(get(url, epoch), url) }
        var doc = load()
        if (!ForumParser.isLoggedIn(doc)) {
            // Een actie die bij een eerdere sessie hoort, logt niet opnieuw in met het huidige account.
            checkEpoch(epoch)
            if (tryAutoLogin() !is Relogin.Done) throw NotLoggedInException()
            doc = load()
        }
        return withContext(Dispatchers.Default) {
            track(ForumParser.sessionInfo(doc), epoch)
            parse(doc)
        }
    }

    suspend fun pmList(box: PmBox, page: Int): PmPage {
        val task = when (box) { PmBox.INBOX -> "inbox"; PmBox.OUTBOX -> "outbox"; PmBox.TRASH -> "trashcan" }
        val url = "$PM_URL?task=$task" + if (page > 1) "&limit=20&start=${(page - 1) * 20}" else ""
        return if (box == PmBox.TRASH) memberPage(url) { ForumParser.parsePmTrash(it) }
        else memberPage(url) { ForumParser.parsePmList(it, url) }
    }

    /** Zet een bericht uit de prullenbak terug in postvak in of verzonden (zoals "terug zetten" op de site). */
    suspend fun pmRestore(id: String) {
        memberPage("$PM_URL?task=restore&messageid=$id&limit=20&start=0") { }
    }

    private fun pmUrl(id: String, box: PmBox) = "$PM_URL?task=${if (box == PmBox.INBOX) "show" else "showout"}&messageid=$id"

    suspend fun pmMessage(id: String, box: PmBox): PmMessage = pmPrefetch.take(pmUrl(id, box)) ?: fetchPm(id, box)

    /** Begint alvast met een privébericht (bij een tik in de lijst; openen markeert het als gelezen). */
    fun prefetchPm(id: String, box: PmBox) = pmPrefetch.start(pmUrl(id, box), prefetchScope) { fetchPm(id, box) }

    private suspend fun fetchPm(id: String, box: PmBox): PmMessage {
        val url = pmUrl(id, box)
        val epoch = session.current()
        val m = memberPage(url, epoch) { ForumParser.parsePm(it, url) }
        return m.copy(replyForm = m.replyForm?.copy(session = epoch))
    }

    suspend fun pmNewForm(): PostForm {
        val url = "$PM_URL?task=new"
        val epoch = session.current()
        return memberPage(url, epoch) { ForumParser.pmNewForm(it, url) }.copy(session = epoch)
    }

    /** Verstuurt een privébericht. [toName] alleen bij een nieuw bericht (bij beantwoorden staat de ontvanger in het formulier). */
    suspend fun pmSend(form: PostForm, message: String, toName: String?, copyToMe: Boolean) {
        val text = ForumText.forForum(message).text
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
            form.fields.forEach { (k, v) -> if (k != "to_name" || toName == null) addFormDataPart(k, v) }
            if (toName != null) addFormDataPart("to_name", toName.trim())
            addFormDataPart("pmessage", text)
            if (copyToMe) addFormDataPart("copytome", "1")
            addFormDataPart("addccinfo", "1")
            addFormDataPart("reply", "Verstuur")
        }.build()
        val epoch = form.session ?: session.current()
        val (html, finalUrl) = postWithUrl(form.postUrl, body, epoch)
        dumpAuto("pm_na_versturen", html, finalUrl)
        parsed(html, finalUrl, epoch) { ForumParser.pmSendResult(it, text) }?.let { throw ForumException(it) }
    }

    /** Het huidige sessienummer, om een uitgestelde actie aan dit account te koppelen (hertoets 3). */
    fun currentSession(): Int = session.current()

    /** Verandert bij uitloggen en bij wisselen van account; schermen gooien dan de gegevens van de vorige sessie weg. */
    val sessionChanges: kotlinx.coroutines.flow.StateFlow<Int> get() = session.changes

    /**
     * Verwijdert een privébericht. [sessionEpoch]: de sessie waarin het verwijderen werd gepland (vegen, met
     * "Ongedaan maken"). Is er sindsdien uitgelogd of van account gewisseld, dan gaat er niets naar het forum.
     */
    suspend fun pmDelete(id: String, box: PmBox, sessionEpoch: Int = session.current()) {
        val url = if (box == PmBox.INBOX) "$PM_URL?task=delete&messageid=$id&ret=top"
        else "$PM_URL?task=deletefromoutbox&messageid=$id&limit=20&start=0"
        memberPage(url, sessionEpoch) { }
    }

    fun hasCredentials() = credentials.has()

    // ---------- Reageren ----------

    /**
     * Een bijlage om te versturen. [key] koppelt een foto aan zijn [attachment:key] in de tekst;
     * [inline] = foto (verkleind), anders een bestand.
     */
    class Upload(val fileName: String, val bytes: ByteArray, val mimeType: String, val inline: Boolean, val key: Int? = null)

    /**
     * Voorbeeld: het forum maakt de tekst op zoals hij geplaatst zou worden (de knop "Voorbeeld" op de site).
     * Er wordt niets geplaatst. Alleen voor leden; het antwoord is JSON met "preview" (HTML).
     */
    suspend fun preview(message: String): List<Block> {
        val body = FormBody.Builder().add("body", message).build()
        val req = Request.Builder().url(PREVIEW_URL)
            .header("User-Agent", USER_AGENT)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Accept", "application/json")
            .post(body).build()
        val epoch = session.current()
        suspend fun ask() = withContext(Dispatchers.IO) {
            oneAtATimeAfterQuiet {
                session.during(epoch) { client.newCall(req).execute() }.use { resp ->
                    if (!resp.isSuccessful) throw IOException("Server gaf ${resp.code}")
                    resp.body.string().also { checkEpoch(epoch) }
                }
            }
        }
        // Verlopen sessie: het forum geeft dan een leeg antwoord ("[]"); eerst opnieuw inloggen.
        val html = ForumParser.previewHtml(ask())
            ?: (if (tryAutoLogin() is Relogin.Done) ForumParser.previewHtml(ask()) else null)
            ?: throw ForumException("Voorbeeld niet beschikbaar")
        return withContext(Dispatchers.Default) { ForumParser.previewBlocks(html) }
    }

    // Formulieren worden als alleen het forumgedeelte opgehaald (de helft van de tijd); versturen gaat
    // naar de gewone pagina, zodat de meldingen van de site ("Bericht succesvol …") gewoon werken.

    suspend fun replyForm(replyUrl: String, topicTitle: String): ReplyForm {
        val epoch = session.current()
        val html = forumPage(replyUrl)
        return withContext(Dispatchers.Default) { ForumParser.replyForm(html, replyUrl, topicTitle) }.copy(session = epoch)
    }

    /**
     * Plaatst een reactie. Foto's gaan mee als bijlagen kattachment1, kattachment2, …
     * en worden in de tekst opgenomen met [attachment:n]naam[/attachment],
     * net als in de oorspronkelijke app.
     */
    suspend fun postReply(form: ReplyForm, message: String, images: List<Upload>) {
        submit(form, form.subject, message, images)
    }

    /** Bewerkformulier van een eigen bericht (link "Bewerk"), met de huidige tekst. */
    suspend fun editForm(editUrl: String): PostForm {
        val epoch = session.current()
        val html = forumPage(editUrl)
        dumpAuto("bewerken", html, editUrl)
        return withContext(Dispatchers.Default) { ForumParser.postForm(html, editUrl, "") }.copy(session = epoch)
    }

    /**
     * Slaat een bewerkt bericht op. Nieuwe foto's komen erbij; bestaande bijlagen blijven staan,
     * behalve die in [removeAttachments] (hun vakje "behouden" wordt dan niet meegestuurd).
     */
    suspend fun editPost(form: PostForm, subject: String, message: String, images: List<Upload>, removeAttachments: Set<String> = emptySet()) {
        val drop = form.attachments.filter { it.id in removeAttachments }.map { it.keepField }.toSet()
        val kept = form.copy(fields = LinkedHashMap(form.fields.filterKeys { it !in drop }))
        val mesid = Regex("/edit/(\\d+)").find(form.postUrl)?.groupValues?.get(1)
        submit(kept, subject.ifBlank { form.subject }, message, images, succeeded = ForumParser::editSucceeded, focusPost = mesid)
    }

    /**
     * Zet een favoriet of abonnement aan of uit, via de knop van de site ([TopicFlags]). Geeft de nieuwe stand terug,
     * of null als de site geen onderwerppagina terugstuurde (dan opnieuw laden).
     */
    suspend fun toggleTopicFlag(actionUrl: String, pageSession: Int?): TopicFlags? {
        val html = action(actionUrl, pageSession)
        val flags = withContext(Dispatchers.Default) { ForumParser.topicFlags(ForumParser.document(html, actionUrl)) }
        // De lijsten "Favorieten" en "Abonnementen" veranderen hierdoor; opgeslagen kopieën niet meer gebruiken.
        pageCache?.let { c -> listOf(MY_FAVORITES_URL, MY_SUBSCRIPTIONS_URL).forEach { runCatching { c.remove(cacheKey(it)) } } }
        return flags.takeIf { it.hasAny }
    }

    /**
     * "Markeer alles als gelezen": het formulier van de forumindex versturen. Daarna tellen alle berichten als gelezen
     * (op de site niet terug te draaien); de opgeslagen lijsten worden weggegooid zodat de tellers verdwijnen.
     */
    suspend fun markAllRead() {
        val epoch = session.current()
        val html = forumPage(INDEX_URL)
        if (!ForumParser.isLoggedIn(html)) throw NotLoggedInException()
        val form = withContext(Dispatchers.Default) { ForumParser.markAllReadForm(ForumParser.document(html, INDEX_URL)) }
            ?: throw ForumException("De knop \"Markeer alles als gelezen\" staat niet op het forum")
        if (!ForumUrls.isForum(form.postUrl)) throw ForumException("Alleen het forum")
        val body = FormBody.Builder().apply { form.fields.forEach { (k, v) -> add(k, v) } }.build()
        val (result, _) = postWithUrl(form.postUrl, body, epoch)
        if (!ForumParser.isLoggedIn(result)) throw NotLoggedInException()
        listPrefetch.clear()
        pageCache?.let { c -> listOf(RECENT_URL, INDEX_URL).forEach { runCatching { c.remove(cacheKey(it)) } } }
    }

    /** "Markeer forum als gelezen" voor één categorie, via de knop van de site ([TopicsPage.markReadUrl]). */
    suspend fun markCategoryRead(markReadUrl: String, categoryUrl: String, pageSession: Int?) {
        action(markReadUrl, pageSession)
        listPrefetch.clear()
        pageCache?.let { c -> listOf(categoryUrl, RECENT_URL, INDEX_URL).forEach { runCatching { c.remove(cacheKey(it)) } } }
    }

    /** Verwijdert een eigen bericht via de link "Verwijder" (bevat het beveiligingstoken van de site). */
    suspend fun deletePost(deleteUrl: String, pageSession: Int?) {
        val html = action(deleteUrl, pageSession)
        dumpAuto("verwijderd", html, deleteUrl)
        ForumParser.deleteError(html)?.let { throw ForumException(it) }
    }

    /**
     * Meldt een bericht aan de moderators, via het formulier achter "Rapporteren aan moderator".
     * [reason] komt als onderwerp bij de moderators binnen, [text] als toelichting.
     */
    suspend fun reportPost(reportUrl: String, reason: String, text: String) {
        val epoch = session.current()
        val html = getAsMember(reportUrl)
        if (!ForumParser.isLoggedIn(html)) throw NotLoggedInException()
        val (action, fields) = withContext(Dispatchers.Default) { ForumParser.reportForm(html, reportUrl) }
            ?: throw ForumException("Melden kan nu niet")
        val body = FormBody.Builder().apply {
            fields.forEach { (k, v) -> add(k, v) }
            add("reason", reason)
            add("text", text)
        }.build()
        val result = post(action, body, epoch)
        dumpAuto("na_melden", result, action)
        ForumParser.reportError(result)?.let { throw ForumException(it) }
    }

    /** Formulier voor een nieuw onderwerp, via de link "Nieuw onderwerp" van een categorie. */
    suspend fun newTopicForm(createUrl: String): PostForm {
        val epoch = session.current()
        val html = forumPage(createUrl)
        if (!ForumParser.isLoggedIn(html)) throw NotLoggedInException()
        return withContext(Dispatchers.Default) { ForumParser.postForm(html, createUrl, "") }.copy(session = epoch)
    }

    /** Start een nieuw onderwerp; geeft de URL van het nieuwe onderwerp terug (als bekend). */
    suspend fun createTopic(form: PostForm, subject: String, message: String, images: List<Upload>): String? {
        val finalUrl = submit(form, subject.trim(), message, images)
        val topicUrl = finalUrl.takeIf { Regex("/\\d+-[^/]+").containsMatchIn(it) && !it.contains("/create") }
        // Een nieuw onderwerp heeft één pagina: het topicscherm kan die meteen tonen.
        posted?.takeIf { topicUrl != null && it.topicBase == ForumParser.baseTopicUrl(topicUrl) && it.page.totalPages <= 1 }?.let { p ->
            topicPrefetch.put(p.topicBase, p.page)
        }
        return topicUrl
    }

    private suspend fun submit(
        form: PostForm, subject: String, message: String, images: List<Upload>,
        succeeded: (String) -> Boolean = ForumParser::replySucceeded,
        /** Bericht om naartoe te springen (bij bewerken); anders je nieuwe bericht. */
        focusPost: String? = null,
    ): String {
        val text = ForumText.forForum(withAttachmentNumbers(message.trimEnd(), images)).text
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
            form.fields.forEach { (k, v) -> if (k != "subject" && k != "message") addFormDataPart(k, v) }
            addFormDataPart("subject", ForumText.forForum(subject, smileys = false).text.trim())
            addFormDataPart("message", text)
            images.forEachIndexed { i, img ->
                addFormDataPart("kattachment${i + 1}", img.fileName, img.bytes.toRequestBody(img.mimeType.toMediaType()))
            }
        }.build()
        val epoch = form.session ?: session.current()
        val (result, finalUrl) = postWithUrl(form.postUrl, body, epoch)
        dumpAuto("na_versturen", result, finalUrl)
        if (!succeeded(result)) {
            throw ForumException(ForumParser.pageError(result) ?: "Bericht niet geplaatst")
        }
        rememberPosted(result, finalUrl, focusPost, epoch)
        return finalUrl
    }

    /**
     * Wat het forum na versturen teruggaf: de pagina van het onderwerp met je bericht erin. [pendingReview]: de
     * melding van het forum als het bericht nog door een moderator moet worden goedgekeurd (dan staat het er nog niet).
     */
    class Posted(val topicBase: String, val page: TopicPage, val focusPost: String?, val pendingReview: String? = null)

    @Volatile private var posted: Posted? = null

    /**
     * Na versturen stuurt het forum je door naar het onderwerp en geeft die pagina meteen mee.
     * Die wordt bewaard, zodat het topicscherm hem kan tonen zonder opnieuw op te halen.
     */
    private suspend fun rememberPosted(html: String, finalUrl: String, focusPost: String?, epoch: Int) {
        val page = withContext(Dispatchers.Default) { runCatching { ForumParser.parseTopic(html, finalUrl) }.getOrNull() }
            ?.takeIf { it.posts.isNotEmpty() } ?: return
        val anchor = finalUrl.substringAfter('#', "").takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
        val pending = ForumParser.pendingReview(html)
        // Je nieuwe bericht: het nummer uit de link, anders het nieuwste bericht op de pagina, maar alleen als dat van
        // jou is. Wacht je bericht op goedkeuring, dan staat het er nog niet en zou zo een bericht van een ander
        // "Jouw bericht" worden (13 december 2026).
        val me = _username.value
        val focus = focusPost ?: anchor?.takeIf { a -> page.posts.any { it.id == a } }
            ?: page.posts.maxByOrNull { it.id.toLongOrNull() ?: 0L }
                ?.takeIf { pending == null && me != null && it.author.equals(me, ignoreCase = true) }?.id
        store(finalUrl, html, epoch)
        if (page.page >= page.totalPages) store(lastPageKey(finalUrl), html, epoch)
        session.ifCurrent(epoch) { posted = Posted(ForumParser.baseTopicUrl(finalUrl), page, focus, pending) }
    }

    /** Het resultaat van het laatste versturen voor dit onderwerp, één keer; anders null. */
    fun takePosted(topicBase: String): Posted? {
        val p = posted ?: return null
        posted = null
        return p.takeIf { it.topicBase == ForumParser.baseTopicUrl(topicBase) }
    }

    companion object {
        /** Zoekadres; [period] beperkt hoe ver terug (alles doorzoeken kost het forum ~20 s). */
        fun searchUrl(query: String, titleOnly: Boolean, user: String, page: Int, period: SearchPeriod): String =
            SEARCH_URL.toHttpUrl().newBuilder()
                .addQueryParameter("query", query)
                .addQueryParameter("titleonly", if (titleOnly) "1" else "0")
                .apply { if (user.isNotBlank()) addQueryParameter("searchuser", user) }
                .addQueryParameter("searchdate", period.sel)
                .addQueryParameter("sortby", "lastpost")
                .addQueryParameter("order", "dec")
                .addQueryParameter("limit", "25")
                .apply { if (page > 1) addQueryParameter("start", ((page - 1) * 25).toString()) }
                .build().toString()

        /**
         * Zelfde adres, maar dan alleen het forumgedeelte (zie [forumPage]). Zonder paginanummer komt er
         * "start=0" bij: Joomla onthoudt per sessie op welke pagina je in een lijst was en geeft die anders
         * terug in plaats van pagina 1 (na pagina 2 van een categorie kwam "pagina 1" dan als pagina 2 terug).
         */
        fun componentUrl(url: String): String = runCatching {
            val u = url.toHttpUrl()
            u.newBuilder().fragment(null)
                .apply { if (u.queryParameter("start") == null && u.queryParameter("limitstart") == null) setQueryParameter("start", "0") }
                .setQueryParameter("tmpl", "component").build().toString()
        }.getOrDefault(url)

        /**
         * In de tekst staan foto's als [attachment:key]; de site verwacht het nummer van de upload
         * (kattachment1, 2, …). Nummert om. Foto's die niet in de tekst staan, komen alleen als
         * bijlage onder het bericht, net als op de website.
         */
        fun withAttachmentNumbers(message: String, uploads: List<Upload>): String {
            val indexByKey = uploads.withIndex().filter { it.value.key != null }.associate { it.value.key!! to it.index + 1 }
            return Regex("""\[attachment:(\d+)]""").replace(message) { m ->
                indexByKey[m.groupValues[1].toInt()]?.let { "[attachment:$it]" } ?: m.value
            }
        }

        /**
         * Doorsturen na het inloggen (Community Builder): "B:" + base64 van het adres, net als in het
         * verborgen veld "return" van het inlogformulier zelf.
         */
        fun cbReturn(url: String): String = "B:" + java.util.Base64.getEncoder().encodeToString(url.toByteArray(Charsets.UTF_8))

        /** Of het inloggen uitkwam op [landing] (zonder #anker vergeleken). */
        fun landedOn(finalUrl: String, landing: String): Boolean =
            finalUrl.substringBefore('#') == landing.substringBefore('#')

        /**
         * Na zo lang geen antwoord als lid kan de sessie verlopen zijn: dan eerst één verzoek alleen.
         * Gemeten (nov. 2026): een sessie blijft bij de site minstens 31 minuten geldig; 15 is ruim veilig.
         */
        const val SESSION_QUIET_MS = 15 * 60_000L

        const val BASE = ForumParser.BASE
        /** Alleen het inlogformulier van Community Builder. */
        const val LOGIN_FORM_URL = "$BASE/index.php/cb-login?tmpl=component"
        const val RECENT_URL = "$BASE/index.php/forum-hoofdmenu-37/recente-onderwerpen"
        const val INDEX_URL = "$BASE/index.php/forum-125/index"
        const val SEARCH_URL = "$BASE/index.php/forum-hoofdmenu-37/zoeken"
        const val MY_STARTED_URL = "$BASE/index.php/forum-hoofdmenu-37/topics/user/mode-started"
        private const val KEY_AVATAR = "avatar"
        const val PM_URL = "$BASE/index.php/component/uddeim/"
        const val MY_POSTED_URL = "$BASE/index.php/forum-hoofdmenu-37/topics/user/mode-posted"
        /** Je favoriete onderwerpen (menu "Favorieten" van het forum). */
        const val MY_FAVORITES_URL = "$BASE/index.php/forum-hoofdmenu-37/favorieten"
        /** Onderwerpen waarop je bent geabonneerd (op de site niet in het menu, wel als pagina). */
        const val MY_SUBSCRIPTIONS_URL = "$BASE/index.php/forum-hoofdmenu-37/topics/user/mode-subscriptions"
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android) ZeilersforumApp/3"
        /** Zelfde adres als de knop "Voorbeeld" op de site gebruikt. */
        const val PREVIEW_URL = "$BASE/index.php/forum-hoofdmenu-37/topic/edit?format=raw"

        /** Bestandstypen die het forum als bijlage accepteert. */
        val ALLOWED_EXTENSIONS = listOf(
            "jpg", "jpeg", "gif", "png", "eps", "zip", "txt", "doc", "gz", "tgz",
            "docx", "pdf", "xlsx", "odt", "gpx", "ods",
        )
    }
}
