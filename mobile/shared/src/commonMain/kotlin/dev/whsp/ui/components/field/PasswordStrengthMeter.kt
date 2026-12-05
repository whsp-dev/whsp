package dev.whsp.ui.components.field

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import dev.whsp.ui.components.platform.rememberReducedMotion
import dev.whsp.ui.theme.WhspTheme

// PasswordInput.svelte's meter: `h-1` on `bg-subtle`, filled a quarter per point; the hint `text-xs` under it.
private val MeterHeight = 4.dp
private const val MAX_SCORE = 4

/**
 * How strong a new password looks, under its [PasswordField] (`PasswordInput.svelte` with `strength`): a bar filled [score] of 4,
 * danger below 2, warning at 2 and the accent from 3, then the [level] in mono and the [hint], if there's advice to give (a strong
 * password has none). With nothing typed yet ([level] null) the bar is empty and [hint] says what makes a good one. Advice, never
 * a rule.
 */
@Composable
fun PasswordStrengthMeter(score: Int, level: String?, hint: String?, label: String, modifier: Modifier = Modifier) {
    val colors = WhspTheme.colors
    val reduced = rememberReducedMotion()
    val fraction by animateFloatAsState(score.coerceIn(0, MAX_SCORE) / MAX_SCORE.toFloat(), label = ANIMATION_LABEL)
    val fill = when {
        score >= 3 -> colors.accent
        score == 2 -> colors.warning
        else -> colors.danger
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(MeterHeight)
                .background(colors.bgSubtle)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(score.toFloat(), 0f..MAX_SCORE.toFloat(), MAX_SCORE)
                    if (level != null) stateDescription = level
                },
        ) {
            if (level != null) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(if (reduced) score / MAX_SCORE.toFloat() else fraction).background(fill))
            }
        }
        val text = buildAnnotatedString {
            if (level != null) {
                withStyle(SpanStyle(fontFamily = WhspTheme.type.caption.fontFamily, color = colors.fgPrimary)) { append(level) }
            }
            if (hint != null) {
                if (level != null) append(" · ")
                append(hint)
            }
        }
        Text(text, style = WhspTheme.type.caption.copy(fontFamily = WhspTheme.type.sentence.fontFamily), color = colors.fgMuted)
    }
}

// The animation's name in the tools, not shown to anyone.
private const val ANIMATION_LABEL = "meter"
