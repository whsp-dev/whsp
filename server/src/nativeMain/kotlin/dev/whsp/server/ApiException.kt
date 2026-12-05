package dev.whsp.server

import io.ktor.http.HttpStatusCode

/** A refusal the client should see as-is: the status and a `{"error": message}` body. */
class ApiException(val status: HttpStatusCode, override val message: String, cause: Throwable? = null) : RuntimeException(message, cause)

internal fun badRequest(message: String): Nothing = throw ApiException(HttpStatusCode.BadRequest, message)

internal fun unauthorized(message: String = "Missing or invalid session token"): Nothing = throw ApiException(HttpStatusCode.Unauthorized, message)

internal fun forbidden(message: String): Nothing = throw ApiException(HttpStatusCode.Forbidden, message)

internal fun notFound(message: String): Nothing = throw ApiException(HttpStatusCode.NotFound, message)

internal fun conflict(message: String): Nothing = throw ApiException(HttpStatusCode.Conflict, message)
