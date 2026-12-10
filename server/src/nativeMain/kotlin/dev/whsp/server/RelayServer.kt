package dev.whsp.server

import co.touchlab.kermit.Logger
import dev.whsp.core.AccountTopicsResponse
import dev.whsp.core.DeleteAccountRequest
import dev.whsp.core.DeviceMintTokenRequest
import dev.whsp.core.DevicePairApproveRequest
import dev.whsp.core.DevicePairStartRequest
import dev.whsp.core.DeviceRegistration
import dev.whsp.core.HealthStatus
import dev.whsp.core.LiveEvent
import dev.whsp.core.LivePingFrame
import dev.whsp.core.LiveSubscribeFrame
import dev.whsp.core.LoginRequest
import dev.whsp.core.MinVersions
import dev.whsp.core.PongEvent
import dev.whsp.core.PublishEnvelope
import dev.whsp.core.PutVaultRequest
import dev.whsp.core.RecoveryChallengeRequest
import dev.whsp.core.RecoveryCompleteRequest
import dev.whsp.core.RelayError
import dev.whsp.core.ServerPublicConfig
import dev.whsp.core.SignupRequest
import dev.whsp.core.SyncedEvent
import dev.whsp.core.TopicErrorEvent
import dev.whsp.core.TopicRegistration
import dev.whsp.core.WebhookReceipt
import dev.whsp.core.WebhookTokenUpdate
import dev.whsp.core.WhspClient
import dev.whsp.core.WhspCrypto
import dev.whsp.core.WhspProtocol
import io.ktor.http.CacheControl
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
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
import io.ktor.server.request.receiveChannel
import io.ktor.server.request.receiveText
import io.ktor.server.response.cacheControl
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.RoutingHandler
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.webSocket
import io.ktor.utils.io.readBuffer
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.seconds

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
    pushSender: PushSender? = null,
    pushTiming: PushTiming = PushTiming(),
) {
    /** Each account's caps: the free plan's, or Pro's on a server that sells it ([Payments]). */
    val plans = config.plans(database, clock)

    val devices = DeviceStore(database, clock, plans = plans)

    /** The key that signs web pushes, made on first start; browsers subscribe with its public half (`GET /v1/config`). */
    val vapid = VapidKey.load(database, clock)

    /**
     * The wake-ups' fan-out: browsers through web push always, Android phones through FCM with `WHSP_FCM_CREDENTIALS` and iPhones
     * through APNs with the `WHSP_APNS_` settings (without them they still register and get nothing). Tests pass one [pushSender]
     * for every platform.
     */
    val push = PushDispatcher(
        devices,
        pushSender ?: PushSenders(
            buildMap {
                put(DeviceRegistration.PLATFORM_WEB, WebPushSender.create(vapid, config.pushContact, clock))
                config.fcm?.let { put(DeviceRegistration.PLATFORM_ANDROID, FcmSender.create(it, clock)) }
                config.apns?.let { put(DeviceRegistration.PLATFORM_IOS, ApnsSender.create(it, clock)) }
            },
        ),
        clock,
        pushTiming,
    )
    val relay = RelayStore(
        database,
        clock = clock,
        plans = plans,
        onStored = { push.notify(it) },
    )
    val auth = AuthService(database, config.allowSignup, captcha, clock)
    val pairing = PairingService(database, auth, clock)
    val overview = AccountOverview(database, plans, relay, config.adminEmail, clock)

    /** Stripe's webhook, on a server that sells Pro. */
    val payments = config.stripeWebhookSecret?.let { Payments(database, it, clock) }
    val limits = RateLimits(RateLimiter(clock), TrustedProxies(config.trustedProxies))
    val staticFiles = config.webDir?.let { StaticFiles(it) }

    /**
     * Expired messages (told to live connections), expired pairings (and the sessions minted for ones never collected), ended rate
     * windows, and devices not registered again for 60 days.
     */
    suspend fun reap() {
        relay.reap()
        pairing.reap()
        limits.limiter.reap()
        val pruned = devices.prune()
        if (pruned > 0) Logger.withTag("reaper").i { "pruned $pruned stale devices" }
    }
}

/** Requests larger than this are refused before their body is read (the largest legitimate one is a ~1 MB vault). */
private const val MAX_REQUEST_BYTES = 2L * 1024 * 1024

/** A sealed publish's body: the `64 KB` ciphertext and room for the envelope's other fields. */
private const val MAX_PUBLISH_BODY_BYTES = WhspProtocol.MAX_CIPHERTEXT_CHARS + 4096L

