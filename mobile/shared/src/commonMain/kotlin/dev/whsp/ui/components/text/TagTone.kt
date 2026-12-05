package dev.whsp.ui.components.text

/**
 * What a tag says about its subject. The web has three chip looks that differ only in this (design/LANGUAGE.md, findings): the
 * site's `Tag` ([Plain], [Now], [Planned]), a message's topic ([Topic]) and a message's own tags ([Label]).
 */
enum class TagTone {
    /** Muted text on a hairline: the rest. */
    Plain,

    /** Works today: phosphor text on a phosphor hairline. */
    Now,

    /** Not built yet: a dashed hairline. */
    Planned,

    /** A message's topic: the primary text colour. */
    Topic,

    /** A message's own tag (`#backup`): muted text on the elevated background. */
    Label,
}
