package dev.whsp.ui.components.button

import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The web's button sizes: their height, side padding, gap between icon and text, and icon size. */
enum class ButtonSize(internal val height: Dp, internal val padding: Dp, internal val gap: Dp, internal val icon: Dp) {
    /** `size="xs"`: 24 px, `text-xs`. */
    Xs(24.dp, 8.dp, 4.dp, 12.dp),

    /** `size="sm"`: 32 px, 0.8rem text. */
    Sm(32.dp, 10.dp, 4.dp, 14.dp),

    /** The default: 36 px, `text-sm`, the inputs' height, so a field and its button line up. */
    Default(36.dp, 14.dp, 6.dp, 16.dp),

    /** `size="lg"`: 40 px. */
    Lg(40.dp, 16.dp, 8.dp, 16.dp),
}
