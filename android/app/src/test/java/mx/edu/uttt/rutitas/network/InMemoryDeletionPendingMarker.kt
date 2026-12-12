package mx.edu.uttt.rutitas.network

/** Marca en memoria para pruebas unitarias (opcion A). */
class InMemoryDeletionPendingMarker(initial: String? = null) : DeletionPendingMarker {
    @Volatile var account: String? = initial
    /** Solo para pruebas: que cuenta quedo marcada. */
    fun pendingAccount(): String? = account
    override fun isPending(accountId: String): Boolean = account == accountId
    override fun mark(accountId: String) { account = accountId }
    override fun clearIf(accountId: String) { if (account == accountId) account = null }
}
