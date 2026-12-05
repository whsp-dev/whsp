package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import dev.whsp.ui.components.brand.CursorText
import dev.whsp.ui.components.brand.Logo
import dev.whsp.ui.components.brand.LogoMark
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_prompt
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LogoAndCursor() {
    Row(horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.six), verticalAlignment = Alignment.CenterVertically) {
        Logo()
        LogoMark()
        CursorText(stringResource(Res.string.sample_prompt), style = WhspTheme.type.code, color = WhspTheme.colors.fgPrimary, gap = false)
    }
}
