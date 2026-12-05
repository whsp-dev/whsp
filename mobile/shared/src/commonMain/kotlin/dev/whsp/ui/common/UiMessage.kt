package dev.whsp.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** A sentence for a person, from the string resources: what a ViewModel hands a screen (docs/MOBILE.md, Conventions: no text in Kotlin). */
@Immutable
data class UiMessage(val resource: StringResource, val args: List<String> = emptyList())

/** The sentence, in the reader's language. */
@Composable
fun UiMessage.text(): String = stringResource(resource, *args.toTypedArray())
