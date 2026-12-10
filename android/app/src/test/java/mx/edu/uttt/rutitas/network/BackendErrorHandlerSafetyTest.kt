package mx.edu.uttt.rutitas.network

import com.google.gson.JsonSyntaxException
import com.google.gson.stream.MalformedJsonException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.MalformedInputException

/** ANDROID-071.19: ningun texto tecnico llega a la interfaz. */
class BackendErrorHandlerSafetyTest {

    private val leaks = listOf("http", "://", "10.0.2.2", "127.0.0.1", "localhost", ":8080", "Bearer", "Exception", "Failed")

    private fun assertSafe(message: String) {
        leaks.forEach { assertFalse("Fuga '$it' en: $message", message.contains(it, ignoreCase = true)) }
    }

    private fun http(code: Int, body: String = "", retryAfter: String? = null): HttpException {
        val raw = okhttp3.Response.Builder()
            .request(okhttp3.Request.Builder().url("https://example.invalid/api/v1/x").build())
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(code)
            .message("x")
            .apply { retryAfter?.let { header("Retry-After", it) } }
            .build()
        return HttpException(Response.error<Any>(body.toResponseBody("application/json".toMediaType()), raw))
    }

    @Test fun offlineUsesAuthorizedTextWithoutHostOrPort() {
        listOf(
            ConnectException("Failed to connect to /10.0.2.2:8080"),
            UnknownHostException("Unable to resolve host \"api.example.invalid\""),
            IOException("unexpected end of stream on http://127.0.0.1:8080/...")
        ).forEach {
            val info = BackendErrorHandler.from(it)
            assertEquals(BackendErrorHandler.OFFLINE, info.message)
            assertTrue(info.isNetworkError)
            assertFalse(info.requiresLogin)
            assertSafe(info.message)
        }
        assertEquals(
            "No pudimos conectarnos. Revisa tu conexión a internet e inténtalo nuevamente.",
            BackendErrorHandler.OFFLINE
        )
    }

    @Test fun timeoutIsDistinctFromOffline() {
        val info = BackendErrorHandler.from(SocketTimeoutException("timeout to 10.0.2.2:8080"))
        assertEquals(BackendErrorHandler.TIMEOUT, info.message)
        assertTrue(info.isNetworkError)
    }

    @Test fun malformedOrUndecodableResponsesAreInvalidResponse() {
        listOf(
            JsonSyntaxException("Expected BEGIN_OBJECT at line 1 column 2 path \$"),
            MalformedJsonException("Unterminated object at line 1"),
            EOFException("End of input"),
            MalformedInputException(1)
        ).forEach {
            val info = BackendErrorHandler.from(it)
            assertEquals(BackendErrorHandler.INVALID_RESPONSE, info.message)
            assertFalse(info.isNetworkError)
        }
    }

    @Test fun sessionChangeHasItsOwnMessage() {
        val info = BackendErrorHandler.from(BackendSessionChangedException("La sesion cambio antes del envio."))
        assertEquals(BackendErrorHandler.SESSION_CHANGED, info.message)
    }

    @Test fun foreignExceptionMessagesNeverReachTheUi() {
        listOf(
            IllegalStateException("Expected a string but was BEGIN_OBJECT at http://10.0.2.2:8080"),
            IllegalArgumentException("baseUrl must end in /: http://10.0.2.2"),
            RuntimeException("Bearer abc.def.ghi")
        ).forEach {
            assertEquals(BackendErrorHandler.UNEXPECTED, BackendErrorHandler.from(it).message)
        }
    }

    @Test fun ownValidationMessagesAreShown() {
        assertEquals(
            "Identificador de viaje invalido.",
            BackendErrorHandler.from(BackendClientArgumentException("Identificador de viaje invalido.")).message
        )
        assertEquals(
            "Se requiere una sesion Backend vigente.",
            BackendErrorHandler.from(BackendClientStateException("Se requiere una sesion Backend vigente.")).message
        )
    }

    @Test fun statusCodesFromReadsAndRetrofitMapToTheSameMessages() {
        listOf(401, 403, 404, 409, 429, 500, 502, 503).forEach { code ->
            val fromRead = BackendErrorHandler.from(BackendHttpStatusException(code, "reservaciones propias"))
            val fromRetrofit = BackendErrorHandler.from(http(code))
            assertEquals(fromRead.message, fromRetrofit.message)
            assertEquals(code, fromRead.statusCode)
            assertEquals(code == 401, fromRead.requiresLogin)
            assertSafe(fromRead.message)
            assertFalse(fromRead.message.contains("$code"))
        }
        assertTrue(BackendErrorHandler.messageFor(401) != BackendErrorHandler.messageFor(403))
        assertTrue(BackendErrorHandler.messageFor(500) != BackendErrorHandler.messageFor(503))
    }

    @Test fun retryAfterIsReportedForReadsAndRetrofit() {
        val read = BackendErrorHandler.from(BackendHttpStatusException(429, "viajes", retryAfterSeconds = 30))
        val retrofit = BackendErrorHandler.from(http(429, retryAfter = "30"))
        assertEquals(30L, read.retryAfterSeconds)
        assertEquals(30L, retrofit.retryAfterSeconds)
        assertEquals(read.message, retrofit.message)
        assertTrue(read.message.contains("30 segundos"))
    }

    @Test fun validationMessageIsShownOnlyWhenItIsAPlainSentence() {
        assertEquals(
            "Nombre obligatorio",
            BackendErrorHandler.from(http(400, """{"errors":{"displayName":["Nombre obligatorio"]}}""")).message
        )
        listOf(
            """{"errors":{"x":["Ver http://10.0.2.2:8080/debug"]}}""",
            """{"errors":{"x":["<script>alert(1)</script>"]}}""",
            """{"errors":{"x":["${"a".repeat(300)}"]}}""",
            """{"detail":"System.NullReferenceException at Rutitas.Api"}""",
            "not json"
        ).forEach {
            assertEquals(BackendErrorHandler.messageFor(400), BackendErrorHandler.from(http(400, it)).message)
        }
    }
}
