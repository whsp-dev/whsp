package dev.whsp.ui.catalogue

import androidx.compose.runtime.Immutable
import dev.whsp.ui.catalogue.section.CatalogueSection

/**
 * Everything the catalogue screen draws. Nothing in it loads, so it has no loading or error state: a screen that waits on
 * something is a sealed interface instead (`Loading`, `Success`, `Error`; see docs/MOBILE.md, Conventions).
 */
@Immutable
data class CatalogueUiState(val themes: CatalogueThemes, val sections: List<CatalogueSection>)
