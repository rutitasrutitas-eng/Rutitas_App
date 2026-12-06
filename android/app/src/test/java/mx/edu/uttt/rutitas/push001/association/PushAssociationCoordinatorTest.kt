package mx.edu.uttt.rutitas.push001.association

import kotlinx.coroutines.test.runTest
import mx.edu.uttt.rutitas.push001.PushKeyException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PushAssociationCoordinatorTest {
    private val keySource = FakeKeySource()
    private val store = InMemoryStore()
    private val gateway = FakeGateway()
    private var accountRef: String? = "account-a"
    private val now = 1_000L
    private var idCounter = 0

    private fun coordinator() = PushAssociationCoordinator(
        keySource = keySource,
        store = store,
        gateway = gateway,
        currentAccountRef = { accountRef },
        clock = { now },
        idGenerator = { "id-${++idCounter}" }
    )

    @Test
    fun startPersistsIntentAndReusesIdempotencyKey() = runTest {
        val coordinator = coordinator()

        val first = coordinator.start()
        assertTrue(first is PushAssociationStartResult.ChallengeReady)
        val firstIntent = (first as PushAssociationStartResult.ChallengeReady).intent

        assertEquals(PushAssociationPhase.CHALLENGE_READY, firstIntent.phase)
        assertEquals(1, gateway.startCalls)
        assertEquals(
            firstIntent.idempotencyKey,
            gateway.startRequests.single().idempotencyKey
        )
        assertEquals(firstIntent, store.intents["account-a|install-1"])

        val second = coordinator.start()
        assertTrue(second is PushAssociationStartResult.ChallengeReady)
        val secondIntent = (second as PushAssociationStartResult.ChallengeReady).intent

        assertEquals(firstIntent.idempotencyKey, secondIntent.idempotencyKey)
        assertEquals(1, gateway.startCalls)
    }

    @Test
    fun startTransportFailureBecomesUnknownAndRetryReusesKey() = runTest {
        gateway.startFailure = PushAssociationTransportException("offline")
        val coordinator = coordinator()

        val first = coordinator.start()
        assertTrue(first is PushAssociationStartResult.ResultUnknown)
        val firstIntent = (first as PushAssociationStartResult.ResultUnknown).intent
        assertEquals(PushAssociationPhase.RESULT_UNKNOWN, firstIntent.phase)

        gateway.startFailure = null
        val second = coordinator.start()
        assertTrue(second is PushAssociationStartResult.ChallengeReady)
        val secondIntent = (second as PushAssociationStartResult.ChallengeReady).intent

        assertEquals(firstIntent.idempotencyKey, secondIntent.idempotencyKey)
        assertEquals(
            firstIntent.idempotencyKey,
            gateway.startRequests.last().idempotencyKey
        )
        assertEquals(2, gateway.startCalls)
    }

    @Test
    fun confirmPersistsBindingAndDoesNotRepeatGatewayCall() = runTest {
        val coordinator = coordinator()
        coordinator.start()

        val first = coordinator.confirm()
        assertTrue(first is PushAssociationConfirmResult.Confirmed)
        val firstIntent = (first as PushAssociationConfirmResult.Confirmed).intent

        assertEquals(PushAssociationPhase.CONFIRMED, firstIntent.phase)
        assertEquals("binding-1", firstIntent.binding?.bindingId)
        assertNull(firstIntent.binding?.etag)
        assertNull(firstIntent.binding?.proofTicket)
        assertEquals(1, gateway.confirmCalls)

        val second = coordinator.confirm()
        assertTrue(second is PushAssociationConfirmResult.Confirmed)
        val secondIntent = (second as PushAssociationConfirmResult.Confirmed).intent

        assertEquals(1, gateway.confirmCalls)
        assertEquals(firstIntent.binding, secondIntent.binding)
    }

    @Test
    fun confirmTransportFailureBecomesUnknownAndRetryReusesKey() = runTest {
        val coordinator = coordinator()
        coordinator.start()
        gateway.confirmFailure = PushAssociationTransportException("timeout")

        val first = coordinator.confirm()
        assertTrue(first is PushAssociationConfirmResult.ResultUnknown)
        val firstIntent = (first as PushAssociationConfirmResult.ResultUnknown).intent
        assertEquals(PushAssociationPhase.RESULT_UNKNOWN, firstIntent.phase)

        gateway.confirmFailure = null
        val second = coordinator.confirm()
        assertTrue(second is PushAssociationConfirmResult.Confirmed)
        val secondIntent = (second as PushAssociationConfirmResult.Confirmed).intent

        assertEquals(firstIntent.idempotencyKey, secondIntent.idempotencyKey)
        assertEquals(2, gateway.confirmCalls)
        assertEquals(
            firstIntent.idempotencyKey,
            gateway.confirmRequests[1].idempotencyKey
        )
        assertEquals("challenge-1", gateway.confirmRequests[1].challengeId)
        assertEquals("nonce-1", gateway.confirmRequests[1].nonce)
    }

    @Test
    fun accountsAreIsolated() = runTest {
        val coordinator = coordinator()
        coordinator.start()

        accountRef = "account-b"
        val isolated = coordinator.confirm()
        assertSame(PushAssociationConfirmResult.NoIntent, isolated)
        assertEquals(1, store.intents.size)

        val bStart = coordinator.start()
        assertTrue(bStart is PushAssociationStartResult.ChallengeReady)
        assertEquals(2, store.intents.size)

        accountRef = "account-a"
        val confirmed = coordinator.confirm()
        assertTrue(confirmed is PushAssociationConfirmResult.Confirmed)
    }

    @Test
    fun accountSwitchDuringStartMarksAccountChanged() = runTest {
        gateway.onStart = { accountRef = "account-b" }

        val result = coordinator().start()
        assertTrue(result is PushAssociationStartResult.AccountChanged)
        val intent = (result as PushAssociationStartResult.AccountChanged).intent

        assertEquals(PushAssociationPhase.ACCOUNT_CHANGED, intent.phase)
        assertEquals("account-a", intent.accountRef)
        assertEquals("challenge-1", intent.challenge?.challengeId)
        assertEquals(1, store.intents.size)
        assertTrue(store.intents.containsKey("account-a|install-1"))
        assertNull(store.intents["account-b|install-1"])
    }

    @Test
    fun accountSwitchDuringConfirmStoresBindingForOriginalAccount() = runTest {
        val coordinator = coordinator()
        coordinator.start()
        gateway.onConfirm = { accountRef = "account-b" }

        val result = coordinator.confirm()
        assertTrue(result is PushAssociationConfirmResult.AccountChanged)
        val intent = (result as PushAssociationConfirmResult.AccountChanged).intent

        assertEquals(PushAssociationPhase.ACCOUNT_CHANGED, intent.phase)
        assertEquals("binding-1", intent.binding?.bindingId)

        accountRef = "account-a"
        val confirmed = coordinator.confirm()
        assertTrue(confirmed is PushAssociationConfirmResult.Confirmed)
        assertEquals(1, gateway.confirmCalls)
    }

    @Test
    fun keyRecoveryRequiredDoesNotCreateIntent() = runTest {
        keySource.failure = PushKeyException.RecoveryRequired("alias")

        val result = coordinator().start()
        assertSame(PushAssociationStartResult.KeyRecoveryRequired, result)
        assertEquals(0, gateway.startCalls)
        assertTrue(store.intents.isEmpty())
    }

    @Test
    fun unauthenticatedAccountFailsClosed() = runTest {
        accountRef = null
        val coordinator = coordinator()

        assertSame(
            PushAssociationStartResult.NoAuthenticatedAccount,
            coordinator.start()
        )
        assertSame(PushAssociationConfirmResult.NoIntent, coordinator.confirm())
        assertEquals(0, keySource.calls)
        assertEquals(0, gateway.startCalls)
        assertEquals(0, gateway.confirmCalls)
    }

    @Test
    fun confirmWithoutChallengeFailsClosed() = runTest {
        seedIntent(
            phase = PushAssociationPhase.START_PENDING,
            challenge = null
        )

        val result = coordinator().confirm()
        assertSame(PushAssociationConfirmResult.ChallengeMissing, result)
        assertEquals(0, gateway.confirmCalls)
    }

    @Test
    fun differentKeyDigestFailsClosedWithoutOverwritingState() = runTest {
        seedIntent(
            phase = PushAssociationPhase.CHALLENGE_READY,
            keyDigest = "old-digest"
        )

        val result = coordinator().start()
        assertTrue(result is PushAssociationStartResult.Failed)
        val failed = result as PushAssociationStartResult.Failed

        assertEquals("Stored association uses a different key digest", failed.message)
        assertEquals(0, gateway.startCalls)
        assertEquals("old-digest", store.intents["account-a|install-1"]?.keyDigest)
    }

    @Test
    fun confirmWithDifferentKeyDigestFailsClosed() = runTest {
        seedIntent(
            phase = PushAssociationPhase.CHALLENGE_READY,
            keyDigest = "old-digest"
        )

        val result = coordinator().confirm()
        assertTrue(result is PushAssociationConfirmResult.Failed)
        assertEquals(0, gateway.confirmCalls)
    }

    @Test
    fun recreatedCoordinatorReusesStoredIntent() = runTest {
        val firstCoordinator = coordinator()
        val first = firstCoordinator.start()
        assertTrue(first is PushAssociationStartResult.ChallengeReady)
        val firstIntent = (first as PushAssociationStartResult.ChallengeReady).intent

        val secondCoordinator = coordinator()
        val second = secondCoordinator.start()
        assertTrue(second is PushAssociationStartResult.ChallengeReady)
        val secondIntent = (second as PushAssociationStartResult.ChallengeReady).intent

        assertEquals(firstIntent.idempotencyKey, secondIntent.idempotencyKey)
        assertEquals(1, gateway.startCalls)
    }

    @Test
    fun saveFailureBeforeGatewayFailsClosed() = runTest {
        store.saveFailure = IllegalStateException("disk full")

        val result = coordinator().start()
        assertTrue(result is PushAssociationStartResult.Failed)
        assertEquals(0, gateway.startCalls)
        assertTrue(store.intents.isEmpty())
    }

    @Test
    fun startAfterConfirmationReturnsAlreadyConfirmed() = runTest {
        val coordinator = coordinator()
        coordinator.start()
        coordinator.confirm()

        val result = coordinator.start()
        assertTrue(result is PushAssociationStartResult.AlreadyConfirmed)
        assertEquals(1, gateway.startCalls)
        assertEquals(1, gateway.confirmCalls)
    }

    private fun seedIntent(
        phase: PushAssociationPhase,
        keyDigest: String = "digest-1",
        challenge: PushAssociationChallenge? = PushAssociationChallenge(
            challengeId = "challenge-seed",
            nonce = "nonce-seed"
        )
    ) {
        store.intents["account-a|install-1"] = PushAssociationIntent(
            accountRef = "account-a",
            installationId = "install-1",
            keyDigest = keyDigest,
            idempotencyKey = "seed-idempotency",
            phase = phase,
            challenge = challenge,
            createdAtEpochMillis = 1L,
            updatedAtEpochMillis = 1L
        )
    }
}

