package nl.kwillems.zeilersforum.data

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Eén vaste grens voor alles wat met het forum praat (veiligheidsreview 3.1.0, H-01/M-01/M-03):
 * verzoeken met cookies of een wachtwoord gaan alleen via https naar zeilersforum.nl, ook na een doorverwijzing.
 */
object ForumUrls {
    const val HOST = "zeilersforum.nl"

    fun isForumHost(host: String): Boolean = host == HOST || host == "www.$HOST"

    /** https, zeilersforum.nl (of www.) en geen gebruikersnaam of wachtwoord in het adres. */
    fun isForum(url: HttpUrl): Boolean =
        url.scheme == "https" && isForumHost(url.host) && url.username.isEmpty() && url.password.isEmpty()

    fun isForum(url: String): Boolean = url.toHttpUrlOrNull()?.let(::isForum) == true

    /**
     * Een link van buiten (Chrome, een andere app) die in de app mag openen: http(s), het forum zelf, zonder
     * gebruikersnaam in het adres, en een pagina van het forum (/index.php/…). Anders null.
     * Geeft het adres terug als https://zeilersforum.nl/…, zoals de app het gebruikt.
     */
    fun deepLink(raw: String?): String? {
        val u = raw?.toHttpUrlOrNull() ?: return null
        if (u.scheme != "http" && u.scheme != "https") return null
        if (!isForumHost(u.host) || u.username.isNotEmpty() || u.password.isNotEmpty() || u.port != HttpUrl.defaultPort(u.scheme)) return null
        if (!u.encodedPath.startsWith("/index.php/")) return null
        return u.newBuilder().scheme("https").host(HOST).port(443).build().toString()
    }

    /** Het adres van een formulier (zoals inloggen) uit de pagina, maar alleen als het naar het forum gaat. */
    fun formAction(action: String, fallback: String): String = if (isForum(action)) action else fallback

    /** Foto's en andere media: http wordt https (onversleuteld verkeer staat uit). */
    fun secureMedia(url: HttpUrl): HttpUrl =
        if (url.scheme == "http") url.newBuilder().scheme("https").port(if (url.port == 80) 443 else url.port).build() else url
}

/** Laat elk verzoek (ook elke stap van een doorverwijzing) alleen door als het naar het forum gaat. */
class ForumOnlyInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        if (!ForumUrls.isForum(url)) throw IOException("Geweigerd: ${url.host} is niet zeilersforum.nl")
        return chain.proceed(chain.request())
    }
}

/** Media (foto's, avatars): http wordt https, voordat het verzoek de deur uit gaat. */
class SecureMediaInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val url = ForumUrls.secureMedia(req.url)
        return chain.proceed(if (url == req.url) req else req.newBuilder().url(url).build())
    }
}

/**
 * Cookies voor foto's: alleen de forumcookies naar het forum zelf (bijlagen in het Clubhuis), en niets
 * bewaren uit antwoorden van andere sites.
 */
class ForumCookiesOnly(private val jar: CookieJar) : CookieJar {
    override fun loadForRequest(url: HttpUrl): List<Cookie> = if (ForumUrls.isForum(url)) jar.loadForRequest(url) else emptyList()
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) { /* media zetten geen sessie */ }
}
