package dev.whsp.ui.components.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.composables.core.Dialog
import com.composeunstyled.Text
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.modifier.frame
import dev.whsp.ui.theme.WhspGeometry
import dev.whsp.ui.theme.WhspTheme

/**
 * A dialog's panel (`ui/alert-dialog`): the elevated surface in a hairline frame whose 2 px top rule is danger for a [destructive]
 * question and phosphor otherwise, the [title] in bold, the [text] in Inter, why it was refused if it was ([error], a danger
 * [FormAlert]: a confirm is a form), then [actions] at the end. [Dialog] shows it over the
 * screen; the catalogue and the screenshot tests show it in place.
 */
@Composable
fun DialogPanelContent(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    destructive: Boolean = true,
    error: String? = null,
    actions: @Composable () -> Unit,
) {
    val colors = WhspTheme.colors
    Column(
        modifier
            .widthIn(max = DialogMaxWidth)
            .fillMaxWidth()
            .frame(colors.border, top = if (destructive) colors.danger else colors.accent, topWidth = WhspGeometry.accentWidth)
            .background(colors.bgElevated)
            .padding(WhspTheme.spacing.five),
        verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four),
    ) {
        Text(title, style = WhspTheme.type.strong, color = colors.fgPrimary, modifier = Modifier.semantics { heading() })
        Text(text, style = WhspTheme.type.sentence, color = colors.fgMuted)
        FormAlert(error)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) { actions() }
    }
}
