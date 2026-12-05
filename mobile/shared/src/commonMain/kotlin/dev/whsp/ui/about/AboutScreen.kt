package dev.whsp.ui.about

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.composeunstyled.Text
import dev.whsp.data.ThirdPartyLibrary
import dev.whsp.ui.common.ScreenColumn
import dev.whsp.ui.components.feedback.Busy
import dev.whsp.ui.components.feedback.FormAlert
import dev.whsp.ui.components.navigation.BackBar
import dev.whsp.ui.components.navigation.SettingRow
import dev.whsp.ui.components.surface.Card
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.about_build
import dev.whsp.ui.resources.about_libraries
import dev.whsp.ui.resources.about_libraries_count
import dev.whsp.ui.resources.about_libraries_failed
import dev.whsp.ui.resources.about_libraries_reading
import dev.whsp.ui.resources.about_library_version
import dev.whsp.ui.resources.about_licence
import dev.whsp.ui.resources.about_licence_undecided
import dev.whsp.ui.resources.about_title
import dev.whsp.ui.resources.about_version
import dev.whsp.ui.resources.app_name
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * About (docs/MOBILE.md, A7): the app's name, version and build ID, then the licences scrolling underneath, whsp's own (to be
 * decided, PLAN.md W8) and every library the app is built with, each opening its licence's text. Nothing else.
 */
@Composable
fun AboutScreen(uiState: AboutUiState, onBack: () -> Unit, onLicence: (String) -> Unit, modifier: Modifier = Modifier) {
    ScreenColumn(modifier) {
        BackBar(onBack)
        PageHeading(stringResource(Res.string.about_title))
        Card(label = stringResource(Res.string.app_name), padded = false) {
            SettingRow(stringResource(Res.string.about_version), value = uiState.version)
            SettingRow(stringResource(Res.string.about_build), value = uiState.buildId, divider = true)
        }
        Card(label = stringResource(Res.string.about_licence)) {
            Text(stringResource(Res.string.about_licence_undecided), style = WhspTheme.type.prose, color = WhspTheme.colors.fgMuted)
        }
        Libraries(uiState, onLicence)
    }
}

@Composable
private fun Libraries(uiState: AboutUiState, onLicence: (String) -> Unit) {
    val libraries = uiState.libraries
    when {
        uiState.failed -> FormAlert(stringResource(Res.string.about_libraries_failed))
        libraries == null -> Busy(stringResource(Res.string.about_libraries_reading))
        else ->
            Card(
                label = stringResource(Res.string.about_libraries),
                meta = pluralStringResource(Res.plurals.about_libraries_count, libraries.size, libraries.size),
                padded = false,
            ) {
                libraries.forEachIndexed { index, library -> LibraryRow(library, index > 0, onLicence) }
            }
    }
}

@Composable
private fun LibraryRow(library: ThirdPartyLibrary, divider: Boolean, onLicence: (String) -> Unit) {
    val url = library.licences.firstNotNullOfOrNull { it.url }
    SettingRow(
        label =
        if (library.version.isEmpty()) {
            library.name
        } else {
            stringResource(Res.string.about_library_version, library.name, library.version)
        },
        detail = library.licences.joinToString { it.name },
        divider = divider,
        onClick = url?.let { { onLicence(it) } },
    )
}
