package mx.edu.uttt.rutitas.network

import java.util.Collections

/** Marca en memoria para pruebas unitarias (opcion A): una marca independiente por cuenta. */
class InMemoryDeletionPendingMarker(vararg initial: String) : DeletionPendingMarker {
    private val accounts: MutableSet<String> = Collections.synchronizedSet(linkedSetOf(*initial))
    /** Solo para pruebas: todas las cuentas marcadas. */
    fun pendingAccounts(): Set<String> = synchronized(accounts) { accounts.toSet() }
    /** Solo para pruebas: la cuenta marcada cuando hay exactamente una (null si hay 0 o varias). */
    fun pendingAccount(): String? = pendingAccounts().singleOrNull()
    override fun isPending(accountId: String): Boolean = accountId in accounts
    override fun mark(accountId: String): Boolean { accounts.add(accountId); return true }
    override fun clearIf(accountId: String): Boolean { accounts.remove(accountId); return true }
}
