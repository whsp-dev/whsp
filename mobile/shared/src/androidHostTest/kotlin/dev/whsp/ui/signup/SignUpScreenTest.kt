package dev.whsp.ui.signup

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.whsp.ui.theme.ThemeChoice
import dev.whsp.ui.theme.WhspTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SignUpScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(state: SignUpUiState.Ready) = compose.setContent {
        WhspTheme(ThemeChoice.Light) {
            SignUpScreen(state, onSubmit = { _, _ -> }, onHumanCheck = {}, onRetry = {}, onSignIn = {})
        }
    }

    @Test
    fun `create account stays disabled until the human check passes`() {
        show(SignUpUiState.Ready(humanCheckUrl = CHECK_URL))
        compose.onNodeWithText(CREATE).assertIsNotEnabled()
    }

    @Test
    fun `create account is enabled once the human check passed`() {
        show(SignUpUiState.Ready(humanCheckUrl = CHECK_URL, checkPassed = true))
        compose.onNodeWithText(CREATE).assertIsEnabled()
    }

    @Test
    fun `a server without a human check lets the form be sent at once`() {
        show(SignUpUiState.Ready())
        compose.onNodeWithText(CREATE).assertIsEnabled()
    }

    private companion object {
        const val CHECK_URL = "https://whsp.example.com/human-check?sitekey=site-key&theme=light"
        const val CREATE = "Create account"
    }
}
