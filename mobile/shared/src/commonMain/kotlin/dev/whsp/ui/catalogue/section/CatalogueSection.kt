package dev.whsp.ui.catalogue.section

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import org.jetbrains.compose.resources.StringResource

/** One entry of the catalogue: a component's [name] and its looks and states, shown by [content]. */
@Immutable
class CatalogueSection(val name: StringResource, val content: @Composable ColumnScope.() -> Unit) {
    /** A name for files and keys that never changes with the language: the string's own name, `catalogue_` dropped. */
    val id: String get() = name.key.removePrefix(PREFIX)
}

private const val PREFIX = "catalogue_"
