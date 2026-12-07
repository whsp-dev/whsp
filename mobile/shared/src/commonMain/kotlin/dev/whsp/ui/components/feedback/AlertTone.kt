package dev.whsp.ui.components.feedback

/**
 * How bad it is: [Danger] for a refusal (`FormAlert.svelte`), [Warning] for something to fix elsewhere (the inbox's notices), and
 * [Success] for something done that happens out of sight (a test sent).
 */
enum class AlertTone { Danger, Warning, Success }
