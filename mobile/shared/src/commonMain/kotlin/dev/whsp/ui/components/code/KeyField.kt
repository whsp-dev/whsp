package dev.whsp.ui.components.code

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.theme.WhspTheme

/**
 * A key or id in a hairline well, with one button flush at the end (`KeyField.svelte`), named by [label]; [accent] shows it in phosphor.
 * The button copies, or with [share] hands the value to the system's share sheet, which has Copy too: for a value meant to leave
 * the app (a topic's publish key). A phone has no room for both. [concealFrom] shows only that many characters, then dots in the
 * muted colour (a webhook URL's token, which anyone holding can post with), then its last [concealTail] characters (a service's
 * `?template=`); the button still copies the whole value. With
 * [onReveal], an eye before the copy button shows it whole while [revealed], named by [revealLabel] for what it does now. A screen
 * reader hears the shown characters then [concealedLabel] ("URL hidden"), never the dots.
 */
@Composable
fun KeyField(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    share: Boolean = false,
    concealFrom: Int? = null,
    concealTail: Int = 0,
    revealed: Boolean = false,
    revealLabel: String = "",
    onReveal: (() -> Unit)? = null,
    concealedLabel: String = "",
) {
    val colors = WhspTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .frame(colors.border)
            .background(colors.bgSubtle),
    ) {
        val concealed = concealFrom != null && !revealed
        val shown = if (!concealed) {
            AnnotatedString(value)
        } else {
            buildAnnotatedString {
                append(value.take(checkNotNull(concealFrom)))
                withStyle(SpanStyle(color = colors.fgMuted)) { append(MASK) }
                append(value.takeLast(concealTail))
            }
        }
        BasicText(
            text = shown,
            style = WhspTheme.type.key.copy(color = if (accent) colors.accent else colors.fgPrimary),
            modifier =
            Modifier
                .weight(1f)
                .align(Alignment.CenterVertically)
                .padding(horizontal = WhspTheme.spacing.three, vertical = WhspTheme.spacing.two)
                .then(
                    if (concealed) {
                        Modifier.clearAndSetSemantics {
                            contentDescription =
                                "${value.take(checkNotNull(concealFrom))}, $concealedLabel" +
                                if (concealTail > 0) ", ${value.takeLast(concealTail)}" else ""
                        }
                    } else {
                        Modifier
                    },
                ),
        )
        if (concealFrom != null && onReveal != null) RevealButton(revealed, revealLabel, onReveal)
        if (share) ShareButton(value, label) else CopyButton(value, label, attached = true)
    }
}

// What stands for a concealed value (`MASK` in the web's text.ts): the same length whatever it hides.
private const val MASK = "••••••••••••••••••••"
