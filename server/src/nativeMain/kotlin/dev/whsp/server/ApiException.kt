package dev.whsp.server

import io.ktor.http.HttpStatusCode

/**
 * A refusal the client should see as-is: the status and a `{"error": code, "message": message}` body. [code] is the stable
 * `snake_case` name a client acts on (`bad_*` 400, `invalid_*` 401, `*_limit` 403, named codes otherwise), listed in
 * `docs/PROTOCOL.md`; [message] is for people and may change. [headers] go out with it (`Retry-After` on a 429), and a `*_limit`
 * refusal names the cap it reached in [limit], which the body carries as `limit`. `update_required` names the client's [platform] and
 * the [minVersion] it needs.
 */
class ApiException(
    val status: HttpStatusCode,
    val code: String,
    override val message: String,
    cause: Throwable? = null,
    val headers: Map<String, String> = emptyMap(),
    val limit: Int? = null,
    val platform: String? = null,
    val minVersion: String? = null,
) : RuntimeException(message, cause)

// Every call names its code as a literal, so a search for a code finds each place that sends it (ApiConventionsTest relies on it).

internal fun badRequest(code: String, message: String): Nothing = throw ApiException(HttpStatusCode.BadRequest, code, message)

internal fun unauthorized(code: String, message: String): Nothing = throw ApiException(HttpStatusCode.Unauthorized, code, message)

internal fun forbidden(code: String, message: String, limit: Int? = null, headers: Map<String, String> = emptyMap()): Nothing =
    throw ApiException(HttpStatusCode.Forbidden, code, message, headers = headers, limit = limit)

internal fun notFound(code: String, message: String): Nothing = throw ApiException(HttpStatusCode.NotFound, code, message)

internal fun conflict(code: String, message: String): Nothing = throw ApiException(HttpStatusCode.Conflict, code, message)
