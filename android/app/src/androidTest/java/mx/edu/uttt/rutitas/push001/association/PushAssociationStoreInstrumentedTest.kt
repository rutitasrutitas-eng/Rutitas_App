package mx.edu.uttt.rutitas.push001.association

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.push001.PushP256KeyManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PushAssociationStoreInstrumentedTest {
    private lateinit var baseContext: Context
    private lateinit var testContext: TestContext
    private lateinit var prefsPrefix: String
    private val ownedAliases = mutableSetOf<String>()

    @Before
    fun setUp() {
        baseContext = ApplicationProvider.getApplicationContext()
        prefsPrefix = "push001-test-${UUID.randomUUID()}-"
        testContext = TestContext(baseContext, prefsPrefix)
        ownedAliases.clear()
    }

    @After
    fun tearDown() {
        ownedAliases.forEach(::deleteAlias)
        ownedAliases.clear()
        clearTestPreferences()
    }

    @Test
    fun persistsAcrossNewStoreInstances() = runBlocking {
        val accountRef = newAccountRef()
        val installationId = newInstallationId()
        val intent = challengeIntent(accountRef, installationId)
        val firstStore = SharedPreferencesPushAssociationStore(testContext)

        firstStore.save(intent)

        val secondStore = SharedPreferencesPushAssociationStore(testContext)
        assertEquals(intent, secondStore.load(accountRef, installationId))
        assertNull(secondStore.load(newAccountRef(), installationId))
        assertNull(secondStore.load(accountRef, newInstallationId()))
    }

    @Test
    fun isolatesAccountsAndInstallations() = runBlocking {
        val accountA = newAccountRef()
        val accountB = newAccountRef()
        val installationOne = newInstallationId()
        val installationTwo = newInstallationId()
        val aOne = challengeIntent(accountA, installationOne)
        val aTwo = challengeIntent(accountA, installationTwo)
        val bOne = challengeIntent(accountB, installationOne)
        val store = SharedPreferencesPushAssociationStore(testContext)

        store.save(aOne)
        store.save(aTwo)
        store.save(bOne)

        val reloaded = SharedPreferencesPushAssociationStore(testContext)
        assertEquals(aOne, reloaded.load(accountA, installationOne))
        assertEquals(aTwo, reloaded.load(accountA, installationTwo))
        assertEquals(bOne, reloaded.load(accountB, installationOne))
        assertNull(reloaded.load(accountB, installationTwo))
    }

    @Test
    fun rejectsNonNullProofTicketAndAcceptsNull() {
        val accountRef = newAccountRef()
        val installationId = newInstallationId()
        val store = SharedPreferencesPushAssociationStore(testContext)
        val rejected = bindingIntent(
            accountRef = accountRef,
            installationId = installationId,
            proofTicket = "synthetic-proof-ticket"
        )

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { store.save(rejected) }
        }
        assertNull(runBlocking { store.load(accountRef, installationId) })
        assertNull(
            testContext.getSharedPreferences(STORE_PREFS_NAME, Context.MODE_PRIVATE)
                .getString(SNAPSHOT_KEY, null)
        )

        val accepted = bindingIntent(
            accountRef = accountRef,
            installationId = installationId,
            proofTicket = null
        )
        runBlocking { store.save(accepted) }
        assertEquals(
            accepted,
            runBlocking {
                SharedPreferencesPushAssociationStore(testContext)
                    .load(accountRef, installationId)
            }
        )
    }

    @Test
    fun coordinatorRecreatedReusesPersistedIntent() = runBlocking {
        val accountRef = newAccountRef()
        val installationId = newInstallationId()
        val gateway = CountingGateway()
        val firstCoordinator = PushAssociationCoordinator(
            keySource = AndroidPushAssociationKeySource(manager(installationId)),
            store = SharedPreferencesPushAssociationStore(testContext),
            gateway = gateway,
            currentAccountRef = { accountRef },
            clock = { 1_000L },
            idGenerator = { "test-idempotency-${UUID.randomUUID()}" }
        )

        val first = firstCoordinator.start()
        assertTrue(first is PushAssociationStartResult.ChallengeReady)
        val firstIntent = (first as PushAssociationStartResult.ChallengeReady).intent

        val secondCoordinator = PushAssociationCoordinator(
            keySource = AndroidPushAssociationKeySource(manager(installationId)),
            store = SharedPreferencesPushAssociationStore(testContext),
            gateway = gateway,
            currentAccountRef = { accountRef },
            clock = { 2_000L },
            idGenerator = { "different-idempotency" }
        )

        val second = secondCoordinator.start()
        assertTrue(second is PushAssociationStartResult.ChallengeReady)
        val secondIntent = (second as PushAssociationStartResult.ChallengeReady).intent

        assertEquals(firstIntent.idempotencyKey, secondIntent.idempotencyKey)
        assertEquals(firstIntent.keyDigest, secondIntent.keyDigest)
        assertEquals(1, gateway.startCalls)
    }

    @Test
    fun keyManagerRecreatedReusesInstallationAndKeyDigest() {
        val installationId = newInstallationId()
        val first = manager(installationId)
        val second = manager(installationId)

        val firstProvision = first.ensureKey()
        val secondProvision = second.ensureKey()

        assertEquals(installationId, firstProvision.key.installationId)
        assertEquals(first.alias, second.alias)
        assertEquals(
            firstProvision.key.publicKeySha256Hex,
            secondProvision.key.publicKeySha256Hex
        )
    }

    private fun manager(installationId: String): PushP256KeyManager {
        val manager = PushP256KeyManager(testContext, installationId)
        ownedAliases += manager.alias
        return manager
    }

    private fun newAccountRef(): String = "test-account-${UUID.randomUUID()}"

    private fun newInstallationId(): String = "test-${UUID.randomUUID()}"

    private fun challengeIntent(
        accountRef: String,
        installationId: String
    ): PushAssociationIntent = PushAssociationIntent(
        accountRef = accountRef,
        installationId = installationId,
        keyDigest = "test-key-digest",
        idempotencyKey = "test-idempotency-${UUID.randomUUID()}",
        phase = PushAssociationPhase.CHALLENGE_READY,
        challenge = PushAssociationChallenge(
            challengeId = "test-challenge-${UUID.randomUUID()}",
            nonce = "test-nonce-${UUID.randomUUID()}",
            expiresAtUtc = null
        ),
        createdAtEpochMillis = 1L,
        updatedAtEpochMillis = 1L
    )

    private fun bindingIntent(
        accountRef: String,
        installationId: String,
        proofTicket: String?
    ): PushAssociationIntent = PushAssociationIntent(
        accountRef = accountRef,
        installationId = installationId,
        keyDigest = "test-key-digest",
        idempotencyKey = "test-idempotency-${UUID.randomUUID()}",
        phase = PushAssociationPhase.CONFIRMED,
        challenge = PushAssociationChallenge(
            challengeId = "test-challenge-${UUID.randomUUID()}",
            nonce = "test-nonce-${UUID.randomUUID()}",
            expiresAtUtc = null
        ),
        binding = PushAssociationBinding(
            bindingId = "test-binding-${UUID.randomUUID()}",
            etag = null,
            proofTicket = proofTicket
        ),
        createdAtEpochMillis = 1L,
        updatedAtEpochMillis = 1L
    )

    private fun deleteAlias(alias: String) {
        runCatching {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias)
            }
        }
    }

    private fun clearTestPreferences() {
        listOf(STORE_PREFS_NAME, KEY_PREFS_NAME).forEach { name ->
            baseContext.getSharedPreferences(prefsPrefix + name, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
    }

    private class TestContext(
        base: Context,
        private val prefix: String
    ) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(
            name: String,
            mode: Int
        ): SharedPreferences = baseContext.getSharedPreferences(prefix + name, mode)
    }

    private class CountingGateway : PushAssociationGateway {
        var startCalls = 0
        var confirmCalls = 0

        override suspend fun start(
            request: PushAssociationStartRequest
        ): PushAssociationChallenge {
            startCalls += 1
            return PushAssociationChallenge(
                challengeId = "test-challenge-$startCalls",
                nonce = "test-nonce-$startCalls",
                expiresAtUtc = null
            )
        }

        override suspend fun confirm(
            request: PushAssociationConfirmRequest
        ): PushAssociationBinding {
            confirmCalls += 1
            return PushAssociationBinding(
                bindingId = "test-binding-$confirmCalls",
                etag = null,
                proofTicket = null
            )
        }
    }

    private companion object {
        private const val STORE_PREFS_NAME = "rutitas_push001_association"
        private const val KEY_PREFS_NAME = "rutitas_push001"
        private const val SNAPSHOT_KEY = "snapshot"
    }
}
