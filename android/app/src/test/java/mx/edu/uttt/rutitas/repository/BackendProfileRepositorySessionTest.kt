package mx.edu.uttt.rutitas.repository

import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendApiService
import mx.edu.uttt.rutitas.network.BackendUserDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.mockito.Mockito
import java.util.concurrent.atomic.AtomicBoolean

class BackendProfileRepositorySessionTest {
    private fun user(id: String, name: String) = BackendUserDto(
        id = id,
        email = "$id@example.invalid",
        displayName = name,
        phone = null,
        role = "USER",
        createdAt = "2026-01-01T00:00:00Z"
    )

    @Test
    fun lateProfileResponseCannotReplaceTheNextAccount() = runBlocking {
        val accountA = user("account-a", "A")
        val accountB = user("account-b", "B")
        val session = BackendSessionState().apply { beginSession(accountA) }
        val api = Mockito.mock(BackendApiService::class.java)
        val tokenStore = Mockito.mock(SecureTokenStore::class.java)
        val releaseLateResponse = AtomicBoolean(false)
        Mockito.`when`(tokenStore.read()).thenReturn("synthetic-token-a")
        Mockito.`when`(api.getMyProfile()).thenAnswer {
            if (releaseLateResponse.get()) session.beginSession(accountB)
            accountA
        }
        val repository = BackendProfileRepository(api, tokenStore, session)

        releaseLateResponse.set(true)
        assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.getProfile() }
        }

        assertEquals("account-b", session.user.value?.id)
        assertEquals("B", session.user.value?.displayName)
    }
}
