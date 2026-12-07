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
import androidx.compose.ui.semantics.text
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.theme.WhspTheme

/**
 * A key or id in a hairline well, with its copy button flush at the end (`KeyField.svelte`); [accent] shows it in phosphor. With a
 * [shareLabel], a share button sits beside the copy one, in the same look, handing the value to the system's share sheet.
 */
@Composable
fun KeyField(value: String, copyLabel: String, modifier: Modifier = Modifier, accent: Boolean = false, shareLabel: String? = null) {
    val colors = WhspTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .frame(colors.border)
            .background(colors.bgSubtle),
    ) {
        BasicText(
            text = value,
            style = WhspTheme.type.key.copy(color = if (accent) colors.accent else colors.fgPrimary),
            modifier =
            Modifier
                .weight(1f)
                .align(Alignment.CenterVertically)
                .padding(horizontal = WhspTheme.spacing.three, vertical = WhspTheme.spacing.two),
        )
        CopyButton(value, copyLabel, attached = true)
        if (shareLabel != null) ShareButton(value, shareLabel)
    }
}