/**
 * How often expired messages are swept, so one leaves every open screen within this long of its time (docs/PROTOCOL.md §6). The
 * first sweep is at startup.
 */
private const val REAP_INTERVAL_MS = 15_000L
private const val PING_INTERVAL_SECONDS = 30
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
    install(serverDate(services.clock))
    install(ContentNegotiation) { json(whspJson) }
    // Pings find connections whose other end went away, and keep idle ones open through proxies.
    install(WebSockets) { pingPeriod = PING_INTERVAL_SECONDS.seconds }
    installErrors()
    if (services.config.corsOrigins.isNotEmpty()) {
        val origins = services.config.corsOrigins.toSet()
        install(CORS) {
            origins.forEach { allowHost(it.substringAfter("://"), schemes = listOf(it.substringBefore("://"))) }
            allowMethod(HttpMethod.Put)
            allowMethod(HttpMethod.Delete)
            allowHeader(HttpHeaders.Authorization)
            allowHeader(HttpHeaders.ContentType)
            allowHeader(WhspClient.HEADER)
            exposeHeader(REQUEST_ID_HEADER)
            exposeHeader(HttpHeaders.RetryAfter)
            exposeHeader(HttpHeaders.Date)
            allowNonSimpleContentTypes = true
        }
    }
    install(BodyLimit)
    install(clientVersions(services.config.minVersions))
    services.push.start(this)

    if (runReaper) {
        launch {
            while (isActive) {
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
                delay(REAP_INTERVAL_MS)
            }
        }
    }

    routing {
        get("/health") { call.respond(HealthStatus(status = "ok", service = "whsp")) }
        configRoute(services)
        topicRoutes(services.relay, services.auth, services.limits, services.config.minVersions)
        webhookRoutes(services.relay, services.auth, services.limits)
        accountRoutes(services.auth, services.relay, services.limits)
        planRoutes(services)
        deviceRoutes(services.auth, services.devices, services.limits)
        pairingRoutes(services.auth, services.pairing, services.limits)
        siteRoutes(services.config.appAssociation, services.staticFiles)
    }
}

/** Every refusal as `{"error": code, "message": ...}` (docs/PROTOCOL.md, Errors); anything unexpected is a 500 quoting only the request id. */
private fun Application.installErrors() {
    install(StatusPages) {
        exception<ApiException> { call, e ->
            e.headers.forEach { (name, value) -> call.response.header(name, value) }
            call.respond(e.status, RelayError(e.code, e.message, e.limit, e.platform, e.minVersion))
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

private fun Route.topicRoutes(relay: RelayStore, auth: AuthService, limits: RateLimits, minimums: MinVersions) {
    post("/v1/topics/{topicId}") { publishSealed(relay, limits) }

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
        updateRefusal(minimums, call.whspClient)?.let {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, it.code))
            return@webSocket
        }
        val sink = Sink()
        try {
            relay.subscribe(topicId, sink, call.request.queryParameters["since"])
        } catch (e: ApiException) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, e.code))
            return@webSocket
        }
        streamLive(relay, sink)
    }

    webSocket("/v1/account/ws") {
        // A client that names itself on the handshake is checked now; one that doesn't (the web) may in its subscribe frame.
        val handshake = call.whspClient
        if (handshake != null) {
            updateRefusal(minimums, handshake)?.let {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, it.code))
                return@webSocket
            }
        }
        val connection = AccountConnection(Sink(), handshake, minimums)
        val sink = connection.sink
        val sender = launch { forward(sink, relay) { TopicErrorEvent(it, "unknown_topic", UNREGISTERED) } }
        try {
            for (frame in incoming) {
                val refusal = if (frame is Frame.Text) answer(frame.readText(), auth, relay, connection) else null
                if (refusal != null) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, refusal))
                    break
                }
            }
        } finally {
            sender.cancel()
            relay.unsubscribe(sink)
            auth.sockets.remove(sink)
        }
    }
}

/**
 * Sends what [sink] delivers until the client goes or the topic does; the client's own frames are read and ignored, so its close is
 * seen.
 */
private suspend fun DefaultWebSocketServerSession.streamLive(relay: RelayStore, sink: Sink) {
    val sender = launch { forward(sink, relay) { null } }
    try {
        for (frame in incoming) {
            if (frame is Frame.Close) break
        }
    } finally {
        sender.cancel()
        relay.unsubscribe(sink)
    }
}

