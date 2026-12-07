package dev.whsp.ui.components.field

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEditable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.whsp.ui.account.DeleteAccountScreen
import dev.whsp.ui.account.DeleteAccountUiState
import dev.whsp.ui.components.field.RecordingAutofillManager.Companion.CANCEL
import dev.whsp.ui.components.field.RecordingAutofillManager.Companion.COMMIT
import dev.whsp.ui.recovery.RecoveryKeyScreen
import dev.whsp.ui.recovery.RecoveryKeyUiState
import dev.whsp.ui.signin.SignInScreen
import dev.whsp.ui.signin.SignInUiState
import dev.whsp.ui.signup.SignUpScreen
import dev.whsp.ui.signup.SignUpUiState
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [RecordingAutofillManager::class])
class FieldAutofillTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `sign in fields carry username email and password content types`() {
        compose.setContent { WhspTheme(ThemeChoice.Light) { SignInScreen(SignInUiState(), { _, _ -> }, {}, {}, {}) } }
        compose.onNode(hasContentDescription("Email") and isEditable())
            .assert(hasContentType(AccountContentTypes.Email))
        compose.onNode(hasContentDescription("Password") and isEditable()).assert(hasContentType(ContentType.Password))
    }

    @Test
    fun `unlock screen password field carries password content type`() {
        compose.setContent { WhspTheme(ThemeChoice.Light) { SignInScreen(SignInUiState(lockedEmail = SAMPLE_EMAIL), { _, _ -> }, {}, {}, {}) } }
        compose.onNode(hasContentDescription("Password") and isEditable()).assert(hasContentType(ContentType.Password))
    }

    @Test
    fun `sign up fields carry new username email and new password content types`() {
        compose.setContent { WhspTheme(ThemeChoice.Light) { SignUpScreen(SignUpUiState.Ready(), { _, _ -> }, {}, {}, {}) } }
        compose.onNode(hasContentDescription("Email") and isEditable())
            .assert(hasContentType(AccountContentTypes.NewEmail))
        compose.onNode(hasContentDescription("Password") and isEditable()).assert(hasContentType(ContentType.NewPassword))
    }

    @Test
    fun `delete account password field carries password content type`() {
        compose.setContent { WhspTheme(ThemeChoice.Light) { DeleteAccountScreen(DeleteAccountUiState(email = SAMPLE_EMAIL), {}, {}, {}) } }
        compose.onNode(hasContentDescription("Your password") and isEditable()).assert(hasContentType(ContentType.Password))
    }

    @Test
    fun `recovery key confirmation field has no autofill content type`() {
        compose.setContent {
            WhspTheme(ThemeChoice.Light) {
                RecoveryKeyScreen(uiState = RecoveryKeyUiState(email = SAMPLE_EMAIL, recoveryKey = SAMPLE_RECOVERY_KEY), onConfirm = {})
            }
        }
        compose.onNode(hasContentDescription("Type the last 6 characters of the key") and isEditable())
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentType))
    }

    @Test
    fun `a sign in that succeeds commits once its fields leave`() {
        val autofill = recordAutofill { leave -> SignInScreen(SignInUiState(), { _, _ -> leave() }, {}, {}, {}) }
        compose.onNode(hasText("Sign in") and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(COMMIT), autofill)
    }

    @Test
    fun `a sign in that fails keeps its fields and commits nothing`() {
        val autofill = recordAutofill { SignInScreen(SignInUiState(), { _, _ -> }, {}, {}, {}) }
        compose.onNode(hasText("Sign in") and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(emptyList(), autofill)
    }

    @Test
    fun `a sign up that succeeds commits once its fields leave`() {
        val autofill = recordAutofill { leave -> SignUpScreen(SignUpUiState.Ready(), { _, _ -> leave() }, {}, {}, {}) }
        compose.onNode(hasText("Create account") and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(COMMIT), autofill)
    }

    @Test
    fun `creating an account from sign in cancels autofill before its fields leave`() {
        val autofill = recordAutofill { leave -> SignInScreen(SignInUiState(), { _, _ -> }, onCreateAccount = leave, {}, {}) }
        compose.onNodeWithText("Create one").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(CANCEL, autofill.firstOrNull())
    }

    @Test
    fun `switching account from unlock cancels autofill before its fields leave`() {
        val autofill = recordAutofill { leave -> SignInScreen(SignInUiState(lockedEmail = SAMPLE_EMAIL), { _, _ -> }, {}, onSwitchAccount = leave, {}) }
        compose.onNodeWithText("Switch account").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(CANCEL, autofill.firstOrNull())
    }

    @Test
    fun `signing in from sign up cancels autofill before its fields leave`() {
        val autofill = recordAutofill { leave -> SignUpScreen(SignUpUiState.Ready(), { _, _ -> }, {}, {}, onSignIn = leave) }
        compose.onNodeWithText("Sign in").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(CANCEL, autofill.firstOrNull())
    }

    @Test
    fun `going back from delete account cancels autofill before its fields leave`() {
        val autofill = recordAutofill { leave -> DeleteAccountScreen(DeleteAccountUiState(email = SAMPLE_EMAIL), onBack = leave, {}, {}) }
        compose.onNodeWithContentDescription("Back").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(CANCEL, autofill.firstOrNull())
    }

    @Test
    fun `deleting the account cancels autofill before its fields leave`() {
        val autofill = recordAutofill { leave -> DeleteAccountScreen(DeleteAccountUiState(email = SAMPLE_EMAIL), {}, onDelete = { leave() }, {}) }
        compose.onNode(hasText("Delete account") and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(CANCEL, autofill.firstOrNull())
    }

    /** A combined [ContentType] has no `equals`, so the field must carry the very instance: the ones the screens use. */
    private fun hasContentType(expected: ContentType): SemanticsMatcher = SemanticsMatcher("${SemanticsProperties.ContentType.name} is $expected") { node ->
        node.config.getOrNull(SemanticsProperties.ContentType) == expected
    }

    /** Shows [content] until it calls `leave`, then nothing, and returns what Compose asked of Android's autofill meanwhile. */
    private fun recordAutofill(content: @Composable (leave: () -> Unit) -> Unit): List<String> {
        RecordingAutofillManager.calls.clear()
        compose.setContent {
            var shown by remember { mutableStateOf(true) }
            WhspTheme(ThemeChoice.Light) {
                if (shown) content { shown = false }
            }
        }
        return RecordingAutofillManager.calls
    }

    private companion object {
        const val SAMPLE_EMAIL = "ada@example.com"
        const val SAMPLE_RECOVERY_KEY = "whsp_rec_Hs4mmCQkMVSrKLokmdetwfXz0_DUhw6SCwQPFeNm2k0"
    }
}
