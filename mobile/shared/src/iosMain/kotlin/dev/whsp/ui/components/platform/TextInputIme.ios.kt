package dev.whsp.ui.components.platform

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.PlatformImeOptions
import dev.whsp.ui.components.field.AccountContentTypes
import platform.Foundation.NSProcessInfo
import platform.Foundation.iOSAppOnMac
import platform.UIKit.UITextContentTypeNewPassword
import platform.UIKit.UITextContentTypePassword
import platform.UIKit.UITextContentTypeUsername

// The iPad app on a Mac (Apple silicon): Compose's own text input has no menu, paste or AutoFill there.
internal val onMac = NSProcessInfo.processInfo.iOSAppOnMac

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun textInputImeOptions(contentType: ContentType?): PlatformImeOptions? {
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
        }
    if (uikitType == null && !onMac) return null
    return PlatformImeOptions {
        if (uikitType != null) textContentType(uikitType)
        if (onMac) usingNativeTextInput(true)
    }
}
