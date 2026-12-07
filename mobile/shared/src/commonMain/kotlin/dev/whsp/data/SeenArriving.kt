package dev.whsp.data

import dev.whsp.client.LogTag
import dev.whsp.client.ServerRefusal
import dev.whsp.client.Unreachable
import dev.whsp.client.WhspLog

/**
 * Whether message [id], which a notification shown elsewhere names (iOS's extension), arrives in an inbox list on screen, so the
 * notification can stay out of the way. That takes the message opened, to match it against the list's filters and search: from the
 * cache, which the socket has usually filled, or else after a sync. Anything that can't be told (no id, locked, offline, a topic
 * this phone can't open) is not seen arriving, so its notification shows.
 */
suspend fun seenArriving(id: String?, session: Session, sync: InboxSource, visibility: InboxVisibility): Boolean {
    if (id == null || !visibility.showing) return false
    val vault = (session.state.value as? SessionState.Unlocked)?.vault ?: return false
    val cached = cached(id, sync) ?: return false
    val topics = vault.topics.filterNot { it.muted }.associateBy { it.topicId }
    return openMessage(cached, topics)?.let(visibility::hides) ?: false
}

private suspend fun cached(id: String, sync: InboxSource): CachedMessage? {
    sync.get(listOf(id)).firstOrNull()?.let { return it }
    try {
        sync.refresh()
    } catch (e: ServerRefusal) {
        log.w(e) { "the sync for a notification shown in the foreground was refused" }
        return null
    } catch (e: Unreachable) {
        log.i(e) { "the sync for a notification shown in the foreground: no connection" }
        return null
    }
    return sync.get(listOf(id)).firstOrNull()
}

private val log = WhspLog.logger(LogTag.PUSH)
