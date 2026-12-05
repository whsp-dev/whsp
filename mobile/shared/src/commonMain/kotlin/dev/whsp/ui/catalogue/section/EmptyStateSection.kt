package dev.whsp.ui.catalogue.section

import androidx.compose.runtime.Composable
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.code.CodeBlock
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_empty_code
import dev.whsp.ui.resources.sample_empty_copy
import dev.whsp.ui.resources.sample_empty_send
import dev.whsp.ui.resources.sample_empty_text
import dev.whsp.ui.resources.sample_empty_title
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Empty() {
    EmptyState(title = stringResource(Res.string.sample_empty_title), text = stringResource(Res.string.sample_empty_text)) {
        CodeBlock(stringResource(Res.string.sample_empty_code), label = stringResource(Res.string.sample_empty_copy))
        Button(stringResource(Res.string.sample_empty_send), onClick = {}, variant = ButtonVariant.Secondary, icon = Lucide.Send)
    }
}
