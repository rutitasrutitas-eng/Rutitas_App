package mx.edu.uttt.rutitas.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import android.content.ContextWrapper
import mx.edu.uttt.rutitas.network.BackendBookingFingerprint
import mx.edu.uttt.rutitas.network.CreateBackendBookingRequestDto
import mx.edu.uttt.rutitas.recurring.c08.C08Intent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackendBookingIntentStoreTest {

    private val targetContext
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Keep this suite away from any existing lab/app intent in the emulator. */
    private val context: Context
        get() = object : ContextWrapper(targetContext) {
            override fun getSharedPreferences(name: String, mode: Int) =
                targetContext.getSharedPreferences("android0631_test_$name", mode)
        }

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
    fun rejectsDifferentEnvironmentWithoutErasingIntent() {
        prepare()

        assertThrows(IllegalStateException::class.java) {
            store().loadForAccount("test-user-1", "production")
        }
        assertNotNull(store().loadForAccount("test-user-1", "testing"))
    }

    @Test
    fun persistedPreferencesContainOnlyEncryptedPayloadAndIv() {
        prepare()
        val values = context.getSharedPreferences(prefsName, android.content.Context.MODE_PRIVATE)
            .all

        assertEquals(setOf("encrypted", "iv"), values.keys)
        val persisted = values.values.joinToString(" ")
        assertFalse(persisted.contains("test-user-1"))
        assertFalse(persisted.contains("trip-1"))
        assertFalse(persisted.contains("pickup-1"))
        assertFalse(persisted.contains("acceptedConditionsVersion"))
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

    @Test
    fun c08IntentUsesSameEncryptedStoreAndPreservesUncertainStates() {
        val body = """{"defaultCapacity":3,"recurring":true}"""
        val intent = C08Intent.prepare(
            id = UUID.fromString("a20ed84a-d8c0-4ca6-8c55-71d5987cf40f"),
            operation = "CREATE_PUBLICATION",
            resourceId = null,
            body = body.toByteArray(Charsets.UTF_8)
        )

        val pending = store().prepareC08(
            accountId = "test-user-1",
            environment = "labInt05",
            intent = intent,
            bodyJson = body
        )

        assertEquals("C08_0.3", pending.protocol)
        assertEquals(null, pending.resourceId)
        assertNull(pending.idempotencyKey)
        assertEquals("PREPARED", pending.state)
        assertEquals(
            setOf("encrypted", "iv"),
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).all.keys
        )

        store().markC08IssuanceUncertain(
            accountId = "test-user-1",
            environment = "labInt05",
            intentId = pending.intentId
        )
        val uncertain = store().loadForAccount("test-user-1", "labInt05")
        assertEquals("ISSUANCE_UNKNOWN", uncertain?.state)
        assertNull(uncertain?.idempotencyKey)

        store().attachIssuedKey(
            accountId = "test-user-1",
            environment = "labInt05",
            intentId = pending.intentId,
            key = "b".repeat(32),
            admissionExpiresAtUtc = "2026-12-07T00:00:00Z"
        )
        store().markSubmissionUncertain(
            accountId = "test-user-1",
            environment = "labInt05",
            intentId = pending.intentId
        )

        val restored = store().loadForAccount("test-user-1", "labInt05")
        assertEquals(pending.intentId, restored?.intentId)
        assertEquals(intent.fingerprint, restored?.fingerprint)
        assertEquals("SUBMISSION_UNKNOWN", restored?.state)
        assertEquals("b".repeat(32), restored?.idempotencyKey)
        assertEquals("2026-12-07T00:00:00Z", restored?.admissionExpiresAtUtc)
        assertThrows(IllegalStateException::class.java) {
            store().loadForAccount("test-user-2", "labInt05")
        }
        assertThrows(IllegalStateException::class.java) {
            store().loadForAccount("test-user-1", "production")
        }
    }

    @Test
    fun expiredUncertainC08IntentRetainsOriginalBindingAndBlocksFreshIntent() {
        val body = """{"defaultCapacity":3,"recurring":true}"""
        val original = C08Intent.prepare(
            UUID.fromString("a20ed84a-d8c0-4ca6-8c55-71d5987cf40f"),
            "CREATE_PUBLICATION",
            null,
            body.toByteArray(Charsets.UTF_8)
        )
        val pending = store().prepareC08("test-user-1", "labInt05", original, body)
        store().attachIssuedKey(
            "test-user-1", "labInt05", pending.intentId, "c".repeat(32),
            admissionExpiresAtUtc = "2020-01-01T00:00:00Z"
        )
        store().markSubmissionUncertain("test-user-1", "labInt05", pending.intentId)

        val restored = requireNotNull(store().loadForAccount("test-user-1", "labInt05"))
        assertEquals(pending.intentId, restored.intentId)
        assertEquals("c".repeat(32), restored.idempotencyKey)
        assertEquals(original.fingerprint, restored.fingerprint)
        assertEquals("2020-01-01T00:00:00Z", restored.admissionExpiresAtUtc)
        assertEquals("SUBMISSION_UNKNOWN", restored.state)

        val fresh = C08Intent.prepare(
            UUID.fromString("a20ed84a-d8c0-4ca6-8c55-71d5987cf041"),
            "CREATE_PUBLICATION",
            null,
            body.toByteArray(Charsets.UTF_8)
        )
        assertThrows(IllegalStateException::class.java) {
            store().prepareC08("test-user-1", "labInt05", fresh, body)
        }
        val stillPending = requireNotNull(store().loadForAccount("test-user-1", "labInt05"))
        assertEquals(pending.intentId, stillPending.intentId)
        assertEquals("c".repeat(32), stillPending.idempotencyKey)
    }
}
