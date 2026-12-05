package dev.whsp.server

import co.touchlab.kermit.Logger
import dev.whsp.core.DeviceMintTokenRequest
import dev.whsp.core.DevicePairApproveRequest
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.HealthStatus
import dev.whsp.core.LoginRequest
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.RecoveryChallengeRequest
import dev.whsp.core.RecoveryCompleteRequest
import dev.whsp.core.RelayError
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.SignupRequest
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.http.CacheControl
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.cacheControl
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

val whspJson: Json = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

/** Everything the routes use, built once per server (tests build theirs over an in-memory database). */
class WhspServices(
    val config: ServerConfig,
    val database: WhspDatabase,
    val clock: Clock = Clock.System,
    captcha: CaptchaVerifier? = config.turnstileSecret?.let { TurnstileVerifier(it) },
) {
    val relay = RelayStore(database, clock = clock)
    val auth = AuthService(database, config.allowSignup, captcha, clock)
    val pairing = PairingService(database, auth, clock)
    val limits = RateLimits(RateLimiter(clock), TrustedProxies(config.trustedProxies))
    val staticFiles = config.webDir?.let { StaticFiles(it) }

    /** Expired messages, idle live feeds, expired pairings (and the sessions minted for ones never collected), ended rate windows. */
    suspend fun reap() {
        relay.reap()
        pairing.reap()
        limits.limiter.reap()
    }
}

/** Requests larger than this are refused before their body is read (the largest legitimate one is a ~1 MB vault). */
private const val MAX_REQUEST_BYTES = 2L * 1024 * 1024
private const val REAP_INTERVAL_MS = 60_000L
private val log = Logger.withTag("http")

private val BodyLimit = createApplicationPlugin("WhspBodyLimit") {
    onCall { call ->
        val length = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        if (length != null && length > MAX_REQUEST_BYTES) {
            throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "Request body too large")
        }
    }
}

/** Configures the relay, account, vault, pairing and (optionally) static web routes. */
fun Application.whspModule(services: WhspServices, runReaper: Boolean = false) {
    install(RequestIds)
    install(ContentNegotiation) { json(whspJson) }
    install(WebSockets)
    installErrors()
    if (services.config.corsOrigins.isNotEmpty()) {
        val origins = services.config.corsOrigins.toSet()
        install(CORS) {
            origins.forEach { allowHost(it.substringAfter("://"), schemes = listOf(it.substringBefore("://"))) }
            allowMethod(HttpMethod.Put)
            allowMethod(HttpMethod.Delete)
            allowHeader(HttpHeaders.Authorization)
            allowHeader(HttpHeaders.ContentType)
            exposeHeader(REQUEST_ID_HEADER)
            exposeHeader(HttpHeaders.RetryAfter)
            allowNonSimpleContentTypes = true
        }
    }
    install(BodyLimit)

    if (runReaper) {
        launch {
            while (isActive) {
                delay(REAP_INTERVAL_MS)
                try {
                    services.reap()
                } catch (e: CancellationException) {
                    throw e
                } catch (
                    // A failed sweep (a locked or full disk) must not end the loop; the next one tries again.
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    Logger.withTag("reaper").w { "sweep failed: ${e::class.simpleName}" }
                }
            }
        }
    }

    routing {
        get("/health") { call.respond(HealthStatus(status = "ok", service = "whsp")) }
        get("/v1/config") {
            call.respond(
                ServerPublicConfig(
                    allowSignup = services.config.allowSignup,
                    turnstileSiteKey = services.config.turnstileSiteKey,
                ),
            )
        }
        topicRoutes(services.relay, services.auth, services.limits)
        accountRoutes(services.auth, services.relay, services.limits)
        pairingRoutes(services.auth, services.pairing, services.limits)
        services.staticFiles?.let { staticRoutes(it) }
    }
}

