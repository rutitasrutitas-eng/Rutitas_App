package mx.edu.uttt.rutitas.data

import mx.edu.uttt.rutitas.model.Session
import mx.edu.uttt.rutitas.model.UserProfile
import mx.edu.uttt.rutitas.model.UserType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ANDROID-071.15: la generación de sesión distingue cada inicio de sesión. */
class SessionManagerGenerationTest {

    private val a = UserProfile(981001L, "Cuenta A", "a@example.invalid", UserType.ALUMNO)
    private val b = UserProfile(981002L, "Cuenta B", "b@example.invalid", UserType.ALUMNO)

    private fun loggedIn(user: UserProfile) = SessionManager().apply { update { Session(user = user) } }

    @Test
    fun withoutSessionThereIsNoOwner() {
        val sm = SessionManager()
        assertNull(sm.owner())
        assertFalse(sm.isCurrent(null))
    }

    @Test
    fun changesInsideTheSameSessionKeepTheOwner() {
        val sm = loggedIn(a)
        val owner = sm.owner()!!
        sm.update { it.copy(zone = "Tula", privacyAccepted = true) }
        assertTrue(sm.isCurrent(owner))
        assertEquals(owner, sm.owner())
    }

    @Test
    fun switchingAccountInvalidatesTheOwner() {
        val sm = loggedIn(a)
        val owner = sm.owner()!!
        sm.update { Session(user = b) }
        assertFalse(sm.isCurrent(owner))
    }

    @Test
    fun returningToTheSameAccountIsAnotherSession() {
        val sm = loggedIn(a)
        val owner = sm.owner()!!
        sm.update { Session(user = b) }
        sm.update { Session(user = a) }
        assertEquals(a.id, sm.current.user?.id)
        assertFalse(sm.isCurrent(owner))
    }

    @Test
    fun logoutAndLoginWithTheSameAccountIsAnotherSession() {
        val sm = loggedIn(a)
        val owner = sm.owner()!!
        sm.update { Session() }
        assertFalse(sm.isCurrent(owner))
        sm.update { Session(user = a) }
        assertFalse(sm.isCurrent(owner))
        assertTrue(sm.isCurrent(sm.owner()))
    }

    @Test
    fun updateIfCurrentOnlyAppliesToTheOwnerSession() {
        val sm = loggedIn(a)
        val owner = sm.owner()!!
        assertTrue(sm.updateIfCurrent(owner) { it.copy(zone = "A") })
        assertEquals("A", sm.current.zone)
        sm.update { Session(user = b) }
        assertFalse(sm.updateIfCurrent(owner) { it.copy(zone = "no") })
        assertNull(sm.current.zone)
    }

    @Test
    fun concurrentUpdatesInTheSameSessionKeepTheOwner() {
        val sm = loggedIn(a)
        val owner = sm.owner()!!
        val threads = (1..4).map { n ->
            Thread { repeat(500) { sm.update { it.copy(entryTime = "$n:$it") } } }
        }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        assertTrue(sm.isCurrent(owner))
    }
    @Test
    fun anOperationFromAPreviousProcessNeverMatches() {
        val before = loggedIn(a)
        val oldOwner = before.owner()!!
        // Nuevo proceso: nueva instancia, misma cuenta y misma generación numérica.
        val after = loggedIn(a)
        val newOwner = after.owner()!!
        assertEquals(oldOwner.userId, newOwner.userId)
        assertEquals(oldOwner.generation, newOwner.generation)
        assertFalse(after.isCurrent(oldOwner))
        assertTrue(after.isCurrent(newOwner))
    }
}
