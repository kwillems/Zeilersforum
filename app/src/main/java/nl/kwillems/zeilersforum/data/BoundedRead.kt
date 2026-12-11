package nl.kwillems.zeilersforum.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Leest hooguit [max] bytes. Is er meer, dan null: het bestand is te groot. Zo geldt de grens ook als de
 * bestandskiezer de grootte niet (of verkeerd) opgeeft, en wordt een enorm bestand nooit helemaal in het
 * geheugen gelezen (veiligheidsreview 3.1.0, M-04).
 */
fun readAtMost(input: InputStream, max: Long): ByteArray? {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = input.read(buf)
        if (n < 0) return out.toByteArray()
        total += n
        if (total > max) return null
        out.write(buf, 0, n)
    }
}

/**
 * Kopieert hooguit [max] bytes van [input] naar [output]. false = de bron is groter (er is dan niet verder
 * gelezen dan de grens plus één blok). Voor foto's die naar een tijdelijk bestand gaan in plaats van in het geheugen.
 */
fun copyAtMost(input: InputStream, output: java.io.OutputStream, max: Long): Boolean {
    val buf = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = input.read(buf)
        if (n < 0) return true
        total += n
        if (total > max) return false
        output.write(buf, 0, n)
    }
}
