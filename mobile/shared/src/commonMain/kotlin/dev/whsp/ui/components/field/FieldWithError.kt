package dev.whsp.ui.components.field

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.whsp.ui.theme.WhspTheme

/**
 * A [field] and, while there is an [error], why its value won't do, in a danger [FieldHint] 6 dp under it (design/LANGUAGE.md,
 * Quiet text): the sentence sits with the field it's about, never in the form's alert. The field takes `isError` itself.
 */
@Composable
fun FieldWithError(error: String?, modifier: Modifier = Modifier, field: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WhspTheme.spacing.oneHalf)) {
        field()
        if (error != null) FieldHint(error, error = true)
    }
}
