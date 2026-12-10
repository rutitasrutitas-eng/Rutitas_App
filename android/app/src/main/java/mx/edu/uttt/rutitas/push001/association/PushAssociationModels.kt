package mx.edu.uttt.rutitas.push001.association

enum class PushAssociationPhase {
    IDLE,
    START_PENDING,
    CHALLENGE_READY,
    CONFIRM_PENDING,
    CONFIRMED,
    RESULT_UNKNOWN,
    ACCOUNT_CHANGED,
    KEY_RECOVERY_REQUIRED,
    FAILED
}

data class PushAssociationKey(
    val installationId: String,
    val keyDigest: String
)

data class PushAssociationChallenge(
    val challengeId: String,
    val nonce: String,
    val expiresAtUtc: String? = null
)

data class PushAssociationBinding(
    val bindingId: String,
    val etag: String? = null,
    val proofTicket: String? = null
)

data class PushAssociationIntent(
    val accountRef: String,
    val installationId: String,
    val keyDigest: String,
    val idempotencyKey: String,
    val phase: PushAssociationPhase,
    val challenge: PushAssociationChallenge? = null,
    val binding: PushAssociationBinding? = null,
    val lastError: String? = null,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long
)

data class PushAssociationStartRequest(
    val accountRef: String,
    val installationId: String,
    val keyDigest: String,
    val idempotencyKey: String
)

data class PushAssociationConfirmRequest(
    val accountRef: String,
    val installationId: String,
    val keyDigest: String,
    val idempotencyKey: String,
    val challengeId: String,
    val nonce: String
)

sealed interface PushAssociationStartResult {
    data class ChallengeReady(
        val intent: PushAssociationIntent
    ) : PushAssociationStartResult

    data class ResultUnknown(
        val intent: PushAssociationIntent
    ) : PushAssociationStartResult

    data class AlreadyConfirmed(
        val intent: PushAssociationIntent
    ) : PushAssociationStartResult

    data class AccountChanged(
        val intent: PushAssociationIntent
    ) : PushAssociationStartResult

    object KeyRecoveryRequired : PushAssociationStartResult

    object NoAuthenticatedAccount : PushAssociationStartResult

    data class Failed(
        val message: String,
        val intent: PushAssociationIntent? = null
    ) : PushAssociationStartResult
}

sealed interface PushAssociationConfirmResult {
    data class Confirmed(
        val intent: PushAssociationIntent
    ) : PushAssociationConfirmResult

    data class ResultUnknown(
        val intent: PushAssociationIntent
    ) : PushAssociationConfirmResult

    object NoIntent : PushAssociationConfirmResult

    object ChallengeMissing : PushAssociationConfirmResult

    data class AccountChanged(
        val intent: PushAssociationIntent
    ) : PushAssociationConfirmResult

    object KeyRecoveryRequired : PushAssociationConfirmResult

    data class Failed(
        val message: String,
        val intent: PushAssociationIntent? = null
    ) : PushAssociationConfirmResult
}

class PushAssociationTransportException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)
