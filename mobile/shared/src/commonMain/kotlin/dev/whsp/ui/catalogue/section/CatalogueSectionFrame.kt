package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.composeunstyled.Text
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.catalogue_section_theme
import dev.whsp.ui.resources.theme_dark
import dev.whsp.ui.resources.theme_light
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

/** One section in one theme, on that theme's canvas, under its name: what the screenshot tests capture. */
@Composable
fun CatalogueSectionFrame(section: CatalogueSection, theme: ThemeChoice, modifier: Modifier = Modifier) {
    WhspTheme(theme) {
        Column(
            modifier
                .fillMaxWidth()
                .background(WhspTheme.colors.bgCanvas)
                .padding(WhspTheme.spacing.four),
            verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.four),
        ) {
            Text(
                stringResource(
                    Res.string.catalogue_section_theme,
                    stringResource(section.name),
                    stringResource(if (theme == ThemeChoice.Light) Res.string.theme_light else Res.string.theme_dark),
                ).uppercase(),
                style = WhspTheme.type.overline,
                color = WhspTheme.colors.fgMuted,
                modifier = Modifier.semantics { heading() },
            )
            section.content(this)
        }
    }
}
