package dev.whsp.ui.catalogue

import androidx.lifecycle.SavedStateHandle
import kotlin.test.Test
import kotlin.test.assertEquals

class CatalogueViewModelTest {
    @Test
    fun `the catalogue opens on both themes`() {
        val viewModel = CatalogueViewModel(SavedStateHandle(), sections = emptyList())
        assertEquals(CatalogueThemes.Both, viewModel.uiState.value.themes)
    }

    @Test
    fun `picking a theme shows only that theme and survives a restart`() {
        val saved = SavedStateHandle()
        CatalogueViewModel(saved, sections = emptyList()).onThemesChange(CatalogueThemes.Light)
        val restarted = CatalogueViewModel(saved, sections = emptyList())
        assertEquals(CatalogueThemes.Light, restarted.uiState.value.themes)
        assertEquals(CatalogueThemes.Light.shown, restarted.uiState.value.themes.shown)
    }

    @Test
    fun `a saved value the app no longer knows opens on both themes`() {
        val viewModel = CatalogueViewModel(SavedStateHandle(mapOf("themes" to "Sepia")), sections = emptyList())
        assertEquals(CatalogueThemes.Both, viewModel.uiState.value.themes)
    }
}
