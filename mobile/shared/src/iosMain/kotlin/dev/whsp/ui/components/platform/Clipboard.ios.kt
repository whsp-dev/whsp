package dev.whsp.ui.components.platform

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry

// iOS has no label for a clipboard entry.
@OptIn(ExperimentalComposeUiApi::class)
internal actual fun plainTextClip(label: String, text: String): ClipEntry = ClipEntry.withPlainText(text)
