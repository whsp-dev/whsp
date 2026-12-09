package dev.whsp.ui.components.selection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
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

// The room a label keeps from its segment's edges, and the smallest a long language's labels are set.
private val SegmentPadding = 3.dp
private const val SMALLEST = 0.75f

// A message's priorities, 1 (min) to 5 (max), as docs/PROTOCOL.md numbers them.
private val priorities: List<Pair<Int, StringResource>> = listOf(
    1 to Res.string.priority_min,
    2 to Res.string.priority_low,
    3 to Res.string.priority_default,
    4 to Res.string.priority_high,
    5 to Res.string.priority_max,
)

/**
 * A message's priority as five radios in one box, min to max, as wide as a field. The picked one is design/LANGUAGE.md's segmented
 * choice: set apart from the sheet it sits on, the darkest surface in dark and the lightest in light, in a strong frame, its name
 * in the primary colour and semibold; the others muted on nothing. Quiet on purpose, not a second primary button beside Send (a
 * fill of `bgElevated` on the elevated sheet vanished). [label] names the group, as a field's label does.
 * The segments are equal where every name fits one; in a language with longer names each is as wide as its own needs, and all
 * are set smaller together when that is still too wide: a name is never broken.
 */
@Composable
fun PriorityPicker(priority: Int, onPriority: (Int) -> Unit, label: String, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = WhspTheme.colors
    // Measured semibold, the picked one's weight, so a name never outgrows its segment when it's picked.
    val style = WhspTheme.type.caption.copy(fontWeight = FontWeight.SemiBold)
    val rest = WhspTheme.type.caption
    // Set apart from the elevated sheet: sunk into the canvas in dark, raised to the surface's white in light.
    val pickedFill = if (WhspTheme.isDark) colors.bgCanvas else colors.bgSurface
    val names = priorities.map { stringResource(it.second) }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val fit = with(LocalDensity.current) {
            val widths = names.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width.toFloat() }
            val padding = 2 * SegmentPadding.toPx()
            val room = constraints.maxWidth - (priorities.size - 1) * WhspGeometry.borderWidth.toPx()
            segmentFit(widths, padding, room)
        }
        val scaled = { s: TextStyle -> if (fit.scale < 1f) s.copy(fontSize = s.fontSize * fit.scale) else s }
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .alpha(if (enabled) 1f else DISABLED)
                .semantics { contentDescription = label }
                .selectableGroup()
                .frame(colors.borderStrong),
        ) {
            priorities.forEachIndexed { index, (value, _) ->
                if (index > 0) Box(Modifier.width(WhspGeometry.borderWidth).fillMaxHeight().background(colors.border))
                val picked = value == priority
                Box(
                    Modifier
                        .weight(fit.weights[index])
                        .height(SegmentHeight)
                        .then(if (picked) Modifier.background(pickedFill).frame(colors.borderStrong) else Modifier)
                        .selectable(selected = picked, enabled = enabled, role = Role.RadioButton, onClick = { onPriority(value) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        names[index],
                        style = scaled(if (picked) style else rest),
                        color = if (picked) colors.fgPrimary else colors.fgMuted,
                        singleLine = true,
                    )
                }
            }
        }
    }
}

/** How the segments share their box: each one's weight, and how much smaller than usual the names are set. */
internal class SegmentFit(val weights: List<Float>, val scale: Float)

/** The fit for names [widths] wide, each with [padding] around it, in a box with [room] for the segments. */
internal fun segmentFit(widths: List<Float>, padding: Float, room: Float): SegmentFit {
    if (widths.max() + padding <= room / widths.size) return SegmentFit(widths.map { 1f }, 1f)
    val scale = ((room - widths.size * padding) / widths.sum()).coerceIn(SMALLEST, 1f)
    return SegmentFit(widths.map { it * scale + padding }, scale)
}
