package dev.whsp.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.components.button.IconButton
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.home_settings
import dev.whsp.ui.resources.home_signed_in
import dev.whsp.ui.resources.home_title
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** The signed-in home until the inbox replaces it (docs/MOBILE.md, A4): who is signed in, and the way to Settings. */
@Composable
fun HomeScreen(uiState: HomeUiState, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    ScreenColumn(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Logo()
            IconButton(Lucide.Settings, label = stringResource(Res.string.home_settings), onClick = onSettings)
        }
        PageHeading(title = stringResource(Res.string.home_title))
        Text(stringResource(Res.string.home_signed_in, uiState.email), style = WhspTheme.type.sentence, color = WhspTheme.colors.fgMuted)
    }
}
