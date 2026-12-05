package dev.whsp.ui.components.navigation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.back
import org.jetbrains.compose.resources.stringResource

/** The top of a screen opened from another: a ghost back arrow, named "Back" for screen readers, above the screen's heading. */
@Composable
fun BackBar(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        IconButton(Lucide.ArrowLeft, label = stringResource(Res.string.back), onClick = onBack)
    }
}
