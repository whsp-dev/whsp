package dev.whsp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.whsp.ui.components.layout.ColumnMax
import dev.whsp.ui.theme.WhspTheme

/**
 * A screen that scrolls as one column inside the safe area and above the keyboard: the 16 dp gutter, and 24 dp between its parts
 * (the web app's `grid gap-6`). Both top and bottom insets sit inside the scroll so content scrolls past the top and under the
 * home indicator or navigation bar without cutting at an invisible line, with [statusBarScrim] shielding the status bar at the top.
 * On a wide window the column keeps to [maxWidth], centred, as the web's pages do; the whole width still scrolls it.
 * [Dp.Unspecified] lets it fill the width, as a message does beside the inbox.
 */
@Composable
fun ScreenColumn(modifier: Modifier = Modifier, maxWidth: Dp = ColumnMax, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            .statusBarScrim()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .imePadding()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom))
            .padding(WhspTheme.spacing.four),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = maxWidth).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.six),
            content = content,
        )
    }
}