private class FakeKeySource : PushAssociationKeySource {
    var key = PushAssociationKey(
        installationId = "install-1",
        keyDigest = "digest-1"
    )
    var failure: Exception? = null
    var calls = 0

    override suspend fun prepare(): PushAssociationKey {
        calls += 1
        failure?.let { throw it }
        return key
    }
}

private class InMemoryStore : PushAssociationStore {
    val intents = mutableMapOf<String, PushAssociationIntent>()
    var saveFailure: Exception? = null
    var saveCalls = 0

    override suspend fun load(
        accountRef: String,
        installationId: String
    ): PushAssociationIntent? = intents[storeKey(accountRef, installationId)]

    override suspend fun save(intent: PushAssociationIntent) {
        saveFailure?.let { throw it }
        saveCalls += 1
        intents[storeKey(intent.accountRef, intent.installationId)] = intent
    }

    private fun storeKey(accountRef: String, installationId: String): String =
        "$accountRef|$installationId"
}

private class FakeGateway : PushAssociationGateway {
    var startCalls = 0
    var confirmCalls = 0
    val startRequests = mutableListOf<PushAssociationStartRequest>()
    val confirmRequests = mutableListOf<PushAssociationConfirmRequest>()
    var startFailure: Exception? = null
    var confirmFailure: Exception? = null
    var onStart: (() -> Unit)? = null
    var onConfirm: (() -> Unit)? = null
    var challenge = PushAssociationChallenge(
        challengeId = "challenge-1",
        nonce = "nonce-1"
    )
    var binding = PushAssociationBinding(
        bindingId = "binding-1"
    )

    override suspend fun start(
        request: PushAssociationStartRequest
    ): PushAssociationChallenge {
        startCalls += 1
        startRequests += request
        onStart?.invoke()
        startFailure?.let { throw it }
        return challenge
    }

    override suspend fun confirm(
        request: PushAssociationConfirmRequest
    ): PushAssociationBinding {
        confirmCalls += 1
        confirmRequests += request
        onConfirm?.invoke()
        confirmFailure?.let { throw it }
        return binding
    }
}
