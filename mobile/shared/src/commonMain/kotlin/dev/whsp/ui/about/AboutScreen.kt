package dev.whsp.ui.about

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.data.OWN_LICENCE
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
import dev.whsp.ui.resources.about_licence_own
import dev.whsp.ui.resources.about_title
import dev.whsp.ui.resources.about_version
import dev.whsp.ui.resources.app_name
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * About (docs/MOBILE.md, A7): the app's name, version and build ID, then the licences scrolling underneath, whsp's own (the
 * repository's LICENSE) and everything the app is built with or carries, each opening its licence's text ([onLibrary], by the id
 * the licence opens by: [OWN_LICENCE] for whsp's). Nothing else.
 */
@Composable
fun AboutScreen(uiState: AboutUiState, onBack: () -> Unit, onLibrary: (String) -> Unit, modifier: Modifier = Modifier) {
    ScreenColumn(modifier) {
        BackBar(onBack)
        PageHeading(stringResource(Res.string.about_title))
        Card(label = stringResource(Res.string.app_name), padded = false) {
            SettingRow(stringResource(Res.string.about_version), value = uiState.version)
            SettingRow(stringResource(Res.string.about_build), value = uiState.buildId, divider = true)
        }
        Card(label = stringResource(Res.string.about_licence), padded = false) {
            SettingRow(stringResource(Res.string.app_name), detail = stringResource(Res.string.about_licence_own), onClick = { onLibrary(OWN_LICENCE) })
        }
        Libraries(uiState, onLibrary)
    }
}

@Composable
private fun Libraries(uiState: AboutUiState, onLibrary: (String) -> Unit) {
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
                libraries.forEachIndexed { index, library -> LibraryRow(library, index > 0, onLibrary) }
            }
    }
}

@Composable
private fun LibraryRow(library: ThirdPartyLibrary, divider: Boolean, onLibrary: (String) -> Unit) {
    SettingRow(
        label =
        if (library.version.isEmpty()) {
            library.name
        } else {
            stringResource(Res.string.about_library_version, library.name, library.version)
        },
        detail = library.licences.joinToString { it.name },
        divider = divider,
        onClick = { onLibrary(library.id) },
    )
}
