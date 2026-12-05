package dev.whsp.data

/** The account socket's state, for the inbox's live dot: following live changes, (re)connecting, or not connected. */
enum class LiveStatus { Offline, Connecting, Live }
