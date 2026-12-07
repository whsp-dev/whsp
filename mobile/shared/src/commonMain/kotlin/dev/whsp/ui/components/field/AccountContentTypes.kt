package dev.whsp.ui.components.field

import androidx.compose.ui.autofill.ContentType

/**
 * The autofill types of an account's email, named once: a combined [ContentType] has no `equals`, so the fields, the iOS mapping
 * and the tests share these instances.
 */
object AccountContentTypes {
    /** An existing account's email, which password managers fill and save as its username. */
    val Email: ContentType = ContentType.Username + ContentType.EmailAddress

    /** A new account's email, saved with its new password. */
    val NewEmail: ContentType = ContentType.NewUsername + ContentType.EmailAddress
}