/**
 * Sends each delivery as its frames (docs/PROTOCOL.md §3, Live events): a replay as its `message` frames then `synced`, an account's
 * replay a page at a time then `synced` with its last number. A topic that goes is the [goneNotice] for it, or, with none, the end of
 * the connection (`1008 unknown_topic`). A connection whose session was revoked closes with `1008 invalid_token` and sends nothing
 * it still had waiting. One the store cut off for falling behind is closed with `1013 server_busy`: the client reconnects and
 * reloads (or, following its account, carries on from the last number it got), which loses nothing. An account replay whose cursor
 * runs out while it's sent closes with `1008 cursor_expired`.
 */
private suspend fun DefaultWebSocketServerSession.forward(sink: Sink, relay: RelayStore, goneNotice: (String) -> LiveEvent?) {
    for (delivery in sink.deliveries) {
        if (sink.revoked) break
        when (delivery) {
            is Delivery.Replay -> {
                delivery.messages.forEach { send(frameOf(it)) }
                send(frameOf(SyncedEvent(topicId = delivery.topicId)))
            }
            is Delivery.AccountReplay -> {
                val refusal = replay(delivery, sink, relay)
                if (refusal != null) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, refusal))
                    return
                }
            }
            is Delivery.Event -> send(frameOf(delivery.event))
            is Delivery.TopicGone -> {
                val notice = goneNotice(delivery.topicId)
                if (notice == null) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "unknown_topic"))
                    return
                }
                send(frameOf(notice))
            }
        }
    }
    if (sink.revoked) {
        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "invalid_token"))
    } else {
        close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "server_busy"))
    }
}

/** Sends [replay] a page at a time, then `synced`; gives the close reason when its cursor ran out on the way. */
private suspend fun DefaultWebSocketServerSession.replay(replay: Delivery.AccountReplay, sink: Sink, relay: RelayStore): String? {
    var after = replay.after
    while (!sink.revoked) {
        val page = try {
            relay.changes(replay.accountId, after, replay.upTo, WhspProtocol.DEFAULT_SYNC_PAGE)
        } catch (e: ApiException) {
            return e.code
        }
        page.changes.forEach { send(frameOf(it)) }
        if (!page.more) break
        after = page.cursor
    }
    if (!sink.revoked) send(frameOf(SyncedEvent(seq = replay.upTo)))
    return null
}

/**
 * One account connection: its queue, the client its handshake named ([handshake], already held to [minimums]), and whether a
 * subscribe frame with `since` has it following the whole account.
 */
private class AccountConnection(val sink: Sink, val handshake: WhspClient?, val minimums: MinVersions) {
    var followsAccount = false
}

private fun frameOf(event: LiveEvent): Frame = Frame.Text(whspJson.encodeToString(LiveEvent.serializer(), event))

private const val UNREGISTERED = "The topic was removed from its account"

/**
 * Handles one frame from a client on the account socket. A `ping` is answered with `pong`, after whatever the connection already has
 * waiting. A `subscribe` with a good token has each topic id it names replayed and followed, until revoking that token closes the
 * connection, and a topic it can't follow gets an `error` event; with `since`, the whole account's changes after it instead. Gives
 * the close reason for a frame that ends the connection: one that is neither (`bad_request`), names too many topics
 * (`bad_request`), names topics on a connection that follows its account (`bad_request`), carries a token the server doesn't know
 * (`invalid_token`), a cursor it can't serve (`cursor_expired`), or comes from a client under its platform's minimum
 * (`update_required`).
 */
private suspend fun answer(text: String, auth: AuthService, relay: RelayStore, connection: AccountConnection): String? {
    val sink = connection.sink
    if (frameType(text) == LivePingFrame.TYPE) {
        sink.offer(Delivery.Event(PongEvent))
        return null
    }
    val request = try {
        whspJson.decodeFromString<LiveSubscribeFrame>(text)
    } catch (_: SerializationException) {
        return "bad_request"
    } catch (_: IllegalArgumentException) {
        return "bad_request"
    }
    val refusal = refusalOf(request, connection)
    if (refusal != null) return refusal
    val since = request.since
    val session = try {
        auth.authenticateLive(request.token, sink)
    } catch (e: ApiException) {
        return e.code
    }
    if (since != null) {
        try {
            relay.followAccount(session.accountId, sink, since)
        } catch (e: ApiException) {
            return e.code
        }
        connection.followsAccount = true
        return null
    }
    for (topicId in request.topicIds.distinct()) {
        try {
            if (!WhspCrypto.isValidTopicId(topicId)) badRequest("bad_topic_id", "Invalid topic_id format")
            relay.subscribe(topicId, sink, accountId = session.accountId)
        } catch (e: ApiException) {
            sink.offer(Delivery.Event(TopicErrorEvent(topicId, e.code, e.message)))
        }
    }
    return null
}

