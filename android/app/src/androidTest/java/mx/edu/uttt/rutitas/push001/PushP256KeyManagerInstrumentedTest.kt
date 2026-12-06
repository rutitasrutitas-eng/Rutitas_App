package mx.edu.uttt.rutitas.push001

import android.content.Context
import android.security.keystore.KeyProperties
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PushP256KeyManagerInstrumentedTest {
    private lateinit var context: Context
    private val ownedAliases = mutableSetOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ownedAliases.clear()
    }

    @After
    fun tearDown() {
        ownedAliases.forEach { alias ->
            deleteAlias(alias)
            removeProvisioningMarker(alias)
        }
        ownedAliases.clear()
    }

    @Test
    fun firstProvisionCreatesP256KeyInAndroidKeyStore() {
        val manager = manager()
        val provision = manager.ensureKey()

        assertEquals(PushKeyStatus.CREATED, provision.status)
        assertEquals(manager.alias, provision.key.alias)
        assertEquals(manager.installationId, provision.key.installationId)
        assertTrue(provision.key.alias.startsWith(PUSH_KEY_ALIAS_PREFIX))
        assertEquals(64, provision.key.publicKeySha256Hex.length)
        assertTrue(provision.key.publicKeySha256Hex.matches(Regex("[0-9a-f]{64}")))
        assertEquals(
            sha256Hex(provision.key.publicKeySpkiDer()),
            provision.key.publicKeySha256Hex
        )

        val store = keyStore()
        assertTrue(store.containsAlias(manager.alias))
        val entry = store.getEntry(manager.alias, null) as KeyStore.PrivateKeyEntry
        assertEquals(KeyProperties.KEY_ALGORITHM_EC, entry.privateKey.algorithm)
        val publicKey = entry.certificate.publicKey as ECPublicKey
        assertEquals(256, publicKey.params.curve.field.fieldSize)
    }

    @Test
    fun sameInstallationReusesKeyAcrossManagerInstances() {
        val installationId = newInstallationId()
        val first = manager(installationId)
        val second = manager(installationId)

        val firstProvision = first.ensureKey()
        val secondProvision = second.ensureKey()

        assertEquals(PushKeyStatus.CREATED, firstProvision.status)
        assertEquals(PushKeyStatus.REUSED, secondProvision.status)
        assertEquals(first.alias, second.alias)
        assertEquals(
            firstProvision.key.publicKeySha256Hex,
            secondProvision.key.publicKeySha256Hex
        )

        val payload = payload()
        val der = first.sign(payload).toByteArray()
        assertTrue(verify(payload, der, secondProvision.key.publicKeySpkiDer()))
    }

    @Test
    fun differentInstallationsAreIsolated() {
        val first = manager()
        val second = manager()

        val firstProvision = first.ensureKey()
        val secondProvision = second.ensureKey()

        assertNotEquals(first.alias, second.alias)
        assertNotEquals(
            firstProvision.key.publicKeySha256Hex,
            secondProvision.key.publicKeySha256Hex
        )

        val payload = payload()
        val der = first.sign(payload).toByteArray()
        assertTrue(verify(payload, der, firstProvision.key.publicKeySpkiDer()))
        assertFalse(verify(payload, der, secondProvision.key.publicKeySpkiDer()))
    }

    @Test
    fun signsOpaquePayloadAsDerAndVerifiesWithSpki() {
        val manager = manager()
        val provision = manager.ensureKey()
        val payload = payload()

        val der = manager.sign(payload).toByteArray()

        assertTrue(der.size > 64)
        assertTrue(der[0] == 0x30.toByte())
        val contentLength = der[1].toInt() and 0xff
        assertTrue(contentLength < 0x80)
        assertTrue(der.size == contentLength + 2)
        assertTrue(verify(payload, der, provision.key.publicKeySpkiDer()))
        assertNotNull(manager.currentKey())
    }

    @Test
    fun rejectsAlteredPayload() {
        val manager = manager()
        val provision = manager.ensureKey()
        val payload = payload()
        val der = manager.sign(payload).toByteArray()

        assertTrue(verify(payload, der, provision.key.publicKeySpkiDer()))

        val altered = payload.copyOf()
        altered[altered.lastIndex] = (altered.last().toInt() xor 0x01).toByte()
        assertFalse(verify(altered, der, provision.key.publicKeySpkiDer()))
    }

    @Test
    fun currentKeyAndSignDoNotCreateKey() {
        val manager = manager()

        assertNull(manager.currentKey())
        assertFalse(keyStore().containsAlias(manager.alias))

        assertThrows(PushKeyException.KeyLost::class.java) {
            manager.sign(payload())
            Unit
        }

        assertFalse(keyStore().containsAlias(manager.alias))
        assertNull(manager.currentKey())
    }

    @Test
    fun ensureKeyRequiresExplicitRecoveryAfterAliasLoss() {
        val manager = manager()
        val created = manager.ensureKey()
        assertEquals(PushKeyStatus.CREATED, created.status)

        deleteAlias(manager.alias)
        assertFalse(keyStore().containsAlias(manager.alias))

        val lost = assertThrows(PushKeyException.RecoveryRequired::class.java) {
            manager.ensureKey()
            Unit
        }
        assertEquals(manager.alias, lost.alias)
        assertFalse(keyStore().containsAlias(manager.alias))

        assertThrows(PushKeyException.KeyLost::class.java) {
            manager.sign(payload())
            Unit
        }
        assertFalse(keyStore().containsAlias(manager.alias))
    }

    @Test
    fun recoverKeyRecreatesLostKeyExplicitly() {
        val manager = manager()
        val first = manager.ensureKey()
        assertEquals(PushKeyStatus.CREATED, first.status)

        deleteAlias(manager.alias)
        assertFalse(keyStore().containsAlias(manager.alias))

        val recovered = manager.recoverKey()
        assertEquals(PushKeyStatus.RECREATED_AFTER_LOSS, recovered.status)
        assertNotEquals(
            first.key.publicKeySha256Hex,
            recovered.key.publicKeySha256Hex
        )
        assertTrue(keyStore().containsAlias(manager.alias))

        val payload = payload()
        val der = manager.sign(payload).toByteArray()
        assertTrue(verify(payload, der, recovered.key.publicKeySpkiDer()))
        assertFalse(verify(payload, der, first.key.publicKeySpkiDer()))
    }

    @Test
    fun recoverKeyIsIdempotentWhenKeyExists() {
        val manager = manager()
        val first = manager.ensureKey()
        assertEquals(PushKeyStatus.CREATED, first.status)

        val second = manager.recoverKey()
        assertEquals(PushKeyStatus.REUSED, second.status)
        assertEquals(first.key.publicKeySha256Hex, second.key.publicKeySha256Hex)

        val third = manager.recoverKey()
        assertEquals(PushKeyStatus.REUSED, third.status)
        assertEquals(first.key.publicKeySha256Hex, third.key.publicKeySha256Hex)

        assertEquals(PushKeyStatus.REUSED, manager.ensureKey().status)

        val payload = payload()
        val der = manager.sign(payload).toByteArray()
        assertTrue(verify(payload, der, first.key.publicKeySpkiDer()))
    }

    private fun manager(installationId: String = newInstallationId()): PushP256KeyManager {
        val manager = PushP256KeyManager(context, installationId)
        ownedAliases += manager.alias
        return manager
    }

    private fun newInstallationId(): String = "test-" + UUID.randomUUID().toString()

    private fun payload(): ByteArray =
        "RUTITAS-PUSH001-SYNTHETIC-OPAQUE".toByteArray(StandardCharsets.US_ASCII)

    private fun keyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun deleteAlias(alias: String) {
        runCatching {
            val store = keyStore()
            if (store.containsAlias(alias)) {
                store.deleteEntry(alias)
            }
        }
    }

    private fun removeProvisioningMarker(alias: String) {
        context.getSharedPreferences(PUSH_KEY_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(PROVISIONED_PREFIX + alias)
            .commit()
    }

    private fun verify(payload: ByteArray, der: ByteArray, spki: ByteArray): Boolean {
        val publicKey = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(spki))
        return Signature.getInstance("SHA256withECDSA").run {
            initVerify(publicKey)
            update(payload)
            verify(der)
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

    private companion object {
        private const val PUSH_KEY_ALIAS_PREFIX = "rutitas_push001_p256_"
        private const val PUSH_KEY_PREFS_NAME = "rutitas_push001"
        private const val PROVISIONED_PREFIX = "provisioned:"
    }
}
