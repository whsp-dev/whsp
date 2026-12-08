package dev.whsp.server

import co.touchlab.kermit.Logger
import dev.whsp.core.MinVersions
import dev.whsp.core.Versions
import dev.whsp.core.WhspClient
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.request.path

private val log = Logger.withTag("versions")

/** Where every refusal sends people, since it's all a client from before forced updates can show. */
private const val UPDATE_URL = "https://whsp.dev/update"

/**
 * Whether [client] may go on under [minimums] (docs/PROTOCOL.md §3, Client versions): null when it may, otherwise the
 * `426 update_required` refusal. A client that named itself is held to its platform's minimum. One that didn't (a client from before
 * forced updates, or someone's own code) is refused only on a route that needs a session ([needsSession]), and only once the
 * Android, iOS and CLI minimums are all set, with the lowest of them: only whsp's own clients hold a session, and which of them it
 * is can't be told.
 */
internal fun updateRefusal(minimums: MinVersions, client: WhspClient?, needsSession: Boolean): ApiException? {
    val minimum = when {
        client != null -> minimums.forPlatform(client.platform)?.takeIf { Versions.isBelow(client.version, it) }
        needsSession -> lowestOfAll(minimums)
        else -> null
    } ?: return null
    log.i { "refused update_required ${client?.header ?: "unnamed client"} under $minimum" }
    return updateRequired(client?.platform, minimum)
}

/** The lowest of the Android, iOS and CLI minimums once all three are set; null before. */
private fun lowestOfAll(minimums: MinVersions): String? {
    val all = listOf(minimums.android, minimums.ios, minimums.cli)
    return if (all.any { it == null }) null else all.filterNotNull().minWith(Versions::compare)
}

// 426 with no `Upgrade` header, which RFC 9110 asks for: there's no protocol to switch to, and clients go by the code.
private fun updateRequired(platform: String?, minimum: String) = ApiException(
    HttpStatusCode.UpgradeRequired,
    "update_required",
    "This version of whsp is too old for this server. Update to $minimum or later: $UPDATE_URL",
    platform = platform,
    minVersion = minimum,
)

/** The client this call names in `Whsp-Client`, or null: none, or one the server can't read. */
internal val ApplicationCall.whspClient: WhspClient? get() = WhspClient.parse(request.headers[WhspClient.HEADER])

/**
 * Holds every `/v1` request to [minimums] before its route runs, [updateRefusal] deciding. Never checked: what isn't under `/v1`
 * (`/health`, `/.well-known`, the web's files), `GET /v1/config` (an outdated client must still read why), `POST /v1/hook/{token}`
 * (its callers are other people's apps) and CORS preflights. The sockets are checked once accepted, so their refusal is a close
 * (`1008 update_required`) like every other refusal of theirs.
 */
internal fun clientVersions(minimums: MinVersions) = createApplicationPlugin("WhspClientVersions") {
    onCall { call ->
        val path = call.request.path()
        val exempt = !path.startsWith("/v1/") || path == "/v1/config" || path.startsWith("/v1/hook/") || path.endsWith("/ws") ||
            call.request.local.method == HttpMethod.Options
        if (exempt) return@onCall
        val bearer = call.request.headers[HttpHeaders.Authorization]?.startsWith("Bearer ") == true
        updateRefusal(minimums, call.whspClient, needsSession = bearer)?.let { throw it }
    }
}
