package io.github.tomasmendes94.everything.feature.diet.ui

import android.Manifest
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.tomasmendes94.everything.core.ui.SectionCard
import io.github.tomasmendes94.everything.core.ui.StatusRow
import io.github.tomasmendes94.everything.core.ui.rememberPermissionRequest
import io.github.tomasmendes94.everything.feature.diet.data.Bookings
import kotlinx.coroutines.launch

/** Whether T may read your calendar, and a function to ask for it. Looks again for classes whenever you come back to this screen. */
@Composable
internal fun rememberCalendarAccess(bookings: Bookings): Pair<Boolean, () -> Unit> {
    var isAllowed by remember { mutableStateOf(bookings.isAllowed) }
    val scope = rememberCoroutineScope()
    fun look() {
        isAllowed = bookings.isAllowed
        scope.launch { bookings.refresh() }
    }
    val request = rememberPermissionRequest(Manifest.permission.READ_CALENDAR) { look() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { look() }
    return isAllowed to request
}

@Composable
internal fun BookingsSection(bookings: Bookings) {
    val (isAllowed, request) = rememberCalendarAccess(bookings)
    SectionCard("Classes you booked") {
        Text("T finds them in the calendar of this device, where Urban Sports Club puts them. If you cancel a class, delete it from your calendar too.")
        StatusRow(isAllowed, "Calendar", "T may not read it yet.", fix = request)
    }
}
