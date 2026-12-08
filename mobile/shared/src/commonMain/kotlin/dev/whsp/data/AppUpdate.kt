package dev.whsp.data

import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.WhspLog
import dev.whsp.core.Versions
import io.ktor.client.HttpClient
import io.ktor.client.call.save
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** The platform this app is to the server (`Whsp-Client`, `min_versions`): a [dev.whsp.core.ClientPlatform]. */
expect val clientPlatform: String

/** Why the app shows Update whsp in place of everything else (design/force-update.md). */
sealed interface UpdateNeed {
    /** The server needs [minVersion] of this app or later. */
    data class Server(val minVersion: String) : UpdateNeed

    /** The vault was saved by a newer whsp: this one can't change it. */
    data object NewerVault : UpdateNeed
}

/**
 * The update mark: what the app last learnt of the server's minimum, kept where the iPhone's notification extension can read it,
 * since that opens most pushes without the server (design/force-update.md, Push). [keep] is given the minimum this version is
 * under, or null once it's current. Android's pushes wake the app itself, so it keeps nothing ([None]).
 */
fun interface UpdateMark {
    fun keep(minimum: String?)

    companion object {
        val None = UpdateMark { }
    }
}

/**
 * Whether this app is too old to go on (design/force-update.md, Android and iOS): the server's minimum for [platform], read from
 * `/v1/config` at launch and each time the app comes to the front ([check]), or given by a refusal ([refused]); or a vault a newer
 * whsp saved, which [session] holds. [need] is null while the app is fine. The server can't be asked: nothing changes. What the
 * server said is kept as the [mark] too.
 */
class AppUpdate(
    private val session: Session,
    private val version: String,
    private val scope: CoroutineScope,
    private val platform: String = clientPlatform,
    private val mark: UpdateMark = UpdateMark.None,
) {
    private val minimum = MutableStateFlow<String?>(null)

    val need: StateFlow<UpdateNeed?> =
        combine(minimum, session.state) { min, state ->
            when {
                min != null -> UpdateNeed.Server(min)
                state is SessionState.Unlocked && !state.vault.isEditable -> UpdateNeed.NewerVault
                else -> null
            }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Asks the server its minimum for this platform; one this version meets (or none) clears what a refusal set. Never throws. */
    suspend fun check() {
        val config = try {
            session.config()
        } catch (e: Unreachable) {
            log.i(e) { "the server's minimum version couldn't be asked: no connection" }
            return
        } catch (e: ServerRefusal) {
            log.i(e) { "the server's minimum version couldn't be asked" }
            return
        }
        set(config.minVersions.forPlatform(platform)?.takeIf { below(it) })
    }

    /**
     * The server refused this app as too old (`update_required`), needing [minVersion]; without one (the account socket's close
     * says no more), the server is asked.
     */
    fun refused(minVersion: String?) {
        log.i { "refused as too old: $platform $version, the server needs $minVersion" }
        if (minVersion != null && below(minVersion)) set(minVersion) else scope.launch { check() }
    }

    private fun set(minVersion: String?) {
        minimum.value = minVersion
        mark.keep(minVersion)
    }

    /** Whether this version is under [minimum]; one that isn't a version never asks for an update. */
    private fun below(minimum: String): Boolean = Versions.isValid(minimum) && Versions.isValid(version) && Versions.isBelow(version, minimum)

    private companion object {
        val log = WhspLog.logger(LogTag.SESSION)
    }
}

private const val UPDATE_REQUIRED_STATUS = 426

private const val MIN_VERSION = "min_version"

private val refusalJson = Json { ignoreUnknownKeys = true }

/**
 * Every `426 update_required` [this] client gets, from any request (a screen's, a sync's, a push's), tells [update], with the
 * `min_version` it carries, so the Update screen opens whatever asked. The answer is kept, so the caller still reads the refusal.
 */
fun HttpClient.reportUpdateRequired(update: () -> AppUpdate): HttpClient = apply {
    plugin(HttpSend).intercept { request ->
        val call = execute(request)
        if (call.response.status.value != UPDATE_REQUIRED_STATUS) return@intercept call
        val saved = call.save()
        update().refused(minVersionOf(saved.response.bodyAsText()))
        saved
    }
}

/** The `min_version` of a refusal's JSON [body], or null when it has none or isn't JSON. */
internal fun minVersionOf(body: String): String? = try {
    (refusalJson.parseToJsonElement(body).jsonObject[MIN_VERSION] as? JsonPrimitive)?.contentOrNull
} catch (
    // A body that isn't a JSON object (a proxy's page): the server is asked instead.
    @Suppress("TooGenericExceptionCaught") _: Exception,
) {
    null
}
