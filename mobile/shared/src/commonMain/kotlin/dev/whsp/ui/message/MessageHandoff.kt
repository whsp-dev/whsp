package dev.whsp.ui.message

import dev.whsp.data.OpenedMessage

/**
 * The message a tap in the inbox opens, already opened there for its row, handed to its screen so it shows from the first frame
 * rather than blank while it's opened again. Holds one, until the screen takes it; both sides run on the main thread.
 */
class MessageHandoff {
    private var held: OpenedMessage? = null

    fun give(message: OpenedMessage) {
        held = message
    }

    /** The message [id] if it was the one handed over, once: anything else held is let go. */
    fun take(id: String): OpenedMessage? = held?.takeIf { it.id == id }.also { held = null }
}
