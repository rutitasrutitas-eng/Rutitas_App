package mx.edu.uttt.rutitas.data

import mx.edu.uttt.rutitas.network.BackendUserDto
import org.junit.Assert.*
import org.junit.Test

class BackendSessionStateTest {
    private fun user(id: String) = BackendUserDto(
        id = id,
        email = "$id@example.invalid",
        displayName = "Synthetic",
        phone = null,
        role = "USER",
        createdAt = "2026-01-01T00:00:00Z"
    )

    @Test fun accountChangeInvalidatesBoundRequestsAndLateUiUpdates() {
        val session = BackendSessionState()
        session.beginSession(user("account-a"))
        val revisionA = session.currentRevision()
        val bindingA = session.bind("synthetic-token-a")

        session.beginSession(user("account-b"))
        var staleUpdateApplied = false

        assertFalse(session.isCurrent(bindingA))
        assertFalse(session.ifCurrentRevision(revisionA) { staleUpdateApplied = true })
        assertFalse(staleUpdateApplied)
        assertFalse(bindingA.matchesToken("synthetic-token-b"))
        assertFalse(bindingA.toString().contains("synthetic-token-a"))
    }

    @Test fun logoutInvalidatesThePreviousRevision() {
        val session = BackendSessionState()
        session.beginSession(user("account-a"))
        val previous = session.currentRevision()
        session.clear()

        assertNull(session.user.value)
        assertFalse(session.isCurrentRevision(previous))
        assertTrue(session.currentRevision() > previous)
    }

    @Test fun staleUiRevisionCannotBindARequestToTheNextAccount() {
        val session = BackendSessionState()
        session.beginSession(user("account-a"))
        val oldRevision = session.currentRevision()
        session.beginSession(user("account-b"))

        assertThrows(IllegalStateException::class.java) {
            session.bind("synthetic-token-b", expectedRevision = oldRevision)
        }
        assertEquals("account-b", session.bind("synthetic-token-b").accountId)
    }

    @Test fun profileRefreshDoesNotCreateANewSessionGeneration() {
        val session = BackendSessionState()
        session.beginSession(user("account-a"))
        val revision = session.currentRevision()
        val binding = session.bind("synthetic-token-a")

        session.setUser(user("account-a").copy(displayName = "Updated"))

        assertEquals(revision, session.currentRevision())
        assertTrue(session.isCurrent(binding))
        assertEquals("Updated", session.user.value?.displayName)
    }

    @Test fun loggingIntoSameAccountCreatesANewSessionGeneration() {
        val session = BackendSessionState()
        session.beginSession(user("account-a"))
        val oldBinding = session.bind("synthetic-token-a")
        val oldRevision = session.currentRevision()

        session.beginSession(user("account-a"))

        assertTrue(session.currentRevision() > oldRevision)
        assertFalse(session.isCurrent(oldBinding))
    }
}
