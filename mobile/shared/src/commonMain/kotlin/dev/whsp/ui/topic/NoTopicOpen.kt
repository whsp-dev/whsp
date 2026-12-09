package dev.whsp.ui.topic

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.whsp.ui.components.feedback.EmptyState
import dev.whsp.ui.components.layout.ColumnMax
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.topic_none_body
import dev.whsp.ui.resources.topic_none_title
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** Beside Topics on a wide window, with no topic open: says so, and what the pane is for, as [dev.whsp.ui.message.NoMessageOpen] does beside the inbox. */
@Composable
fun NoTopicOpen(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(WhspTheme.spacing.four),
        contentAlignment = Alignment.Center,
    ) {
        EmptyState(
            stringResource(Res.string.topic_none_title),
            Modifier.widthIn(max = ColumnMax),
            text = stringResource(Res.string.topic_none_body),
        )
    }
}
