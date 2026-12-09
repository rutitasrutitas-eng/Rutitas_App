package mx.edu.uttt.rutitas.profilephoto

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendUserDto
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Response
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

class ProfilePhotoViewModelTest {

    private class FakeApi : ProfilePhotoApiService {
        var calls = 0
        var gate: CompletableDeferred<Unit>? = null
        var next: () -> Response<ProfilePhotoWire> = { Response.success(ProfilePhotoWire("ph_1")) }

        override suspend fun replaceMyProfilePhoto(
            authorization: String,
            binding: BackendSessionBinding,
            image: MultipartBody.Part
        ): Response<ProfilePhotoWire> {
            calls++
            gate?.await()
            return next()
        }
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private val photo = bytes(0xFF, 0xD8, 0xFF, 0xDB, 0, 4, 1, 1, 0xFF, 0xDA, 0, 2, 0x12, 0xFF, 0xD9)

    private val api = FakeApi()
    private val session = BackendSessionState()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        session.beginSession(user("photo-a"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun user(id: String) = BackendUserDto(
        id, "$id@example.invalid", "Synthetic", null, "USER", "2026-01-01T00:00:00Z"
    )

    private fun viewModel(enabled: Boolean = true): ProfilePhotoViewModel {
        val tokenStore = Mockito.mock(SecureTokenStore::class.java)
        Mockito.`when`(tokenStore.read()).thenReturn("synthetic-token")
        return ProfilePhotoViewModel(
            ProfilePhotoRepository(
                api, session, tokenStore, enabled, dispatcher = UnconfinedTestDispatcher()
            ),
            session,
            UnconfinedTestDispatcher()
        )
    }

    private fun open(data: ByteArray): () -> InputStream? = { ByteArrayInputStream(data) }

    @Test
    fun successfulUploadShowsConfirmation() {
        val vm = viewModel()
        vm.upload(open(photo))

        val state = vm.state.value
        assertFalse(state.uploading)
        assertEquals("ph_1", state.photoId)
        assertEquals("Foto de perfil actualizada.", state.message)
        assertFalse(state.isError)
    }

    @Test
    fun rejectionIsShownAsError() {
        api.next = {
            Response.error(
                422,
                """{"code":"PHOTO_POLICY_REJECTED","reason":"Contenido no permitido."}"""
                    .toResponseBody("application/problem+json".toMediaType())
            )
        }
        val vm = viewModel()
        vm.upload(open(photo))

        val state = vm.state.value
        assertTrue(state.isError)
        assertTrue(state.rejected)
        assertTrue(state.message!!.contains("Contenido no permitido."))
        assertNull(state.photoId)
    }

    @Test
    fun oversizedOrUnreadableFilesAreNotSent() {
        val vm = viewModel()
        vm.upload(open(ByteArray(ProfilePhotoPreparer.MAX_BYTES + 1)))
        assertEquals(ProfilePhotoFailure.TooLarge.userMessage, vm.state.value.message)

        vm.upload { null }
        assertEquals(ProfilePhotoFailure.UnreadableImage.userMessage, vm.state.value.message)

        vm.upload { throw IOException("sin acceso") }
        assertEquals(ProfilePhotoFailure.UnreadableImage.userMessage, vm.state.value.message)
        assertEquals(0, api.calls)
    }

    @Test
    fun secondTapWhileUploadingIsIgnored() = runBlocking<Unit> {
        api.gate = CompletableDeferred()
        val vm = viewModel()
        vm.upload(open(photo))
        vm.upload(open(photo))

        assertTrue(vm.state.value.uploading)
        assertEquals(1, api.calls)
        api.gate!!.complete(Unit)
    }

    @Test
    fun accountChangeClearsThePhotoState() {
        val vm = viewModel()
        vm.upload(open(photo))
        assertEquals("ph_1", vm.state.value.photoId)

        session.beginSession(user("photo-b"))

        assertEquals(ProfilePhotoUiState(enabled = true), vm.state.value)
    }

    @Test
    fun disabledBuildIgnoresUploads() {
        val vm = viewModel(enabled = false)
        vm.upload(open(photo))

        assertFalse(vm.state.value.enabled)
        assertNull(vm.state.value.message)
        assertEquals(0, api.calls)
    }
}
