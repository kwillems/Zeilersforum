package nl.kwillems.zeilersforum

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import nl.kwillems.zeilersforum.data.CredentialStore
import nl.kwillems.zeilersforum.data.ForumRepository
import nl.kwillems.zeilersforum.data.PersistentCookieJar
import nl.kwillems.zeilersforum.data.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class ZfApp : Application(), SingletonImageLoader.Factory {

    lateinit var cookies: PersistentCookieJar
        private set
    /** Forum: met cookies, alleen https naar zeilersforum.nl. */
    lateinit var client: OkHttpClient
        private set
    /** Foto's en avatars: http wordt https, alleen forumcookies naar het forum. */
    lateinit var mediaClient: OkHttpClient
        private set
    private lateinit var pageKey: nl.kwillems.zeilersforum.data.DataKey
    private lateinit var session: nl.kwillems.zeilersforum.data.SessionGuard
    lateinit var forum: ForumRepository
        private set
    lateinit var settings: SettingsRepository
        private set
    /** Updatemelding: staat er een nieuwere versie in de Play Store? */
    lateinit var storeUpdates: nl.kwillems.zeilersforum.data.StoreUpdates
        private set
    lateinit var readingPositions: nl.kwillems.zeilersforum.data.ReadingPositions
        private set
    lateinit var hiddenTopics: nl.kwillems.zeilersforum.data.HiddenTopics
    lateinit var ignoredUsers: nl.kwillems.zeilersforum.data.IgnoredUsers
        private set

    /**
     * Onderwerpen die je als lid net hebt geopend (id). Het forum telt de berichten daarin dan als gelezen;
     * de lijsten die al openstaan (Recent, categorie, Mijn) zetten hun teller "N nieuw" daarom meteen op 0.
     */
    val topicsRead = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 16)

    override fun onCreate() {
        super.onCreate()
        val credentialStore = CredentialStore(this)
        cookies = PersistentCookieJar(this) { credentialStore.guard.blocked }
        // Basis zonder cookies; het forum en de media krijgen elk hun eigen variant
        // (veiligheidsreview 3.1.0: H-01, M-03).
        val base = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
        // Forum: cookies, en elke stap (ook een doorverwijzing) alleen via https naar zeilersforum.nl.
        // Zo kan een inlog of formulier nooit bij een andere site uitkomen.
        // Cookies alleen bewaren voor de huidige sessie (na uitloggen telt een laat antwoord niet meer).
        session = nl.kwillems.zeilersforum.data.SessionGuard()
        // Doorverwijzingen volgt ForumRedirects zelf, met een controle vóór elke stap; de DNS zoekt alleen het
        // forum op. De netwerkcontrole blijft als laatste vangnet (hertoets H-01).
        client = base.newBuilder()
            .cookieJar(session.cookieJar(cookies))
            .followRedirects(false)
            .followSslRedirects(false)
            .dns(nl.kwillems.zeilersforum.data.ForumOnlyDns())
            .addInterceptor(nl.kwillems.zeilersforum.data.ForumRedirects())
            // Hooguit 10 MB per forumpagina (een gewone pagina is ~0,1 MB); geteld na het uitpakken (review 3).
            .addInterceptor(nl.kwillems.zeilersforum.data.MaxSizeInterceptor(10L * 1024 * 1024))
            .addNetworkInterceptor(nl.kwillems.zeilersforum.data.ForumOnlyInterceptor())
            .build()
        // Foto's en avatars: http wordt https, en alleen forumcookies naar het forum zelf.
        // Niets uit het eigen netwerk van de lezer, en hooguit 25 MB per foto.
        mediaClient = base.newBuilder()
            .cookieJar(nl.kwillems.zeilersforum.data.ForumCookiesOnly(cookies))
            .dns(nl.kwillems.zeilersforum.data.PublicOnlyDns())
            .addInterceptor(nl.kwillems.zeilersforum.data.SecureMediaInterceptor())
            // Als gewone (niet-netwerk-)interceptor: telt de bytes ná het uitpakken van de compressie (hertoets M-03).
            .addInterceptor(nl.kwillems.zeilersforum.data.MaxSizeInterceptor(25L * 1024 * 1024))
            .build()
        // Sleutel voor de opgeslagen pagina's; die worden versleuteld bewaard.
        pageKey = nl.kwillems.zeilersforum.data.DataKey(getSharedPreferences("page_key", MODE_PRIVATE), "zeilersforum-pages")
        forum = ForumRepository(
            client, cookies, credentialStore, getSharedPreferences("profile", MODE_PRIVATE),
            nl.kwillems.zeilersforum.data.PageCache(java.io.File(cacheDir, "pages")) { pageKey.get() },
            session,
        )
        settings = SettingsRepository(this)
        storeUpdates = nl.kwillems.zeilersforum.data.StoreUpdates(this)
        forum.onSessionWipe = ::wipeImages
        readingPositions = nl.kwillems.zeilersforum.data.ReadingPositions(getSharedPreferences("reading", MODE_PRIVATE))
        hiddenTopics = nl.kwillems.zeilersforum.data.HiddenTopics(getSharedPreferences("hidden_topics", MODE_PRIVATE))
        ignoredUsers = nl.kwillems.zeilersforum.data.IgnoredUsers(getSharedPreferences("ignored_users", MODE_PRIVATE))
        // Resten van vóór 3.1.1 opruimen: onversleutelde pagina's, en de gegevens en downloads van de vroegere updater.
        appScope.launch {
            nl.kwillems.zeilersforum.data.PageCache(java.io.File(cacheDir, "pages")) { null }.dropLegacy()
            settings.dropUpdaterLeftovers()
            // Gedownloade updates van de vroegere updater (tot en met 3.1.0).
            java.io.File(cacheDir, "updates").deleteRecursively()
        }
        startRecentPrefetch()
        if (BuildConfig.DEBUG) {
            // Alleen de testversie: laatst opgehaalde onderwerppagina bewaren (app-privé map).
            val dir = java.io.File(filesDir, "debug").apply { mkdirs() }
            forum.debugDump = { name, html -> runCatching { java.io.File(dir, "$name.html").writeText(html) } }
        }
    }

    /**
     * Privébericht dat in het geopende bericht is verwijderd. De lijst (PmListContent) neemt het over, met
     * "Ongedaan maken", net als bij vegen.
     */
    val pmDeleteRequest = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, nl.kwillems.zeilersforum.data.PmBox>?>(null)

    /** Voor werk dat een scherm mag overleven (vooruit ophalen, een verwijdering afmaken). */
    val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    /**
     * Haalt de Recente discussies al op terwijl het scherm nog wordt opgebouwd; ingelogd kost
     * die pagina het forum zo'n seconde. De lijst pakt het resultaat op (zie data/Prefetched.kt).
     */
    private fun startRecentPrefetch() {
        appScope.launch {
            forum.prefetchTopicList(forum.recentUrl(settings.settings.first().recentPeriod.sel))
        }
    }

    /**
     * Haalt de eerste pagina van een onderwerp alvast op bij een tik, zonder op het resultaat te wachten.
     * Niet al bij aanraken: het forum markeert een opgehaald onderwerp als gelezen.
     */
    fun prefetchTopic(url: String, lastPageUrl: String?, newCount: Int = 0) {
        appScope.launch {
            runCatching {
                forum.prefetchTopicPage(nl.kwillems.zeilersforum.ui.screens.TopicViewModel.plannedFirstUrl(this@ZfApp, url, lastPageUrl, newCount))
            }
        }
    }

    /** Categorie alvast ophalen bij een tik. */
    fun prefetchCategory(url: String) = forum.prefetchTopicList(url)

    /** Privébericht alvast ophalen bij een tik (openen markeert het toch al als gelezen). */
    fun prefetchPm(id: String, box: nl.kwillems.zeilersforum.data.PmBox) = forum.prefetchPm(id, box)

    /**
     * Uitloggen: inlog, cookies en opgeslagen pagina's wissen (ForumRepository), en ook de opgeslagen foto's,
     * waaronder bijlagen uit het Clubhuis (hertoets, R-04).
     */
    fun logout(): kotlinx.coroutines.Job = appScope.launch {
        // Meteen op het toestel uitloggen, daarna ook op het forum (sessie en "onthoud mij" ongeldig).
        // In appScope, zodat het afmaakt ook als je het scherm intussen verlaat.
        val onServer = forum.logoutEverywhere()
        // Alleen in de testversie, en als fout gemeld: sommige toestellen tonen alleen foutregels in het logboek.
        if (BuildConfig.APPLICATION_ID.endsWith(".debug")) android.util.Log.e("Zeilersforum", "Uitloggen op het forum: $onServer")
    }

    /** Sessie voorbij (uitloggen of ander account): opgeslagen foto's weg en lopende foto-verzoeken afbreken. */
    /** Gaat omhoog bij wissen; een foto die daarna nog binnenkomt, hoort bij de vorige sessie (broncodereview iOS, 03). */
    private val imageGeneration = java.util.concurrent.atomic.AtomicInteger()

    /**
     * Foto's per sessie: de sleutels in het geheugen en op schijf bevatten het generatienummer van de sessie. Na
     * uitloggen of wisselen van account kan een nieuw verzoek dus nooit een foto van de vorige sessie uit de cache
     * halen, ook niet zolang het wissen van de schijf nog bezig is; en een laat antwoord kan alleen sleutels van de
     * oude sessie weghalen (broncodereview 13 december 2026, A2). Een foto die tijdens het wissen onderweg was, wordt
     * niet bewaard en niet getoond.
     */
    private inner class SessionImages : coil3.intercept.Interceptor {
        override suspend fun intercept(chain: coil3.intercept.Interceptor.Chain): coil3.request.ImageResult {
            val gen = imageGeneration.get()
            val request = chain.request
            val base = request.memoryCacheKey ?: request.data.toString()
            val keyed = request.newBuilder()
                .memoryCacheKey("s$gen|$base")
                .diskCacheKey("s$gen|${request.diskCacheKey ?: request.data.toString()}")
                .build()
            val result = chain.withRequest(keyed).proceed()
            if (imageGeneration.get() == gen) return result
            val loader = SingletonImageLoader.get(this@ZfApp)
            (result as? coil3.request.SuccessResult)?.let { r ->
                r.memoryCacheKey?.let { loader.memoryCache?.remove(it) }
                r.diskCacheKey?.let { loader.diskCache?.remove(it) }
            }
            return coil3.request.ErrorResult(null, chain.request, java.util.concurrent.CancellationException("Sessie voorbij"))
        }
    }

    private fun wipeImages() {
        // Testkopieën van pagina's (alleen ontwikkelversie) horen ook bij de sessie (broncodereview 13 december 2026, A3).
        if (BuildConfig.DEBUG) appScope.launch(kotlinx.coroutines.Dispatchers.IO) { java.io.File(filesDir, "debug").deleteRecursively() }
        imageGeneration.incrementAndGet()
        mediaClient.dispatcher.cancelAll()
        val loader = SingletonImageLoader.get(this)
        loader.memoryCache?.clear()
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) { loader.diskCache?.clear() }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(SessionImages())
                add(OkHttpNetworkFetcherFactory(callFactory = { mediaClient }))
            }
            .crossfade(true)
            .build()
}
