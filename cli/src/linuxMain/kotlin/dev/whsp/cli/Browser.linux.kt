package dev.whsp.cli

import platform.posix.getenv

/** Without a display (a server over ssh) xdg-open would fall back to a text browser in this terminal, so it isn't tried. */
internal actual fun browserCommand(): String? = if (getenv("DISPLAY") == null && getenv("WAYLAND_DISPLAY") == null) null else "xdg-open"
