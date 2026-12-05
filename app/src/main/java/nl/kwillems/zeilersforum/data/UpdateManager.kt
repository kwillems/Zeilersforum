package nl.kwillems.zeilersforum.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import nl.kwillems.zeilersforum.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Een release op GitHub met een APK. */
data class AppRelease(
    val version: String,
    val title: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String,
    val apkName: String,
    val apkSize: Long,
    /** SHA-256 van de APK volgens GitHub, of null als GitHub die niet geeft. */
    val sha256: String?,
    /** Snelheidsprofiel voor deze Android-versie (zie [ProfileAsset]), of null als de release er geen heeft. */
    val profile: ProfileAsset? = null,
    /**
     * De app is verhuisd naar de Google Play Store (markering [UpdateManager.PLAY_STORE_MARKER] in de notities):
     * niet downloaden, maar doorverwijzen naar de Play Store. Zo'n release hoeft geen APK te hebben.
     */
    val playStore: Boolean = false,
)

/**
 * Snelheidsprofiel (dex metadata, ".dm") bij een release. Wordt het met de APK mee geïnstalleerd, dan vertaalt
 * Android de app meteen naar machinecode, in plaats van pas tijdens het nachtelijk onderhoud. Er zijn er twee:
 * "_api31.dm" voor Android 12 en nieuwer, "_api28.dm" voor Android 9 t/m 11.
 */
data class ProfileAsset(val url: String, val name: String, val size: Long, val sha256: String?)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val latest: String) : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: AppRelease, val file: File, val profile: File? = null) : UpdateState
    /** Wacht op Android (bevestigen en installeren); [ready] om het zo nodig opnieuw te proberen. */
    data class Installing(val release: AppRelease, val ready: ReadyToInstall) : UpdateState
    data class Failed(val message: String, val release: AppRelease? = null) : UpdateState
}

/**
 * Zoekt nieuwe versies in de releases van github.com/kwillems/Zeilersforum,
 * downloadt de APK, controleert die en start de installatie.
 */
