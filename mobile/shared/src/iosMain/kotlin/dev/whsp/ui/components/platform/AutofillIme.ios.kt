package dev.whsp.ui.components.platform

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.PlatformImeOptions
import dev.whsp.ui.components.field.AccountContentTypes
import platform.UIKit.UITextContentTypeNewPassword
import platform.UIKit.UITextContentTypePassword
import platform.UIKit.UITextContentTypeUsername

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun autofillImeOptions(contentType: ContentType?): PlatformImeOptions? {
    val uikitType =
        when (contentType) {
            ContentType.Password -> UITextContentTypePassword
            ContentType.NewPassword -> UITextContentTypeNewPassword
            // UIKit has no new username: the account's name, email or not, is `username`, which pairs it with the password
            // in the Keychain.
            AccountContentTypes.Email, AccountContentTypes.NewEmail,
            -> UITextContentTypeUsername
            // Any other type keeps Compose's own choice from the keyboard type (email, password, phone).
            else -> null
        } ?: return null
    return PlatformImeOptions { textContentType(uikitType) }
}
