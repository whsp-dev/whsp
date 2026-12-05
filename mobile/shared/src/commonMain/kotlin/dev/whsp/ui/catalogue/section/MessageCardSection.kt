package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.message.MessageAction
import dev.whsp.ui.components.message.MessageCard
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_label
import dev.whsp.ui.resources.sample_message_backup_body
import dev.whsp.ui.resources.sample_message_backup_time
import dev.whsp.ui.resources.sample_message_backup_title
import dev.whsp.ui.resources.sample_message_backups
import dev.whsp.ui.resources.sample_message_ci
import dev.whsp.ui.resources.sample_message_ci_body
import dev.whsp.ui.resources.sample_message_ci_time
import dev.whsp.ui.resources.sample_message_ci_title
import dev.whsp.ui.resources.sample_message_dashboard
import dev.whsp.ui.resources.sample_message_dashboard_url
import dev.whsp.ui.resources.sample_message_disk_body
import dev.whsp.ui.resources.sample_message_disk_time
import dev.whsp.ui.resources.sample_message_disk_url
import dev.whsp.ui.resources.sample_message_home
import dev.whsp.ui.resources.sample_message_home_body
import dev.whsp.ui.resources.sample_message_home_error
import dev.whsp.ui.resources.sample_message_home_time
import dev.whsp.ui.resources.sample_message_nas
import dev.whsp.ui.resources.sample_message_news
import dev.whsp.ui.resources.sample_message_news_body
import dev.whsp.ui.resources.sample_message_news_time
import dev.whsp.ui.resources.sample_message_run
import dev.whsp.ui.resources.sample_message_run_url
import dev.whsp.ui.resources.sample_topic
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Messages() {
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        MessageCard(
            topic = stringResource(Res.string.sample_message_backups),
            priority = 3,
            title = stringResource(Res.string.sample_message_backup_title),
            body = stringResource(Res.string.sample_message_backup_body),
            time = stringResource(Res.string.sample_message_backup_time),
            tags = listOf(stringResource(Res.string.sample_label), stringResource(Res.string.sample_message_nas)),
            onDelete = {},
        )
        MessageCard(
            topic = stringResource(Res.string.sample_topic),
            priority = 5,
            title = null,
            body = stringResource(Res.string.sample_message_disk_body),
            time = stringResource(Res.string.sample_message_disk_time),
            clickUrl = stringResource(Res.string.sample_message_disk_url),
            actions =
            listOf(
                MessageAction(stringResource(Res.string.sample_message_dashboard), stringResource(Res.string.sample_message_dashboard_url)),
                MessageAction(stringResource(Res.string.sample_message_run), stringResource(Res.string.sample_message_run_url)),
            ),
            onDelete = {},
        )
        MessageCard(
            topic = stringResource(Res.string.sample_message_ci),
            priority = 4,
            title = stringResource(Res.string.sample_message_ci_title),
            body = stringResource(Res.string.sample_message_ci_body),
            time = stringResource(Res.string.sample_message_ci_time),
            onDelete = {},
            deleting = true,
        )
        MessageCard(
            topic = stringResource(Res.string.sample_message_news),
            priority = 1,
            title = null,
            body = stringResource(Res.string.sample_message_news_body),
            time = stringResource(Res.string.sample_message_news_time),
            onDelete = {},
        )
        MessageCard(
            topic = stringResource(Res.string.sample_message_home),
            priority = 2,
            title = null,
            body = stringResource(Res.string.sample_message_home_body),
            time = stringResource(Res.string.sample_message_home_time),
            onDelete = {},
            error = stringResource(Res.string.sample_message_home_error),
        )
    }
}
