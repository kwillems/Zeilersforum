package nl.kwillems.zeilersforum.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

/**
 * Pagina's en het adres van de vereniging Zeilersforum.nl, die de app aanbiedt. Dezelfde pagina's staan in de
 * Play Console en in App Store Connect (zie ForumLinks.swift in de iOS-app).
 */
object ForumLinks {
    const val CONTACT_EMAIL = "info@zeilersforum.nl"
    const val RULES = "https://zeilersforum.nl/index.php/informatie-hoofdmenu-38/forumregels"
    const val CHILD_SAFETY = "https://zeilersforum.nl/index.php/informatie-hoofdmenu-38/kindveiligheid"
    const val PRIVACY = "https://zeilersforum.nl/index.php/informatie-hoofdmenu-38/privacy"
    const val REGISTER = "https://zeilersforum.nl/index.php/cb-registration"

    /** Achter een link die een pagina buiten de app opent; met een harde spatie, zodat het pijltje niet alleen op een regel komt. */
    const val OUT = " ↗"

    /** Opent een pagina in de browser. */
    fun open(ctx: Context, url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
    }

    /**
     * Een e-mail aan de beheerders, met onderwerp en eventueel al een tekst. false = er is geen e-mailapp
     * waarmee dat kan.
     */
    fun mail(ctx: Context, subject: String, body: String = ""): Boolean {
        val query = "subject=" + Uri.encode(subject) + if (body.isEmpty()) "" else "&body=" + Uri.encode(body)
        val intent = Intent(Intent.ACTION_SENDTO, "mailto:$CONTACT_EMAIL?$query".toUri())
        return try {
            ctx.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}
