package nl.kwillems.zeilersforum.data

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import okhttp3.Response
import java.io.IOException

/**
 * Eén vaste grens voor alles wat met het forum praat (veiligheidsreview 3.1.0, H-01/M-01/M-03):
 * verzoeken met cookies of een wachtwoord gaan alleen via https naar zeilersforum.nl, ook na een doorverwijzing.
 */
object ForumUrls {
    const val HOST = "zeilersforum.nl"

    fun isForumHost(host: String): Boolean = host == HOST || host == "www.$HOST"

    /**
     * https, zeilersforum.nl (of www.), de standaardpoort 443 en geen gebruikersnaam of wachtwoord in het adres
     * (poort: hertoets H-01). www.zeilersforum.nl hoort bewust bij het forum: oude links gebruiken het.
     */
    fun isForum(url: HttpUrl): Boolean =
        url.scheme == "https" && isForumHost(url.host) && url.port == 443 &&
            url.username.isEmpty() && url.password.isEmpty()

    fun isForum(url: String): Boolean = url.toHttpUrlOrNull()?.let(::isForum) == true

    /**
     * Een link van buiten (Chrome, een andere app, een link in een bericht) die in de app mag openen: http(s), het
     * forum zelf, zonder gebruikersnaam in het adres, en alleen een **onderwerp** om te lezen
     * (/index.php/forum-…/…/123-titel, eventueel /unread). Van het adres blijven alleen ?start= (de pagina) en een
     * berichtnummer als #anker over; andere parameters gaan weg. Zo kan een link de app niet met jouw inlog een
     * actie laten uitvoeren, zoals een privébericht verplaatsen (hertoets 3). Anders null.
     * Geeft het adres terug als https://zeilersforum.nl/…, zoals de app het gebruikt.
     */
    fun deepLink(raw: String?): String? {
        val u = raw?.toHttpUrlOrNull() ?: return null
        if (u.scheme != "http" && u.scheme != "https") return null
        if (!isForumHost(u.host) || u.username.isNotEmpty() || u.password.isNotEmpty() || u.port != HttpUrl.defaultPort(u.scheme)) return null
        val segs = u.pathSegments.filter { it.isNotEmpty() }
        if (segs.size < 3 || segs[0] != "index.php" || !segs[1].startsWith("forum-")) return null
        val topic = if (segs.last() == "unread") segs.dropLast(1) else segs
        if (topic.size < 4 || !TOPIC_SEGMENT.matches(topic.last())) return null
        val start = u.queryParameter("start")?.takeIf { s -> s.isNotEmpty() && s.all(Char::isDigit) }
        val anchor = u.fragment?.takeIf { f -> f.isNotEmpty() && f.all(Char::isDigit) }
        return HttpUrl.Builder().scheme("https").host(HOST).port(443).encodedPath(u.encodedPath)
            .apply { if (start != null) addQueryParameter("start", start) }
            .fragment(anchor)
            .build().toString()
    }

    /** Het laatste deel van het adres van een onderwerp: nummer, streepje, titel ("611296-winterklaar-maken"). */
    private val TOPIC_SEGMENT = Regex("""\d+-[^/]*""")

    /** Het adres van een formulier (zoals inloggen) uit de pagina, maar alleen als het naar het forum gaat. */
    fun formAction(action: String, fallback: String): String = if (isForum(action)) action else fallback

    /** Foto's en andere media: http wordt https (onversleuteld verkeer staat uit). */
    fun secureMedia(url: HttpUrl): HttpUrl =
        if (url.scheme == "http") url.newBuilder().scheme("https").port(if (url.port == 80) 443 else url.port).build() else url
}

/** Laat elk verzoek (ook elke stap van een doorverwijzing) alleen door als het naar het forum gaat. */
/**
 * DNS voor de forumverbinding: zoekt alleen zeilersforum.nl (en www.) op. Een ander adres komt dus niet eens
 * tot een verbinding (hertoets H-01).
 */
class ForumOnlyDns(private val dns: okhttp3.Dns = okhttp3.Dns.SYSTEM) : okhttp3.Dns {
    override fun lookup(hostname: String): List<java.net.InetAddress> {
        if (!ForumUrls.isForumHost(hostname.lowercase())) throw java.net.UnknownHostException("Geweigerd: $hostname is niet zeilersforum.nl")
        return dns.lookup(hostname)
    }
}

/**
 * Volgt doorverwijzingen zelf, in plaats van OkHttp (followRedirects staat uit): elk nieuw adres wordt eerst
 * gecontroleerd en pas daarna opgevraagd (hertoets H-01). Een formulier (POST) wordt nooit opnieuw verstuurd
 * naar een nieuw adres: bij 301/302/303 wordt het een gewone GET, en 307/308 met een formulier volgt het niet.
 */
