package mx.edu.uttt.rutitas.profilephoto

import java.io.InputStream
import java.util.zip.CRC32

enum class PhotoFormat(val mimeType: String, val fileName: String) {
    JPEG("image/jpeg", "perfil.jpg"),
    PNG("image/png", "perfil.png")
}

class PreparedPhoto(val bytes: ByteArray, val format: PhotoFormat)

sealed interface PhotoPreparation {
    data class Ready(val photo: PreparedPhoto) : PhotoPreparation
    data object Empty : PhotoPreparation
    data object TooLarge : PhotoPreparation
    data object UnsupportedFormat : PhotoPreparation
    data object Corrupt : PhotoPreparation
}

/**
 * Prepara la foto antes de enviarla: solo JPEG o PNG, hasta 4 MiB, y sin
 * metadatos (ubicacion GPS, Exif, XMP, comentarios ni texto incrustado).
 *
 * No decodifica la imagen: copia los segmentos de imagen tal cual y descarta
 * los de metadatos. El Backend vuelve a validar, limpiar y moderar la imagen.
 */
object ProfilePhotoPreparer {

    const val MAX_BYTES = 4 * 1024 * 1024

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )
    private val PNG_METADATA = setOf("eXIf", "tEXt", "iTXt", "zTXt", "tIME")
    private val ICC_PREFIX = "ICC_PROFILE\u0000".toByteArray(Charsets.US_ASCII)

    /** Lee como maximo [limit] bytes; devuelve null si el archivo es mas grande. */
    fun readBounded(input: InputStream, limit: Int = MAX_BYTES): ByteArray? {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            total += read
            if (total > limit) return null
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    fun prepare(input: ByteArray): PhotoPreparation {
        if (input.isEmpty()) return PhotoPreparation.Empty
        if (input.size > MAX_BYTES) return PhotoPreparation.TooLarge
        return try {
            when {
                isJpeg(input) -> ready(stripJpeg(input), PhotoFormat.JPEG)
                isPng(input) -> ready(stripPng(input), PhotoFormat.PNG)
                else -> PhotoPreparation.UnsupportedFormat
            }
        } catch (_: CorruptImageException) {
            PhotoPreparation.Corrupt
        }
    }

    private fun ready(bytes: ByteArray, format: PhotoFormat) =
        PhotoPreparation.Ready(PreparedPhoto(bytes, format))

    private fun isJpeg(b: ByteArray) =
        b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()

    private fun isPng(b: ByteArray) =
        b.size >= PNG_SIGNATURE.size && PNG_SIGNATURE.indices.all { b[it] == PNG_SIGNATURE[it] }

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF

    // ---------- JPEG ----------

    private fun stripJpeg(b: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(b.size)
        out.write(0xFF); out.write(0xD8)
        var i = 2
        while (true) {
            check(i < b.size && u8(b, i) == 0xFF)
            while (i < b.size && u8(b, i) == 0xFF) i++ // bytes de relleno
            check(i < b.size)
            val marker = u8(b, i)
            i++
            when {
                marker == 0xD9 || marker == 0x00 -> throw CorruptImageException()
                marker in 0xD0..0xD7 || marker == 0x01 -> {
                    out.write(0xFF); out.write(marker)
                }
                else -> {
                    check(i + 1 < b.size)
                    val length = (u8(b, i) shl 8) or u8(b, i + 1)
                    check(length >= 2 && i + length <= b.size)
                    val segmentStart = i - 2
                    val segmentEnd = i + length
                    if (marker == 0xDA) {
                        // Inicio de datos de imagen: se copia hasta el ultimo EOI.
                        val eoi = lastEoi(b, segmentEnd)
                        out.write(b, segmentStart, eoi + 2 - segmentStart)
                        return out.toByteArray()
                    }
                    if (keepJpegSegment(marker, b, i + 2, segmentEnd)) {
                        out.write(0xFF); out.write(marker)
                        out.write(b, i, length)
                    }
                    i = segmentEnd
                }
            }
        }
    }

    /** Conserva tablas de imagen, JFIF, Adobe y perfil de color; descarta metadatos. */
    private fun keepJpegSegment(marker: Int, b: ByteArray, from: Int, to: Int): Boolean =
        when (marker) {
            0xE0, 0xEE -> true
            0xE2 -> startsWith(b, from, to, ICC_PREFIX)
            in 0xE1..0xEF, 0xFE -> false
            else -> true
        }

    private fun lastEoi(b: ByteArray, from: Int): Int {
        var i = b.size - 2
        while (i >= from) {
            if (u8(b, i) == 0xFF && u8(b, i + 1) == 0xD9) return i
            i--
        }
        throw CorruptImageException()
    }

    // ---------- PNG ----------

    private fun stripPng(b: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(b.size)
        out.write(PNG_SIGNATURE)
        var i = PNG_SIGNATURE.size
        var first = true
        var hasData = false
        while (true) {
            check(i + 8 <= b.size)
            val length = readInt(b, i)
            check(length >= 0 && i.toLong() + 12 + length <= b.size)
            val type = String(b, i + 4, 4, Charsets.US_ASCII)
            check(type.all { it in 'A'..'Z' || it in 'a'..'z' })
            val crc = CRC32().apply { update(b, i + 4, 4 + length) }.value
            check(crc == readInt(b, i + 8 + length).toLong() and 0xFFFFFFFFL)
            if (first) check(type == "IHDR" && length == 13)
            first = false
            if (type == "IDAT") hasData = true
            val chunkEnd = i + 12 + length
            if (type !in PNG_METADATA) out.write(b, i, chunkEnd - i)
            if (type == "IEND") {
                check(hasData)
                return out.toByteArray()
            }
            i = chunkEnd
        }
    }

    private fun readInt(b: ByteArray, i: Int): Int =
        (u8(b, i) shl 24) or (u8(b, i + 1) shl 16) or (u8(b, i + 2) shl 8) or u8(b, i + 3)

    private fun startsWith(b: ByteArray, from: Int, to: Int, prefix: ByteArray): Boolean =
        to - from >= prefix.size && prefix.indices.all { b[from + it] == prefix[it] }

    private fun check(condition: Boolean) {
        if (!condition) throw CorruptImageException()
    }

    private class CorruptImageException : RuntimeException()
}
