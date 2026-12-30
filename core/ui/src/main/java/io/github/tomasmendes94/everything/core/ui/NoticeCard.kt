package io.github.tomasmendes94.everything.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Explains something that isn't working (e.g. a denied permission) with a button to fix it. */
@Composable
fun NoticeCard(title: String, body: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) = Note(Tone.Bad, body, modifier, title, action, onAction = onAction)
