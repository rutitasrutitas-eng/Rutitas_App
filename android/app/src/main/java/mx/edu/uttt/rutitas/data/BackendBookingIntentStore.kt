package mx.edu.uttt.rutitas.data

import android.content.Context
import mx.edu.uttt.rutitas.network.BackendBookingIntentValidator
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Custodia aislada de una intencion de reserva sin resolver.
 *
 * No envia HTTP, no administra JWT y no modifica Room.
 * Nunca elimina automaticamente una operacion incierta.
 */
data class PendingBackendBookingIntent(
    val accountId: String,
    val environment: String,
    val intentId: String,
    val operation: String,
    val resourceId: String,
    val fingerprint: String,
    val bodyJson: String?,
    val idempotencyKey: String?,
    val state: String
)

@Singleton
class BackendBookingIntentStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(
        "rutitas_backend_booking_intents_v1",
        Context.MODE_PRIVATE
    )

    private val keyAlias = "rutitas_booking_intent_aes_v1"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
        }

        val existing = store.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )

        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or
                    KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(
                    KeyProperties.ENCRYPTION_PADDING_NONE
                )
                .setKeySize(256)
                .build()
        )

        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(value: String): ByteArray =
        Base64.decode(value, Base64.NO_WRAP)

    private fun persist(intent: PendingBackendBookingIntent) {
        val json = JSONObject().apply {
            put("accountId", intent.accountId)
            put("environment", intent.environment)
            put("intentId", intent.intentId)
            put("operation", intent.operation)
            put("resourceId", intent.resourceId)
            put("fingerprint", intent.fingerprint)
            put("bodyJson", intent.bodyJson ?: JSONObject.NULL)
            put("idempotencyKey", intent.idempotencyKey ?: JSONObject.NULL)
            put("state", intent.state)
        }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())

        val encrypted = cipher.doFinal(
            json.toString().toByteArray(Charsets.UTF_8)
        )

        check(
            prefs.edit()
                .putString("iv", encode(cipher.iv))
                .putString("encrypted", encode(encrypted))
                .commit()
        ) {
            "No fue posible persistir la intencion."
        }
    }

    /**
     * El llamador debe aportar la identidad autenticada y verificada.
     * Si la lectura falla, se bloquea la recuperacion: no se borra.
     */
    @Synchronized
    fun loadForAccount(
        accountId: String,
        environment: String
    ): PendingBackendBookingIntent? {
        require(accountId.isNotBlank())
        require(environment.isNotBlank())

        val encrypted = prefs.getString("encrypted", null)
            ?: run {
                check(!prefs.contains("iv")) {
                    "Almacen incompleto: requiere reconciliacion."
                }
                return null
            }

        val iv = prefs.getString("iv", null)
            ?: error("Almacen incompleto: requiere reconciliacion.")

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(128, decode(iv))
        )

        val json = JSONObject(
            String(
                cipher.doFinal(decode(encrypted)),
                Charsets.UTF_8
            )
        )

        val intent = PendingBackendBookingIntent(
            accountId = json.getString("accountId"),
            environment = json.getString("environment"),
            intentId = json.getString("intentId"),
            operation = json.getString("operation"),
            resourceId = json.getString("resourceId"),
            fingerprint = json.getString("fingerprint"),
            bodyJson = if (json.isNull("bodyJson")) null
                       else json.getString("bodyJson"),
            idempotencyKey = if (json.isNull("idempotencyKey")) null
                             else json.getString("idempotencyKey"),
            state = json.getString("state")
        )

        check(
            intent.accountId == accountId &&
                intent.environment == environment
        ) {
            "Existe una intencion de otra cuenta o entorno."
        }

        check(intent.operation == "CREATE_BOOKING") {
            "Operacion pendiente no admitida."
        }

        BackendBookingIntentValidator.validate(
            tripId = intent.resourceId,
            bodyJson = requireNotNull(intent.bodyJson),
            expectedFingerprint = intent.fingerprint
        )
        return intent
    }

    @Synchronized
    fun prepare(
        accountId: String,
        environment: String,
        resourceId: String,
        fingerprint: String,
        bodyJson: String
    ): PendingBackendBookingIntent {
        require(accountId.isNotBlank())
        require(environment.isNotBlank())
        require(resourceId.matches(Regex("[A-Za-z0-9_-]{1,64}")))
        require(fingerprint.matches(Regex("[a-f0-9]{64}")))
        require(bodyJson.isNotBlank())

        BackendBookingIntentValidator.validate(
            tripId = resourceId,
            bodyJson = bodyJson,
            expectedFingerprint = fingerprint
        )
        check(
            !prefs.contains("encrypted") && !prefs.contains("iv")
        ) {
            "Existe una intencion pendiente. Resolver antes de crear otra."
        }

        return PendingBackendBookingIntent(
            accountId = accountId,
            environment = environment,
            intentId = UUID.randomUUID().toString(),
            operation = "CREATE_BOOKING",
            resourceId = resourceId,
            fingerprint = fingerprint,
            bodyJson = bodyJson,
            idempotencyKey = null,
            state = "PREPARED"
        ).also(::persist)
    }

    @Synchronized
    fun attachIssuedKey(
        accountId: String,
        environment: String,
        intentId: String,
        key: String
    ) {
        require(key.matches(Regex("[A-Za-z0-9._~-]{32,2048}")))

        val current = requireNotNull(
            loadForAccount(accountId, environment)
        )

        check(current.intentId == intentId)
        check(current.state == "PREPARED")
        check(current.idempotencyKey == null)

        persist(
            current.copy(
                idempotencyKey = key,
                state = "CREDENTIALED"
            )
        )
    }

    /**
     * Registrar incertidumbre ANTES de enviar la mutacion HTTP.
     * No se habilita reemision automatica de credenciales.
     */
    @Synchronized
    fun markSubmissionUncertain(
        accountId: String,
        environment: String,
        intentId: String
    ) {
        val current = requireNotNull(
            loadForAccount(accountId, environment)
        )

        check(current.intentId == intentId)
        check(current.state == "CREDENTIALED")
        check(!current.idempotencyKey.isNullOrBlank())

        persist(current.copy(state = "SUBMISSION_UNKNOWN"))
    }
}