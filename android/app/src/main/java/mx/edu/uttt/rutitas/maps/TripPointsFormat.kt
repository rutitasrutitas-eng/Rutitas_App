package mx.edu.uttt.rutitas.maps

import java.util.Locale

internal fun formatDistance(meters: Long): String =
    if (meters < 1_000L) {
        "$meters m"
    } else {
        String.format(Locale.US, "%.1f km", meters / 1_000.0)
    }

/** Redondea hacia arriba para no prometer menos tiempo del calculado. */
internal fun formatDuration(seconds: Long): String {
    val minutes = (seconds + 59L) / 60L
    val hours = minutes / 60L
    val rest = minutes % 60L
    return when {
        hours == 0L -> "$minutes min"
        rest == 0L -> "$hours h"
        else -> "$hours h $rest min"
    }
}
