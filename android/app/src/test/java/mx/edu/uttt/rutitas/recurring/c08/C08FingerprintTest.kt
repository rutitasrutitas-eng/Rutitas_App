package mx.edu.uttt.rutitas.recurring.c08

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class C08FingerprintTest {
    private fun JsonObject.nullable(name: String): String? = get(name).let { if (it.isJsonNull) null else it.asString }
    private fun rejected(block: () -> Unit) { try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) { } }
    @Test fun matchesBackendVectors() {
        val vectors = requireNotNull(javaClass.getResourceAsStream("/c08/canonical-vectors.json"))
            .bufferedReader(Charsets.UTF_8).use { JsonParser.parseReader(it).asJsonObject }
        assertEquals("rutitas-command-0.3-candidate", vectors.get("profile").asString)
        assertEquals(18, vectors.getAsJsonArray("positive").size())
        assertEquals(16, vectors.getAsJsonArray("negative").size())
        for (entry in vectors.getAsJsonArray("positive")) {
            val v = entry.asJsonObject; val op = v.get("operation").asString; val r = v.nullable("resourceId"); val b = v.nullable("body")?.toByteArray(Charsets.UTF_8)
            assertEquals(v.get("id").asString, v.get("canonical").asString, C08Fingerprint.canonical(op,r,b))
            assertEquals(v.get("id").asString, v.get("sha256").asString, C08Fingerprint.compute(op,r,b))
        }
        for (entry in vectors.getAsJsonArray("negative")) {
            val v = entry.asJsonObject
            rejected { C08Fingerprint.compute(v.get("operation").asString,v.nullable("resourceId"),v.nullable("body")?.toByteArray(Charsets.UTF_8)) }
        }
    }
    @Test fun rejectsBoundaries() {
        for (b in listOf(byteArrayOf(0x7b, 0xff.toByte(), 0x7d),byteArrayOf(0xef.toByte(),0xbb.toByte(),0xbf.toByte(),0x7b,0x7d),ByteArray(65537), ("{\"a\":"+"[".repeat(33)+"0"+"]".repeat(33)+"}").toByteArray(), "{\"x\":\"\u0001\"}".toByteArray())) {
            rejected { C08Fingerprint.compute("UPDATE_TRIP","trip-1",b) }
        }
    }
    @Test fun bindsBodyAndResource() {
        val a = C08Fingerprint.compute("CREATE_BOOKING","trip-1","{\"seats\":1}".toByteArray())
        assertNotEquals(a,C08Fingerprint.compute("CREATE_BOOKING","trip-1","{\"seats\":2}".toByteArray()))
        assertNotEquals(a,C08Fingerprint.compute("CREATE_BOOKING","trip-2","{\"seats\":1}".toByteArray()))
    }
}