/** The close reason for a subscribe frame refused before its token is read, or null for one that may go on. */
private fun refusalOf(request: LiveSubscribeFrame, connection: AccountConnection): String? {
    // Before anything else, as a request's header is: the frame's `client` counts where the handshake named none.
    val outdated = connection.handshake == null &&
        updateRefusal(connection.minimums, WhspClient.parse(request.client)) != null
    // A list of topics beside the whole account would send their events twice.
    val topicsBesideAccount = request.since == null && connection.followsAccount
    val malformed = request.type != LiveSubscribeFrame.TYPE || request.topicIds.size > WhspProtocol.MAX_TOPICS_PER_ACCOUNT ||
        topicsBesideAccount || (request.since ?: 0) < 0
    return when {
        outdated -> "update_required"
        malformed -> "bad_request"
        else -> null
    }
}

/** The `type` of a JSON object frame; null for anything else. */
private fun frameType(text: String): String? {
    val frame = try {
        whspJson.parseToJsonElement(text)
    } catch (_: SerializationException) {
        return null
    }
    val type = (frame as? JsonObject)?.get("type") as? JsonPrimitive
    return type?.takeIf { it.isString }?.content
}

/** `GET /v1/account/messages` (docs/PROTOCOL.md §3, History). */
private suspend fun RoutingContext.history(auth: AuthService, relay: RelayStore) {
    val session = call.session(auth)
    val params = call.request.queryParameters
    val before = params["before"]?.let { text ->
        text.toLongOrNull()?.takeIf { it >= 0 } ?: badRequest("bad_request", "before must be a seq: a whole number from 0")
    }
    val topicId = params["topic"]?.also { if (!WhspCrypto.isValidTopicId(it)) badRequest("bad_topic_id", "Invalid topic_id format") }
    val limit = params.wholeNumber("limit") ?: WhspProtocol.DEFAULT_HISTORY_PAGE
    val minPriority = params.wholeNumber("min_priority") ?: 1
    call.respond(relay.messages(session.accountId, before, limit, topicId, minPriority))
}

/** The query parameter [name] as a whole number; null when absent, `400 bad_request` when it isn't one. */
private fun Parameters.wholeNumber(name: String): Int? {
    val text = this[name] ?: return null
    return text.toIntOrNull() ?: badRequest("bad_request", "$name must be a whole number")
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
    deleteAccountRoute(auth, relay, limits)
    get("/v1/account/topics") {
        val session = call.session(auth)
        call.respond(AccountTopicsResponse(relay.topicList(session.accountId)))
    }
    route("/v1/account/topics/{topicId}") {
        put { registerTopic(auth, relay) }
        delete {
            val session = call.session(auth)
            relay.unregister(session.accountId, call.topicId())
            call.respond(HttpStatusCode.NoContent)
        }
    }
    // Each its own route, so gzip covers these answers and no others.
    route("/v1/account/sync") {
        install(Gzip)
        get {
            val session = call.session(auth)
            val params = call.request.queryParameters
            val since = params["since"]?.toLongOrNull()?.takeIf { it >= 0 } ?: badRequest("bad_request", "since must be a cursor: a whole number from 0")
            val limit = params.wholeNumber("limit") ?: WhspProtocol.DEFAULT_SYNC_PAGE
            call.respond(relay.sync(session.accountId, since, limit))
        }
    }
    route("/v1/account/messages") {
        install(Gzip)
        get { history(auth, relay) }
    }
    route("/v1/account/vault") {
        get { call.respond(auth.getVault(call.session(auth))) }
        put {
            val session = call.session(auth)
            call.respond(auth.putVault(session, call.receive<PutVaultRequest>()))
        }
    }
}

/**
 * `GET /v1/account`, the account's plan and caps; `GET /v1/admin/accounts`, the admin's list; and, on a server that sells Pro,
 * Stripe's webhook (docs/PROTOCOL.md §6, Plans). The webhook reads its body as bytes: the signature covers them exactly.
 */
