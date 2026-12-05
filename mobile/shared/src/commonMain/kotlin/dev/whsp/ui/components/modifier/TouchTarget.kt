package dev.whsp.ui.components.modifier

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

// The smallest area a finger can be expected to hit, Android's and Apple's guidance alike.
private val TouchTarget = 48.dp

/**
 * Reserves 48 dp of layout for a control that is a line of its own (a toggle's row, a tab), drawn at its web size in the middle.
 * Buttons and inline actions don't use it: Compose already widens any smaller control's touch area to 48 dp
 * (`ViewConfiguration.minimumTouchTargetSize`) without moving its neighbours, so they keep the web's spacing.
 */
internal fun Modifier.touchTarget(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val min = TouchTarget.roundToPx()
    val width = max(placeable.width, min)
    val height = max(placeable.height, min)
    layout(width, height) {
        placeable.place(((width - placeable.width) / 2f).roundToInt(), ((height - placeable.height) / 2f).roundToInt())
    }
}
