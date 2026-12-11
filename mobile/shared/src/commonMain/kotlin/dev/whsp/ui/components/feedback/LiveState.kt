package dev.whsp.ui.components.feedback

/** The inbox's connection, as [LiveStatus] shows it. */
enum class LiveState {
    /** Following the account: new messages arrive as they're sent. */
    Live,

    /** Not live for less than the grace: most connections open sooner, so it holds still and says nothing yet. */
    Waiting,

    /** Opening the connection for the first time. */
    Connecting,

    /** The connection dropped: trying again, waiting longer each time. */
    Reconnecting,
}
