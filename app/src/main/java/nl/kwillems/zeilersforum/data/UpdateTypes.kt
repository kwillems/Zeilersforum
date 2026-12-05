package nl.kwillems.zeilersforum.data

import java.io.File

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
