package dev.whsp.server

import io.ktor.http.HttpHeaders
import io.ktor.http.toHttpDate
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.plugin
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.routing.HttpMethodRouteSelector
import io.ktor.server.routing.PathSegmentConstantRouteSelector
import io.ktor.server.routing.PathSegmentParameterRouteSelector
import io.ktor.server.routing.PathSegmentTailcardRouteSelector
import io.ktor.server.routing.RoutingNode
import io.ktor.server.routing.RoutingRoot
import io.ktor.server.routing.getAllRoutes
import io.ktor.util.AttributeKey
import io.ktor.util.date.GMTDate

const val REQUEST_ID_HEADER = "X-Request-Id"
private const val REQUEST_ID_BYTES = 9
private val SANE_REQUEST_ID = Regex("^[A-Za-z0-9._-]{1,64}$")
private val RequestIdKey = AttributeKey<String>("whsp.requestId")

/**
 * Gives every request an id, sent back as `X-Request-Id` so a report can be matched to the log: the caller's own when it sent a
 * short plain one (a reverse proxy's, say), otherwise a new one.
 */
internal val RequestIds = createApplicationPlugin("WhspRequestIds") {
    onCall { call ->
        val sent = call.request.headers[REQUEST_ID_HEADER]?.trim()
        val id = sent?.takeIf { SANE_REQUEST_ID.matches(it) } ?: ServerCrypto.randomId(REQUEST_ID_BYTES)
        call.attributes.put(RequestIdKey, id)
        call.response.header(REQUEST_ID_HEADER, id)
    }
}

/**
 * Every response says when it was made by the server's [clock] (`Date`, RFC 9110 §6.6.1): a client measures its own clock's
 * offset from it, to judge when a message has expired (docs/PROTOCOL.md §3, Live events).
 */
internal fun serverDate(clock: Clock) = createApplicationPlugin("WhspDate") {
    onCall { call -> call.response.header(HttpHeaders.Date, GMTDate(clock.nowMs()).toHttpDate()) }
}

val ApplicationCall.requestId: String get() = attributes.getOrNull(RequestIdKey) ?: "-"

/** The methods the routes take for this call's path, for the `Allow` header of a 405 (in the order the routes were declared). */
internal fun ApplicationCall.allowedMethods(): List<String> {
    val segments = request.path().split('/').filter { it.isNotEmpty() }
    return application.plugin(RoutingRoot).getAllRoutes()
        .filter { it.matchesPath(segments) }
        .mapNotNull { route -> route.chain().firstNotNullOfOrNull { (it.selector as? HttpMethodRouteSelector)?.method?.value } }
        .distinct()
}

private fun RoutingNode.chain(): List<RoutingNode> = generateSequence(this) { it.parent }.toList().reversed()

/** Whether this route's path selectors match [segments]: constants exactly, a parameter any one segment, a tailcard the rest. */
private fun RoutingNode.matchesPath(segments: List<String>): Boolean {
    var at = 0
    for (node in chain()) {
        when (val selector = node.selector) {
            is PathSegmentConstantRouteSelector -> if (segments.getOrNull(at++) != selector.value) return false
            is PathSegmentParameterRouteSelector -> if (segments.getOrNull(at++) == null) return false
            is PathSegmentTailcardRouteSelector -> return true
            else -> Unit
        }
    }
    return at == segments.size
}
