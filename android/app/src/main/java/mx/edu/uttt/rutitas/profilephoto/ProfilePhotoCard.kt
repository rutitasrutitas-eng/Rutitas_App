package mx.edu.uttt.rutitas.profilephoto

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.edu.uttt.rutitas.ui.components.InfoCard
import mx.edu.uttt.rutitas.ui.components.PrimaryButton

/**
 * Tarjeta para elegir y subir la foto de perfil. No se integra en la pantalla
 * de perfil desde aqui: esa pantalla y la sesion son responsabilidad de DaRa.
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

    InfoCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Foto de perfil", style = MaterialTheme.typography.titleMedium)
            Text(
                "JPEG o PNG de hasta 4 MB. Quitamos la ubicacion de la foto y " +
                    "el servidor la revisa antes de publicarla.",
                style = MaterialTheme.typography.bodySmall
            )
            PrimaryButton(
                text = if (state.uploading) "Subiendo..." else "Elegir foto",
                loading = state.uploading,
                onClick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )
            state.message?.let {
                Text(
                    it,
                    color = if (state.isError)
                        MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
