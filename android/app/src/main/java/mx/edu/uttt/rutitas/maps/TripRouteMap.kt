package mx.edu.uttt.rutitas.maps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.network.MapsCoordinateDto

/**
 * MAPS-002, incremento 1: muestra en un mapa los puntos elegidos y el recorrido que calculó
 * el Backend con Azure Maps.
 *
 * - El proveedor que calcula los recorridos es Azure Maps, a través del Backend. Este componente
 *   solo dibuja lo que llegó en la respuesta.
 * - Las líneas salen exclusivamente de MapsRoute.lines. Si no hay recorrido, no se dibuja
 *   ninguna línea entre los puntos: nunca se inventa un recorrido.
 * - Cada tramo se dibuja por separado; los tramos de MultiLineString no se unen.
 * - Sin MAPS_API_KEY se muestra una vista esquemática rotulada, sin mapa base.
 */
enum class TripMarkerKind { START, BOARDING, END }

data class TripMarker(val kind: TripMarkerKind, val title: String, val position: MapsCoordinateDto)

data class TripMapBounds(
    val south: Double,
    val west: Double,
    val north: Double,
    val east: Double
) {
    val isSinglePoint: Boolean get() = south == north && west == east
}

data class TripMapModel(
    val markers: List<TripMarker>,
    val legs: List<List<MapsCoordinateDto>>,
    val simulated: Boolean
) {
    val isEmpty: Boolean get() = markers.isEmpty() && legs.isEmpty()

    /** Rectángulo que contiene todos los puntos y tramos; null si no hay nada que mostrar. */
    fun bounds(): TripMapBounds? {
        val all = markers.map { it.position } + legs.flatten()
        if (all.isEmpty()) return null
        return TripMapBounds(
            south = all.minOf { it.latitude },
            west = all.minOf { it.longitude },
            north = all.maxOf { it.latitude },
            east = all.maxOf { it.longitude }
        )
    }
}

fun tripMapModel(selection: TripPointsSelection, route: MapsRoute?): TripMapModel {
    val markers = buildList {
        selection.start?.let { add(TripMarker(TripMarkerKind.START, "Origen: ${it.label}", it.position)) }
        selection.boardingPoints.forEachIndexed { index, point ->
            add(TripMarker(TripMarkerKind.BOARDING, "Abordaje ${index + 1}: ${point.label}", point.position))
        }
        selection.end?.let { add(TripMarker(TripMarkerKind.END, "Destino: ${it.label}", it.position)) }
    }
    return TripMapModel(
        markers = markers,
        legs = route?.lines.orEmpty(),
        simulated = selection.containsSimulatedPoints || route?.source == MapsSource.MOCK
    )
}

private fun MapsCoordinateDto.toLatLng() = LatLng(latitude, longitude)

@Composable
fun TripRouteMap(model: TripMapModel, modifier: Modifier = Modifier) {
    if (model.isEmpty) return
    Column(modifier) {
        val description = buildString {
            append("Mapa del viaje con ${model.markers.size} puntos")
            if (model.legs.isNotEmpty()) append(" y recorrido calculado") else append(", sin recorrido calculado")
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(16.dp))
                .semantics { contentDescription = description }
        ) {
            if (BuildConfig.MAPS_API_KEY.isBlank()) {
                SchematicTripMap(model, Modifier.fillMaxSize())
            } else {
                GoogleTripMap(model)
            }
        }
        if (BuildConfig.MAPS_API_KEY.isBlank()) {
            Text(
                "Vista esquemática: sin mapa base. Los puntos y el recorrido son los reales.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (model.simulated) {
            Text(
                "Incluye datos simulados: no son lugares ni recorridos reales.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun GoogleTripMap(model: TripMapModel) {
    val first = model.markers.firstOrNull()?.position ?: model.legs.first().first()
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(first.toLatLng(), 13f)
    }
    var loaded by remember { mutableStateOf(false) }
    val bounds = model.bounds()

    LaunchedEffect(loaded, bounds) {
        if (!loaded || bounds == null) return@LaunchedEffect
        val update = if (bounds.isSinglePoint) {
            CameraUpdateFactory.newLatLngZoom(LatLng(bounds.south, bounds.west), 15f)
        } else {
            CameraUpdateFactory.newLatLngBounds(
                LatLngBounds(LatLng(bounds.south, bounds.west), LatLng(bounds.north, bounds.east)),
                80
            )
        }
        runCatching { camera.animate(update) }
    }

    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = camera,
        onMapLoaded = { loaded = true }
    ) {
        model.legs.forEach { leg ->
            Polyline(points = leg.map { it.toLatLng() }, color = Color(0xFF0B5CAD), width = 10f)
        }
        model.markers.forEach { marker ->
            Marker(state = MarkerState(marker.position.toLatLng()), title = marker.title)
        }
    }
}

/** Proyección simple a la caja disponible. Solo para cuando no hay mapa base. */
@Composable
private fun SchematicTripMap(model: TripMapModel, modifier: Modifier) {
    val bounds = model.bounds() ?: return
    val lineColor = Color(0xFF0B5CAD)
    val startColor = Color(0xFF0A6B2E)
    val endColor = Color(0xFFA61B1B)
    val boardingColor = Color(0xFF8A4B00)
    Canvas(modifier.background(Color(0xFFEEF2F7))) {
        val pad = 24.dp.toPx()
        val latSpan = (bounds.north - bounds.south).takeIf { it > 0 } ?: 0.001
        val lonSpan = (bounds.east - bounds.west).takeIf { it > 0 } ?: 0.001
        fun project(c: MapsCoordinateDto) = Offset(
            x = pad + ((c.longitude - bounds.west) / lonSpan).toFloat() * (size.width - 2 * pad),
            y = pad + ((bounds.north - c.latitude) / latSpan).toFloat() * (size.height - 2 * pad)
        )
        model.legs.forEach { leg ->
            val path = Path()
            leg.forEachIndexed { i, c -> project(c).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
            drawPath(path, lineColor, style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        model.markers.forEach { m ->
            val color = when (m.kind) {
                TripMarkerKind.START -> startColor
                TripMarkerKind.END -> endColor
                TripMarkerKind.BOARDING -> boardingColor
            }
            drawCircle(Color.White, radius = 9.dp.toPx(), center = project(m.position))
            drawCircle(color, radius = 7.dp.toPx(), center = project(m.position))
        }
    }
}