private fun Route.planRoutes(services: WhspServices) {
    get("/v1/account") { call.respond(services.overview.status(call.session(services.auth))) }
    get("/v1/admin/accounts") { call.respond(services.overview.adminList(call.session(services.auth))) }
    val payments = services.payments ?: return
    post("/v1/stripe/webhook") {
        services.limits.check(call, RateLimit.WEBHOOK)
        val body = call.receiveChannel().readBuffer(MAX_STRIPE_EVENT_BYTES + 1).readByteArray()
        if (body.size > MAX_STRIPE_EVENT_BYTES) throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "A Stripe event is at most 512 KB")
        payments.handleWebhook(body, call.request.headers[STRIPE_SIGNATURE])
        call.respond(HttpStatusCode.NoContent)
    }
}

private const val STRIPE_SIGNATURE = "Stripe-Signature"

/** Stripe's events are a few kilobytes; one with many invoice lines stays well under this. */
private const val MAX_STRIPE_EVENT_BYTES = 512L * 1024

/** `GET /v1/config`: what this server allows and the free plan's caps (every account's, on a server that sells nothing). */
private fun Route.configRoute(services: WhspServices) {
    get("/v1/config") {
        call.respond(
            ServerPublicConfig(
                allowSignup = services.config.allowSignup,
                turnstileSiteKey = services.config.turnstileSiteKey,
                webPushKey = services.vapid.publicKeyBase64,
                maxTopicCount = services.config.maxTopics,
                maxDeviceCount = services.config.maxDevices,
                maxDailyMessageCount = services.config.dailyMessages,
                maxTtlSeconds = services.config.maxTtlSeconds,
                minVersions = services.config.minVersions,
                upgradeMonthlyUrl = services.config.upgradeMonthlyUrl,
                upgradeYearlyUrl = services.config.upgradeYearlyUrl,
            ),
        )
    }
}

/** A webhook topic's URL, and giving one a new token (docs/PROTOCOL.md §3 Webhooks, §4). */
private fun Route.webhookRoutes(relay: RelayStore, auth: AuthService, limits: RateLimits) {
    // A webhook topic's URL (docs/PROTOCOL.md §3, Webhooks). The token is in the path, so nothing here logs the path, a header or
    // the body. ntfy takes PUT as well as POST, and a trailing slash, and answers 200: so does this, for the tools that post to it
    // (some count only a 200 as sent). One word after the token is ignored: an ntfy setting asks for a server and a topic, and some
    // tools post to server + "/" + topic, so "the URL as the server, any word as the topic" works whichever way a tool joins them.
    val hook: RoutingHandler = {
        limits.check(call, RateLimit.PUBLISH)
        // The one query parameter read: a template's name says nothing of the message, unlike text that a proxy's log would keep.
        val template = call.request.queryParameters["template"]
        // One byte past the cap at most, so a long body (chunked, with no Content-Length) is never read whole: the store refuses it.
        val cap = if (template == null) WhspProtocol.MAX_WEBHOOK_BODY_BYTES else WhspProtocol.MAX_TEMPLATE_BODY_BYTES
        val body = call.receiveChannel().readBuffer(cap + 1L).readByteArray()
        val headers = call.request.headers
        val message = relay.publishWebhook(call.parameters["token"].orEmpty(), body, headers[HttpHeaders.ContentType], template) { headers[it] }
        call.respond(HttpStatusCode.OK, WebhookReceipt(message.id, checkNotNull(message.expiresAtMs)))
    }
    // Diun sends its JSON by GET unless told otherwise, so a URL naming a template takes GET too. Without one, GET finds
    // nothing, as on any path that isn't there: a link preview or a crawler fetching the URL never reaches the store.
    val hookByGet: RoutingHandler = {
        if (call.request.queryParameters["template"] == null) notFound("not_found", "Not found")
        hook(this)
    }
    for (path in listOf("/v1/hook/{token}", "/v1/hook/{token}/", "/v1/hook/{token}/{topic}", "/v1/hook/{token}/{topic}/")) {
        post(path, hook)
        put(path, hook)
        get(path, hookByGet)
    }

    // The token is in the body: nothing here logs it.
    post("/v1/account/topics/{topicId}/webhook-token") {
        val session = call.session(auth)
        relay.setWebhookToken(session.accountId, call.topicId(), call.receive<WebhookTokenUpdate>())
        call.respond(HttpStatusCode.NoContent)
    }
}

