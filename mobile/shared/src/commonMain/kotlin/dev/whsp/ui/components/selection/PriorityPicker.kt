package dev.whsp.ui.components.selection

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.priority_default
import dev.whsp.ui.resources.priority_high
import dev.whsp.ui.resources.priority_low
import dev.whsp.ui.resources.priority_max
import dev.whsp.ui.resources.priority_min
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// A message's priorities, 1 (min) to 5 (max), as docs/PROTOCOL.md numbers them.
private val priorities: List<Pair<Int, StringResource>> = listOf(
    1 to Res.string.priority_min,
    2 to Res.string.priority_low,
    3 to Res.string.priority_default,
    4 to Res.string.priority_high,
    5 to Res.string.priority_max,
)

/** A message's priority, min to max, as a [SegmentedChoice]. [label] names the group, as a field's label does. */
@Composable
fun PriorityPicker(priority: Int, onPriority: (Int) -> Unit, label: String, modifier: Modifier = Modifier, enabled: Boolean = true) {
    SegmentedChoice(priorities.map { (value, name) -> value to stringResource(name) }, priority, onPriority, label, modifier, enabled)
}
