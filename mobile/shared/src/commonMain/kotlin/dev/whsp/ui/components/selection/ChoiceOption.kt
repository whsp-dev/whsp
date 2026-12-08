package dev.whsp.ui.components.selection

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector

/** One answer [ChoiceCards] offers: what it stands for ([value]), its [label] and [icon], and a sentence or two on what it means. */
@Immutable
data class ChoiceOption<T>(val value: T, val label: String, val icon: ImageVector, val description: String)
