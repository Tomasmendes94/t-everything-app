package io.github.tomasmendes94.everything.feature.birthdays.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.ui.TIcon
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tag
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.birthdays.data.WishStatus

@Composable
fun StatusTag(status: WishStatus) = when (status) {
    WishStatus.SENT -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TIcon(TIcons.Check, null, Modifier.size(20.dp), tint = Tone.Good.ink)
        Tag("Sent", Tone.Good)
    }
    WishStatus.SKIPPED -> Tag("Skipped", Tone.Plain)
}
