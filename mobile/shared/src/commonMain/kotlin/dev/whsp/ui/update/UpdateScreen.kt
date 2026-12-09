package dev.whsp.ui.update

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.data.UpdateNeed
import dev.whsp.data.UpdateSource
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.text.Footnote
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.update_download
import dev.whsp.ui.resources.update_footnote
import dev.whsp.ui.resources.update_in_app_store
import dev.whsp.ui.resources.update_in_google_play
import dev.whsp.ui.resources.update_newer_vault
import dev.whsp.ui.resources.update_title
import dev.whsp.ui.resources.update_too_old
import dev.whsp.ui.resources.update_versions
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * Update whsp (design/force-update.md): at the root in place of everything else, with no back, while this app is too old for its
 * server or its vault. What's needed and why, the one button to the place it updates from, and that updating loses nothing.
 */
@Composable
fun UpdateScreen(uiState: UpdateUiState, onUpdate: () -> Unit, modifier: Modifier = Modifier) {
    val need = uiState.need
    ScreenColumn(modifier) {
        Logo()
        PageHeading(
            title = stringResource(Res.string.update_title),
            description = when (need) {
                is UpdateNeed.Server -> stringResource(Res.string.update_too_old, uiState.server, need.minVersion)
                else -> stringResource(Res.string.update_newer_vault)
            },
        )
        if (need is UpdateNeed.Server) {
            Text(
                stringResource(Res.string.update_versions, uiState.version, need.minVersion),
                style = WhspTheme.type.caption,
                color = WhspTheme.colors.fgMuted,
            )
        }
        Button(
            text = stringResource(
                when (uiState.source) {
                    UpdateSource.GooglePlay -> Res.string.update_in_google_play
                    UpdateSource.AppStore -> Res.string.update_in_app_store
                    UpdateSource.Download -> Res.string.update_download
                },
            ),
            onClick = onUpdate,
            modifier = Modifier.fillMaxWidth(),
        )
        Footnote(stringResource(Res.string.update_footnote), icon = Lucide.Lock)
    }
}