/** Every refusal as `{"error": code, "message": ...}` (docs/PROTOCOL.md, Errors); anything unexpected is a 500 quoting only the request id. */
private fun Application.installErrors() {
    install(StatusPages) {
        exception<ApiException> { call, e ->
            e.headers.forEach { (name, value) -> call.response.header(name, value) }
            call.respond(e.status, RelayError(e.code, e.message))
        }
        exception<BadRequestException> { call, _ -> call.respond(HttpStatusCode.BadRequest, RelayError("bad_request", "Malformed request")) }
        exception<ContentTransformationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, RelayError("bad_request", "Malformed request body"))
        }
        exception<SerializationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, RelayError("bad_request", "Malformed request body"))
        }
        exception<Throwable> { call, cause ->
            if (cause is CancellationException) throw cause
            // The class only: an exception's message can quote a body, a key or an address.
            log.e { "unhandled ${cause::class.simpleName} on ${call.request.local.method.value} request=${call.requestId}" }
            call.respond(
                HttpStatusCode.InternalServerError,
                RelayError("server_error", "Internal server error; quote request ${call.requestId} if you report it"),
            )
        }
        // What Ktor answers on its own (a path no route serves, a method the path doesn't take) gets the same shape as every other
        // refusal, not an empty body. Ktor calls some wrong methods a 404 (GET on a publish path), so both look at the routes, and a
        // 405 says in Allow which methods the path takes.
        status(HttpStatusCode.NotFound) { call, _ -> call.respondUnrouted() }
        status(HttpStatusCode.MethodNotAllowed) { call, _ -> call.respondUnrouted() }
    }
}

private suspend fun ApplicationCall.respondUnrouted() {
    val allowed = allowedMethods()
    if (allowed.isEmpty() || request.local.method.value in allowed) {
        respond(HttpStatusCode.NotFound, RelayError("not_found", "Not found"))
    } else {
        response.header(HttpHeaders.Allow, allowed.joinToString(", "))
        respond(HttpStatusCode.MethodNotAllowed, RelayError("method_not_allowed", "This path takes ${allowed.joinToString(", ")}"))
    }
}

private fun ApplicationCall.topicId(): String {
    val topicId = parameters["topicId"].orEmpty()
    if (!WhspCrypto.isValidTopicId(topicId)) badRequest("bad_topic_id", "Invalid topic_id format")
    return topicId
}

private fun Route.topicRoutes(relay: RelayStore, auth: AuthService, limits: RateLimits) {
    post("/v1/topics/{topicId}") {
        limits.check(call, RateLimit.PUBLISH)
        val topicId = call.topicId()
        val envelope = call.receive<PublishEnvelope>()
        if (envelope.version != WhspProtocol.VERSION) badRequest("bad_version", "Unsupported protocol version: ${envelope.version}")
        if (envelope.ciphertext.isBlank()) badRequest("bad_ciphertext", "Empty ciphertext")
        if (envelope.ciphertext.length > WhspProtocol.MAX_CIPHERTEXT_CHARS) {
            throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "Ciphertext exceeds 64 KB limit")
        }
        call.respond(HttpStatusCode.Accepted, relay.publish(topicId, envelope))
    }

    get("/v1/topics/{topicId}/messages") {
        call.respond(relay.history(call.topicId(), call.request.queryParameters["since"]))
    }

    delete("/v1/topics/{topicId}/messages/{id}") {
        val session = call.session(auth)
        val topicId = call.topicId()
        if (!relay.delete(session.accountId, topicId, call.parameters["id"].orEmpty())) notFound("not_found", "Message not found")
        call.respond(HttpStatusCode.NoContent)
    }

    webSocket("/v1/topics/{topicId}/ws") {
        val topicId = call.parameters["topicId"].orEmpty()
        if (!WhspCrypto.isValidTopicId(topicId)) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "bad_topic_id"))
            return@webSocket
        }
        if (!relay.isRegistered(topicId)) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unknown_topic"))
            return@webSocket
        }
        val (replay, feed) = relay.subscribe(topicId, call.request.queryParameters["since"])
        val seen = HashSet<String>(replay.size + 16)
        for (msg in replay) {
            if (seen.add(msg.id)) send(Frame.Text(whspJson.encodeToString(msg)))
        }
        val senderJob = launch {
            feed.collect { msg -> if (seen.add(msg.id)) send(Frame.Text(whspJson.encodeToString(msg))) }
        }
        try {
            for (frame in incoming) {
                if (frame is Frame.Close) break
            }
        } finally {
            senderJob.cancel()
        }
    }
}

