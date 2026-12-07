package dev.whsp.ui.components.platform

import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.PlatformImeOptions

/**
 * iOS's `UITextContentType` for a field's [contentType], where Compose (1.13) doesn't bridge [ContentType] to UIKit's password
 * autofill itself; `null` on Android, where the semantics property drives Autofill directly. iOS maps only the types the app's
 * fields use, and leaves any other to Compose's choice from the keyboard type.
 */
internal expect fun autofillImeOptions(contentType: ContentType?): PlatformImeOptions?
