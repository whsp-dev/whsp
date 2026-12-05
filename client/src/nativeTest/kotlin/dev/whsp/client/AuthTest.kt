package dev.whsp.client

import dev.whsp.core.LoginRequest
import dev.whsp.core.SignupRequest
import dev.whsp.core.TopicVault
import dev.whsp.core.WhspAccountCrypto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Sign-up, sign-in and deleting the account against a real server, as the app does them. */
class AuthTest {
    private suspend fun signUpRequest(email: String, password: String): SignupRequest {
        val keys = WhspAccountCrypto.deriveMasterKeys(email, password, 1_000)
        val recovery = WhspAccountCrypto.deriveRecoveryKeys(WhspAccountCrypto.generateRecoveryKey())
        val vaultDataKey = WhspAccountCrypto.generateVaultDataKey()
        return SignupRequest(
            email = email,
            authKey = keys.authKey,
            recoveryAuthKey = recovery.recoveryAuthKey,
            encryptedVault = WhspAccountCrypto.encryptVault(vaultDataKey, TopicVault(updatedAtMs = 1)),
            passwordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(keys.passwordUnlockKey, vaultDataKey, "password"),
            recoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(recovery.recoveryUnlockKey, vaultDataKey, "recovery"),
        )
    }

    @Test
    fun `the config says sign-up is open and asks for no human check`() = withRelay { relay ->
        val config = relay.account.config()
        assertTrue(config.allowSignup)
        assertEquals(null, config.turnstileSiteKey)
    }

    @Test
    fun `an account signed up signs in with the same keys and a second sign-up with its email is refused`() = withRelay { relay ->
        val request = signUpRequest("ada@example.com", "correct horse battery")
        val made = relay.account.signUp(request)
        assertEquals("ada@example.com", made.email)

        val again = relay.account.logIn(LoginRequest(request.email, request.authKey))
        assertEquals(made.accountId, again.accountId)
        assertEquals(request.passwordWrappedKey, again.vault.passwordWrappedKey)

        val taken = assertFailsWith<ServerRefusal> { relay.account.signUp(request) }
        assertEquals(ErrorCode.EMAIL_TAKEN, taken.code)
    }

    @Test
    fun `a wrong auth key is refused as invalid credentials`() = withRelay { relay ->
        val request = signUpRequest("ada@example.com", "correct horse battery")
        relay.account.signUp(request)
        val wrong = WhspAccountCrypto.deriveMasterKeys(request.email, "wrong password", 1_000).authKey
        val refused = assertFailsWith<ServerRefusal> { relay.account.logIn(LoginRequest(request.email, wrong)) }
        assertEquals(ErrorCode.INVALID_CREDENTIALS, refused.code)
    }

    @Test
    fun `deleting the account needs its auth key and then the token stops working`() = withRelay { relay ->
        val request = signUpRequest("ada@example.com", "correct horse battery")
        val token = relay.account.signUp(request).token
        val wrong = WhspAccountCrypto.deriveMasterKeys(request.email, "wrong password", 1_000).authKey
        assertEquals(ErrorCode.INVALID_CREDENTIALS, assertFailsWith<ServerRefusal> { relay.account.deleteAccount(token, wrong) }.code)

        relay.account.deleteAccount(token, request.authKey)
        assertEquals(ErrorCode.INVALID_TOKEN, assertFailsWith<ServerRefusal> { relay.account.me(token) }.code)
    }
}
