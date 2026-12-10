package mx.edu.uttt.rutitas.maps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import mx.edu.uttt.rutitas.ui.theme.RutitasTheme

/** Entrada manual a la pantalla de puntos. Solo se compila en labMapsQa. */
@AndroidEntryPoint
class MapsLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RutitasTheme {
                TripPointsScreen(onBack = { finish() })
            }
        }
    }
}
