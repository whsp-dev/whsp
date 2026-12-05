package dev.whsp.server

import dev.whsp.core.AccountMeResponse
import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.EncryptedVaultRecord
import dev.whsp.core.LoginRequest
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.RecoveryChallengeRequest
import dev.whsp.core.RecoveryChallengeResponse
import dev.whsp.core.RecoveryCompleteRequest
import dev.whsp.core.TopicVault
import dev.whsp.core.VaultTopic
import dev.whsp.core.WhspAccountCrypto
import dev.whsp.core.WhspCrypto
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountRoutesTest {
    @Test
    fun `deleting an account with its password removes everything it held and nothing else`() = withServer { services, client ->
        val account = testAccount("ada@example.com")
        val session = client.post("/v1/auth/signup") {
            json()
            setBody(account.request)
        }.body<AuthSessionResponse>()
        val topic = client.registerAnother(session.token)
        client.publish(topic, "sealed")
        // A deleted message leaves a tombstone, which goes with the account too.
        val gone = client.publish(topic, "gone")
        assertEquals(HttpStatusCode.NoContent, client.delete("/v1/topics/${topic.topicId}/messages/${gone.id}") { bearer(session.token) }.status)
        val other = client.ownedTopic("grace@example.com")
        client.publish(other, "kept")
        val keys = WhspAccountCrypto.deriveMasterKeys(account.request.email, account.password, TEST_ITERATIONS)
        val wrong = WhspAccountCrypto.deriveMasterKeys(account.request.email, "not the password", TEST_ITERATIONS)

        client.delete("/v1/account") {
            json()
            bearer(session.token)
            setBody(DeleteAccountRequest(wrong.authKey))
        }.assertError(HttpStatusCode.Unauthorized, "invalid_credentials")
        assertEquals(HttpStatusCode.OK, client.get("/v1/auth/me") { bearer(session.token) }.status)

        val deleted = client.delete("/v1/account") {
            json()
            bearer(session.token)
            setBody(DeleteAccountRequest(keys.authKey))
        }
        assertEquals(HttpStatusCode.NoContent, deleted.status)
        client.get("/v1/auth/me") { bearer(session.token) }.assertError(HttpStatusCode.Unauthorized, "invalid_token")
        client.post("/v1/auth/login") {
            json()
            setBody(LoginRequest(account.request.email, keys.authKey))
        }.assertError(HttpStatusCode.Unauthorized, "invalid_credentials")

        val held = listOf("account" to "id", "vault" to "account_id", "session" to "account_id", "topic" to "account_id")
            .plus(listOf("message" to "account_id", "tombstone" to "account_id"))
        for ((table, column) in held) {
            assertEquals("0", services.database.query("SELECT count(*) FROM $table WHERE $column = ?", session.accountId)[0][0], table)
        }
        assertEquals("1", services.database.query("SELECT count(*) FROM message WHERE topic_id = ?", other.topicId)[0][0])

        // The email and the topic id are free again.
        val again = client.post("/v1/auth/signup") {
            json()
            setBody(testAccount("ada@example.com").request)
        }
        assertEquals(HttpStatusCode.Created, again.status)
        assertEquals(HttpStatusCode.Created, client.put("/v1/account/topics/${topic.topicId}") { bearer(again.body<AuthSessionResponse>().token) }.status)
    }

    @Test
    fun `sign-up login vault sync and logout work end to end`() = withServer { services, client ->
        val account = testAccount()
        val signup = client.post("/v1/auth/signup") {
            json()
            setBody(account.request)
        }
        assertEquals(HttpStatusCode.Created, signup.status)
        val session = signup.body<AuthSessionResponse>()
        assertEquals("alice@example.com", session.email)
        assertEquals(1, session.vault.revision)

        // The server stores no client key in the clear: no auth key, recovery key or token in any account/session row.
        val account0 = services.database.q.accountById(session.accountId).executeAsOne()
        assertFalse(account0.auth_hash.contentEquals(ServerCrypto.decodeKey(account.request.authKey)!!))

        // Log in elsewhere with the same password; unwrap the vault key locally.
        val keys = WhspAccountCrypto.deriveMasterKeys("  ALICE@example.com ", account.password, TEST_ITERATIONS)
        val login = client.post("/v1/auth/login") {
            json()
            setBody(LoginRequest("alice@example.com", keys.authKey))
        }.body<AuthSessionResponse>()
        val vdk = WhspAccountCrypto.unwrapVaultDataKey(keys.passwordUnlockKey, login.vault.passwordWrappedKey, "password")
        assertContentEquals(account.vaultDataKey, vdk)

        val me = client.get("/v1/auth/me") { bearer(login.token) }.body<AccountMeResponse>()
        assertEquals(session.accountId, me.accountId)

        // Device A adds a topic at revision 1.
        val topic = WhspCrypto.generateTopicKeyPair()
        val vault = TopicVault(
            updatedAtMs = 2,
            topics = listOf(VaultTopic(topic.topicId, "NAS", publicKey = topic.publicKey, privateKey = topic.privateKey, createdAtMs = 2)),
        )
        val put = client.put("/v1/account/vault") {
            json()
            bearer(session.token)
            setBody(PutVaultRequest(expectedRevision = 1, encryptedVault = WhspAccountCrypto.encryptVault(vdk, vault)))
        }
        assertEquals(HttpStatusCode.OK, put.status)
        assertEquals(2, put.body<EncryptedVaultRecord>().revision)
        assertFalse(put.bodyAsText().contains("NAS"))

        // Device B, still on revision 1, is told to re-read instead of overwriting.
        val stale = client.put("/v1/account/vault") {
            json()
            bearer(login.token)
            setBody(PutVaultRequest(expectedRevision = 1, encryptedVault = WhspAccountCrypto.encryptVault(vdk, TopicVault(updatedAtMs = 3))))
        }
        stale.assertError(HttpStatusCode.Conflict, "vault_conflict")
        val fresh = client.get("/v1/account/vault") { bearer(login.token) }.body<EncryptedVaultRecord>()
        assertEquals(vault, WhspAccountCrypto.decryptVault(vdk, fresh.encryptedVault))

        assertEquals(HttpStatusCode.NoContent, client.post("/v1/auth/logout") { bearer(login.token) }.status)
        client.get("/v1/auth/me") { bearer(login.token) }.assertError(HttpStatusCode.Unauthorized, "invalid_token")
        assertEquals(HttpStatusCode.OK, client.get("/v1/auth/me") { bearer(session.token) }.status)
    }

    @Test
    fun `bad credentials duplicate emails and malformed keys are refused`() = withServer { _, client ->
        val account = testAccount()
        client.post("/v1/auth/signup") {
            json()
            setBody(account.request)
        }

        val dup = client.post("/v1/auth/signup") {
            json()
            setBody(testAccount(email = "alice@EXAMPLE.com").request)
        }
        dup.assertError(HttpStatusCode.Conflict, "email_taken")

        val wrong = WhspAccountCrypto.deriveMasterKeys(account.request.email, "wrong password", TEST_ITERATIONS)
        val badLogin = client.post("/v1/auth/login") {
            json()
            setBody(LoginRequest(account.request.email, wrong.authKey))
        }
        badLogin.assertError(HttpStatusCode.Unauthorized, "invalid_credentials")
        val unknown = client.post("/v1/auth/login") {
            json()
            setBody(LoginRequest("nobody@example.com", wrong.authKey))
        }
        unknown.assertError(HttpStatusCode.Unauthorized, "invalid_credentials")
        assertEquals(badLogin.bodyAsText(), unknown.bodyAsText())

        val other = testAccount(email = "bob@example.com")
        for ((bad, code) in listOf(
            other.request.copy(email = "not-an-email") to "bad_email",
            other.request.copy(authKey = "short") to "bad_key",
            other.request.copy(passwordWrappedKey = "AAAA") to "bad_key",
            other.request.copy(encryptedVault = "!!!") to "bad_vault",
        )) {
            val resp = client.post("/v1/auth/signup") {
                json()
                setBody(bad)
            }
            resp.assertError(HttpStatusCode.BadRequest, code)
        }
        client.get("/v1/account/vault").assertError(HttpStatusCode.Unauthorized, "invalid_token")
        client.get("/v1/account/vault") { bearer("whsp_tok_made-up") }.assertError(HttpStatusCode.Unauthorized, "invalid_token")
    }

    @Test
    fun `closed sign-up and the human check refuse sign-up`() {
        withServer(ServerConfig(allowSignup = false)) { _, client ->
            val resp = client.post("/v1/auth/signup") {
                json()
                setBody(testAccount().request)
            }
            resp.assertError(HttpStatusCode.Forbidden, "signup_closed")
        }
        withServer(
            ServerConfig(turnstileSiteKey = "site", turnstileSecret = "secret"),
            captcha = TurnstileVerifier("secret") { _, token -> """{"success":${token == "good"}}""" },
        ) { _, client ->
            val noToken = client.post("/v1/auth/signup") {
                json()
                setBody(testAccount().request)
            }
            noToken.assertError(HttpStatusCode.Forbidden, "captcha_failed")
            val passed = client.post("/v1/auth/signup") {
                json()
                setBody(testAccount().request.copy(turnstileToken = "good"))
            }
            assertEquals(HttpStatusCode.Created, passed.status)
        }
        withServer(
            ServerConfig(turnstileSiteKey = "site", turnstileSecret = "secret"),
            captcha = TurnstileVerifier("secret") { _, _ -> error("network down") },
        ) { _, client ->
            val down = client.post("/v1/auth/signup") {
                json()
                setBody(testAccount().request.copy(turnstileToken = "any"))
            }
            down.assertError(HttpStatusCode.ServiceUnavailable, "captcha_unavailable")
        }
    }

    @Test
    fun `recovery rotates both keys and signs every session out`() = withServer { _, client ->
        val account = testAccount()
        val original = client.post("/v1/auth/signup") {
            json()
            setBody(account.request)
        }.body<AuthSessionResponse>()

        val rec = WhspAccountCrypto.deriveRecoveryKeys(account.recoveryKey)
        val wrongRec = WhspAccountCrypto.deriveRecoveryKeys(WhspAccountCrypto.generateRecoveryKey())
        val refused = client.post("/v1/auth/recover/challenge") {
            json()
            setBody(RecoveryChallengeRequest(account.request.email, wrongRec.recoveryAuthKey))
        }
        refused.assertError(HttpStatusCode.Unauthorized, "invalid_recovery_key")

        val challenge = client.post("/v1/auth/recover/challenge") {
            json()
            setBody(RecoveryChallengeRequest(account.request.email, rec.recoveryAuthKey))
        }.body<RecoveryChallengeResponse>()
        val vdk = WhspAccountCrypto.unwrapVaultDataKey(rec.recoveryUnlockKey, challenge.vault.recoveryWrappedKey, "recovery")
        assertContentEquals(account.vaultDataKey, vdk)

        // New password and a new recovery key, both wrapping the same vault data key.
        val newKeys = WhspAccountCrypto.deriveMasterKeys(account.request.email, "brand new password", TEST_ITERATIONS)
        val newRecoveryKey = WhspAccountCrypto.generateRecoveryKey()
        val newRec = WhspAccountCrypto.deriveRecoveryKeys(newRecoveryKey)
        val complete = client.post("/v1/auth/recover/complete") {
            json()
            setBody(
                RecoveryCompleteRequest(
                    email = account.request.email,
                    recoveryAuthKey = rec.recoveryAuthKey,
                    newAuthKey = newKeys.authKey,
                    newRecoveryAuthKey = newRec.recoveryAuthKey,
                    encryptedVault = challenge.vault.encryptedVault,
                    newPasswordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(newKeys.passwordUnlockKey, vdk, "password"),
                    newRecoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(newRec.recoveryUnlockKey, vdk, "recovery"),
                ),
            )
        }
        assertEquals(HttpStatusCode.OK, complete.status)
        val recovered = complete.body<AuthSessionResponse>()
        assertEquals(2, recovered.vault.revision)

        client.get("/v1/auth/me") { bearer(original.token) }.assertError(HttpStatusCode.Unauthorized, "invalid_token")
        assertEquals(HttpStatusCode.OK, client.get("/v1/auth/me") { bearer(recovered.token) }.status)

        val oldKeys = WhspAccountCrypto.deriveMasterKeys(account.request.email, account.password, TEST_ITERATIONS)
        val oldLogin = client.post("/v1/auth/login") {
            json()
            setBody(LoginRequest(account.request.email, oldKeys.authKey))
        }
        oldLogin.assertError(HttpStatusCode.Unauthorized, "invalid_credentials")
        val newLogin = client.post("/v1/auth/login") {
            json()
            setBody(LoginRequest(account.request.email, newKeys.authKey))
        }.body<AuthSessionResponse>()
        val unwrapped = WhspAccountCrypto.unwrapVaultDataKey(newKeys.passwordUnlockKey, newLogin.vault.passwordWrappedKey, "password")
        assertContentEquals(account.vaultDataKey, unwrapped)

        // The old recovery key is spent.
        val reused = client.post("/v1/auth/recover/challenge") {
            json()
            setBody(RecoveryChallengeRequest(account.request.email, rec.recoveryAuthKey))
        }
        reused.assertError(HttpStatusCode.Unauthorized, "invalid_recovery_key")
        assertTrue(newRecoveryKey.startsWith("whsp_rec_"))
    }
}
