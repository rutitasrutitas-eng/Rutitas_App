package mx.edu.uttt.rutitas.recurring.c08

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest

/** Candidate command profile 0.3, not authorization or an idempotency credential. */
object C08Fingerprint {
    private val id = Regex("[A-Za-z0-9_-]{1,64}")
    private val number = Regex("(-?)(0|[1-9][0-9]*)(?:\\.([0-9]+))?(?:[eE]([+-]?[0-9]+))?")
    private val hex = "0123456789abcdef"
    private fun utf8(s: String): ByteArray = try {
        val buffer = Charsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(s))
        ByteArray(buffer.remaining()).also { buffer.get(it) }
    } catch (e: java.nio.charset.CharacterCodingException) { throw IllegalArgumentException("Invalid Unicode", e) }
    private fun decode(b: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString()
    } catch (e: java.nio.charset.CharacterCodingException) { throw IllegalArgumentException("Invalid UTF-8", e) }
    private fun quote(s: String): String {
        utf8(s)
        return buildString {
            append('"')
            for (c in s) when {
                c == '"' || c == '\\' -> { append('\\'); append(c) }
                c.code < 32 -> { append("\\u"); append(c.code.toString(16).padStart(4, '0')) }
                else -> append(c)
            }
            append('"')
        }
    }
    private fun decimal(raw: String): String {
        require(raw.length <= 260)
        val m = requireNotNull(number.matchEntire(raw))
        val integer = m.groupValues[2]; val fraction = m.groupValues[3]
        val exp = m.groups[4]?.value?.let { requireNotNull(it.toIntOrNull()) } ?: 0
        require(exp in -128..128 && integer.length + fraction.length <= 128)
        var digits = (integer + fraction).trimStart('0')
        if (digits.isEmpty()) return "0"
        var scale = fraction.length - exp
        while (digits.endsWith('0')) { digits = digits.dropLast(1); scale-- }
        val result = when {
            scale <= 0 -> digits + "0".repeat(-scale)
            scale >= digits.length -> "0." + "0".repeat(scale - digits.length) + digits
            else -> digits.substring(0, digits.length - scale) + "." + digits.substring(digits.length - scale)
        }
        return m.groupValues[1] + result
    }
    fun canonical(operation: String, resourceId: String?, body: ByteArray?): String {
        require(if (operation == "CREATE_PUBLICATION") resourceId == null else resourceId != null && id.matches(resourceId))
        val (method, path) = when (operation) {
            "CREATE_PUBLICATION" -> "POST" to "/api/v1/published-routes"
            "UPDATE_PUBLICATION" -> "PATCH" to "/api/v1/published-routes/$resourceId"
            "CREATE_TRIP" -> "POST" to "/api/v1/published-routes/$resourceId/trips"
            "UPDATE_TRIP" -> "PATCH" to "/api/v1/trips/$resourceId"
            "CREATE_BOOKING" -> "POST" to "/api/v1/trips/$resourceId/bookings"
            "CANCEL_BOOKING" -> "POST" to "/api/v1/bookings/$resourceId/cancel"
            "CANCEL_TRIP" -> "POST" to "/api/v1/trips/$resourceId/cancel"
            else -> throw IllegalArgumentException("Unknown operation")
        }
        val payload = if (operation == "CANCEL_BOOKING") {
            require(body == null); "null"
        } else {
            require(body != null && body.size in 1..65536)
            Parser(decode(body)).root()
        }
        val out = "{\"contract\":\"0.3\",\"method\":${quote(method)},\"operation\":${quote(operation)},\"path\":${quote(path)},\"payload\":$payload,\"resourceId\":${resourceId?.let(::quote) ?: "null"}}"
        require(utf8(out).size <= 262144)
        return out
    }
    fun compute(operation: String, resourceId: String?, body: ByteArray?): String =
        MessageDigest.getInstance("SHA-256").digest(utf8(canonical(operation, resourceId, body)))
            .joinToString("") { b -> val n = b.toInt() and 255; "${hex[n ushr 4]}${hex[n and 15]}" }

    private class Parser(private val s: String) {
        private var p = 0
        private fun peek(): Char? = s.getOrNull(p)
        private fun ws() { while (peek() in listOf(' ', '\t', '\r', '\n')) p++ }
        private fun eat(c: Char): Boolean { ws(); if (peek() != c) return false; p++; return true }
        private fun take(c: Char) { require(eat(c)) { "Invalid JSON" } }
        fun root(): String { ws(); require(peek() == '{'); val r = value(0); ws(); require(p == s.length); return r }
        private fun value(depth: Int): String {
            ws()
            return when (peek()) {
                '{' -> {
                    require(depth < 32); p++; val fields = sortedMapOf<String, String>()
                    if (!eat('}')) {
                        do { ws(); val key = string(); require(!fields.containsKey(key)); take(':'); fields[key] = value(depth + 1) } while (eat(','))
                        take('}')
                    }
                    fields.entries.joinToString(",", "{", "}") { (k,v) -> "${quote(k)}:$v" }
                }
                '[' -> {
                    require(depth < 32); p++; val values = mutableListOf<String>()
                    if (!eat(']')) { do { values.add(value(depth + 1)) } while (eat(',')); take(']') }
                    values.joinToString(",", "[", "]")
                }
                '"' -> quote(string())
                't' -> literal("true")
                'f' -> literal("false")
                'n' -> literal("null")
                '-', in '0'..'9' -> {
                    val start = p
                    while (peek()?.let { it in "0123456789.eE+-" } == true) p++
                    decimal(s.substring(start, p))
                }
                else -> throw IllegalArgumentException("Invalid JSON value")
            }
        }
        private fun literal(x: String): String { require(s.startsWith(x, p)); p += x.length; return x }
        private fun string(): String {
            require(peek() == '"'); p++; val out = StringBuilder()
            while (p < s.length) {
                val c = s[p++]
                when (c) {
                    '"' -> return out.toString().also { utf8(it) }
                    '\\' -> {
                        require(p < s.length)
                        when (val e = s[p++]) {
                            '"', '\\', '/' -> out.append(e)
                            'b' -> out.append('\b'); 'f' -> out.append('\u000c'); 'n' -> out.append('\n'); 'r' -> out.append('\r'); 't' -> out.append('\t')
                            'u' -> { require(p + 4 <= s.length); val h = s.substring(p,p+4); require(h.all { it in "0123456789abcdefABCDEF" }); out.append(h.toInt(16).toChar()); p += 4 }
                            else -> throw IllegalArgumentException("Invalid JSON escape")
                        }
                    }
                    else -> { require(c.code >= 32); out.append(c) }
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }
    }
}
