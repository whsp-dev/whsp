package dev.whsp.ui.components.feedback

/**
 * An alert's tone (`Notice.svelte`'s `tone`; design/LANGUAGE.md, Alerts): [Danger] for a refusal, [Warning] for something to
 * watch or fix elsewhere, [Accent] for something that went well out of sight (a test sent) or is worth turning on.
 */
enum class AlertTone { Danger, Warning, Accent }
