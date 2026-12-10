package nl.kwillems.zeilersforum.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import nl.kwillems.zeilersforum.BuildConfig
import kotlin.coroutines.resume

/**
 * Updatemelding: vraagt de Google Play Store of er een nieuwere versie van de app is. De app downloadt en
 * installeert zelf niets en heeft daar ook geen toestemming voor; "Bijwerken" opent de app in de Play Store.
 * Werkt alleen als de app uit de Play Store komt; anders (testversie) is er nooit een melding.
 */
class StoreUpdates(private val context: Context) {
    private val _available = MutableStateFlow(false)
    /** Er staat een nieuwere versie in de Play Store. */
    val available: StateFlow<Boolean> = _available

    private val _dismissed = MutableStateFlow(false)
    /** "Later" gekozen: de melding op het beginscherm blijft weg tot de app opnieuw start. */
    val dismissed: StateFlow<Boolean> = _dismissed

    @Volatile private var lastCheck = 0L

    /** Hooguit eens per uur kijken (bij openen of terugkomen in de app). */
    suspend fun checkIfDue() {
        val now = System.currentTimeMillis()
        if (now - lastCheck < CHECK_INTERVAL_MS) return
        lastCheck = now
        _available.value = query()
    }

    fun dismiss() { _dismissed.value = true }

    /** Opent de app in de Play Store (de Play Store-app, of anders de webpagina). */
    fun openStore(ctx: Context) {
        val app = Intent(Intent.ACTION_VIEW, "market://details?id=$PACKAGE".toUri()).setPackage("com.android.vending")
        try {
            ctx.startActivity(app)
        } catch (e: ActivityNotFoundException) {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$PACKAGE".toUri())) }
        }
    }

    private suspend fun query(): Boolean {
        if (BuildConfig.FAKE_UPDATE) return true
        return suspendCancellableCoroutine { cont ->
            runCatching {
                AppUpdateManagerFactory.create(context).appUpdateInfo
                    .addOnSuccessListener { info ->
                        if (cont.isActive) cont.resume(info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE)
                    }
                    .addOnFailureListener { if (cont.isActive) cont.resume(false) }
            }.onFailure { if (cont.isActive) cont.resume(false) }
        }
    }

    private companion object {
        /** De app in de Play Store (ook voor de testversie, die zelf een andere pakketnaam heeft). */
        const val PACKAGE = "nl.kwillems.zeilersforum"
        const val CHECK_INTERVAL_MS = 60 * 60 * 1000L
    }
}
