package dev.whsp.ui.components.navigation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.back
import org.jetbrains.compose.resources.stringResource

/**
 * The top of a screen opened from another: a ghost back arrow, named "Back" for screen readers, above the screen's heading, and at
 * its end the screen's own [actions] (a message's Delete), if it has any. Without [onBack] there's no arrow, only the actions, for a
 * screen beside the one it came from (a message beside the inbox), where there's nowhere to go back to.
 */
@Composable
fun BackBar(onBack: (() -> Unit)?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(Lucide.ArrowLeft, label = stringResource(Res.string.back), onClick = onBack)
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}
