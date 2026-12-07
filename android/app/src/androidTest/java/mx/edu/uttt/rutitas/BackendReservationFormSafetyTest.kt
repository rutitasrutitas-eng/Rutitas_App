package mx.edu.uttt.rutitas

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import mx.edu.uttt.rutitas.ui.screens.SelectedTripCard
import mx.edu.uttt.rutitas.ui.screens.qaPreviewTrip058
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackendReservationFormSafetyTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bookingRemainsDisabledAfterValidSelection() {
        composeRule.setContent {
            MaterialTheme {
                SelectedTripCard(
                    trip = qaPreviewTrip058(),
                    onClose = {}
                )
            }
        }

        val reserveButton =
            composeRule.onNodeWithText("Reservar asiento")

        reserveButton.assertIsNotEnabled()

        composeRule.onNodeWithText("El Carmen")
            .performClick()

        composeRule.onNodeWithText(
            "Punto de encuentro seleccionado"
        ).assertExists()

        reserveButton.assertIsNotEnabled()
    }
}