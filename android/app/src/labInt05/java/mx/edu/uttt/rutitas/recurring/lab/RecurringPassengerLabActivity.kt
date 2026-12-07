package mx.edu.uttt.rutitas.recurring.lab

import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.R
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.edu.uttt.rutitas.recurring.booking.BookingCommand
import mx.edu.uttt.rutitas.recurring.booking.BookingIssuance
import mx.edu.uttt.rutitas.recurring.booking.BookingLabClient
import mx.edu.uttt.rutitas.recurring.booking.BookingResult
import mx.edu.uttt.rutitas.recurring.c08.C08Fingerprint
import mx.edu.uttt.rutitas.recurring.read.LabBooking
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
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Synthetic passenger demonstrator. Compiled ONLY in labInt05, shell-protected launch.
 * No product account, persistent credentials, automatic retries or local seat mutations.
 * Closing the process loses recovery state; use only against a disposable host.
 */
class RecurringPassengerLabActivity : ComponentActivity() {
    private val base = BuildConfig.RECURRING_BASE_URL.toHttpUrl()
    private val zone = ZoneId.of("America/Mexico_City")
    private lateinit var code: EditText
    private lateinit var date: EditText
    private lateinit var connect: Button
    private lateinit var refresh: Button
    private lateinit var reserve: Button
    private lateinit var cancel: Button
    private lateinit var recover: Button
    private lateinit var replay: Button
    private lateinit var details: TextView
    private lateinit var message: TextView
    private var reads: RecurringReadLabClient? = null
    private var writes: BookingLabClient? = null
    private var serviceDate: LocalDate? = null
    private var snapshot: Snapshot? = null
    private var pending: Pending? = null
    private var last: Pending? = null
    private var busy = false
    private data class Snapshot(val publication: LabPublication, val trip: LabTrip, val bookings: List<LabBooking>)
    private class Pending(val command: BookingCommand, var ready: BookingIssuance.Ready? = null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (packageName != "mx.edu.uttt.rutitas.int05") { finish(); return }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE) }
        val pad = (18 * resources.displayMetrics.density).toInt()
        root.setPadding(pad, pad, pad, pad)
        if (android.os.Build.VERSION.SDK_INT >= 30) root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            v.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom); insets
        }
        fun text(value: String, size: Float) = TextView(this).apply { text = value; textSize = size; setTextColor(Color.rgb(24, 42, 65)); setPadding(0, 6, 0, 6); root.addView(this) }
        fun button(label: String, action: () -> Unit) = Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() }; root.addView(this) }
        text("Rutitas | Reservaciones LAB", 23f)
        text("Pasajero sintético actor-b · Sin cuentas reales ni producción", 14f)
        button("Abrir laboratorio de conductor") {
            startActivity(Intent(this, mx.edu.uttt.rutitas.recurring.driver.RecurringDriverLabActivity::class.java))
        }
        date = EditText(this).apply {
            hint = "Fecha del viaje AAAA-MM-DD"; setSingleLine(true); setText(LocalDate.now(zone).plusDays(1).toString()); isSaveEnabled = false; root.addView(this)
        }
        code = EditText(this).apply {
            hint = "Código local de 32 caracteres"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true); isSaveEnabled = false; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO; root.addView(this)
        }
        connect = button("Conectar sesión de laboratorio") { login() }
        details = text("Sin datos del servidor", 16f)
        refresh = button("Actualizar desde Backend") { work { refreshData() } }
        reserve = button("Reservar 1 asiento") { startReserve() }
        cancel = button("Cancelar mi reservación") { startCancel() }
        recover = button("Recuperar misma operación pendiente") { work { executePending() } }
        replay = button("Repetir última operación confirmada") {
            pending = last; snapshot = null; work { executePending() }
        }
        message = text(getString(R.string.lab_passenger_host_message,
            BuildConfig.RECURRING_HOST_BASE_URL.toHttpUrl().port), 14f)
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (busy || pending != null) Toast.makeText(this@RecurringPassengerLabActivity,
                    "Operación pendiente: conserva esta sesión", Toast.LENGTH_SHORT).show()
                else finish()
            }
        })
        render()
    }

    private fun login() {
        if (busy || reads != null || pending != null) return
        val localCode = code.text.toString(); code.text.clear()
        val day = try { LocalDate.parse(date.text.toString()) } catch (_: Exception) { message.text = "Fecha inválida"; return }
        if (!Regex("[a-f0-9]{32}").matches(localCode)) { message.text = "Código de laboratorio inválido"; return }
        work {
            val token = withContext(Dispatchers.IO) { session(localCode) }
            if (token == null) { message.text = "No se pudo abrir la sesión sintética"; return@work }
            reads = RecurringReadLabClient(base, token); writes = BookingLabClient(base, token); serviceDate = day
            code.visibility = View.GONE; date.isEnabled = false; connect.visibility = View.GONE
            refreshData()
        }
    }

    private fun session(localCode: String): String? {
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(10, TimeUnit.SECONDS).build()
        val delegate = JsonObject().apply { addProperty("actor", "actor-b"); addProperty("code", localCode) }
            .toString().toRequestBody("application/json".toMediaType())
        val body = object : RequestBody() {
            override fun contentType() = delegate.contentType()
            override fun contentLength() = delegate.contentLength()
            override fun writeTo(sink: BufferedSink) = delegate.writeTo(sink)
            override fun isOneShot() = true
        }
        val req = Request.Builder().url(BuildConfig.RECURRING_HOST_BASE_URL.toHttpUrl().newBuilder()
            .addPathSegments("lab/session").build()).header("Cache-Control", "no-store").post(body).build()
        return client.newCall(req).execute().use { response ->
            if (response.code != 200) return null
            val source = response.body?.source() ?: return null
            if (source.request(16385)) return null
            val raw = source.readByteArray()
            C08Fingerprint.canonical("UPDATE_TRIP", "response-validation", raw)
            val obj = JsonParser.parseString(raw.toString(Charsets.UTF_8)).asJsonObject
            if (obj.keySet() != setOf("accessToken", "actor", "expiresInSeconds") || obj.get("actor").asString != "actor-b") return null
            val token = obj.get("accessToken"); if (!token.isJsonPrimitive || !token.asJsonPrimitive.isString) return null
            token.asString.takeIf { it.length in 1..8192 && it.all { c -> c.code in 33..126 } }
        }
    }

    private suspend fun refreshData() {
        val r = requireNotNull(reads); val day = requireNotNull(serviceDate)
        snapshot = null
        val value = withContext(Dispatchers.IO) {
            val publications = (r.publications() as? LabRead.Ok)?.value ?: return@withContext null
            if (publications.total != 1) return@withContext null
            val p = publications.items.single()
            val trips = (r.trips(p.id, day, day) as? LabRead.Ok)?.value ?: return@withContext null
            if (trips.total != 1) return@withContext null
            val t = (r.tripDetail(trips.items.single().id) as? LabRead.Ok)?.value ?: return@withContext null
            val bookings = (r.myBookings() as? LabRead.Ok)?.value ?: return@withContext null
            if (bookings.totalPages > 1 || bookings.items.any { it.tripId != t.id } || bookings.items.count { it.status == "CONFIRMED" } > 1) return@withContext null
            Snapshot(p, t, bookings.items)
        }
        snapshot = value
        message.text = if (value == null) "Consulta no disponible o fixture distinto. No se habilitarán nuevas escrituras." else "Datos recuperados del servidor."
    }

    private fun startReserve() {
        val s = snapshot ?: return
        if (busy || pending != null || !s.trip.bookingEnabled || s.trip.availableSeats < 1 || s.bookings.any { it.status == "CONFIRMED" }) return
        val point = s.trip.pickupPoints.singleOrNull() ?: return
        pending = Pending(BookingCommand.create(UUID.randomUUID(), s.trip.id, 1, point.id, s.trip.conditionsVersion))
        snapshot = null; work { executePending() }
    }
    private fun startCancel() {
        if (busy || pending != null) return
        val booking = snapshot?.bookings?.singleOrNull { it.status == "CONFIRMED" } ?: return
        pending = Pending(BookingCommand.cancel(UUID.randomUUID(), booking.id))
        snapshot = null; work { executePending() }
    }
    private suspend fun executePending() {
        val p = pending ?: return; val client = requireNotNull(writes)
        snapshot = null
        if (p.ready == null) {
            when (val issue = withContext(Dispatchers.IO) { client.issue(p.command) }) {
                is BookingIssuance.Ready -> p.ready = issue
                is BookingIssuance.Rejected -> { message.text = "Emisión HTTP ${issue.status}: ${issue.code}. Se conserva la intención."; return }
                BookingIssuance.Unknown -> { message.text = "Emisión incierta. Recupera la misma intención explícitamente."; return }
            }
        }
        when (val result = withContext(Dispatchers.IO) { client.submit(requireNotNull(p.ready)) }) {
            is BookingResult.Confirmed -> {
                last = p; pending = null; refreshData()
                message.text = "HTTP 201 · Reserva confirmada · replay=${result.replayed}\n" + message.text
            }
            is BookingResult.Cancelled -> {
                last = p; pending = null; refreshData()
                message.text = "HTTP 204 · Cancelación confirmada · replay=${result.replayed}\n" + message.text
            }
            is BookingResult.HttpFailure -> message.text = "HTTP ${result.status}: ${result.code}. No se genera otra intención."
            BookingResult.Unknown -> message.text = "Resultado incierto. Recupera exactamente la misma operación."
        }
    }
    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true; message.text = "Consultando Backend…"; render()
        lifecycleScope.launch {
            try { block() } catch (e: CancellationException) { throw e }
            catch (_: Exception) { snapshot = null; message.text = "Error de laboratorio. No se supone éxito ni se genera otra intención." }
            finally { busy = false; render() }
        }
    }
    private fun render() {
        val s = snapshot
        details.text = if (s == null) "Sin lectura vigente del servidor" else buildString {
            append("${s.publication.origin} → ${s.publication.destination}\n")
            append("Salida: ${s.trip.departure.atZone(zone).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))}\n")
            append("Disponibles: ${s.trip.availableSeats}/${s.trip.capacity}\n")
            append("Precio por asiento: ${money(s.trip.priceMinor)} MXN\n")
            append("Punto: ${s.trip.pickupPoints.joinToString { it.name }}\n")
            append("Versión de condiciones: ${s.trip.conditionsVersion}\n")
            append("Mis reservaciones: ${s.bookings.size}\n")
            s.bookings.forEach { append("${it.status} · ${it.seats} asiento(s) · ${money(it.totalMinor)} MXN\n") }
        }
        connect.isEnabled = !busy && reads == null
        code.isEnabled = !busy && reads == null
        date.isEnabled = !busy && reads == null
        refresh.isEnabled = !busy && reads != null
        reserve.isEnabled = !busy && pending == null && s != null && s.trip.bookingEnabled && s.trip.availableSeats >= 1 && s.trip.pickupPoints.size == 1 && s.bookings.none { it.status == "CONFIRMED" }
        cancel.isEnabled = !busy && pending == null && s?.bookings?.count { it.status == "CONFIRMED" } == 1
        recover.isEnabled = !busy && pending != null
        replay.isEnabled = !busy && pending == null && last?.ready != null
    }
    private fun money(minor: Int) = String.format(Locale.US, "%d.%02d", minor / 100, minor % 100)
}
