package dev.whsp.ui.licence

import androidx.compose.runtime.Immutable
import dev.whsp.data.Licence
import dev.whsp.data.ThirdPartyLibrary

/**
 * One library's licence: the [library] once read, its [texts] once read (null while reading), and the licences it comes under
 * that have no text in the app, only a link ([linked], Google's SDK licence); [failed] if the library or a text couldn't be read.
 */
@Immutable
data class LicenceUiState(
    val library: ThirdPartyLibrary? = null,
    val texts: List<LicenceText>? = null,
    val linked: List<Licence> = emptyList(),
    val failed: Boolean = false,
)

/** A [text] as the screen shows it, under the [title] of the licence it is, or of the library's own notice when null. */
@Immutable
data class LicenceText(val title: String?, val text: String)
