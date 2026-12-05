package dev.whsp.ui.components.brand

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.composeunstyled.Text
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.app_name
import dev.whsp.ui.theme.WhspTheme
import dev.whsp.ui.theme.WhspTracking
import org.jetbrains.compose.resources.stringResource

/** The mark and the name, as the web's header shows them (`Logo.svelte`: `gap-2 text-sm font-semibold tracking-tight`). */
@Composable
fun Logo(modifier: Modifier = Modifier) {
    val name = stringResource(Res.string.app_name)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = name },
        horizontalArrangement = Arrangement.spacedBy(WhspTheme.spacing.two),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LogoMark()
        Text(name, style = WhspTheme.type.strong.copy(letterSpacing = WhspTracking.tight), color = WhspTheme.colors.fgPrimary)
    }
}
