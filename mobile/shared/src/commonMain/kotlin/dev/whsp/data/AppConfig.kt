package dev.whsp.data

import dev.whsp.client.ServerUrl

/**
 * What the build tells the app: the [server] it talks to (whsp.dev in a release, any server in a debug build: docs/MOBILE.md,
 * decision 1), and the [version] and [buildId] About shows.
 */
data class AppConfig(val server: ServerUrl, val version: String, val buildId: String)
