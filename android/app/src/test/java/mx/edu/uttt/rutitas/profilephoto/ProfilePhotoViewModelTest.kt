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
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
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

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private val photo = bytes(0xFF, 0xD8, 0xFF, 0xDB, 0, 4, 1, 1, 0xFF, 0xDA, 0, 2, 0x12, 0xFF, 0xD9)
    private val serverPhoto = bytes(0xFF, 0xD8, 0xFF, 0xDB, 0, 4, 2, 2, 0xFF, 0xDA, 0, 2, 0x34, 0xFF, 0xD9)

    private inner class FakeApi : ProfilePhotoApiService {
        var puts = 0
        var gets = 0
        var deletes = 0
        var gate: CompletableDeferred<Unit>? = null
        var put: () -> Response<ProfilePhotoWire> = {
            Response.success(ProfilePhotoWire("ph_1", "2026-12-09T07:40:00Z", "image/jpeg", 15))
        }
        var get: () -> Response<ResponseBody> = { notFound() }

        override suspend fun replaceMyProfilePhoto(
            authorization: String,
            binding: BackendSessionBinding,
            image: MultipartBody.Part
        ): Response<ProfilePhotoWire> {
            puts++
            gate?.await()
            return put()
        }

        override suspend fun getMyProfilePhoto(
            authorization: String,
            binding: BackendSessionBinding
        ): Response<ResponseBody> {
            gets++
            return get()
        }

        override suspend fun deleteMyProfilePhoto(
            authorization: String,
            binding: BackendSessionBinding
        ): Response<Unit> {
            deletes++
            return Response.success(204, Unit)
        }
    }

    private fun notFound(): Response<ResponseBody> =
        Response.error(404, "".toResponseBody("application/problem+json".toMediaType()))

    private fun found(): Response<ResponseBody> =
        Response.success(serverPhoto.toResponseBody("image/jpeg".toMediaType()))

    private val api = FakeApi()
    private val session = BackendSessionState()
    private val tokenStore = Mockito.mock(SecureTokenStore::class.java)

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
    fun openingLoadsThePersistedPhoto() {
        api.get = { found() }
        val vm = viewModel()

        assertEquals(1, api.gets)
        assertArrayEquals(serverPhoto, vm.state.value.photo!!.bytes)
        assertNull(vm.state.value.message)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun missingPhotoLoadsQuietly() {
        val vm = viewModel()

        assertNull(vm.state.value.photo)
        assertNull(vm.state.value.message)
    }

    @Test
    fun successfulUploadShowsTheLocalCopyImmediately() {
        val vm = viewModel()
        vm.upload(open(photo))

        val state = vm.state.value
        assertFalse(state.busy)
        assertArrayEquals(photo, state.photo!!.bytes)
        assertEquals("Foto de perfil actualizada.", state.message)
        assertFalse(state.isError)
    }

    @Test
    fun rejectionKeepsThePreviousPhotoAndShowsTheFixedMessage() {
        api.get = { found() }
        api.put = {
            Response.error(
                422,
                """{"title":"Profile photo rejected","status":422,"code":"PHOTO_POLICY_REJECTED"}"""
                    .toResponseBody("application/problem+json".toMediaType())
            )
        }
        val vm = viewModel()
        vm.upload(open(photo))

        val state = vm.state.value
        assertTrue(state.isError)
        assertTrue(state.rejected)
        assertEquals("La foto no cumple la politica de contenido. Elige otra imagen.", state.message)
        assertArrayEquals(serverPhoto, state.photo!!.bytes)
    }

    @Test
    fun removeClearsTheLocalCopyAfter204() {
        api.get = { found() }
        val vm = viewModel()
        vm.remove()

        assertEquals(1, api.deletes)
        assertNull(vm.state.value.photo)
        assertEquals("Foto de perfil eliminada.", vm.state.value.message)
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
        assertEquals(0, api.puts)
    }

    @Test
    fun secondTapWhileUploadingIsIgnored() = runBlocking<Unit> {
        api.gate = CompletableDeferred()
        val vm = viewModel()
        vm.upload(open(photo))
        vm.upload(open(photo))
        vm.remove()

        assertEquals(ProfilePhotoTask.UPLOADING, vm.state.value.task)
        assertEquals(1, api.puts)
        assertEquals(0, api.deletes)
        api.gate!!.complete(Unit)
    }

    @Test
    fun accountChangeDiscardsTheLocalCopyAndReloads() {
        val vm = viewModel()
        vm.upload(open(photo))
        assertTrue(vm.state.value.photo != null)

        session.beginSession(user("photo-b"))

        assertEquals(ProfilePhotoUiState(enabled = true), vm.state.value)
        assertEquals(2, api.gets)
    }

    @Test
    fun logoutDiscardsTheLocalCopy() {
        api.get = { found() }
        val vm = viewModel()
        assertTrue(vm.state.value.photo != null)

        Mockito.`when`(tokenStore.read()).thenReturn(null)
        session.clear()

        assertNull(vm.state.value.photo)
        assertNull(vm.state.value.message)
    }

    @Test
    fun disabledBuildDoesNothing() {
        val vm = viewModel(enabled = false)
        vm.upload(open(photo))
        vm.remove()

        assertFalse(vm.state.value.enabled)
        assertNull(vm.state.value.message)
        assertEquals(0, api.puts + api.gets + api.deletes)
    }
}
