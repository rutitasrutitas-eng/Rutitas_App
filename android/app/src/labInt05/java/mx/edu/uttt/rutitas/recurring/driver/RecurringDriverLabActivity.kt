package mx.edu.uttt.rutitas.recurring.driver

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.R
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.edu.uttt.rutitas.recurring.read.LabPage
import mx.edu.uttt.rutitas.recurring.read.LabPublication
import mx.edu.uttt.rutitas.recurring.read.LabRead
import mx.edu.uttt.rutitas.recurring.read.LabTrip
import mx.edu.uttt.rutitas.recurring.read.RecurringReadLabClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.net.Proxy
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Isolated actor-a conductor laboratory. Compiled only in labInt05; never production UI. */
class RecurringDriverLabActivity : ComponentActivity() {
    private val base = BuildConfig.RECURRING_BASE_URL.toHttpUrl()
    private val zone = ZoneId.of("America/Mexico_City")
    private var reads: RecurringReadLabClient? = null
    private var client: RecurringDriverLabClient? = null
    private var pendingCommand: DriverCommand? = null
    private var pendingReady: DriverIssuance.Ready? = null
    private var busy = false
    private lateinit var code: EditText
    private lateinit var publicationId: EditText
    private lateinit var capacity: EditText
    private lateinit var serviceDate: EditText
    private lateinit var departure: EditText
    private lateinit var vehicleId: EditText
    private lateinit var origin: EditText
    private lateinit var originLat: EditText
    private lateinit var originLng: EditText
    private lateinit var destination: EditText
    private lateinit var destinationLat: EditText
    private lateinit var destinationLng: EditText
    private lateinit var pickup: EditText
    private lateinit var pickupLat: EditText
    private lateinit var pickupLng: EditText
    private lateinit var result: TextView
    private lateinit var connect: Button
    private lateinit var refresh: Button
    private lateinit var load: Button
    private lateinit var change: Button
    private lateinit var create: Button
    private lateinit var schedule: Button
    private lateinit var reservations: Button
    private lateinit var retry: Button
    private var owner: LabOwnedPublication? = null
    private var routes: List<LabPublication> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (packageName != "mx.edu.uttt.rutitas.int05") { finish(); return }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE) }
        val pad = (18 * resources.displayMetrics.density).toInt(); root.setPadding(pad, pad, pad, pad)
        if (android.os.Build.VERSION.SDK_INT >= 30) root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            v.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom); insets
        }
        fun label(value: String, size: Float = 15f) = TextView(this).apply {
            text = value; textSize = size; setTextColor(Color.rgb(24, 42, 65)); setPadding(0, 5, 0, 5); root.addView(this)
        }
        fun field(hintText: String, input: Int = InputType.TYPE_CLASS_TEXT): EditText = EditText(this).apply {
            hint = hintText; inputType = input; setSingleLine(true); isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO; root.addView(this)
        }
        fun button(title: String, action: () -> Unit) = Button(this).apply {
            text = title; isAllCaps = false; setOnClickListener { action() }; root.addView(this)
        }
        label("Rutitas | Conductor LAB", 23f)
        label(getString(R.string.lab_driver_host_label, BuildConfig.RECURRING_HOST_BASE_URL.toHttpUrl().port))
        label(getString(R.string.lab_driver_writes_blocked))
        code = field("Código sintético local de 32 caracteres", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        connect = button("Conectar como conductor sintético") { login() }
        refresh = button("Consultar mis publicaciones") { work { refreshRoutes() } }
        publicationId = field("ID de mi publicación")
        load = button("Cargar publicación seleccionada") { work { loadPublication() } }
        label("Edición prospectiva de valores predeterminados")
        capacity = field("Capacidad (1–4)", InputType.TYPE_CLASS_NUMBER)
        change = button("Guardar capacidad futura") { updateCapacity() }
        label("Crear publicación experimental · ubicación autorizada requerida")
        origin = field("Origen sintético"); originLat = field("Latitud origen", InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)
        originLng = field("Longitud origen", InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)
        destination = field("Destino sintético"); destinationLat = field("Latitud destino", InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)
        destinationLng = field("Longitud destino", InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)
        pickup = field("Punto de abordaje sintético"); pickupLat = field("Latitud punto", InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)
        pickupLng = field("Longitud punto", InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)
        create = button("Crear publicación no recurrente") { createPublication() }
        label("Programar una salida única (SCHEDULED)")
        serviceDate = field("Fecha AAAA-MM-DD", InputType.TYPE_CLASS_DATETIME).apply { setText(LocalDate.now(zone).plusDays(1).toString()) }
        departure = field("Hora HH:mm", InputType.TYPE_CLASS_DATETIME).apply { setText("10:00") }
        vehicleId = field("ID de vehículo elegible del laboratorio")
        schedule = button("Programar salida única") { scheduleTrip() }
        reservations = button("Consultar viajes y reservas del conductor") { work { loadDriverReservations() } }
        retry = button("Reintentar explícitamente la misma operación") { retrySameOperation() }
        result = label("No conectado. El código y el token permanecen solo en memoria.")
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
        render()
    }

    private fun login() {
        if (busy || client != null) return
        val localCode = code.text.toString(); code.text.clear()
        if (!Regex("[a-f0-9]{32}").matches(localCode)) { result.text = "Código local inválido"; return }
        work {
            val token = withContext(Dispatchers.IO) { openSyntheticSession(localCode) }
            if (token == null) { result.text = "No se pudo abrir sesión sintética"; return@work }
            reads = RecurringReadLabClient(base, token); client = RecurringDriverLabClient(base, token)
            code.visibility = View.GONE; connect.visibility = View.GONE
            result.text = "Sesión de laboratorio abierta en memoria. No es una cuenta de producto."
            refreshRoutes()
        }
    }

    private fun openSyntheticSession(localCode: String): String? {
        val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(10, TimeUnit.SECONDS).build()
        val delegate = JsonObject().apply { addProperty("actor", "actor-a"); addProperty("code", localCode) }
            .toString().toRequestBody("application/json".toMediaType())
        val body = object : RequestBody() {
            override fun contentType() = delegate.contentType()
            override fun contentLength() = delegate.contentLength()
            override fun writeTo(sink: BufferedSink) = delegate.writeTo(sink)
            override fun isOneShot() = true
        }
        val request = Request.Builder().url(BuildConfig.RECURRING_HOST_BASE_URL.toHttpUrl().newBuilder()
            .addPathSegments("lab/session").build())
            .header("Cache-Control", "no-store").post(body).build()
        return http.newCall(request).execute().use { response ->
            if (response.code != 200) return null
            val source = response.body?.source() ?: return null
            if (source.request(16385)) return null
            val json = JsonParser.parseString(source.readByteArray().toString(Charsets.UTF_8)).asJsonObject
            if (json.keySet() != setOf("accessToken", "actor", "expiresInSeconds") || json.get("actor").asString != "actor-a") return null
            val value = json.get("accessToken")
            if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) return null
            value.asString.takeIf { it.length in 1..8192 && it.all { c -> c.code in 33..126 } }
        }
    }

    private suspend fun refreshRoutes() {
        val response = withContext(Dispatchers.IO) { requireNotNull(reads).publications(own = true) }
        routes = (response as? LabRead.Ok)?.value?.items ?: emptyList()
        owner = null
        result.text = if (response is LabRead.Ok) {
            buildString {
                append("Publicaciones propias: ${response.value.total}\n")
                routes.forEach { append("${it.id} · ${it.origin} → ${it.destination} · ${it.status}\n") }
            }
        } else "Lectura no disponible; no se interpreta como lista vacía."
        routes.singleOrNull()?.let { publicationId.setText(it.id) }
    }

    private suspend fun loadPublication() {
        val id = publicationId.text.toString().trim()
        val response = withContext(Dispatchers.IO) { requireNotNull(client).ownPublication(id) }
        owner = (response as? LabRead.Ok)?.value
        owner?.let { capacity.setText(it.capacity.toString()) }
        result.text = owner?.let { "Publicación ${it.id} · versión ${it.version} · ${it.status} · ${it.pickupPointIds.size} punto(s)" }
            ?: "Publicación propia no disponible."
    }

    private fun createPublication() {
        if (!BuildConfig.DRIVER_WRITES_ENABLED) {
            result.text = getString(R.string.lab_driver_writes_blocked)
            return
        }
        val c = client ?: return
        try {
            val draft = DriverPublicationDraft(
                DriverLocation(origin.text.toString().trim(), originLat.number(), originLng.number()),
                DriverLocation(destination.text.toString().trim(), destinationLat.number(), destinationLng.number()),
                recurring = false, days = emptyList(), departureLocalTime = "10:00", capacity = 3,
                priceMinor = 1200, durationMinutes = 60, waitMinutes = 5,
                pickups = listOf(DriverPickup(DriverLocation(pickup.text.toString().trim(), pickupLat.number(), pickupLng.number()), 0))
            )
            begin(c.createPublication(draft))
        } catch (_: Exception) { result.text = "Datos inválidos; revisa los límites y la ubicación autorizada." }
    }

    private fun updateCapacity() {
        if (!BuildConfig.DRIVER_WRITES_ENABLED) {
            result.text = getString(R.string.lab_driver_writes_blocked)
            return
        }
        val c = client ?: return; val selected = owner ?: return
        val value = capacity.text.toString().toIntOrNull() ?: return
        try { begin(c.updatePublication(selected.id, DriverPublicationUpdate(expectedVersion = selected.version, capacity = value))) }
        catch (_: Exception) { result.text = "Edición inválida; no se envió ninguna solicitud." }
    }

    private fun scheduleTrip() {
        if (!BuildConfig.DRIVER_WRITES_ENABLED) {
            result.text = getString(R.string.lab_driver_writes_blocked)
            return
        }
        val c = client ?: return; val selected = owner ?: return
        try {
            val draft = DriverTripSchedule(LocalDate.parse(serviceDate.text.toString()), departure.text.toString().trim(),
                selected.capacity, selected.durationMinutes, selected.waitMinutes, selected.priceMinor,
                vehicleId.text.toString().trim(), selected.pickupPointIds.take(1))
            begin(c.scheduleTrip(selected.id, draft))
        } catch (_: Exception) { result.text = "Salida inválida o sin recurso elegible; no se envió ninguna solicitud." }
    }

    private fun begin(command: DriverCommand) {
        if (busy || pendingCommand != null) return
        pendingCommand = command; pendingReady = null; executePending()
    }

    private fun retrySameOperation() {
        if (!BuildConfig.DRIVER_WRITES_ENABLED) {
            result.text = getString(R.string.lab_driver_writes_blocked)
            return
        }
        if (!busy && pendingCommand != null) executePending()
    }

    private fun executePending() {
        val command = pendingCommand ?: return
        work {
            val c = requireNotNull(client)
            var ready = pendingReady
            if (ready == null) {
                when (val issue = withContext(Dispatchers.IO) { c.issue(command) }) {
                    is DriverIssuance.Ready -> { ready = issue; pendingReady = issue }
                    is DriverIssuance.Rejected -> { result.text = "Emisión rechazada HTTP ${issue.status}: ${issue.code}"; pendingCommand = null; return@work }
                    DriverIssuance.Unknown -> { result.text = "Resultado de emisión incierto. Conserva intención; usa reintento explícito."; return@work }
                }
            }
            when (val saved = withContext(Dispatchers.IO) { c.submit(requireNotNull(ready)) }) {
                is DriverWriteResult.Saved -> {
                    result.text = "Guardado de laboratorio · ${saved.resourceId} · versión ${saved.version} · replay=${saved.replayed}"
                    pendingReady = null; pendingCommand = null
                    if (saved.pickupPointIds.isNotEmpty()) { owner = null; publicationId.setText(saved.resourceId) }
                    refreshRoutes()
                }
                is DriverWriteResult.Rejected -> { result.text = "Operación rechazada HTTP ${saved.status}: ${saved.code}; no se repite automáticamente."; pendingReady = null; pendingCommand = null }
                DriverWriteResult.Unknown -> result.text = "Resultado incierto. No crear una operación nueva; recuperar la misma intención explícitamente."
            }
        }
    }

    private suspend fun loadDriverReservations() {
        val id = publicationId.text.toString().trim(); val day = LocalDate.parse(serviceDate.text.toString())
        val tripPage = withContext(Dispatchers.IO) { requireNotNull(reads).trips(id, day, day) }
        val trips = (tripPage as? LabRead.Ok)?.value?.items ?: run { result.text = "No se pudieron consultar viajes propios."; return }
        val lines = mutableListOf<String>()
        for (trip: LabTrip in trips) {
            val bookings = withContext(Dispatchers.IO) { requireNotNull(client).driverBookings(trip.id) }
            when (bookings) {
                is LabRead.Ok -> {
                    lines += "Viaje ${trip.id}: ${bookings.value.total} reservación(es)"
                    bookings.value.items.forEach { lines += "${it.status} · ${it.seats} asiento(s) · ${it.createdAtUtc}" }
                }
                is LabRead.Denied -> lines += "Viaje ${trip.id}: lectura denegada HTTP ${bookings.status} (${bookings.code})"
                LabRead.Unavailable -> lines += "Viaje ${trip.id}: reservaciones no disponibles"
            }
        }
        result.text = lines.joinToString("\n").ifBlank { "No hay viajes propios para la fecha seleccionada." }
    }

    private fun EditText.number(): Double = text.toString().trim().toDouble()
    private fun render() {
        val enabled = !busy && client != null
        val canWrite = enabled && BuildConfig.DRIVER_WRITES_ENABLED
        refresh.isEnabled = enabled; load.isEnabled = enabled
        create.isEnabled = canWrite; schedule.isEnabled = canWrite && owner != null
        change.isEnabled = canWrite && owner != null
        reservations.isEnabled = enabled
        retry.isEnabled = canWrite && pendingCommand != null
    }
    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true; render()
        lifecycleScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { result.text = "Fallo del laboratorio. No se supone éxito ni se reintenta." }
            finally { busy = false; render() }
        }
    }
    override fun onDestroy() {
        // Tokens and pending credentials are intentionally memory-only for this disposable lab session.
        client = null; reads = null; pendingReady = null; pendingCommand = null; owner = null
        super.onDestroy()
    }
}
