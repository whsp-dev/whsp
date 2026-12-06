package dev.whsp.ui.components.platform

import androidx.compose.runtime.Composable

// No iPhone or iPad folds.
@Composable
internal actual fun rememberVerticalFold(): VerticalFold? = null