class UpdateManager(
    private val context: Context,
    private val client: OkHttpClient,
    private val settings: SettingsRepository,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Schermen van Android die geopend moeten worden (bevestigen, installeren); MainActivity opent ze. */
    private val _launches = Channel<Intent>(Channel.BUFFERED)
    val launches: Flow<Intent> = _launches.receiveAsFlow()

    /** De update die nu wordt geïnstalleerd (voor de afhandeling van het resultaat). */
    @Volatile private var installing: UpdateState.ReadyToInstall? = null

    @Serializable private data class GhAsset(
        val name: String,
        val size: Long,
        @SerialName("browser_download_url") val url: String,
        val digest: String? = null,
    )

    @Serializable private data class GhRelease(
        @SerialName("tag_name") val tag: String,
        val name: String? = null,
        val body: String? = null,
        @SerialName("html_url") val htmlUrl: String,
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        val assets: List<GhAsset> = emptyList(),
    )

    val currentVersion: String get() = BuildConfig.VERSION_NAME.substringBefore('-')

    /**
     * Er is een nieuwere versie dan deze: volgens de laatste controle (ook na herstarten), of omdat er nu
     * een gevonden, gedownload of bezig is met installeren. Voor het stipje op het tandwiel.
     */
    val updatePending: Flow<Boolean> = kotlinx.coroutines.flow.combine(_state, settings.settings) { st, s ->
        st is UpdateState.Available || st is UpdateState.Downloading || st is UpdateState.ReadyToInstall ||
            st is UpdateState.Installing || (s.latestKnownVersion.isNotBlank() && isNewer(s.latestKnownVersion, currentVersion))
    }

    /** Nieuwste bekende versie als die nieuwer is dan deze, anders null. */
    val pendingVersion: Flow<String?> = kotlinx.coroutines.flow.combine(_state, settings.settings) { st, s ->
        when (st) {
            is UpdateState.Available -> st.release.version
            is UpdateState.Downloading -> st.release.version
            is UpdateState.ReadyToInstall -> st.release.version
            is UpdateState.Installing -> st.release.version
            else -> s.latestKnownVersion.takeIf { it.isNotBlank() && isNewer(it, currentVersion) }
        }
    }

    /** Eens per uur bij het openen (of terugkomen in) de app kijken, als automatisch controleren aanstaat. */
    suspend fun checkIfDue() {
        val s = settings.settings.first()
        if (s.autoCheckUpdates && System.currentTimeMillis() - s.lastUpdateCheck > AUTO_CHECK_INTERVAL) check(quiet = true)
    }

    /** Controleert op een nieuwe versie. [quiet] = automatische controle: geen foutmelding tonen. */
    suspend fun check(quiet: Boolean = false) {
        val s = _state.value
        if (s is UpdateState.Checking || s is UpdateState.Downloading || s is UpdateState.Installing) return
        // Een automatische controle laat een al gedownloade update staan.
        if (quiet && s is UpdateState.ReadyToInstall) return
        _state.value = UpdateState.Checking
        val result = runCatching { latestRelease() }
        settings.setLastUpdateCheck(System.currentTimeMillis())
        // Onthouden, zodat het stipje op het tandwiel ook na herstarten blijft tot je hebt bijgewerkt.
        result.getOrNull()?.let { settings.setLatestKnownVersion(it.version, it.playStore) }
        _state.value = result.fold(
            onSuccess = { rel ->
                when {
                    rel == null -> UpdateState.UpToDate(currentVersion)
                    isNewer(rel.version, currentVersion) -> UpdateState.Available(rel)
                    else -> UpdateState.UpToDate(rel.version)
                }
            },
            onFailure = { e -> if (quiet) UpdateState.Idle else UpdateState.Failed(e.message ?: "Controleren mislukt") },
        )
    }

    private suspend fun latestRelease(): AppRelease? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "ZeilersforumApp/${BuildConfig.VERSION_NAME}")
            .build()
        val body = client.newCall(req).execute().use { resp ->
            if (resp.code == 404) return@withContext null
            if (!resp.isSuccessful) throw IOException("GitHub gaf ${resp.code}")
            resp.body.string()
        }
        val r = json.decodeFromString<GhRelease>(body)
        if (r.draft || r.prerelease) return@withContext null
        if (isPlayStoreRelease(r.body)) return@withContext AppRelease(
            version = r.tag.removePrefix("v"),
            title = r.name ?: r.tag,
            notes = withoutMarker(r.body.orEmpty()),
            pageUrl = r.htmlUrl,
            apkUrl = "", apkName = "", apkSize = 0, sha256 = null,
            playStore = true,
        )
        val apk = r.assets.firstOrNull { it.name.endsWith(".apk") } ?: return@withContext null
        val profile = pickProfile(r.assets.map { it.name }, Build.VERSION.SDK_INT)?.let { name -> r.assets.first { it.name == name } }
        AppRelease(
            version = r.tag.removePrefix("v"),
            title = r.name ?: r.tag,
            notes = r.body.orEmpty(),
            pageUrl = r.htmlUrl,
            apkUrl = apk.url,
            apkName = apk.name,
            apkSize = apk.size,
            sha256 = apk.digest.sha256(),
            profile = profile?.let { ProfileAsset(it.url, it.name, it.size, it.digest.sha256()) },
        )
    }

    private fun String?.sha256(): String? = this?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase()

    /** Downloadt de APK met voortgang en controleert controlesom, pakketnaam, versie en sleutel. */
    suspend fun download(release: AppRelease) {
        _state.value = UpdateState.Downloading(release, 0f)
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val file = File(dir, release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                val digest = MessageDigest.getInstance("SHA-256")
                val req = Request.Builder().url(release.apkUrl).header("User-Agent", "ZeilersforumApp/${BuildConfig.VERSION_NAME}").build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("Download mislukt (${resp.code})")
                    val total = resp.body.contentLength().takeIf { it > 0 } ?: release.apkSize
                    resp.body.byteStream().use { input ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            var lastEmit = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                done += n
                                if (done - lastEmit > 64 * 1024 && total > 0) {
                                    lastEmit = done
                                    _state.value = UpdateState.Downloading(release, (done.toFloat() / total).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                }
                release.sha256?.let { expected ->
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actual != expected) { file.delete(); throw IOException("Controlesom klopt niet; download verwijderd") }
                }
                verifyApk(file)
                // Het snelheidsprofiel is een extraatje: lukt het niet, dan gewoon zonder.
                file to release.profile?.let { runCatching { downloadProfile(it, dir) }.getOrNull() }
            }
        }
        _state.value = result.fold(
            onSuccess = { (apk, profile) -> UpdateState.ReadyToInstall(release, apk, profile) },
            onFailure = { UpdateState.Failed(it.message ?: "Download mislukt", release) },
        )
    }

    /**
     * Downloadt het snelheidsprofiel en controleert het. Het is niet ondertekend zoals de APK, dus alleen
     * een klein zip-bestand met precies het profiel (primary.prof en primary.profm) wordt geaccepteerd:
     * een profiel bepaalt alleen wélke code vooraf vertaald wordt, niet wat die code doet.
     */
    private fun downloadProfile(asset: ProfileAsset, dir: File): File {
        if (asset.size > MAX_PROFILE_SIZE) throw IOException("Profiel te groot")
        val file = File(dir, "base.dm")
        val req = Request.Builder().url(asset.url).header("User-Agent", "ZeilersforumApp/${BuildConfig.VERSION_NAME}").build()
        val bytes = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Download profiel mislukt (${resp.code})")
            resp.body.bytes()
        }
        if (bytes.size > MAX_PROFILE_SIZE) throw IOException("Profiel te groot")
        asset.sha256?.let { expected ->
            val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            if (actual != expected) throw IOException("Controlesom profiel klopt niet")
        }
        val names = java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
        if (names.isEmpty() || !names.all { it in PROFILE_ENTRIES }) throw IOException("Onverwachte inhoud in profiel")
        file.writeBytes(bytes)
        return file
    }

    /** Zelfde pakketnaam en zelfde ondertekensleutel als de geïnstalleerde app, anders weigeren. */
    @Suppress("DEPRECATION")
    private fun verifyApk(file: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val apk = pm.getPackageArchiveInfo(file.path, flags) ?: throw IOException("Gedownload bestand is geen geldige app")
        val installedPkg = context.packageName
        // De testversie heeft een eigen naam (.debug); die vergelijkt met de gewone pakketnaam.
        if (apk.packageName != installedPkg.removeSuffix(".debug")) throw IOException("Gedownloade app heeft een andere pakketnaam")
        val installed = pm.getPackageInfo(installedPkg, flags)
        fun sigs(info: android.content.pm.PackageInfo): Set<String> =
            (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners?.toList() else info.signatures?.toList())
                .orEmpty().map { it.toCharsString() }.toSet()
        if (sigs(apk).isEmpty() || sigs(apk) != sigs(installed)) {
            file.delete()
            throw IOException("Gedownloade app is niet met dezelfde sleutel ondertekend; niet geïnstalleerd")
        }
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opent de app in de Play Store (in de Play Store-app, of anders in de browser). */
    fun openPlayStore() {
        val id = context.packageName.removeSuffix(".debug")
        val market = Intent(Intent.ACTION_VIEW, "market://details?id=$id".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$id".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(market) }.onFailure { runCatching { context.startActivity(web) } }
    }

    /** Opent de Android-instelling "Apps van deze bron toestaan" voor deze app. */
    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

    /**
     * Installeert de update via een installatiesessie van Android, met het snelheidsprofiel erbij als dat er is.
     * Android vraagt zelf om bevestiging. Mislukt het met profiel, dan nog een keer zonder; is een sessie
     * helemaal niet mogelijk, dan via het gewone installatiescherm van Android.
     */
    suspend fun install(ready: UpdateState.ReadyToInstall, withProfile: Boolean = true) {
        installing = ready
        _state.value = UpdateState.Installing(ready.release, ready)
        val profile = ready.profile?.takeIf { withProfile && it.exists() }
        val started = runCatching { withContext(Dispatchers.IO) { commitSession(ready.file, profile) } }
        if (started.isFailure) {
            if (profile != null) return install(ready, withProfile = false)
            installing = null
            _state.value = ready
            _launches.trySend(installIntent(ready.file))
        }
    }

    private fun commitSession(apk: File, profile: File?) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length() + (profile?.length() ?: 0L))
            // Net als voorheen: Android vraagt altijd eerst of je wilt bijwerken.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                // Het profiel moet dezelfde naam hebben als de APK (base.apk + base.dm).
                session.write("base.apk", apk)
                profile?.let { session.write("base.dm", it) }
                val intent = Intent(context, UpdateInstallReceiver::class.java).putExtra(EXTRA_WITH_PROFILE, profile != null)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    private fun PackageInstaller.Session.write(name: String, file: File) {
        openWrite(name, 0, file.length()).use { out ->
            file.inputStream().use { it.copyTo(out) }
            fsync(out)
        }
    }

    /** Resultaat van de installatiesessie (via [UpdateInstallReceiver]). */
    fun onInstallStatus(intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val ready = installing
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                if (confirm != null) _launches.trySend(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else if (ready != null) _state.value = UpdateState.Failed("Installeren kon niet starten", ready.release)
            }
            // De app wordt nu vervangen door de nieuwe versie.
            PackageInstaller.STATUS_SUCCESS -> { installing = null; _state.value = UpdateState.Idle }
            // Geannuleerd in het venster van Android: gewoon weer kunnen kiezen.
            PackageInstaller.STATUS_FAILURE_ABORTED -> { installing = null; if (ready != null) _state.value = ready }
            else -> {
                if (ready == null) return
                if (intent.getBooleanExtra(EXTRA_WITH_PROFILE, false)) {
                    scope.launch { install(ready, withProfile = false) }
                } else {
                    installing = null
                    val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    _state.value = UpdateState.Failed("Installeren mislukt" + (detail?.let { " ($it)" } ?: ""), ready.release)
                }
            }
        }
    }

    /** Start de installatie van Android voor het gedownloade bestand (reserve als een sessie niet lukt). */
    fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun reset() = _state.update { s -> if (s is UpdateState.Failed && s.release != null) UpdateState.Available(s.release) else UpdateState.Idle }

    companion object {
        /** Standaard de releases op GitHub; om te testen te vervangen met -PupdateFeed=… (zie app/build.gradle.kts). */
        val LATEST_URL: String = BuildConfig.UPDATE_FEED
        private const val EXTRA_WITH_PROFILE = "metProfiel"
        private const val MAX_PROFILE_SIZE = 1_000_000L
        private val PROFILE_ENTRIES = setOf("primary.prof", "primary.profm")

        /**
         * Het snelheidsprofiel dat bij deze Android-versie past: "…_api31.dm" vanaf Android 12, "…_api28.dm"
         * voor Android 9 t/m 11 (ander formaat). Ouder dan Android 9 kent dit niet.
         */
        fun pickProfile(names: List<String>, sdk: Int): String? {
            if (sdk < 28) return null
            return names.mapNotNull { n -> Regex("""_api(\d+)\.dm$""").find(n)?.groupValues?.get(1)?.toIntOrNull()?.let { it to n } }
                .filter { it.first <= sdk }
                .maxByOrNull { it.first }?.second
        }

        /** Hoe vaak de app bij het openen zelf kijkt (GitHub staat zonder account 60 verzoeken per uur per adres toe). */
        const val AUTO_CHECK_INTERVAL = 60L * 60 * 1000

        /**
         * Staat dit in de notities van de nieuwste release op GitHub, dan is de app verhuisd naar de Play Store
         * en verwijst de app daarheen in plaats van een download aan te bieden (vanaf versie 3.0.20).
         */
        const val PLAY_STORE_MARKER = "[playstore]"

        fun isPlayStoreRelease(notes: String?): Boolean = notes?.contains(PLAY_STORE_MARKER, ignoreCase = true) == true

        /** De notities zonder de markering (en zonder lege regel die daardoor overblijft aan het begin of eind). */
        fun withoutMarker(notes: String): String =
            notes.replace(Regex(Regex.escape(PLAY_STORE_MARKER), RegexOption.IGNORE_CASE), "").trim()

        /** Vergelijkt versies als 3.0.10 > 3.0.9. */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate); val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}

/** Ontvangt het resultaat van de installatiesessie van een update. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as? nl.kwillems.zeilersforum.ZfApp)?.updates?.onInstallStatus(intent)
    }
}
