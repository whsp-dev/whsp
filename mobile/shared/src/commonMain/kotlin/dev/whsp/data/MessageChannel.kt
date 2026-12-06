package dev.whsp.data

import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.notification_channel_default
import dev.whsp.ui.resources.notification_channel_high
import dev.whsp.ui.resources.notification_channel_low
import dev.whsp.ui.resources.notification_channel_max
import dev.whsp.ui.resources.notification_channel_min
import org.jetbrains.compose.resources.StringResource

/**
 * Where a message's notification goes, one channel per priority (docs/MOBILE.md, A6), so the person decides in the system's
 * settings how loud each is. Each platform maps them to its own: Android's notification channels (max and high may pop up, default
 * sounds, low is silent, min sits folded), and iOS's interruption levels when it comes. [label] is what the system's settings call it.
 */
enum class MessageChannel(val label: StringResource) {
    Max(Res.string.notification_channel_max),
    High(Res.string.notification_channel_high),
    Default(Res.string.notification_channel_default),
    Low(Res.string.notification_channel_low),
    Min(Res.string.notification_channel_min),
    ;

    companion object {
        /** The channel for a message of [priority], 1 (min) to 5 (max) as the protocol has them; anything outside is clamped. */
        @Suppress("MagicNumber") // The protocol's priorities.
        fun of(priority: Int): MessageChannel = when {
            priority >= 5 -> Max
            priority == 4 -> High
            priority == 3 -> Default
            priority == 2 -> Low
            else -> Min
        }
    }
}
