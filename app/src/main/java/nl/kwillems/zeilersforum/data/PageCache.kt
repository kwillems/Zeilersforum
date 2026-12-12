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
 * Geen privéberichten. Hooguit 300 pagina's, samen 50 MB, en hooguit 30 dagen oud (hertoets 3). Android mag de cachemap zelf leegmaken als het toestel ruimte nodig heeft.
 *
 * Versleuteld met AES-GCM (veiligheidsreview, extra): ook ingelogde pagina's bevatten persoonlijke gegevens.
 * De sleutel komt van [key]; is die er niet (bijvoorbeeld in een test zonder sleutel), dan wordt niets bewaard.
 */
class PageCache(
    private val dir: File,
    private val maxFiles: Int = 300,
    /** Alle pagina's samen hooguit zoveel bytes (hertoets 3). */
    private val maxBytes: Long = 50L * 1024 * 1024,
    /** Een pagina wordt na zoveel tijd weggegooid (hertoets 3). */
    private val maxAgeMillis: Long = 30L * 24 * 60 * 60 * 1000,
    private val key: () -> SecretKey?,
) {

    private fun file(name: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(name.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash$EXT")
    }

    fun get(name: String): String? = runCatching {
        val f = file(name)
        if (!f.exists()) return null
        if (System.currentTimeMillis() - f.lastModified() > maxAgeMillis) { f.delete(); return null }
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

    /** Eén opgeslagen pagina weggooien (bijvoorbeeld een lijst die net is veranderd). */
    fun remove(name: String) {
        file(name).delete()
    }

    /** Onversleutelde pagina's van vóór 3.1.1 weggooien (eenmalig bij het opstarten). */
    fun dropLegacy() {
        dir.listFiles { f -> f.name.endsWith(".html.gz") }?.forEach { it.delete() }
    }

    /** Oude pagina's weg, en daarna de oudste tot het aantal en de totale grootte weer binnen de grens zijn. */
    private fun prune() {
        val now = System.currentTimeMillis()
        val files = (dir.listFiles { f -> f.name.endsWith(EXT) } ?: return)
            .filter { f -> if (now - f.lastModified() > maxAgeMillis) { f.delete(); false } else true }
            .sortedBy { it.lastModified() }
            .toMutableList()
        var total = files.sumOf { it.length() }
        while (files.isNotEmpty() && (files.size > maxFiles || total > maxBytes)) {
            val oldest = files.removeAt(0)
            total -= oldest.length()
            oldest.delete()
        }
    }

    private companion object {
        const val EXT = ".page"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LEN = 12
        val random = SecureRandom()
    }
}
