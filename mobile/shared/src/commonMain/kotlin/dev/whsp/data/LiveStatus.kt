package dev.whsp.data

/**
 * The account socket's state, for the inbox's live dot: following live changes, (re)connecting, dropped and waiting to try again,
 * or paused on purpose (the app in the background, or locked), which isn't a drop.
 */
enum class LiveStatus { Paused, Offline, Connecting, Live }
