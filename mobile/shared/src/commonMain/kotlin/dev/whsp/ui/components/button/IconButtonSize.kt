package dev.whsp.ui.components.button

import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The web's square icon buttons: `icon-xs` 24 px, `icon-sm` and `icon` 32 px, `icon-lg` 36 px. */
enum class IconButtonSize(internal val size: Dp, internal val icon: Dp) {
    Xs(24.dp, 12.dp),
    Sm(32.dp, 16.dp),
    Default(32.dp, 16.dp),
    Lg(36.dp, 16.dp),
}
