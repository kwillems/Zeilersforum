package nl.kwillems.zeilersforum.data

import android.content.SharedPreferences
import android.util.Base64
import java.security.SecureRandom
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Een gewone AES-sleutel voor grotere hoeveelheden (de opgeslagen pagina's), zelf versleuteld bewaard met
 * een sleutel uit de Android Keystore. Zo blijft versleutelen snel (geen Keystore per pagina), maar kan de
 * sleutel zonder het toestel niet worden gelezen. Eén keer per keer dat de app draait opgehaald.
 */
class DataKey(private val prefs: SharedPreferences, alias: String) {
    private val wrap = KeystoreAes(alias)
    @Volatile private var key: SecretKey? = null

    @Synchronized
    fun get(): SecretKey? {
        key?.let { return it }
        val stored = prefs.getString(KEY, null)
        val raw = stored?.let { runCatching { Base64.decode(wrap.decrypt(it), Base64.NO_WRAP) }.getOrNull() }
            ?: ByteArray(32).also { SecureRandom().nextBytes(it) }.also { fresh ->
                val enc = runCatching { wrap.encrypt(Base64.encodeToString(fresh, Base64.NO_WRAP)) }.getOrNull() ?: return null
                prefs.edit().putString(KEY, enc).apply()
            }
        return SecretKeySpec(raw, "AES").also { key = it }
    }

    private companion object { const val KEY = "k" }
}
