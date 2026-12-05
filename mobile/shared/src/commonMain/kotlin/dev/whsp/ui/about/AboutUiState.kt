package dev.whsp.ui.about

import androidx.compose.runtime.Immutable
import dev.whsp.data.ThirdPartyLibrary

/**
 * About: the app's [version] and [buildId] at once, and the third-party [libraries] once read (null while reading); [failed]
 * if the list couldn't be read.
 */
@Immutable
data class AboutUiState(val version: String, val buildId: String, val libraries: List<ThirdPartyLibrary>? = null, val failed: Boolean = false)
