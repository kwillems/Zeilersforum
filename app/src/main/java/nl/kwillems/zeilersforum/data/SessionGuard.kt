package nl.kwillems.zeilersforum.data

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Bewaakt de sessie bij uitloggen (veiligheidsreview M-05, hertoets 2). Elke sessie heeft een nummer; uitloggen
 * verhoogt het en wist alles onder hetzelfde slot. Een antwoord dat bij een oude sessie hoort, mag daarna niets
 * meer bewaren: geen cookies, geen pagina's, geen status.
 */
class SessionGuard {
    private val lock = Any()
    @Volatile private var epoch = 0

    /** Het sessienummer van het verzoek dat op deze thread loopt (OkHttp voert `execute()` op de eigen thread uit). */
    private val callEpoch = ThreadLocal<Int?>()

    fun current(): Int = epoch

    private val _changes = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Het sessienummer als flow, zodat schermen bij uitloggen of wisselen hun inhoud kunnen weggooien. */
    val changes: kotlinx.coroutines.flow.StateFlow<Int> = _changes

    /** Voert [block] uit als de sessie nog dezelfde is als bij [epoch]; anders niets (null). */
    fun <T> ifCurrent(epoch: Int, block: () -> T): T? = synchronized(lock) { if (this.epoch == epoch) block() else null }

    /** Nieuwe sessie: oude antwoorden tellen niet meer. [wipe] draait onder hetzelfde slot. */
    fun invalidate(wipe: () -> Unit) = synchronized(lock) {
        epoch++
        wipe()
        _changes.value = epoch
    }

    /** Voert een verzoek uit met [epoch] als sessie; cookies uit het antwoord gelden alleen voor die sessie. */
    fun <T> during(epoch: Int, block: () -> T): T {
        callEpoch.set(epoch)
        try {
            return block()
        } finally {
            callEpoch.remove()
        }
    }

    /** Cookies uit een antwoord bewaren, maar alleen als het verzoek bij de huidige sessie hoort. */
    fun cookieJar(delegate: CookieJar): CookieJar = object : CookieJar {
        // Een verzoek van een eerdere sessie krijgt geen cookies mee: het kan dan nooit namens het huidige account
        // gaan (hertoets 3).
        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            ifCurrent(callEpoch.get() ?: current()) { delegate.loadForRequest(url) } ?: emptyList()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            ifCurrent(callEpoch.get() ?: current()) { delegate.saveFromResponse(url, cookies) }
        }
    }
}
