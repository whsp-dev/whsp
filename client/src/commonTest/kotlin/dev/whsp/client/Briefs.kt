package dev.whsp.client

import dev.whsp.core.LiveEvent
import dev.whsp.core.RelayMessage
import dev.whsp.core.RemovedEvent
import dev.whsp.core.SyncPage
import dev.whsp.core.TopicRemovedEvent

/** A change as its kind, what it names and its number, to compare pages by. */
fun LiveEvent.brief(): String = when (this) {
    is RelayMessage -> "message $ciphertext $seq"
    is RemovedEvent -> "removed $id $seq"
    is TopicRemovedEvent -> "topic_removed $seq"
    else -> toString()
}

fun SyncPage.briefs() = changes.map { it.brief() }