/** `POST /v1/topics/{topicId}`: a sealed publish (docs/PROTOCOL.md §3). */
private suspend fun RoutingContext.publishSealed(relay: RelayStore, limits: RateLimits) {
    limits.check(call, RateLimit.PUBLISH)
    val topicId = call.topicId()
    // One byte past the cap at most, so a long body (chunked, with no Content-Length) is never read whole: anyone may publish.
    val body = call.receiveChannel().readBuffer(MAX_PUBLISH_BODY_BYTES + 1).readByteArray()
    if (body.size > MAX_PUBLISH_BODY_BYTES) tooLarge()
    val envelope = try {
        whspJson.decodeFromString<PublishEnvelope>(body.decodeToString())
    } catch (_: SerializationException) {
        badRequest("bad_request", "Malformed request body")
    }
    if (envelope.version != WhspProtocol.VERSION) badRequest("bad_version", "Unsupported protocol version: ${envelope.version}")
    if (envelope.ciphertext.isBlank()) badRequest("bad_ciphertext", "Empty ciphertext")
    if (envelope.ciphertext.length > WhspProtocol.MAX_CIPHERTEXT_CHARS) tooLarge()
    call.respond(HttpStatusCode.Accepted, relay.publish(topicId, envelope))
}

// Only a ciphertext over its cap makes a publish body over its own, so both say the same.
private fun tooLarge(): Nothing = throw ApiException(HttpStatusCode.PayloadTooLarge, "payload_too_large", "Ciphertext exceeds 64 KB limit")

/** `PUT /v1/account/topics/{topicId}`: registers a topic with its kind, and a webhook topic with the token its client made. */
private suspend fun RoutingContext.registerTopic(auth: AuthService, relay: RelayStore) {
    val session = call.session(auth)
    // No body registers a sealed topic, as before kinds.
    val text = call.receiveText()
    val registration = if (text.isBlank()) TopicRegistration() else whspJson.decodeFromString<TopicRegistration>(text)
    val registered = relay.register(session.accountId, call.parameters["topicId"].orEmpty(), registration)
    call.respond(if (registered.created) HttpStatusCode.Created else HttpStatusCode.NoContent)
}

/**
 * `GET /v1/account/devices`, and `PUT` and `DELETE /v1/account/devices/{deviceId}` (docs/PROTOCOL.md §4, Devices): the account is the
 * session's, never the body's.
 */
private fun Route.deviceRoutes(auth: AuthService, devices: DeviceStore, limits: RateLimits) {
    get("/v1/account/devices") {
        limits.check(call, RateLimit.DEVICES)
        call.respond(devices.list(call.session(auth).accountId))
    }
    route("/v1/account/devices/{deviceId}") {
        put {
            limits.check(call, RateLimit.DEVICES)
            val session = call.session(auth)
            val created = devices.register(session, call.parameters["deviceId"].orEmpty(), call.receive<DeviceRegistration>())
            call.respond(if (created) HttpStatusCode.Created else HttpStatusCode.NoContent)
        }
        delete {
            limits.check(call, RateLimit.DEVICES)
            val session = call.session(auth)
            when (val removal = devices.remove(session, call.parameters["deviceId"].orEmpty())) {
                DeviceRemoval.NotFound -> notFound("not_found", "This account has no such device")
                is DeviceRemoval.SignOut -> auth.revokeSession(removal.sessionTokenHash)
                DeviceRemoval.Removed -> Unit
            }
            call.respond(HttpStatusCode.NoContent)
        }
    }
}

/** `DELETE /v1/account`: the password's `auth_key` again, then the account and everything it holds go. */
private fun Route.deleteAccountRoute(auth: AuthService, relay: RelayStore, limits: RateLimits) {
    delete("/v1/account") {
        limits.check(call, RateLimit.LOGIN)
        val session = call.session(auth)
        auth.deleteAccount(session, call.receive<DeleteAccountRequest>()) { relay.deleteAccount(it) }
        call.respond(HttpStatusCode.NoContent)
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

/** What the domain serves beside the API: the apps it vouches for, then the built site when there is one. */
private fun Route.siteRoutes(association: AppAssociation, files: StaticFiles?) {
    appAssociationRoutes(association)
    files?.let { staticRoutes(it) }
}

/** The files that tell iOS and Android which apps may fill this domain's passwords; `404` until the server names one. */
private fun Route.appAssociationRoutes(association: AppAssociation) {
    suspend fun ApplicationCall.respondAssociation(json: String?) {
        response.header(HttpHeaders.CacheControl, "public, max-age=3600")
        respondText(json ?: notFound("not_found", "Not found"), ContentType.Application.Json)
    }
    get("/.well-known/apple-app-site-association") { call.respondAssociation(association.appleSiteAssociation()) }
    get("/.well-known/assetlinks.json") { call.respondAssociation(association.assetLinks()) }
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
