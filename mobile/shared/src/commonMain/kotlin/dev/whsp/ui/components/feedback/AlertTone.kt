package dev.whsp.ui.components.feedback

/**
 * An alert's tone (`Notice.svelte`'s `tone`; design/LANGUAGE.md, Alerts): [Danger] for a refusal, [Warning] for something to
 * watch or fix elsewhere, [Accent] for something worth turning on, [Muted] for a choice the reader made that changes what they
 * see (the inbox showing a muted topic): the muted look, quiet, never a warning. Something done is said by its button and the
 * status line beside it, never an alert (design/LANGUAGE.md, Busy).
 */
enum class AlertTone { Danger, Warning, Accent, Muted }
