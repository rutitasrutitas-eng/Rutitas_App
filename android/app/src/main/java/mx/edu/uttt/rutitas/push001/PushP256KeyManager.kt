package mx.edu.uttt.rutitas.push001

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.UnrecoverableKeyException
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.UUID

private const val ANDROID_KEYSTORE = "AndroidKeyStore"
private const val PUSH_KEY_ALIAS_PREFIX = "rutitas_push001_p256_"
private const val PUSH_KEY_PREFS_NAME = "rutitas_push001"
private const val INSTALLATION_ID_KEY = "installation_id"
private const val PROVISIONED_PREFIX = "provisioned:"
private const val MAX_INSTALLATION_ID_LENGTH = 64
private const val P256_CURVE = "secp256r1"
private const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
private val KEY_OPERATION_LOCK = Any()

internal fun pushP256AliasFor(installationId: String): String {
    require(installationId.isNotBlank()) {
        "installationId must not be blank"
    }
    require(installationId.length <= MAX_INSTALLATION_ID_LENGTH) {
        "installationId is too long"
    }
    require(
        installationId.all {
            it in 'a'..'z' ||
                it in 'A'..'Z' ||
                it in '0'..'9' ||
                it == '-' ||
                it == '_' ||
                it == '.'
        }
    ) {
        "installationId contains unsupported characters"
    }
    return PUSH_KEY_ALIAS_PREFIX + installationId
}

enum class PushKeyStatus {
    CREATED,
    REUSED,
    RECREATED_AFTER_LOSS
}

class PushKeyInfo internal constructor(
    val installationId: String,
    val alias: String,
    publicKeySpkiDer: ByteArray
) {
    private val spki = publicKeySpkiDer.copyOf()
    val publicKeySha256Hex: String = sha256Hex(spki)

    fun publicKeySpkiDer(): ByteArray = spki.copyOf()
}

class PushKeyProvision internal constructor(
    val key: PushKeyInfo,
    val status: PushKeyStatus
)

class PushEcdsaSignature internal constructor(
    private val der: ByteArray
) {
    fun toByteArray(): ByteArray = der.copyOf()
}

sealed class PushKeyException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause) {
    class RecoveryRequired(
        val alias: String
    ) : PushKeyException("Explicit P-256 key recovery is required for $alias")

    class KeyLost(
        val alias: String,
        cause: Throwable? = null
    ) : PushKeyException("P-256 key is not available for $alias", cause)

    class Integrity(
        val alias: String,
        detail: String
    ) : PushKeyException("Keystore entry for $alias is not a valid P-256 key: $detail")

    class Storage(
        message: String,
        cause: Throwable? = null
    ) : PushKeyException(message, cause)
}

