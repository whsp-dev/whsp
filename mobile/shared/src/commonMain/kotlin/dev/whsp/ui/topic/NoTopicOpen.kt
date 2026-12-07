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
import dev.whsp.ui.resources.topic_none_open
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** Beside Topics on a wide window, with no topic open: what the pane is for. */
@Composable
fun NoTopicOpen(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(WhspTheme.spacing.four),
        contentAlignment = Alignment.Center,
    ) {
        EmptyState(stringResource(Res.string.topic_none_open), Modifier.widthIn(max = ColumnMax))
    }
}
