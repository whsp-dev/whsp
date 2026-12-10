package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.components.topic.TopicRow
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_mute
import dev.whsp.ui.resources.sample_rename
import dev.whsp.ui.resources.sample_topic
import dev.whsp.ui.resources.sample_topic_added
import dev.whsp.ui.resources.sample_topic_digest
import dev.whsp.ui.resources.sample_topic_digest_added
import dev.whsp.ui.resources.sample_unmute
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Topics() {
    val topic = stringResource(Res.string.sample_topic)
    val digest = stringResource(Res.string.sample_topic_digest)
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        TopicRow(name = topic, added = stringResource(Res.string.sample_topic_added), muted = false, webhook = false, onClick = {}) {
            IconButton(Lucide.Bell, label = stringResource(Res.string.sample_mute, topic), onClick = {})
            IconButton(Lucide.Pencil, label = stringResource(Res.string.sample_rename, topic), onClick = {})
        }
        TopicRow(name = digest, added = stringResource(Res.string.sample_topic_digest_added), muted = true, webhook = false, onClick = {}) {
            IconButton(Lucide.BellOff, label = stringResource(Res.string.sample_unmute, digest), onClick = {})
        }
        TopicRow(name = topic, added = stringResource(Res.string.sample_topic_added), muted = false, webhook = true, onClick = {}, selected = true)
        TopicRow(name = digest, added = stringResource(Res.string.sample_topic_digest_added), muted = false, webhook = false, onClick = {}, paused = true)
    }
}
