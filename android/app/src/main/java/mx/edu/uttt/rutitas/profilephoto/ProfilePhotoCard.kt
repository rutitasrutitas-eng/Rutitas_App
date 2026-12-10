package mx.edu.uttt.rutitas.profilephoto

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.edu.uttt.rutitas.ui.components.InfoCard
import mx.edu.uttt.rutitas.ui.components.PrimaryButton
import mx.edu.uttt.rutitas.ui.components.SecondaryButton

/**
 * Tarjeta para ver, elegir, subir y quitar la foto de perfil. No se integra en
 * la pantalla de perfil desde aqui: esa pantalla y la sesion son de DaRa.
 */
@Composable
fun ProfilePhotoCard(
    modifier: Modifier = Modifier,
    viewModel: ProfilePhotoViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (!state.enabled) return

    val resolver = LocalContext.current.applicationContext.contentResolver
    // El selector de fotos del sistema no requiere permiso de almacenamiento.
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.upload { resolver.openInputStream(uri) }
    }
    val bitmap = remember(state.photo) { state.photo?.let { decodePreview(it.bytes) } }

    InfoCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Foto de perfil", style = MaterialTheme.typography.titleMedium)
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = "Tu foto de perfil",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(96.dp).clip(CircleShape)
                )
            }
            Text(
                "JPEG o PNG de hasta 4 MB. Quitamos la ubicacion de la foto y " +
                    "el servidor la revisa antes de guardarla.",
                style = MaterialTheme.typography.bodySmall
            )
            PrimaryButton(
                text = when (state.task) {
                    ProfilePhotoTask.UPLOADING -> "Subiendo..."
                    ProfilePhotoTask.LOADING -> "Cargando..."
                    else -> if (state.photo == null) "Elegir foto" else "Cambiar foto"
                },
                loading = state.busy,
                onClick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )
            if (state.photo != null) {
                SecondaryButton(
                    text = if (state.task == ProfilePhotoTask.REMOVING) "Quitando..." else "Quitar foto",
                    enabled = !state.busy,
                    onClick = viewModel::remove
                )
            }
            state.message?.let {
                Text(
                    it,
                    color = if (state.isError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** Decodifica reducida a unos 512 px para no gastar memoria con fotos grandes. */
private fun decodePreview(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / (sample * 2) >= 512) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}
