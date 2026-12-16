package dev.whsp.ui.catalogue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.whsp.ui.catalogue.section.CatalogueSectionFrame
import dev.whsp.ui.common.statusBarScrim
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.components.navigation.TabItem
import dev.whsp.ui.components.navigation.Tabs
import dev.whsp.ui.components.text.PageHeading
import dev.whsp.ui.icons.Lucide
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.catalogue_both_themes
import dev.whsp.ui.resources.catalogue_description
import dev.whsp.ui.resources.catalogue_step
import dev.whsp.ui.resources.catalogue_title
import dev.whsp.ui.resources.theme_dark
import dev.whsp.ui.resources.theme_light
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** The catalogue with its [CatalogueViewModel]: the debug build's only screen. */
@Composable
fun CatalogueRoute(modifier: Modifier = Modifier, viewModel: CatalogueViewModel = viewModel { CatalogueViewModel(createSavedStateHandle()) }) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    CatalogueScreen(uiState, onThemesChange = viewModel::onThemesChange, modifier = modifier)
}

/**
 * Every component in its looks and states (design/LANGUAGE.md, Components), in both themes at once or one at a time, as [uiState]
 * says; [onThemesChange] asks for the other themes. The screenshot tests pin each section in each theme.
 */
@Composable
fun CatalogueScreen(uiState: CatalogueUiState, onThemesChange: (CatalogueThemes) -> Unit, modifier: Modifier = Modifier) {
    WhspTheme(if (uiState.themes == CatalogueThemes.Light) ThemeChoice.Light else ThemeChoice.Dark) {
        LazyColumn(
            modifier = modifier.fillMaxSize().background(WhspTheme.colors.bgCanvas).statusBarScrim(),
            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(WhspTheme.spacing.four),
                    verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.six),
                ) {
                    Logo()
                    PageHeading(
                        title = stringResource(Res.string.catalogue_title),
                        step = stringResource(Res.string.catalogue_step),
                        description = stringResource(Res.string.catalogue_description),
                    )
                    Tabs(
                        tabs =
                        listOf(
                            TabItem(CatalogueThemes.Both.name, stringResource(Res.string.catalogue_both_themes)),
                            TabItem(CatalogueThemes.Dark.name, stringResource(Res.string.theme_dark), Lucide.Moon),
                            TabItem(CatalogueThemes.Light.name, stringResource(Res.string.theme_light), Lucide.Sun),
                        ),
                        selected = uiState.themes.name,
                        onSelect = { onThemesChange(CatalogueThemes.valueOf(it)) },
                    ) {}
                }
            }
            items(uiState.sections, key = { it.id }) { section ->
                Column {
                    uiState.themes.shown.forEach { theme -> CatalogueSectionFrame(section, theme) }
                }
            }
        }
    }
}
