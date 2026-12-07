package dev.whsp.ui.components.selection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.priority_default
import dev.whsp.ui.resources.priority_high
import dev.whsp.ui.resources.priority_low
import dev.whsp.ui.resources.priority_max
import dev.whsp.ui.resources.priority_min
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// design/mobile/a5-topics.html: 32 dp segments, the box as wide as the field above it.
private val SegmentHeight = 32.dp
private const val DISABLED = 0.5f

// A message's priorities, 1 (min) to 5 (max), as docs/PROTOCOL.md numbers them.
private val priorities: List<Pair<Int, StringResource>> = listOf(
    1 to Res.string.priority_min,
    2 to Res.string.priority_low,
    3 to Res.string.priority_default,
    4 to Res.string.priority_high,
    5 to Res.string.priority_max,
)

/**
 * A message's priority as five radios in one box, min to max (the [ThemeToggle]'s look, as wide as a field): the picked one on
 * the elevated background in a strong frame, in the primary colour, the others muted. [label] names the group, as a field's label does.
 */
@Composable
fun PriorityPicker(priority: Int, onPriority: (Int) -> Unit, label: String, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = WhspTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .alpha(if (enabled) 1f else DISABLED)
            .semantics { contentDescription = label }
            .selectableGroup()
            .frame(colors.borderStrong),
    ) {
        priorities.forEachIndexed { index, (value, name) ->
            if (index > 0) Box(Modifier.width(WhspGeometry.borderWidth).fillMaxHeight().background(colors.border))
            val picked = value == priority
            Box(
                Modifier
                    .weight(1f)
                    .height(SegmentHeight)
                    .then(if (picked) Modifier.background(colors.bgElevated).frame(colors.borderStrong) else Modifier)
                    .selectable(selected = picked, enabled = enabled, role = Role.RadioButton, onClick = { onPriority(value) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(name), style = WhspTheme.type.caption, color = if (picked) colors.fgPrimary else colors.fgMuted)
            }
        }
    }
}
