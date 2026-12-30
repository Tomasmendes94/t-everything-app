package io.github.tomasmendes94.everything.wear

import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.types.argb

// The colours of T on the phone, on the black of a watch.
internal const val INK = 0xFF102C42
internal const val NAVY = 0xFF143D70
internal const val MINT = 0xFFDCF5EA
internal const val AMBER = 0xFF87450B
internal const val SAND = 0xFFFFE8CC
internal const val BLUSH = 0xFFFFE5E8
internal const val WATER = 0xFFA6DDE9
internal const val SEA = 0xFF22B7A1
internal const val STOP = 0xFFFF753A
internal const val WHITE = 0xFFFFFFFF

val TileColors = ColorScheme(
    primary = MINT.argb,
    onPrimary = INK.argb,
    surfaceContainer = NAVY.argb,
    onSurface = WHITE.argb,
    onSurfaceVariant = WATER.argb,
    error = BLUSH.argb,
    onError = INK.argb,
)
