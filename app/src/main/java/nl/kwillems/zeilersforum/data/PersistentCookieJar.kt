package nl.kwillems.zeilersforum.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Bewaart cookies (sessie en "onthoud mij") zodat je ingelogd blijft
 * nadat de app is afgesloten. Versleuteld met een sleutel uit de Android Keystore
 * (veiligheidsreview 3.1.0, M-02); de oude, leesbare opslag wordt bij de eerste keer omgezet.
 */
class PersistentCookieJar internal constructor(
    private val prefs: android.content.SharedPreferences,
    private val aes: TextCipher,
) : CookieJar {

    constructor(context: Context) : this(
        context.getSharedPreferences("cookies", Context.MODE_PRIVATE), KeystoreAes("zeilersforum-cookies"),
    )

    @Serializable
    private data class Stored(
        val name: String, val value: String, val expiresAt: Long, val domain: String,
        val path: String, val secure: Boolean, val httpOnly: Boolean, val hostOnly: Boolean,
        val persistent: Boolean,
    )

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Pas ingelezen bij het eerste verzoek (dat gebeurt op de achtergrond), niet al bij het opstarten
     * van de app. Alleen gebruiken binnen synchronized-methodes.
     */
    private val cookies: MutableList<Cookie> by lazy(LazyThreadSafetyMode.NONE) {
        val list = mutableListOf<Cookie>()
        val legacy = prefs.getString(KEY_PLAIN, null)
        val raw = prefs.getString(KEY, null)?.let { runCatching { aes.decrypt(it) }.getOrNull() } ?: legacy
        raw?.let { raw ->
            runCatching { json.decodeFromString<List<Stored>>(raw) }.getOrNull()?.forEach { s ->
                val b = Cookie.Builder().name(s.name).value(s.value).path(s.path)
                if (s.hostOnly) b.hostOnlyDomain(s.domain) else b.domain(s.domain)
                if (s.persistent) b.expiresAt(s.expiresAt)
                if (s.secure) b.secure()
                if (s.httpOnly) b.httpOnly()
                list += b.build()
            }
        }
        // Oude, leesbare opslag (tot en met 3.1.0): versleuteld opnieuw bewaren, en de leesbare versie altijd
        // wissen, ook als versleutelen mislukt. Dan zijn de cookies na het afsluiten weg en log je zo nodig
        // opnieuw in (hertoets M-02).
        if (legacy != null) {
            val enc = runCatching { aes.encrypt(legacy) }.getOrNull()
            prefs.edit().apply { if (enc != null) putString(KEY, enc) }.remove(KEY_PLAIN).apply()
        }
        list
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (c in cookies) {
            this.cookies.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
            if (c.expiresAt > System.currentTimeMillis()) this.cookies += c
        }
        persist()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        if (cookies.removeAll { it.expiresAt < now }) persist()
        return cookies.filter { it.matches(url) }
    }

    /** Kopie van de huidige cookies, om na het lokaal uitloggen nog op het forum uit te kunnen loggen. */
    @Synchronized
    fun snapshot(): List<Cookie> = cookies.toList()

    @Synchronized
    fun clear() {
        cookies.clear()
        persist()
    }

    private fun persist() {
        // Alleen blijvende cookies en sessiecookies; sessiecookies krijgen geen vervaldatum mee.
        val list = cookies.map {
            Stored(it.name, it.value, it.expiresAt, it.domain, it.path, it.secure, it.httpOnly, it.hostOnly, it.persistent)
        }
        val plain = json.encodeToString(list)
        // Lukt versleutelen niet (zeldzaam), dan niets bewaren: liever opnieuw inloggen dan leesbare cookies.
        val enc = runCatching { aes.encrypt(plain) }.getOrNull()
        prefs.edit().apply { if (enc != null) putString(KEY, enc) else remove(KEY) }.remove(KEY_PLAIN).apply()
    }

    private companion object {
        /** Versleuteld (sinds 3.1.1). */
        const val KEY = "cookies_enc"
        /** Leesbaar, tot en met 3.1.0. */
        const val KEY_PLAIN = "cookies"
    }
}
