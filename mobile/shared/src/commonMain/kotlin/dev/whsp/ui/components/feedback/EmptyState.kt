package dev.whsp.ui.components.feedback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.ui.components.modifier.dashedFrame
import dev.whsp.ui.theme.WhspTheme

/**
 * What a list says when it has nothing to show, and where things come from (the inbox's `inbox-empty` blocks): a dashed strong
 * hairline, a short line in bold, the sentence in Inter, and below them [content], such as a [CodeBlock] or a [Button].
 */
@Composable
fun EmptyState(title: String, modifier: Modifier = Modifier, text: String? = null, content: (@Composable ColumnScope.() -> Unit)? = null) {
    val colors = WhspTheme.colors
    Column(
        modifier =
        modifier
            .fillMaxWidth()
            .dashedFrame(colors.borderStrong)
            .padding(WhspTheme.spacing.six),
        verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three),
    ) {
        Text(title, style = WhspTheme.type.strong, color = colors.fgPrimary)
        if (text != null) Text(text, style = WhspTheme.type.sentence, color = colors.fgMuted)
        content?.invoke(this)
    }
}