private fun ApplicationCall.session(auth: AuthService): AuthedSession = auth.authenticate(request.headers[HttpHeaders.Authorization])

private fun Route.accountRoutes(auth: AuthService, relay: RelayStore, limits: RateLimits) {
    route("/v1/auth") {
        post("/signup") { call.respond(HttpStatusCode.Created, auth.signup(call.receive<SignupRequest>())) }
        post("/login") {
            limits.check(call, RateLimit.LOGIN)
            call.respond(auth.login(call.receive<LoginRequest>()))
        }
        post("/logout") {
            auth.logout(call.session(auth))
            call.respond(HttpStatusCode.NoContent)
        }
        get("/me") { call.respond(auth.me(call.session(auth))) }
        post("/recover/challenge") {
            limits.check(call, RateLimit.RECOVERY)
            call.respond(auth.recoveryChallenge(call.receive<RecoveryChallengeRequest>()))
        }
        post("/recover/complete") {
            limits.check(call, RateLimit.RECOVERY)
            call.respond(auth.recoveryComplete(call.receive<RecoveryCompleteRequest>()))
        }
    }
    route("/v1/account/topics/{topicId}") {
        put {
            val session = call.session(auth)
            val created = relay.register(session.accountId, call.parameters["topicId"].orEmpty())
            call.respond(if (created) HttpStatusCode.Created else HttpStatusCode.NoContent)
        }
        delete {
            val session = call.session(auth)
            relay.unregister(session.accountId, call.topicId())
            call.respond(HttpStatusCode.NoContent)
        }
    }
    route("/v1/account/vault") {
        get { call.respond(auth.getVault(call.session(auth))) }
        put {
            val session = call.session(auth)
            call.respond(auth.putVault(session, call.receive<PutVaultRequest>()))
        }
    }
}

private fun Route.pairingRoutes(auth: AuthService, pairing: PairingService, limits: RateLimits) {
    route("/v1/auth/device") {
        post("/start") {
            limits.check(call, RateLimit.PAIRING_START)
            call.respond(HttpStatusCode.Created, pairing.start(call.receive<DevicePairStartRequest>()))
        }
        get("/lookup") {
            call.session(auth)
            call.respond(pairing.lookup(call.request.queryParameters["code"].orEmpty()))
        }
        post("/mint-token") {
            val session = call.session(auth)
            call.respond(pairing.mintToken(session, call.receive<DeviceMintTokenRequest>().userCode))
        }
        post("/approve") {
            val session = call.session(auth)
            pairing.approve(session, call.receive<DevicePairApproveRequest>())
            call.respond(HttpStatusCode.NoContent)
        }
        get("/poll") {
            val params = call.request.queryParameters
            call.response.cacheControl(CacheControl.NoStore(null))
            call.respond(pairing.poll(params["pairing_id"].orEmpty(), params["code"].orEmpty()))
        }
    }
}

private fun Route.staticRoutes(files: StaticFiles) {
    get("{path...}") {
        val segments = call.parameters.getAll("path").orEmpty()
        if (segments.firstOrNull() in setOf("v1", "health")) notFound("not_found", "Not found")
        val file = files.resolve(segments) ?: notFound("not_found", "Not found")
        call.response.header("X-Content-Type-Options", "nosniff")
        call.response.header("Referrer-Policy", "no-referrer")
        if (file.immutable) {
            call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
        } else {
            call.response.header(HttpHeaders.CacheControl, "no-cache")
            call.response.header("X-Frame-Options", "DENY")
        }
        call.respondBytes(file.bytes, file.contentType)
    }
}
