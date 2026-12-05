package dev.whsp.ui.components.platform

import androidx.compose.ui.platform.ClipEntry

/** [text] as a clipboard entry, for the copy buttons; Android shows [label] with it where the clipboard is shown. */
internal expect fun plainTextClip(label: String, text: String): ClipEntry
