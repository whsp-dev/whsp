package dev.whsp.ui.catalogue

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import dev.whsp.ui.catalogue.section.CatalogueSection
import dev.whsp.ui.catalogue.section.catalogueSections
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Holds the catalogue's [uiState]: which themes it shows, kept in [savedState] so it survives the process being stopped, and the
 * sections, every component in design/LANGUAGE.md.
 */
class CatalogueViewModel(private val savedState: SavedStateHandle, sections: List<CatalogueSection> = catalogueSections) : ViewModel() {
    private val state =
        MutableStateFlow(
            CatalogueUiState(
                themes = savedState.get<String>(THEMES)?.let { saved -> CatalogueThemes.entries.find { it.name == saved } } ?: CatalogueThemes.Both,
                sections = sections,
            ),
        )
    val uiState: StateFlow<CatalogueUiState> = state.asStateFlow()

    fun onThemesChange(themes: CatalogueThemes) {
        savedState[THEMES] = themes.name
        state.update { it.copy(themes = themes) }
    }

    private companion object {
        // The saved state's key for the themes shown.
        const val THEMES = "themes"
    }
}
