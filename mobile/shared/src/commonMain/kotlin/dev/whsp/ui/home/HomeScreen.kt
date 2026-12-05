package dev.whsp.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.components.button.Button
import dev.whsp.ui.components.button.ButtonVariant
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.home_lock
import dev.whsp.ui.resources.home_sign_out
import dev.whsp.ui.resources.home_signed_in
import dev.whsp.ui.resources.home_title
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** The signed-in home until the inbox replaces it (docs/MOBILE.md, A4): who is signed in, with Lock and Sign out. */
@Composable
fun HomeScreen(uiState: HomeUiState, onLock: () -> Unit, onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    ScreenColumn(modifier) {
        Logo()
        PageHeading(title = stringResource(Res.string.home_title))
        Text(stringResource(Res.string.home_signed_in, uiState.email), style = WhspTheme.type.sentence, color = WhspTheme.colors.fgMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
            Button(stringResource(Res.string.home_lock), onClick = onLock, variant = ButtonVariant.Secondary, enabled = !uiState.busy)
            Button(stringResource(Res.string.home_sign_out), onClick = onSignOut, variant = ButtonVariant.Secondary, enabled = !uiState.busy)
        }
    }
}
