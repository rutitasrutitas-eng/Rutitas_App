package mx.edu.uttt.rutitas.push001.association

import java.util.UUID
import kotlinx.coroutines.CancellationException
import mx.edu.uttt.rutitas.push001.PushKeyException

class PushAssociationCoordinator(
    private val keySource: PushAssociationKeySource,
    private val store: PushAssociationStore,
    private val gateway: PushAssociationGateway,
    private val currentAccountRef: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) {
    suspend fun start(): PushAssociationStartResult {
        val accountRef = currentAccountRef()?.takeIf { it.isNotBlank() }
            ?: return PushAssociationStartResult.NoAuthenticatedAccount

        val key = when (val prepared = prepareKey()) {
            is KeyPreparation.Ready -> prepared.key
            KeyPreparation.RecoveryRequired -> return PushAssociationStartResult.KeyRecoveryRequired
            is KeyPreparation.Failed -> return PushAssociationStartResult.Failed(prepared.message)
        }

        if (currentAccountRef() != accountRef) {
            return PushAssociationStartResult.Failed(
                "Authenticated account changed during key preparation"
            )
        }

        val existing = try {
            store.load(accountRef, key.installationId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PushAssociationStartResult.Failed(
                e.message ?: "Unable to load association state"
            )
        }

        if (existing != null && existing.keyDigest != key.keyDigest) {
            return PushAssociationStartResult.Failed(
                "Stored association uses a different key digest",
                existing
            )
        }

        if (existing != null) {
            if (existing.binding != null) {
                return PushAssociationStartResult.AlreadyConfirmed(existing)
            }
            when (existing.phase) {
                PushAssociationPhase.CHALLENGE_READY,
                PushAssociationPhase.CONFIRM_PENDING,
                PushAssociationPhase.RESULT_UNKNOWN,
                PushAssociationPhase.ACCOUNT_CHANGED -> {
                    if (existing.challenge != null) {
                        return PushAssociationStartResult.ChallengeReady(existing)
                    }
                }
                PushAssociationPhase.CONFIRMED -> {
                    return PushAssociationStartResult.Failed(
                        "Confirmed state is missing binding",
                        existing
                    )
                }
                else -> Unit
            }
        }

        val base = existing ?: newIntent(accountRef, key)
        val pending = base.copy(
            phase = PushAssociationPhase.START_PENDING,
            challenge = null,
            binding = null,
            lastError = null,
            updatedAtEpochMillis = clock()
        )
        if (!persist(pending)) {
            return PushAssociationStartResult.Failed(
                "Unable to persist association state",
                pending
            )
        }
        if (currentAccountRef() != accountRef) {
            val changed = pending.copy(
                phase = PushAssociationPhase.ACCOUNT_CHANGED,
                updatedAtEpochMillis = clock()
            )
            return if (persist(changed)) {
                PushAssociationStartResult.AccountChanged(changed)
            } else {
                PushAssociationStartResult.Failed(
                    "Unable to persist association state",
                    changed
                )
            }
        }

        val request = PushAssociationStartRequest(
            accountRef = pending.accountRef,
            installationId = pending.installationId,
            keyDigest = pending.keyDigest,
            idempotencyKey = pending.idempotencyKey
        )
        val challenge = try {
            gateway.start(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: PushAssociationTransportException) {
            return startTransportFailure(pending, accountRef, e)
        } catch (e: Exception) {
            return startUnexpectedFailure(pending, accountRef, e)
        }

        val switched = currentAccountRef() != accountRef
        val completed = pending.copy(
            phase = if (switched) {
                PushAssociationPhase.ACCOUNT_CHANGED
            } else {
                PushAssociationPhase.CHALLENGE_READY
            },
            challenge = challenge,
            lastError = null,
            updatedAtEpochMillis = clock()
        )
        if (!persist(completed)) {
            return PushAssociationStartResult.Failed(
                "Unable to persist association state",
                completed
            )
        }
        return if (switched) {
            PushAssociationStartResult.AccountChanged(completed)
        } else {
            PushAssociationStartResult.ChallengeReady(completed)
        }
    }

    suspend fun confirm(): PushAssociationConfirmResult {
        val accountRef = currentAccountRef()?.takeIf { it.isNotBlank() }
            ?: return PushAssociationConfirmResult.NoIntent

        val key = when (val prepared = prepareKey()) {
            is KeyPreparation.Ready -> prepared.key
            KeyPreparation.RecoveryRequired -> return PushAssociationConfirmResult.KeyRecoveryRequired
            is KeyPreparation.Failed -> return PushAssociationConfirmResult.Failed(prepared.message)
        }

        if (currentAccountRef() != accountRef) {
            return PushAssociationConfirmResult.Failed(
                "Authenticated account changed during key preparation"
            )
        }

        val intent = try {
            store.load(accountRef, key.installationId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PushAssociationConfirmResult.Failed(
                e.message ?: "Unable to load association state"
            )
        } ?: return PushAssociationConfirmResult.NoIntent

        if (intent.keyDigest != key.keyDigest) {
            return PushAssociationConfirmResult.Failed(
                "Stored association uses a different key digest",
                intent
            )
        }

        if (intent.binding != null) {
            return PushAssociationConfirmResult.Confirmed(intent)
        }
        if (intent.phase == PushAssociationPhase.CONFIRMED) {
            return PushAssociationConfirmResult.Failed(
                "Confirmed state is missing binding",
                intent
            )
        }
        when (intent.phase) {
            PushAssociationPhase.ACCOUNT_CHANGED -> {
                return PushAssociationConfirmResult.AccountChanged(intent)
            }
            PushAssociationPhase.KEY_RECOVERY_REQUIRED -> {
                return PushAssociationConfirmResult.KeyRecoveryRequired
            }
            PushAssociationPhase.FAILED -> {
                return PushAssociationConfirmResult.Failed(
                    intent.lastError ?: "Previous association attempt failed",
                    intent
                )
            }
            PushAssociationPhase.START_PENDING,
            PushAssociationPhase.IDLE -> {
                return PushAssociationConfirmResult.ChallengeMissing
            }
            else -> Unit
        }

        val challenge = intent.challenge
            ?: return PushAssociationConfirmResult.ChallengeMissing
        val pending = intent.copy(
            phase = PushAssociationPhase.CONFIRM_PENDING,
            lastError = null,
            updatedAtEpochMillis = clock()
        )
        if (!persist(pending)) {
            return PushAssociationConfirmResult.Failed(
                "Unable to persist association state",
                pending
            )
        }
        if (currentAccountRef() != accountRef) {
            val changed = pending.copy(
                phase = PushAssociationPhase.ACCOUNT_CHANGED,
                updatedAtEpochMillis = clock()
            )
            return if (persist(changed)) {
                PushAssociationConfirmResult.AccountChanged(changed)
            } else {
                PushAssociationConfirmResult.Failed(
                    "Unable to persist association state",
                    changed
                )
            }
        }

        val request = PushAssociationConfirmRequest(
            accountRef = pending.accountRef,
            installationId = pending.installationId,
            keyDigest = pending.keyDigest,
            idempotencyKey = pending.idempotencyKey,
            challengeId = challenge.challengeId,
            nonce = challenge.nonce
        )
        val binding = try {
            gateway.confirm(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: PushAssociationTransportException) {
            return confirmTransportFailure(pending, accountRef, e)
        } catch (e: Exception) {
            return confirmUnexpectedFailure(pending, accountRef, e)
        }

        val switched = currentAccountRef() != accountRef
        val completed = pending.copy(
            phase = if (switched) {
                PushAssociationPhase.ACCOUNT_CHANGED
            } else {
                PushAssociationPhase.CONFIRMED
            },
            binding = binding,
            lastError = null,
            updatedAtEpochMillis = clock()
        )
        if (!persist(completed)) {
            return PushAssociationConfirmResult.Failed(
                "Unable to persist association state",
                completed
            )
        }
        return if (switched) {
            PushAssociationConfirmResult.AccountChanged(completed)
        } else {
            PushAssociationConfirmResult.Confirmed(completed)
        }
    }

    private suspend fun prepareKey(): KeyPreparation = try {
        KeyPreparation.Ready(keySource.prepare())
    } catch (e: CancellationException) {
        throw e
    } catch (e: PushKeyException.RecoveryRequired) {
        KeyPreparation.RecoveryRequired
    } catch (e: PushKeyException.KeyLost) {
        KeyPreparation.RecoveryRequired
    } catch (e: PushKeyException.Integrity) {
        KeyPreparation.Failed(e.message ?: "P-256 key integrity failure")
    } catch (e: PushKeyException.Storage) {
        KeyPreparation.Failed(e.message ?: "P-256 key storage failure")
    } catch (e: Exception) {
        KeyPreparation.Failed(e.message ?: "P-256 key preparation failure")
    }

    private fun newIntent(
        accountRef: String,
        key: PushAssociationKey
    ): PushAssociationIntent {
        val now = clock()
        return PushAssociationIntent(
            accountRef = accountRef,
            installationId = key.installationId,
            keyDigest = key.keyDigest,
            idempotencyKey = idGenerator(),
            phase = PushAssociationPhase.START_PENDING,
            createdAtEpochMillis = now,
            updatedAtEpochMillis = now
        )
    }

    private suspend fun persist(intent: PushAssociationIntent): Boolean = try {
        store.save(intent)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private suspend fun startTransportFailure(
        intent: PushAssociationIntent,
        accountRef: String,
        error: PushAssociationTransportException
    ): PushAssociationStartResult {
        val switched = currentAccountRef() != accountRef
        val updated = intent.copy(
            phase = if (switched) {
                PushAssociationPhase.ACCOUNT_CHANGED
            } else {
                PushAssociationPhase.RESULT_UNKNOWN
            },
            lastError = error.message,
            updatedAtEpochMillis = clock()
        )
        if (!persist(updated)) {
            return PushAssociationStartResult.Failed(
                "Unable to persist association state",
                updated
            )
        }
        return if (switched) {
            PushAssociationStartResult.AccountChanged(updated)
        } else {
            PushAssociationStartResult.ResultUnknown(updated)
        }
    }

    private suspend fun startUnexpectedFailure(
        intent: PushAssociationIntent,
        accountRef: String,
        error: Exception
    ): PushAssociationStartResult {
        val switched = currentAccountRef() != accountRef
        val updated = intent.copy(
            phase = if (switched) {
                PushAssociationPhase.ACCOUNT_CHANGED
            } else {
                PushAssociationPhase.FAILED
            },
            lastError = error.message,
            updatedAtEpochMillis = clock()
        )
        if (!persist(updated)) {
            return PushAssociationStartResult.Failed(
                "Unable to persist association state",
                updated
            )
        }
        return if (switched) {
            PushAssociationStartResult.AccountChanged(updated)
        } else {
            PushAssociationStartResult.Failed(
                error.message ?: "Association start failed",
                updated
            )
        }
    }

    private suspend fun confirmTransportFailure(
        intent: PushAssociationIntent,
        accountRef: String,
        error: PushAssociationTransportException
    ): PushAssociationConfirmResult {
        val switched = currentAccountRef() != accountRef
        val updated = intent.copy(
            phase = if (switched) {
                PushAssociationPhase.ACCOUNT_CHANGED
            } else {
                PushAssociationPhase.RESULT_UNKNOWN
            },
            lastError = error.message,
            updatedAtEpochMillis = clock()
        )
        if (!persist(updated)) {
            return PushAssociationConfirmResult.Failed(
                "Unable to persist association state",
                updated
            )
        }
        return if (switched) {
            PushAssociationConfirmResult.AccountChanged(updated)
        } else {
            PushAssociationConfirmResult.ResultUnknown(updated)
        }
    }

    private suspend fun confirmUnexpectedFailure(
        intent: PushAssociationIntent,
        accountRef: String,
        error: Exception
    ): PushAssociationConfirmResult {
        val switched = currentAccountRef() != accountRef
        val updated = intent.copy(
            phase = if (switched) {
                PushAssociationPhase.ACCOUNT_CHANGED
            } else {
                PushAssociationPhase.FAILED
            },
            lastError = error.message,
            updatedAtEpochMillis = clock()
        )
        if (!persist(updated)) {
            return PushAssociationConfirmResult.Failed(
                "Unable to persist association state",
                updated
            )
        }
        return if (switched) {
            PushAssociationConfirmResult.AccountChanged(updated)
        } else {
            PushAssociationConfirmResult.Failed(
                error.message ?: "Association confirmation failed",
                updated
            )
        }
    }

    private sealed interface KeyPreparation {
        data class Ready(
            val key: PushAssociationKey
        ) : KeyPreparation

        object RecoveryRequired : KeyPreparation

        data class Failed(
            val message: String
        ) : KeyPreparation
    }
}
