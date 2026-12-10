package dev.whsp.ui.components.platform

import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.PlatformImeOptions

/**
 * The platform's IME options for a field of [contentType], which every field of the app takes; `null` on Android, where the
 * semantics property drives Autofill directly and the system's text input is Compose's own.
 *
 * On iOS: the `UITextContentType`, where Compose (1.13) doesn't bridge [ContentType] to UIKit's password autofill itself (only the
 * types the app's fields use; any other keeps Compose's choice from the keyboard type). And on a Mac, which runs the iPad app,
 * Compose's native text input: its own input has no context menu there, takes no paste and gets no Passwords AutoFill, which a
 * UIKit text view behind the field gives.
 */
internal expect fun textInputImeOptions(contentType: ContentType? = null): PlatformImeOptions?
