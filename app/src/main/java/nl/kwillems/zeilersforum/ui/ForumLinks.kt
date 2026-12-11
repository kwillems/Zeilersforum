package nl.kwillems.zeilersforum.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import nl.kwillems.zeilersforum.data.ForumUrls
import nl.kwillems.zeilersforum.data.isSafeLink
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

    /**
     * Soorten adressen die de app mag openen. Een link in een bericht kan ook `intent:`, `tel:` of de
     * eigen link van een andere app zijn; die worden geweigerd (veiligheidsreview, N-01).
     */
    fun isSafe(url: String): Boolean = ForumUrls.isSafeLink(url)

    /** Opent een pagina in de browser (of, bij een forumlink, in de app zelf). Andere soorten adressen niet. */
    /** [inBrowser]: ook een forumonderwerp in de browser openen ("Openen in browser" in het menu van een onderwerp). */
    fun open(ctx: Context, url: String, inBrowser: Boolean = false): Boolean {
        if (!isSafe(url)) return false
        // Een onderwerp op het forum: rechtstreeks naar de app zelf. Android stuurt zo'n link anders naar de browser,
        // omdat de site (nog) niet bevestigt dat de app erbij hoort (App Links). Zelfde regels als een link van
        // buiten: alleen onderwerpen, alleen "start" en een berichtnummer (MainActivity, ForumUrls.deepLink).
        if (!inBrowser) ForumUrls.deepLink(url)?.let { topic ->
            val inApp = Intent(Intent.ACTION_VIEW, topic.toUri()).setPackage(ctx.packageName)
            if (runCatching { ctx.startActivity(inApp) }.isSuccess) return true
        }
        return runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
        }.isSuccess
    }

    /** Voor links in tekst (Compose): dezelfde regel als [open]. */
    class SafeUriHandler(private val ctx: Context) : androidx.compose.ui.platform.UriHandler {
        override fun openUri(uri: String) { open(ctx, uri) }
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
