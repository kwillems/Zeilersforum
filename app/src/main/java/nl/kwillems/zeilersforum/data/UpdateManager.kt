package nl.kwillems.zeilersforum.data

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import nl.kwillems.zeilersforum.BuildConfig
import okhttp3.OkHttpClient

/**
 * Geen eigen updater: de Google Play Store werkt de app bij; deze app zoekt, downloadt en installeert zelf
 * niets. De GitHub-versie met eigen updater is opgeheven (veiligheidsreview, N-03); deze lege vorm houdt de
 * rest van de app (instellingen, beginscherm) ongewijzigd.
 */
@Suppress("UNUSED_PARAMETER")
class UpdateManager(context: Context, client: OkHttpClient, settings: SettingsRepository) {
    val state: StateFlow<UpdateState> = MutableStateFlow(UpdateState.Idle)
    val launches: Flow<Intent> = emptyFlow()
    val currentVersion: String get() = BuildConfig.VERSION_NAME.substringBefore('-')
    val updatePending: Flow<Boolean> = flowOf(false)
    val pendingVersion: Flow<String?> = flowOf(null)

    suspend fun checkIfDue() {}
    suspend fun check(quiet: Boolean = false) {}
    suspend fun download(release: AppRelease) {}
    suspend fun install(ready: UpdateState.ReadyToInstall, withProfile: Boolean = true) {}
    fun canInstall(): Boolean = false
    fun installPermissionIntent(): Intent = Intent()
    fun openPlayStore() {}
    fun reset() {}
}
