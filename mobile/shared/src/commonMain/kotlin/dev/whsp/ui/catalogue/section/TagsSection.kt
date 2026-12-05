package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.text.Tag
import dev.whsp.ui.components.text.TagTone
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.message_label
import dev.whsp.ui.resources.sample_label
import dev.whsp.ui.resources.sample_tag_now
import dev.whsp.ui.resources.sample_tag_planned
import dev.whsp.ui.resources.sample_tag_soon
import dev.whsp.ui.resources.sample_topic
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Tags() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two), verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two)) {
        Tag(stringResource(Res.string.sample_tag_now), tone = TagTone.Now)
        Tag(stringResource(Res.string.sample_tag_soon))
        Tag(stringResource(Res.string.sample_tag_planned), tone = TagTone.Planned)
        Tag(stringResource(Res.string.sample_topic), tone = TagTone.Topic)
        Tag(stringResource(Res.string.message_label, stringResource(Res.string.sample_label)), tone = TagTone.Label)
    }
}
