package dev.whsp.ui.components.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector

/** One tab: its [key], the [label] it shows and an optional Lucide [icon] before it. */
@Immutable
data class TabItem(val key: String, val label: String, val icon: ImageVector? = null)