class PushP256KeyManager(
    context: Context,
    installationIdOverride: String? = null
) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PUSH_KEY_PREFS_NAME,
        Context.MODE_PRIVATE
    )

    val installationId: String = installationIdOverride ?: getOrCreateInstallationId()
    val alias: String = pushP256AliasFor(installationId)

    fun ensureKey(): PushKeyProvision = synchronized(KEY_OPERATION_LOCK) {
        val marker = markerKey(alias)
        val provisioned = prefs.getBoolean(marker, false)

        val existing = try {
            loadEntry()
        } catch (e: PushKeyException.KeyLost) {
            throw PushKeyException.RecoveryRequired(alias)
        } catch (e: PushKeyException.Integrity) {
            throw PushKeyException.RecoveryRequired(alias)
        }

        if (existing != null) {
            if (!provisioned) markProvisioned(marker)
            return@synchronized PushKeyProvision(
                key = info(existing),
                status = PushKeyStatus.REUSED
            )
        }

        if (provisioned) throw PushKeyException.RecoveryRequired(alias)

        val created = generateKey()
        markProvisioned(marker)
        PushKeyProvision(
            key = info(created),
            status = PushKeyStatus.CREATED
        )
    }

    fun recoverKey(): PushKeyProvision = synchronized(KEY_OPERATION_LOCK) {
        val marker = markerKey(alias)
        val provisioned = prefs.getBoolean(marker, false)
        val hadAlias = aliasExists()

        val existing = try {
            loadEntry()
        } catch (e: PushKeyException.KeyLost) {
            null
        } catch (e: PushKeyException.Integrity) {
            null
        }

        if (existing != null) {
            if (!provisioned) markProvisioned(marker)
            return@synchronized PushKeyProvision(
                key = info(existing),
                status = PushKeyStatus.REUSED
            )
        }

        deleteAliasIfPresent()

        val created = generateKey()
        markProvisioned(marker)
        PushKeyProvision(
            key = info(created),
            status = if (provisioned || hadAlias) {
                PushKeyStatus.RECREATED_AFTER_LOSS
            } else {
                PushKeyStatus.CREATED
            }
        )
    }

    fun currentKey(): PushKeyInfo? = synchronized(KEY_OPERATION_LOCK) {
        val existing = loadEntry() ?: return@synchronized null
        info(existing)
    }

    fun sign(payload: ByteArray): PushEcdsaSignature = synchronized(KEY_OPERATION_LOCK) {
        val existing = loadEntry() ?: throw PushKeyException.KeyLost(alias)

        try {
            val signer = Signature.getInstance(SIGNATURE_ALGORITHM)
            signer.initSign(existing.privateKey)
            signer.update(payload)
            val der = signer.sign()
            requireDer(der)
            PushEcdsaSignature(der)
        } catch (e: KeyPermanentlyInvalidatedException) {
            throw PushKeyException.KeyLost(alias, e)
        } catch (e: GeneralSecurityException) {
            throw PushKeyException.Storage("P-256 signing failed for $alias", e)
        }
    }

    private fun getOrCreateInstallationId(): String = synchronized(KEY_OPERATION_LOCK) {
        prefs.getString(INSTALLATION_ID_KEY, null) ?: UUID.randomUUID().toString().also { generated ->
            if (!prefs.edit().putString(INSTALLATION_ID_KEY, generated).commit()) {
                throw PushKeyException.Storage("Could not persist installationId")
            }
        }
    }

    private fun markerKey(alias: String): String = PROVISIONED_PREFIX + alias

    private fun markProvisioned(marker: String) {
        if (!prefs.edit().putBoolean(marker, true).commit()) {
            throw PushKeyException.Storage("Could not persist P-256 key provisioning state")
        }
    }

    private fun keyStore(): KeyStore = try {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    } catch (e: GeneralSecurityException) {
        throw PushKeyException.Storage("Could not open AndroidKeyStore", e)
    } catch (e: IOException) {
        throw PushKeyException.Storage("Could not load AndroidKeyStore", e)
    }

    private fun loadEntry(): KeyStore.PrivateKeyEntry? {
        val entry = try {
            keyStore().getEntry(alias, null)
        } catch (e: UnrecoverableKeyException) {
            throw PushKeyException.KeyLost(alias, e)
        } catch (e: GeneralSecurityException) {
            throw PushKeyException.Storage("Could not read P-256 key for $alias", e)
        }

        if (entry == null) return null
        if (entry !is KeyStore.PrivateKeyEntry) {
            throw PushKeyException.Integrity(alias, "entry is not a private key")
        }

        validate(entry)
        return entry
    }

    private fun validate(entry: KeyStore.PrivateKeyEntry) {
        if (entry.privateKey.algorithm != KeyProperties.KEY_ALGORITHM_EC) {
            throw PushKeyException.Integrity(alias, "private key algorithm is not EC")
        }

        val publicKey = entry.certificate.publicKey as? ECPublicKey
            ?: throw PushKeyException.Integrity(alias, "public key is not EC")

        if (publicKey.params.curve.field.fieldSize != 256) {
            throw PushKeyException.Integrity(alias, "public key is not P-256")
        }
    }

    private fun info(entry: KeyStore.PrivateKeyEntry): PushKeyInfo {
        val spki = entry.certificate.publicKey.encoded
            ?: throw PushKeyException.Integrity(alias, "public key has no SPKI encoding")
        return PushKeyInfo(installationId, alias, spki)
    }

    private fun generateKey(): KeyStore.PrivateKeyEntry {
        try {
            val generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC,
                ANDROID_KEYSTORE
            )
            generator.initialize(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
                )
                    .setAlgorithmParameterSpec(ECGenParameterSpec(P256_CURVE))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build()
            )
            generator.generateKeyPair()
        } catch (e: GeneralSecurityException) {
            throw PushKeyException.Storage("Could not generate P-256 key for $alias", e)
        }

        return loadEntry()
            ?: throw PushKeyException.Storage("Generated P-256 key is missing for $alias")
    }

    private fun aliasExists(): Boolean = try {
        keyStore().containsAlias(alias)
    } catch (e: GeneralSecurityException) {
        throw PushKeyException.Storage("Could not inspect AndroidKeyStore for $alias", e)
    }

    private fun deleteAliasIfPresent() {
        try {
            val store = keyStore()
            if (store.containsAlias(alias)) {
                store.deleteEntry(alias)
            }
        } catch (e: GeneralSecurityException) {
            throw PushKeyException.Storage("Could not delete P-256 key for $alias", e)
        }
    }

    private fun requireDer(der: ByteArray) {
        if (der.size < 8 || der[0] != 0x30.toByte()) {
            throw PushKeyException.Storage("P-256 signature is not ASN.1 DER")
        }

        val contentLength = der[1].toInt() and 0xff
        if (contentLength >= 0x80 || der.size != contentLength + 2) {
            throw PushKeyException.Storage("P-256 signature has an invalid DER length")
        }
    }
}

private fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return buildString(digest.size * 2) {
        digest.forEach { byte ->
            append((byte.toInt() and 0xff).toString(16).padStart(2, '0'))
        }
    }
}
