package mx.edu.uttt.rutitas.viewmodel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.network.BackendUserDto
import mx.edu.uttt.rutitas.repository.BackendProfileRepository
import mx.edu.uttt.rutitas.repository.PhoneAction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

@OptIn(ExperimentalCoroutinesApi::class)
class BackendProfileViewModelTest {

    @Before
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    private fun user(name: String) = BackendUserDto(
        id = "test-user-001",
        email = "prueba@uttt.edu.mx",
        displayName = name,
        phone = null,
        role = "student",
        createdAt = "2026-12-02T00:00:00Z"
    )

    @Test
    fun getSuccessStopsLoadingAndSaving() = runTest {
        val repository = Mockito.mock(
            BackendProfileRepository::class.java
        )

        val profile = user("Perfil de prueba")

        runBlocking {
            Mockito.`when`(repository.getProfile())
                .thenReturn(profile)
        }

        val session = BackendSessionState()
        session.beginSession(profile)

        val viewModel = BackendProfileViewModel(
            repository,
            session
        )

        advanceUntilIdle()

        val state = viewModel.ui.value

        assertFalse("GET debe finalizar loading", state.loading)
        assertFalse("GET no debe dejar saving", state.saving)
        assertEquals("Perfil de prueba", state.displayName)
        assertEquals("", state.phone)
        assertNull(state.error)
    }

    @Test
    fun patchSuccessStopsLoadingAndSaving() = runTest {
        val repository = Mockito.mock(
            BackendProfileRepository::class.java
        )

        val initial = user("Nombre anterior")
        val updated = user("Nombre nuevo")

        runBlocking {
            Mockito.`when`(repository.getProfile())
                .thenReturn(initial)

            Mockito.`when`(
                repository.updateProfile(
                    "Nombre nuevo",
                    PhoneAction.KEEP,
                    ""
                )
            ).thenReturn(updated)
        }

        val session = BackendSessionState()
        session.beginSession(initial)

        val viewModel = BackendProfileViewModel(
            repository,
            session
        )

        advanceUntilIdle()

        assertFalse(viewModel.ui.value.loading)

        viewModel.changeName("Nombre nuevo")
        viewModel.save()

        advanceUntilIdle()

        val state = viewModel.ui.value

        assertFalse("PATCH debe finalizar loading", state.loading)
        assertFalse("PATCH debe finalizar saving", state.saving)
        assertEquals("Nombre nuevo", state.displayName)
        assertEquals(
            "Perfil actualizado correctamente.",
            state.message
        )
        assertNull(state.error)
        assertTrue(session.user.value != null)
    }
}
