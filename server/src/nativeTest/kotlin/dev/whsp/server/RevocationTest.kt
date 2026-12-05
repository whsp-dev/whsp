package dev.whsp.server

import dev.whsp.core.AuthSessionResponse
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.DeviceMintTokenRequest
import dev.whsp.core.DeviceMintTokenResponse
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DevicePairStartResponse
import dev.whsp.core.LiveSubscribeFrame
import dev.whsp.core.LoginRequest
import dev.whsp.core.RecoveryChallengeRequest
import dev.whsp.core.RecoveryChallengeResponse
import dev.whsp.core.RecoveryCompleteRequest
import dev.whsp.core.SyncedEvent
import dev.whsp.core.WhspAccountCrypto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals

// Revoking a session closes the account sockets it opened, with `1008 invalid_token` (docs/PROTOCOL.md §3), and leaves every other
// connection alone: the same account's other sessions, and other accounts.

/** An account socket that follows [topic] with [token], once its replay is done. */
private suspend fun HttpClient.follow(ws: String, topic: OwnedTopic, token: String = topic.token): DefaultClientWebSocketSession {
    val socket = webSocketSession("$ws/v1/account/ws")
    socket.send(Frame.Text(whspJson.encodeToString(LiveSubscribeFrame(token = token, topicIds = listOf(topic.topicId)))))
    assertEquals(SyncedEvent(topic.topicId), socket.nextEvent())
    return socket
}

private suspend fun DefaultClientWebSocketSession.assertSignedOut() {
    assertEquals(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "invalid_token"), withTimeout(WAIT_MS) { closeReason.await() })
}

/** This socket still gets what is published to [topic]. */
private suspend fun DefaultClientWebSocketSession.assertLive(client: HttpClient, topic: OwnedTopic) {
    assertEquals(client.publish(topic, "still here"), nextEvent())
}

/** Signs [account] up and registers a topic to it. */
private suspend fun HttpClient.signUpWithTopic(account: TestAccount): OwnedTopic {
    val session = post("/v1/auth/signup") {
        json()
        setBody(account.request)
    }.body<AuthSessionResponse>()
    return registerAnother(session.token)
}

/** Another session for [account], as a second browser would get. */
private suspend fun HttpClient.logIn(account: TestAccount): String {
    val keys = WhspAccountCrypto.deriveMasterKeys(account.request.email, account.password, TEST_ITERATIONS)
    return post("/v1/auth/login") {
        json()
        setBody(LoginRequest(account.request.email, keys.authKey))
    }.body<AuthSessionResponse>().token
}

/** Recovers [account] with its recovery key, which revokes every session it has; gives the new session's token. */
private suspend fun HttpClient.recover(account: TestAccount): String {
    val email = account.request.email
    val rec = WhspAccountCrypto.deriveRecoveryKeys(account.recoveryKey)
    val vault = post("/v1/auth/recover/challenge") {
        json()
        setBody(RecoveryChallengeRequest(email, rec.recoveryAuthKey))
    }.body<RecoveryChallengeResponse>().vault
    val vaultDataKey = WhspAccountCrypto.unwrapVaultDataKey(rec.recoveryUnlockKey, vault.recoveryWrappedKey, "recovery")
    val newKeys = WhspAccountCrypto.deriveMasterKeys(email, "a new password", TEST_ITERATIONS)
    val newRec = WhspAccountCrypto.deriveRecoveryKeys(WhspAccountCrypto.generateRecoveryKey())
    val complete = post("/v1/auth/recover/complete") {
        json()
        setBody(
            RecoveryCompleteRequest(
                email = email,
                recoveryAuthKey = rec.recoveryAuthKey,
                newAuthKey = newKeys.authKey,
                newRecoveryAuthKey = newRec.recoveryAuthKey,
                encryptedVault = vault.encryptedVault,
                newPasswordWrappedKey = WhspAccountCrypto.wrapVaultDataKey(newKeys.passwordUnlockKey, vaultDataKey, "password"),
                newRecoveryWrappedKey = WhspAccountCrypto.wrapVaultDataKey(newRec.recoveryUnlockKey, vaultDataKey, "recovery"),
            ),
        )
    }
    assertEquals(HttpStatusCode.OK, complete.status)
    return complete.body<AuthSessionResponse>().token
}

class RevocationTest {
    @Test
    fun `logging out closes the sockets its token opened and no others`() = withLiveServer { _, client, ws ->
        val account = testAccount("ada@example.com")
        val topic = client.signUpWithTopic(account)
        val other = client.ownedTopic("grace@example.com")
        val signedOut = client.follow(ws, topic)
        val sameTokenAgain = client.follow(ws, topic)
        val otherSession = client.follow(ws, topic, client.logIn(account))
        val otherAccount = client.follow(ws, other)

        assertEquals(HttpStatusCode.NoContent, client.post("/v1/auth/logout") { bearer(topic.token) }.status)
        signedOut.assertSignedOut()
        sameTokenAgain.assertSignedOut()
        otherSession.assertLive(client, topic)
        otherAccount.assertLive(client, other)
    }

    @Test
    fun `recovery closes every socket of the account and no others`() = withLiveServer { _, client, ws ->
        val account = testAccount("ada@example.com")
        val topic = client.signUpWithTopic(account)
        val other = client.ownedTopic("grace@example.com")
        val first = client.follow(ws, topic)
        val second = client.follow(ws, topic, client.logIn(account))
        val otherAccount = client.follow(ws, other)

        val recovered = client.recover(account)
        first.assertSignedOut()
        second.assertSignedOut()
        otherAccount.assertLive(client, other)
        client.follow(ws, topic, recovered).assertLive(client, topic)
    }

    @Test
    fun `deleting an account closes every socket of the account and no others`() = withLiveServer { _, client, ws ->
        val account = testAccount("ada@example.com")
        val topic = client.signUpWithTopic(account)
        val other = client.ownedTopic("grace@example.com")
        val first = client.follow(ws, topic)
        val second = client.follow(ws, topic, client.logIn(account))
        val otherAccount = client.follow(ws, other)

        val keys = WhspAccountCrypto.deriveMasterKeys(account.request.email, account.password, TEST_ITERATIONS)
        val deleted = client.delete("/v1/account") {
            json()
            bearer(topic.token)
            setBody(DeleteAccountRequest(keys.authKey))
        }
        assertEquals(HttpStatusCode.NoContent, deleted.status)
        first.assertSignedOut()
        second.assertSignedOut()
        otherAccount.assertLive(client, other)
    }

    @Test
    fun `an expired pairing closes the sockets of the token it minted and no others`() {
        val clock = MutableClock()
        withLiveServer(clock = clock) { services, client, ws ->
            val topic = client.ownedTopic()
            val started = client.post("/v1/auth/device/start") {
                json()
                setBody(DevicePairStartRequest(WhspAccountCrypto.generatePairingKeyPair().publicKey))
            }.body<DevicePairStartResponse>()
            val minted = client.post("/v1/auth/device/mint-token") {
                json()
                bearer(topic.token)
                setBody(DeviceMintTokenRequest(started.userCode))
            }.body<DeviceMintTokenResponse>()
            val cli = client.follow(ws, topic, minted.cliSessionToken)
            val browser = client.follow(ws, topic)

            clock.now += PairingService.PAIRING_TTL_MS + 1
            services.reap()
            cli.assertSignedOut()
            browser.assertLive(client, topic)
        }
    }
}
