package nl.kwillems.zeilersforum.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Bewaart de laatst opgehaalde forumpagina's (ingepakt) in de cachemap van de app, zodat een
 * lijst of onderwerp meteen getoond kan worden terwijl de nieuwe versie wordt opgehaald.
 * Het forum zelf staat geen caching toe (no-store), daarom doet de app het zelf.
 * Geen privéberichten. Android mag de cachemap zelf leegmaken als het toestel ruimte nodig heeft.
 *
 * Versleuteld met AES-GCM (veiligheidsreview, extra): er kunnen pagina's uit het Clubhuis tussen zitten.
 * De sleutel komt van [key]; is die er niet (bijvoorbeeld in een test zonder sleutel), dan wordt niets bewaard.
 */
class PageCache(private val dir: File, private val maxFiles: Int = 300, private val key: () -> SecretKey?) {

    private fun file(name: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(name.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash$EXT")
    }

    fun get(name: String): String? = runCatching {
        val f = file(name)
        if (!f.exists()) return null
        val k = key() ?: return null
        val data = f.readBytes()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, data, 0, IV_LEN))
        val zipped = cipher.doFinal(data, IV_LEN, data.size - IV_LEN)
        GZIPInputStream(ByteArrayInputStream(zipped)).bufferedReader().use { it.readText() }
    }.getOrNull()

    fun put(name: String, html: String) {
        runCatching {
            val k = key() ?: return
            dir.mkdirs()
            val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).bufferedWriter().use { it.write(html) } }.toByteArray()
            val iv = ByteArray(IV_LEN).also(random::nextBytes)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv))
            val f = file(name)
            val tmp = File(dir, f.name + ".tmp")
            tmp.writeBytes(iv + cipher.doFinal(zipped))
            tmp.renameTo(f)
            prune()
        }
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    /** Onversleutelde pagina's van vóór 3.1.1 weggooien (eenmalig bij het opstarten). */
    fun dropLegacy() {
        dir.listFiles { f -> f.name.endsWith(".html.gz") }?.forEach { it.delete() }
    }

    private fun prune() {
        val files = dir.listFiles { f -> f.name.endsWith(EXT) } ?: return
        if (files.size <= maxFiles) return
        files.sortedBy { it.lastModified() }.take(files.size - maxFiles).forEach { it.delete() }
    }

    private companion object {
        const val EXT = ".page"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LEN = 12
        val random = SecureRandom()
    }
}
