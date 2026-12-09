package mx.edu.uttt.rutitas

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import mx.edu.uttt.rutitas.network.BackendRecurringPickupPointDto
import mx.edu.uttt.rutitas.network.BackendRecurringLocationDto
import mx.edu.uttt.rutitas.ui.components.BackendPickupPointSelector
import mx.edu.uttt.rutitas.ui.components.BackendSeatSelector
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackendReservationSelectorsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun seatsIncreaseUntilAvailableLimit() {
        composeRule.setContent {
            var seats by remember { mutableIntStateOf(1) }

            MaterialTheme {
                BackendSeatSelector(
                    selectedSeats = seats,
                    availableSeats = 3,
                    onSeatsChange = { seats = it }
                )
            }
        }

        val add = composeRule.onNodeWithContentDescription(
            "Agregar asiento"
        )

        add.performClick()
        add.performClick()

        composeRule.onNodeWithText("3 disponibles").assertExists()
        add.assertIsNotEnabled()
    }

    @Test
    fun seatsCanDecreaseButNotBelowOne() {
        composeRule.setContent {
            var seats by remember { mutableIntStateOf(2) }

            MaterialTheme {
                BackendSeatSelector(
                    selectedSeats = seats,
                    availableSeats = 3,
                    onSeatsChange = { seats = it }
                )
            }
        }

        val remove = composeRule.onNodeWithContentDescription(
            "Quitar asiento"
        )

        remove.assertIsEnabled()
        remove.performClick()
        remove.assertIsNotEnabled()
    }

    @Test
    fun pickupSelectionPreservesBackendId() {
        var selectedId: String? = null

        composeRule.setContent {
            var selection by remember {
                mutableStateOf<String?>(null)
            }

            MaterialTheme {
                BackendPickupPointSelector(
                    points = previewPoints(),
                    selectedPointId = selection,
                    onPointSelected = {
                        selection = it
                        selectedId = it
                    }
                )
            }
        }

        composeRule.onNodeWithText("El Carmen").performClick()

        composeRule.runOnIdle {
            assertEquals("QA_PICKUP_2", selectedId)
        }
    }

    @Test
    fun emptyPickupListShowsUnavailableMessage() {
        composeRule.setContent {
            MaterialTheme {
                BackendPickupPointSelector(
                    points = emptyList(),
                    selectedPointId = null,
                    onPointSelected = {}
                )
            }
        }

        composeRule.onNodeWithText(
            "Este viaje no tiene puntos de abordaje disponibles."
        ).assertExists()
    }

    private fun previewPoints(): List<BackendRecurringPickupPointDto> {
        fun location(name: String) = BackendRecurringLocationDto(name, 19.0, -99.0)

        return listOf(
            BackendRecurringPickupPointDto(
                pickupPointId = "QA_PICKUP_1",
                location = location("Centro de Tepeji"),
                order = 0
            ),
            BackendRecurringPickupPointDto(
                pickupPointId = "QA_PICKUP_2",
                location = location("El Carmen"),
                order = 1
            )
        )
    }
}
