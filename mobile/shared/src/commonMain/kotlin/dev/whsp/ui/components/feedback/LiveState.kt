package dev.whsp.ui.components.feedback

/** The inbox's connection, as [LiveStatus] shows it. */
enum class LiveState {
    /** Following the account: new messages arrive as they're sent. */
    Live,

    /** Opening the connection for the first time. */
    Connecting,

    /** The connection dropped: trying again, waiting longer each time. */
    Reconnecting,
}