class ForumRedirects(private val maxHops: Int = 20) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        if (!ForumUrls.isForum(request.url)) throw IOException("Geweigerd: ${request.url.host} is niet zeilersforum.nl")
        var response = chain.proceed(request)
        var hops = 0
        while (true) {
            val next = nextRequest(request, response) ?: return response
            response.close()
            if (++hops > maxHops) throw IOException("Te veel doorverwijzingen")
            request = next
            response = chain.proceed(request)
        }
    }

    companion object {
        private val REDIRECTS = setOf(301, 302, 303, 307, 308)

        /** Het volgende verzoek bij een doorverwijzing, of null. Gooit als het nieuwe adres niet het forum is. */
        fun nextRequest(request: okhttp3.Request, response: Response): okhttp3.Request? {
            if (response.code !in REDIRECTS) return null
            val location = response.header("Location") ?: return null
            val url = request.url.resolve(location) ?: return null
            if (!ForumUrls.isForum(url)) throw IOException("Geweigerd: doorverwijzing naar ${url.host}")
            val keepsMethod = request.method == "GET" || request.method == "HEAD"
            if (response.code >= 307 && !keepsMethod) return null
            val b = request.newBuilder().url(url)
            if (!keepsMethod) {
                b.method("GET", null).removeHeader("Content-Type").removeHeader("Content-Length").removeHeader("Transfer-Encoding")
            }
            return b.build()
        }
    }
}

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

/** Soorten links die de app mag openen (veiligheidsreview, N-01); zie ForumLinks.open. Gelijk aan SafeLinks op iOS. */
private val SAFE_SCHEMES = setOf("https", "http", "mailto")

/** Mag de app deze link openen? Alleen https, http en mailto; niet intent:, tel:, file: of links naar andere apps. */
fun ForumUrls.isSafeLink(url: String): Boolean {
    val t = url.trim()
    val i = t.indexOf(':')
    if (i <= 0) return false
    return t.substring(0, i).lowercase() in SAFE_SCHEMES
}

/**
 * Adressen in het eigen netwerk van de lezer (router, NAS, printer) en het toestel zelf. Foto's daarvan
 * haalt de app niet op: een bericht kan anders via de telefoon van een lezer apparaten in diens thuisnetwerk
 * aanspreken (veiligheidsreview, M-03). Een echte forumfoto staat nooit op zo'n adres.
 */
object PrivateAddresses {
    fun isPrivate(a: java.net.InetAddress): Boolean {
        if (a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isAnyLocalAddress || a.isMulticastAddress) return true
        val b = a.address
        return when (b.size) {
            4 -> {
                val x = b[0].toInt() and 0xFF; val y = b[1].toInt() and 0xFF
                x == 0 || x == 10 || x == 127 || (x == 100 && y in 64..127) || (x == 169 && y == 254) ||
                    (x == 172 && y in 16..31) || (x == 192 && y == 168) || x >= 224
            }
            16 -> (b[0].toInt() and 0xFE) == 0xFC // fc00::/7, unieke lokale adressen
            else -> false
        }
    }
}

/** DNS voor media: weigert namen die naar een adres in het eigen netwerk wijzen (ook na een doorverwijzing). */
class PublicOnlyDns(private val dns: okhttp3.Dns = okhttp3.Dns.SYSTEM) : okhttp3.Dns {
    override fun lookup(hostname: String): List<java.net.InetAddress> {
        val all = dns.lookup(hostname)
        val ok = all.filterNot(PrivateAddresses::isPrivate)
        if (ok.isEmpty()) throw java.net.UnknownHostException("Geweigerd: $hostname wijst naar het eigen netwerk")
        return ok
    }
}

/**
 * Media: weigert antwoorden die groter zijn dan [maxBytes]. Meldt de server de grootte, dan meteen; anders
 * wordt tijdens het lezen geteld en gestopt zodra de grens is bereikt (hertoets, R-01).
 */
class MaxSizeInterceptor(private val maxBytes: Long) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val resp = chain.proceed(chain.request())
        val len = resp.body.contentLength()
        if (len > maxBytes) {
            resp.close()
            throw IOException("Te groot: $len bytes")
        }
        return resp.newBuilder().body(limitBody(resp.body, maxBytes)).build()
    }

    companion object {
        /** De inhoud van [body], maar met een fout zodra er meer dan [maxBytes] bytes zijn gelezen. */
        fun limitBody(body: okhttp3.ResponseBody, maxBytes: Long): okhttp3.ResponseBody {
            val counting = object : okio.ForwardingSource(body.source()) {
                private var total = 0L
                override fun read(sink: okio.Buffer, byteCount: Long): Long {
                    val n = super.read(sink, byteCount)
                    if (n > 0) {
                        total += n
                        if (total > maxBytes) throw IOException("Te groot: meer dan $maxBytes bytes")
                    }
                    return n
                }
            }
            return counting.buffer().asResponseBody(body.contentType(), body.contentLength())
        }
    }
}
