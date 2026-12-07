package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import dev.whsp.ui.components.field.TextArea
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sample_text_area
import dev.whsp.ui.resources.sample_text_area_label
import dev.whsp.ui.theme.WhspTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TextAreas() {
    val text = stringResource(Res.string.sample_text_area)
    Column(verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.three)) {
        TextArea(rememberTextFieldState(text), label = stringResource(Res.string.sample_text_area_label))
        TextArea(rememberTextFieldState(), label = stringResource(Res.string.sample_text_area_label), enabled = false)
    }
}
