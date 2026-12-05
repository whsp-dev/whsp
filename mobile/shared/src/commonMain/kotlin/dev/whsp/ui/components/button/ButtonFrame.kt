package dev.whsp.ui.components.button

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.whsp.ui.theme.FocusRingIndication
import dev.whsp.ui.theme.WhspColors
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme

@Immutable
private data class ButtonLook(val background: Color, val content: Color, val border: Color, val topAccent: Color = Color.Transparent)

// The look at rest and when pressed or under a pointer (the web's `hover:`; on a phone a press shows it).
private fun look(variant: ButtonVariant, colors: WhspColors, dark: Boolean, active: Boolean): ButtonLook = when (variant) {
    ButtonVariant.Primary -> ButtonLook(if (active) colors.accentHover else colors.accent, colors.accentFg, Color.Transparent)
    ButtonVariant.Secondary ->
        ButtonLook(colors.bgSurface, colors.fgPrimary, colors.borderStrong, if (active) colors.accent else Color.Transparent)
    ButtonVariant.Ghost ->
        ButtonLook(
            background = if (!active) {
                Color.Transparent
            } else if (dark) {
                colors.bgSubtle.copy(alpha = HALF)
            } else {
                colors.bgSubtle
            },
            content = colors.fgPrimary,
            border = Color.Transparent,
        )
    ButtonVariant.Destructive ->
        ButtonLook(if (active) colors.danger.copy(alpha = DANGER_HOVER) else colors.danger, colors.bgCanvas, Color.Transparent)
}

private const val HALF = 0.5f
private const val DANGER_HOVER = 0.85f
private const val DISABLED = 0.5f
private val FocusRing = 3.dp

@Composable
internal fun ButtonFrame(
    onClick: () -> Unit,
    variant: ButtonVariant,
    enabled: Boolean,
    padding: PaddingValues,
    gap: Dp,
    modifier: Modifier = Modifier,
    boxModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val colors = WhspTheme.colors
    val look = look(variant, colors, WhspTheme.isDark, enabled && (pressed || hovered))
    com.composeunstyled.Button(
        onClick = onClick,
        enabled = enabled,
        backgroundColor = look.background,
        contentColor = look.content,
        contentPadding = padding,
        borderColor = if (focused) colors.accent else look.border,
        borderWidth = WhspGeometry.borderWidth,
        indication = FocusRingIndication(colors.accent.copy(alpha = HALF), FocusRing),
        interactionSource = interaction,
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        modifier =
        modifier
            .then(boxModifier)
            .offset(y = if (enabled && pressed) 1.dp else 0.dp)
            .alpha(if (enabled) 1f else DISABLED)
            .drawWithContent {
                drawContent()
                // The outline button's hover: an inset 2 px phosphor rule under its top border.
                val border = WhspGeometry.borderWidth.toPx()
                drawRect(look.topAccent, Offset(border, border), Size(size.width - 2 * border, WhspGeometry.accentWidth.toPx()))
            },
    ) { content() }
}
