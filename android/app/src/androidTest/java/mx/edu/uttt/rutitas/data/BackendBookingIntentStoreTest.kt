package mx.edu.uttt.rutitas.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import mx.edu.uttt.rutitas.network.BackendBookingFingerprint
import mx.edu.uttt.rutitas.network.CreateBackendBookingRequestDto
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackendBookingIntentStoreTest {

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val prefsName = "rutitas_backend_booking_intents_v1"

    private fun store() = BackendBookingIntentStore(context)

    private fun clearTestStorage() {
        check(
            context.getSharedPreferences(
                prefsName,
                android.content.Context.MODE_PRIVATE
            ).edit().clear().commit()
        )
    }

    @Before
    fun setup() = clearTestStorage()

    @After
    fun teardown() = clearTestStorage()

    private fun prepare(): PendingBackendBookingIntent {
        val request = CreateBackendBookingRequestDto(
            seats = 1,
            pickupPointId = "pickup-1",
            acceptedConditionsVersion = 4L
        )

        return store().prepare(
            accountId = "test-user-1",
            environment = "testing",
            resourceId = "trip-1",
            fingerprint = BackendBookingFingerprint.createBooking(
                "trip-1",
                request
            ),
            bodyJson = """{"seats":1,"pickupPointId":"pickup-1","acceptedConditionsVersion":4}"""
        )
    }

    @Test
    fun intentSurvivesStoreRecreation() {
        val pending = prepare()

        val restored = store().loadForAccount(
            "test-user-1",
            "testing"
        )

        assertEquals(pending.intentId, restored?.intentId)
        assertEquals("PREPARED", restored?.state)
        assertEquals(pending.bodyJson, restored?.bodyJson)
    }

    @Test
    fun preventsReplacingPendingIntent() {
        prepare()

        assertThrows(IllegalStateException::class.java) {
            prepare()
        }
    }

    @Test
    fun rejectsDifferentAccount() {
        prepare()

        assertThrows(IllegalStateException::class.java) {
            store().loadForAccount(
                "test-user-2",
                "testing"
            )
        }
    }

    @Test
    fun credentialAndUncertainStateSurviveRecreation() {
        val pending = prepare()

        store().attachIssuedKey(
            accountId = "test-user-1",
            environment = "testing",
            intentId = pending.intentId,
            key = "a".repeat(32)
        )

        store().markSubmissionUncertain(
            accountId = "test-user-1",
            environment = "testing",
            intentId = pending.intentId
        )

        val restored = store().loadForAccount(
            "test-user-1",
            "testing"
        )

        assertEquals("SUBMISSION_UNKNOWN", restored?.state)
        assertEquals("a".repeat(32), restored?.idempotencyKey)
    }
}