package mx.edu.uttt.rutitas.network

/**
 * Contrato candidato de emision de credenciales.
 * Exclusivo de Testing aislado.
 */
data class BackendIdempotencyIssueRequestDto(
    val intentId: String,
    val operation: String,
    val fingerprint: String,
    val resourceId: String? = null
)

data class BackendIdempotencyIssueResultDto(
    val intentId: String,
    val idempotencyKey: String,
    val issuedAtUtc: String,
    val admissionExpiresAtUtc: String
) {
    override fun toString(): String = "BackendIdempotencyIssueResultDto([redacted])"
}