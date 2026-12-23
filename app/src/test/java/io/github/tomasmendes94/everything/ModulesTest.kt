package io.github.tomasmendes94.everything

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ModulesTest {
    /** Fails to compile when the contract asks for something a feature cannot give. */
    @Test
    fun `a feature can implement the contract`() = runTest {
        val day = LocalDate.of(2027, 1, 4)
        assertEquals(listOf("sample-2027-01-04"), SampleModule.reminders(day, day).map { it.id })
    }

    private object SampleModule : FeatureModule {
        override val id = "sample"
        override val title = "Sample"
        override val icon = ImageVector.Builder("sample", 24.dp, 24.dp, 24f, 24f).build()
        override fun NavGraphBuilder.screens(nav: NavController) = composable("sample/home") {}

        @Composable
        override fun TodayCard(nav: NavController) = Unit

        override suspend fun reminders(from: LocalDate, to: LocalDate) =
            listOf(
                Reminder(
                    "sample-$from", from.atTime(9, 0), to.atTime(23, 0), "Sample", "Text",
                    ReminderChannel("sample", "Sample", "", urgent = false), route = "sample/home",
                ),
            )
    }
}
