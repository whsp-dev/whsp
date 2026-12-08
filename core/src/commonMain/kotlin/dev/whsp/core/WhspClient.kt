package dev.whsp.core

/**
 * A first-party client as it names itself on every request, in the `Whsp-Client` header (docs/PROTOCOL.md §3): [platform], one of
 * [ClientPlatform], and [version], `whsp.version` (`major.minor.patch`). A server with a minimum for the platform refuses an older
 * one with `426 update_required`.
 */
data class WhspClient(val platform: String, val version: String) {
    init {
        require(PLATFORM.matches(platform)) { "a platform is lower-case letters: $platform" }
        require(Versions.isValid(version)) { "a version is major.minor.patch: $version" }
    }

    /** The header's value: `android/1.3.0`. */
    val header: String get() = "$platform/$version"

    companion object {
        const val HEADER = "Whsp-Client"

        private val PLATFORM = Regex("[a-z]{1,16}")

        /** [value] read, or null when it isn't `<platform>/<major.minor.patch>`: a header the server can't read counts as absent. */
        fun parse(value: String?): WhspClient? {
            val platform = value?.trim()?.substringBefore('/', missingDelimiterValue = "") ?: return null
            val version = value.trim().substringAfter('/')
            return if (PLATFORM.matches(platform) && Versions.isValid(version)) WhspClient(platform, version) else null
        }
    }
}

/** The platforms `Whsp-Client` names. Each but the web may have its own minimum (`/v1/config`'s `min_versions`). */
object ClientPlatform {
    const val ANDROID = "android"
    const val IOS = "ios"
    const val CLI = "cli"

    /** `whsp bridge`: the CLI's binary, but released as an image on its own schedule, so it has its own minimum. */
    const val BRIDGE = "bridge"

    /** No minimum: the server serves the current web. */
    const val WEB = "web"
}

/** whsp's versions, `major.minor.patch` with no suffix, compared part by part as numbers (`1.10.0` is newer than `1.9.3`). */
object Versions {
    private val SHAPE = Regex("(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})")

    fun isValid(version: String): Boolean = SHAPE.matches(version)

    /** Negative when [a] is older than [b], zero when they're the same, positive when newer. */
    fun compare(a: String, b: String): Int {
        val left = parts(a)
        val right = parts(b)
        return left.indices.firstOrNull { left[it] != right[it] }?.let { left[it].compareTo(right[it]) } ?: 0
    }

    /** Whether [version] is under [minimum]; never when there's no minimum. */
    fun isBelow(version: String, minimum: String?): Boolean = minimum != null && compare(version, minimum) < 0

    private fun parts(version: String): List<Int> {
        val match = requireNotNull(SHAPE.matchEntire(version)) { "a version is major.minor.patch: $version" }
        return match.groupValues.drop(1).map { it.toInt() }
    }
}
