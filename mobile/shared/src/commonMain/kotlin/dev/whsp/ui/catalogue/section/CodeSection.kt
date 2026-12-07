package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.code.CodeBlock
import dev.whsp.ui.components.code.KeyField
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_copy_publish_key
import dev.whsp.ui.resources.sample_copy_topic_id
import dev.whsp.ui.resources.sample_publish_key
import dev.whsp.ui.resources.sample_share_publish_key
import dev.whsp.ui.resources.sample_snippet
import dev.whsp.ui.resources.sample_snippet_copy
import dev.whsp.ui.resources.sample_snippet_share
import dev.whsp.ui.resources.sample_topic_id
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Code() {
    val key = stringResource(Res.string.sample_publish_key)
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        CodeBlock(stringResource(Res.string.sample_snippet, key), label = stringResource(Res.string.sample_snippet_copy))
        KeyField(key, copyLabel = stringResource(Res.string.sample_copy_publish_key), accent = true)
        CodeBlock(
            stringResource(Res.string.sample_snippet, key),
            label = stringResource(Res.string.sample_snippet_copy),
            shareLabel = stringResource(Res.string.sample_snippet_share),
        )
        KeyField(key, copyLabel = stringResource(Res.string.sample_copy_publish_key), shareLabel = stringResource(Res.string.sample_share_publish_key))
        KeyField(stringResource(Res.string.sample_topic_id), copyLabel = stringResource(Res.string.sample_copy_topic_id))
    }
}
