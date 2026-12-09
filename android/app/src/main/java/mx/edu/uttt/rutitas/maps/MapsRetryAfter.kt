package mx.edu.uttt.rutitas.maps

import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** Lee Retry-After en segundos (contrato) o como fecha HTTP (estandar). */
internal object MapsRetryAfter {

    const val DEFAULT_SECONDS = 30L
    private const val MAX_SECONDS = 86_400L

    fun seconds(header: String?, now: Instant): Long? {
        val value = header?.trim().orEmpty()
        if (value.isEmpty()) return null

        if (value.all { it in '0'..'9' }) {
            return (value.toLongOrNull() ?: MAX_SECONDS).coerceIn(1L, MAX_SECONDS)
        }

        return try {
            val until = ZonedDateTime
                .parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant()
            Duration.between(now, until).seconds.coerceIn(1L, MAX_SECONDS)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
