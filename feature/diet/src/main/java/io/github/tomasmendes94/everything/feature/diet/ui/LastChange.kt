package io.github.tomasmendes94.everything.feature.diet.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The last thing you did with one tap that you may not have meant. Whichever screen you are on then offers to
 * undo it for a few seconds: in Health at the bottom, on Today in the card.
 */
internal class LastChange {
    class Change(val text: String, val undo: () -> Unit)

    var change by mutableStateOf<Change?>(null)
        private set

    fun set(text: String, undo: () -> Unit) {
        change = Change(text, undo)
    }

    /** Does nothing when there is a newer one by now. */
    fun forget(old: Change) {
        if (change === old) change = null
    }
}
