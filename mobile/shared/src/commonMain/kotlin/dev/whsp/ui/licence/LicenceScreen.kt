package dev.whsp.ui.licence

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.data.Licence
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.components.text.TextLink
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.licence_failed
import dev.whsp.ui.resources.licence_linked
import dev.whsp.ui.resources.licence_notice
import dev.whsp.ui.resources.licence_open
import dev.whsp.ui.resources.licence_reading
import dev.whsp.ui.resources.licence_version
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/**
 * One library's licence, opened from About (docs/MOBILE.md): the library's name and version, then each text in a card of its own,
 * selectable, the library's notice first; a licence the app carries no text of says so and links to it ([onLink]).
 */
@Composable
fun LicenceScreen(uiState: LicenceUiState, onBack: () -> Unit, onLink: (String) -> Unit, modifier: Modifier = Modifier) {
    ScreenColumn(modifier) {
        BackBar(onBack)
        val library = uiState.library
        if (library != null) {
            PageHeading(library.name, description = library.version.takeIf { it.isNotEmpty() }?.let { stringResource(Res.string.licence_version, it) })
        }
        val texts = uiState.texts
        when {
            uiState.failed -> FormAlert(stringResource(Res.string.licence_failed))
            texts == null -> Busy(stringResource(Res.string.licence_reading))
            else -> {
                texts.forEach { text -> TextCard(text) }
                uiState.linked.forEach { licence -> LinkedCard(licence, onLink) }
            }
        }
    }
}

@Composable
private fun TextCard(text: LicenceText) {
    Card(label = text.title ?: stringResource(Res.string.licence_notice)) {
        SelectionContainer {
            Text(text.text, style = WhspTheme.type.prose, color = WhspTheme.colors.fgPrimary)
        }
    }
}

@Composable
private fun LinkedCard(licence: Licence, onLink: (String) -> Unit) {
    val url = licence.url
    Card(label = licence.name) {
        Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
            Text(stringResource(Res.string.licence_linked), style = WhspTheme.type.prose, color = WhspTheme.colors.fgMuted)
            if (url != null) TextLink(stringResource(Res.string.licence_open), style = WhspTheme.type.prose, onClick = { onLink(url) })
        }
    }
}
