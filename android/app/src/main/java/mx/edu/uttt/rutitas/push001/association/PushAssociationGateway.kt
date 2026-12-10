package mx.edu.uttt.rutitas.push001.association

import java.util.UUID

interface PushAssociationGateway {
    suspend fun start(request: PushAssociationStartRequest): PushAssociationChallenge

    suspend fun confirm(request: PushAssociationConfirmRequest): PushAssociationBinding
}

class SimulatedPushAssociationGateway(
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) : PushAssociationGateway {
    override suspend fun start(
        request: PushAssociationStartRequest
    ): PushAssociationChallenge {
        val id = idGenerator()
        return PushAssociationChallenge(
            challengeId = "sim-challenge-$id",
            nonce = "sim-nonce-$id",
            expiresAtUtc = null
        )
    }

    override suspend fun confirm(
        request: PushAssociationConfirmRequest
    ): PushAssociationBinding = PushAssociationBinding(
        bindingId = "sim-binding-${idGenerator()}",
        etag = null,
        proofTicket = null
    )
}
