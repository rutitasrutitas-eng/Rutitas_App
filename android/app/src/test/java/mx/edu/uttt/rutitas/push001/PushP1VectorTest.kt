package mx.edu.uttt.rutitas.push001

import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * PUSH-001.3 / QA-003, QA-005: synthetic-only offline interoperability P1.
 * No Android Keystore, FCM, network, auth, outbox, or live association is exercised.
 */
class PushP1VectorTest {
    private val originalFields = ORIGINAL_FIELDS
    private val candidateFields = CANDIDATE_FIELDS
    private val negativeFields = NEGATIVE_FIELDS

    private fun fixture(name: String): ByteArray =
        requireNotNull(javaClass.classLoader?.getResourceAsStream("pushp1/$name")) {
            "Missing test fixture: pushp1/$name"
        }.use { it.readBytes() }

    private fun transcript(fields: Array<String>): ByteArray {
        require(fields.size == 16)
        require(fields.all { value -> value.all { c -> c.code in 0x20..0x7E } })
        return fields.joinToString("\n").toByteArray(StandardCharsets.US_ASCII)
    }

    private fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { b -> "%02x".format(b.toInt() and 0xff) }

    private fun verify(payload: ByteArray, signature: ByteArray = fixture("signature.der"),
                       key: ByteArray = fixture("public.spki.der")): Boolean {
        val publicKey = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(key))
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(publicKey)
        verifier.update(payload)
        return verifier.verify(signature)
    }

    @Test fun originalTranscriptMatchesMarkExactly() {
        val bytes = fixture("original-transcript.bin")
        assertArrayEquals(bytes, transcript(originalFields))
        assertEquals(442, bytes.size)
        assertEquals(15, bytes.count { it == 10.toByte() })
        assertFalse(bytes.contains(13.toByte()))
        assertFalse(bytes.take(3) == listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        assertNotEquals(10.toByte(), bytes.last())
        assertEquals(ORIGINAL_TRANSCRIPT_SHA, hash(bytes))
    }

    @Test fun candidateTranscriptAndSignaturePass() {
        val bytes = fixture("transcript.bin")
        assertArrayEquals(bytes, transcript(candidateFields))
        assertEquals(442, bytes.size)
        assertEquals(CANDIDATE_TRANSCRIPT_SHA, hash(bytes))
        assertEquals(CANDIDATE_KEY_SHA, hash(fixture("public.spki.der")))
        assertEquals(EXPECTED_BODY_SHA, hash(fixture("body.json")))
        assertTrue("ECDSA P-256 DER signature invalid", verify(bytes))
        assertEquals(originalFields.filterIndexed { i, _ -> i != 8 },
                     candidateFields.filterIndexed { i, _ -> i != 8 })
        assertNotEquals(originalFields[8], candidateFields[8])
    }

    private fun mutatedFieldMustFail(index: Int) {
        val changed = candidateFields.copyOf()
        changed[index] = negativeFields[index]
        assertFalse("Mutated field ${'$'}{FIELD_NAMES[index]} accepted", verify(transcript(changed)))
    }

    @Test fun rejectsMutation_01_profile() = mutatedFieldMustFail(0)
    @Test fun rejectsMutation_02_environment() = mutatedFieldMustFail(1)
    @Test fun rejectsMutation_03_accountRef() = mutatedFieldMustFail(2)
    @Test fun rejectsMutation_04_sessionRef() = mutatedFieldMustFail(3)
    @Test fun rejectsMutation_05_installationId() = mutatedFieldMustFail(4)
    @Test fun rejectsMutation_06_bindingRef() = mutatedFieldMustFail(5)
    @Test fun rejectsMutation_07_generation() = mutatedFieldMustFail(6)
    @Test fun rejectsMutation_08_destinationDigest() = mutatedFieldMustFail(7)
    @Test fun rejectsMutation_09_keyDigest() = mutatedFieldMustFail(8)
    @Test fun rejectsMutation_10_purpose() = mutatedFieldMustFail(9)
    @Test fun rejectsMutation_11_idempotencyKey() = mutatedFieldMustFail(10)
    @Test fun rejectsMutation_12_precondition() = mutatedFieldMustFail(11)
    @Test fun rejectsMutation_13_challengeId() = mutatedFieldMustFail(12)
    @Test fun rejectsMutation_14_nonce() = mutatedFieldMustFail(13)
    @Test fun rejectsMutation_15_bodySha256() = mutatedFieldMustFail(14)
    @Test fun rejectsMutation_16_expiresAtUtc() = mutatedFieldMustFail(15)

    @Test fun rejectsTrailingLf() {
        assertFalse(verify(fixture("transcript.bin") + "\n".toByteArray(StandardCharsets.US_ASCII)))
    }

    @Test fun rejectsCrLf() {
        val bytes = String(fixture("transcript.bin"), StandardCharsets.US_ASCII)
            .replace("\n", "\r\n").toByteArray(StandardCharsets.US_ASCII)
        assertFalse(verify(bytes))
    }

    @Test fun rejectsBom() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertFalse(verify(bom + fixture("transcript.bin")))
    }

    @Test fun rejectsWrongPublicKey() {
        val keyPairGenerator = java.security.KeyPairGenerator.getInstance("EC")
        keyPairGenerator.initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
        val foreignKey = keyPairGenerator.generateKeyPair().public.encoded
        assertFalse(verify(fixture("transcript.bin"), key = foreignKey))
    }

    @Test fun rejectsRawSignatureFormat() {
        val der = fixture("signature.der")
        // Raw (r || s) is 64 bytes, and is not an ASN.1 DER sequence.
        val raw = rawFromDerForTest(der)
        try {
            assertFalse(verify(fixture("transcript.bin"), signature = raw))
        } catch (_: java.security.SignatureException) {
            // Correct behavior: malformed signature representation rejected.
        }
    }

    @Test fun rejectsChangedSignature() {
        val sig = fixture("signature.der").clone()
        sig[sig.lastIndex] = (sig.last().toInt() xor 1).toByte()
        assertFalse(verify(fixture("transcript.bin"), signature = sig))
    }

    private fun rawFromDerForTest(der: ByteArray): ByteArray {
        require(der[0] == 0x30.toByte())
        var i = 2
        fun component(): ByteArray {
            require(der[i++] == 0x02.toByte())
            val length = der[i++].toInt() and 0xff
            val part = der.copyOfRange(i, i + length)
            i += length
            val withoutSignPadding = part.dropWhile { it == 0.toByte() }.toByteArray()
            require(withoutSignPadding.size <= 32)
            return ByteArray(32 - withoutSignPadding.size) + withoutSignPadding
        }
        return component() + component()
    }

    companion object {
        private const val ORIGINAL_TRANSCRIPT_SHA = "9319634b96b6b4552d6f34b93cc398b61fefa4fb15ea2a6a6a19cc1dd178040b"
        private const val CANDIDATE_TRANSCRIPT_SHA = "91638e128d963556b76dc9bfc4757106514d7bb367c084fcc28499fae24ffd83"
        private const val CANDIDATE_KEY_SHA = "1adcd30e204e5656eec48270187d373368b57115e2e6ba9f2359037ddc14a436"
        private const val EXPECTED_BODY_SHA = "389d00ec89514515f9d7de1a943f53b56a75a499d35fb281ffb0c624348a7ef8"
        private val FIELD_NAMES = arrayOf(
        "profile",
        "environment",
        "accountRef",
        "sessionRef",
        "installationId",
        "bindingRef",
        "generation",
        "destinationDigest",
        "keyDigest",
        "purpose",
        "idempotencyKey",
        "precondition",
        "challengeId",
        "nonce",
        "bodySha256",
        "expiresAtUtc"
    )
        private val ORIGINAL_FIELDS = arrayOf(
        "RUTITAS-PUSH-P1",
        "Testing",
        "acc-lab-a",
        "session-lab-01",
        "550e8400-e29b-41d4-a716-446655440000",
        "NONE",
        "0",
        "a201b5e04258c94c52a0e415b0dac378d92654d9c259567cf801a787db4a63ba",
        "4b2b7f2fa2328ce44cca4b2f1fa23587efd1f794cc0872426c8ef21492db4c6e",
        "create",
        "02b89f32-2629-4a4d-a414-e22142769004",
        "*",
        "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8",
        "ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8",
        "389d00ec89514515f9d7de1a943f53b56a75a499d35fb281ffb0c624348a7ef8",
        "2026-12-05T18:05:00Z"
    )
        private val CANDIDATE_FIELDS = arrayOf(
        "RUTITAS-PUSH-P1",
        "Testing",
        "acc-lab-a",
        "session-lab-01",
        "550e8400-e29b-41d4-a716-446655440000",
        "NONE",
        "0",
        "a201b5e04258c94c52a0e415b0dac378d92654d9c259567cf801a787db4a63ba",
        "1adcd30e204e5656eec48270187d373368b57115e2e6ba9f2359037ddc14a436",
        "create",
        "02b89f32-2629-4a4d-a414-e22142769004",
        "*",
        "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8",
        "ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8",
        "389d00ec89514515f9d7de1a943f53b56a75a499d35fb281ffb0c624348a7ef8",
        "2026-12-05T18:05:00Z"
    )
        private val NEGATIVE_FIELDS = arrayOf(
        "RUTITAS-PUSH-P2",
        "Production",
        "acc-lab-b",
        "session-lab-02",
        "550e8400-e29b-41d4-a716-446655440001",
        "binding-lab-b",
        "1",
        "0000000000000000000000000000000000000000000000000000000000000000",
        "1111111111111111111111111111111111111111111111111111111111111111",
        "update",
        "02b89f32-2629-4a4d-a414-e22142769005",
        "\"rev-1\"",
        "AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyA",
        "ISIjJCUmJygpKissLS4vMDEyMzQ1Njc4OTo7PD0-P0A",
        "2222222222222222222222222222222222222222222222222222222222222222",
        "2026-12-05T18:05:01Z"
    )
    }
}
