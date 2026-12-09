package mx.edu.uttt.rutitas.profilephoto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

/** Imagenes sinteticas construidas byte a byte; no contienen datos reales. */
class ProfilePhotoPreparerTest {

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun segment(marker: Int, payload: ByteArray): ByteArray {
        val length = payload.size + 2
        return bytes(0xFF, marker, length shr 8, length and 0xFF) + payload
    }

    private val gps = "Exif\u0000\u0000GPSLatitude 20.05 N GPSLongitude 99.34 W".toByteArray()
    private val xmp = "http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta>Tula</x:xmpmeta>".toByteArray()
    private val icc = "ICC_PROFILE\u0000\u0001\u0001color".toByteArray()
    private val scan = bytes(0x12, 0x34, 0xFF, 0x00, 0x56, 0xFF, 0xD0, 0x78)

    private fun jpeg(trailing: ByteArray = ByteArray(0)) =
        bytes(0xFF, 0xD8) +
            segment(0xE0, "JFIF\u0000\u0001\u0002".toByteArray()) +
            segment(0xE1, gps) +
            segment(0xE1, xmp) +
            segment(0xE2, icc) +
            segment(0xED, "Photoshop 3.0 IPTC autor".toByteArray()) +
            segment(0xFE, "comentario privado".toByteArray()) +
            segment(0xDB, ByteArray(65) { 1 }) +
            segment(0xC0, bytes(8, 0, 1, 0, 1, 1, 1, 0x11, 0)) +
            segment(0xDA, bytes(1, 1, 0, 0, 0x3F, 0)) +
            scan + bytes(0xFF, 0xD9) + trailing

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply { update(typeBytes); update(data) }.value
        val out = ByteArrayOutputStream()
        out.write(int(data.size)); out.write(typeBytes); out.write(data); out.write(int(crc.toInt()))
        return out.toByteArray()
    }

    private fun int(v: Int) = bytes(v ushr 24, (v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF)

    private val signature = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val ihdr = chunk("IHDR", bytes(0, 0, 0, 1, 0, 0, 0, 1, 8, 2, 0, 0, 0))
    private val idat = chunk("IDAT", bytes(0x78, 0x9C, 0x63, 0, 0, 0, 1, 0, 1))
    private val iend = chunk("IEND", ByteArray(0))

    private fun png() = signature + ihdr +
        chunk("tEXt", "Location\u0000Tula de Allende".toByteArray()) +
        chunk("iTXt", "XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000gps".toByteArray()) +
        chunk("eXIf", gps) +
        chunk("tIME", bytes(7, 0xEA, 12, 8, 12, 0, 0)) +
        idat + iend + "basura".toByteArray()

    private fun ready(input: ByteArray) =
        (ProfilePhotoPreparer.prepare(input) as PhotoPreparation.Ready).photo

    private fun ByteArray.contains(text: String) =
        String(this, Charsets.ISO_8859_1).contains(text)

    @Test
    fun jpegLosesLocationExifXmpIptcAndComments() {
        val photo = ready(jpeg())

        assertEquals(PhotoFormat.JPEG, photo.format)
        assertFalse(photo.bytes.contains("GPS"))
        assertFalse(photo.bytes.contains("Exif"))
        assertFalse(photo.bytes.contains("xmpmeta"))
        assertFalse(photo.bytes.contains("IPTC"))
        assertFalse(photo.bytes.contains("comentario"))
    }

    @Test
    fun jpegKeepsImageDataColorProfileAndEndMarker() {
        val photo = ready(jpeg(trailing = "extra".toByteArray()))

        assertTrue(photo.bytes.contains("JFIF"))
        assertTrue(photo.bytes.contains("ICC_PROFILE"))
        val expectedTail = scan + bytes(0xFF, 0xD9)
        assertArrayEquals(expectedTail, photo.bytes.copyOfRange(photo.bytes.size - expectedTail.size, photo.bytes.size))
        assertEquals(0xFF, photo.bytes[0].toInt() and 0xFF)
        assertEquals(0xD8, photo.bytes[1].toInt() and 0xFF)
    }

    @Test
    fun cleanJpegIsUnchanged() {
        val clean = bytes(0xFF, 0xD8) + segment(0xDB, ByteArray(65)) +
            segment(0xDA, bytes(1, 1, 0, 0, 0x3F, 0)) + scan + bytes(0xFF, 0xD9)
        assertArrayEquals(clean, ready(clean).bytes)
    }

    @Test
    fun pngLosesTextExifAndTimeChunks() {
        val photo = ready(png())

        assertEquals(PhotoFormat.PNG, photo.format)
        assertArrayEquals(signature + ihdr + idat + iend, photo.bytes)
    }

    @Test
    fun malformedImagesAreRejected() {
        val truncatedJpeg = jpeg().copyOf(40)
        val noEndJpeg = jpeg().copyOf(jpeg().size - 2)
        val badSegmentLength = bytes(0xFF, 0xD8, 0xFF, 0xE1, 0xFF, 0xFF, 0x00)
        val badCrc = png().also { it[signature.size + 20] = (it[signature.size + 20].toInt() xor 0x55).toByte() }
        val noIdat = signature + ihdr + iend
        val noIend = signature + ihdr + idat
        val firstNotIhdr = signature + idat + ihdr + iend

        listOf(truncatedJpeg, noEndJpeg, badSegmentLength, badCrc, noIdat, noIend, firstNotIhdr)
            .forEach { assertEquals(PhotoPreparation.Corrupt, ProfilePhotoPreparer.prepare(it)) }
    }

    @Test
    fun onlyJpegAndPngAreAccepted() {
        val gif = "GIF89a".toByteArray() + ByteArray(20)
        val webp = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray()
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".toByteArray()

        listOf(gif, webp, svg).forEach {
            assertEquals(PhotoPreparation.UnsupportedFormat, ProfilePhotoPreparer.prepare(it))
        }
        assertEquals(PhotoPreparation.Empty, ProfilePhotoPreparer.prepare(ByteArray(0)))
    }

    @Test
    fun sizeLimitIsFourMebibytes() {
        val tooLarge = jpeg() + ByteArray(ProfilePhotoPreparer.MAX_BYTES)
        assertEquals(PhotoPreparation.TooLarge, ProfilePhotoPreparer.prepare(tooLarge))
        assertEquals(4_194_304, ProfilePhotoPreparer.MAX_BYTES)
    }

    @Test
    fun boundedReadStopsAfterTheLimit() {
        val limit = 100_000
        assertEquals(limit, ProfilePhotoPreparer.readBounded(ByteArrayInputStream(ByteArray(limit)), limit)?.size)
        assertNull(ProfilePhotoPreparer.readBounded(ByteArrayInputStream(ByteArray(limit + 1)), limit))
    }
}
