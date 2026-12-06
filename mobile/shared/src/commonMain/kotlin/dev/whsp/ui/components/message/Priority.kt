package dev.whsp.ui.components.message

import androidx.compose.ui.graphics.Color
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.priority_high
import dev.whsp.ui.resources.priority_low
import dev.whsp.ui.resources.priority_max
import dev.whsp.ui.resources.priority_min
import dev.whsp.ui.theme.WhspColors
import org.jetbrains.compose.resources.StringResource

/** The web's `priorityLabel`: what a priority from 1 to 5 is called, and nothing for the default 3. */
internal fun priorityName(priority: Int): StringResource? = when (priority) {
    1 -> Res.string.priority_min
    2 -> Res.string.priority_low
    4 -> Res.string.priority_high
    5 -> Res.string.priority_max
    else -> null
}

/** The 2 px rule down a message's start edge: its priority's colour, the strong hairline for the default. */
internal fun priorityRule(priority: Int, colors: WhspColors): Color = when (priority) {
    1 -> colors.prio1
    2 -> colors.prio2
    4 -> colors.prio4
    5 -> colors.prio5
    else -> colors.borderStrong
}

/** A priority's own colour (prio1 to prio5; the default's is phosphor): a message page's cursor. */
internal fun priorityColor(priority: Int, colors: WhspColors): Color = when (priority) {
    1 -> colors.prio1
    2 -> colors.prio2
    4 -> colors.prio4
    5 -> colors.prio5
    else -> colors.prio3
}
