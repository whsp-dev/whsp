package dev.whsp.core

import dev.whsp.core.TemplatePriority.DEFAULT
import dev.whsp.core.TemplatePriority.HIGH
import dev.whsp.core.TemplatePriority.LOW
import kotlinx.serialization.json.JsonObject

/**
 * A GitHub repository's or organisation's webhook: the event is only in the `X-GitHub-Event` header, and the body's `action` says
 * what happened to it. The title is the repository and what the event is about; the words are GitHub's own (its events, actions
 * and conclusions), so there's nothing to translate. Without the header there's nothing to go by.
 */
internal object GithubTemplate {
    private class Event(val name: String, val obj: JsonObject) {
        val repo = obj.str("repository", "full_name") ?: obj.str("organization", "login") ?: "GitHub"
        val action = obj.str("action")
        val sender = obj.str("sender", "login")

        fun message(subject: String, body: String?, url: String? = null, priority: Int = DEFAULT) = NotificationPayload(
            title = "$repo · $subject",
            body = body.orEmpty(),
            priority = priority,
            tags = listOf(name),
            clickUrl = url ?: obj.url("repository", "html_url"),
        )

        /** [what] followed by what happened to it, when the body says. */
        fun did(what: String): String = listOfNotNull(what, action).joinToString(" ")
    }

    private val readers: Map<String, (Event) -> NotificationPayload> = mapOf(
        "ping" to { e -> e.message("ping", e.obj.str("zen"), priority = LOW) },
        "push" to ::push,
        "pull_request" to ::pullRequest,
        "issues" to { e ->
            val issue = e.obj.obj("issue")
            e.message(e.did("#${issue?.int("number")}"), lines(issue?.str("title"), e.sender), issue?.url("html_url"))
        },
        "issue_comment" to { e ->
            val comment = e.obj.obj("comment")
            val said = listOfNotNull(comment?.str("user", "login"), comment?.str("body")).joinToString(": ")
            e.message("#${e.obj.int("issue", "number")}", lines(e.obj.str("issue", "title"), said), comment?.url("html_url"))
        },
        "release" to { e ->
            val release = e.obj.obj("release")
            val tag = release?.str("tag_name")
            e.message(e.did(tag ?: "release"), release?.str("name")?.takeIf { it != tag }, release?.url("html_url"))
        },
        "workflow_run" to ::workflowRun,
        "check_suite" to { e ->
            val suite = e.obj.obj("check_suite")
            val conclusion = suite?.str("conclusion")
            val name = suite?.str("app", "name") ?: "check_suite"
            e.message("$name ${conclusion ?: e.action.orEmpty()}".trim(), suite?.str("head_branch"), priority = conclusionPriority(conclusion))
        },
        "star" to { e -> e.message(e.did("star"), e.sender, priority = LOW) },
    )

    fun read(obj: JsonObject, header: (String) -> String?): NotificationPayload? {
        val name = header("X-GitHub-Event")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val event = Event(name, obj)
        return readers[name]?.invoke(event) ?: event.message(event.did(name), event.sender)
    }

    private fun push(e: Event): NotificationPayload {
        val ref = e.obj.str("ref").orEmpty().removePrefix("refs/heads/").removePrefix("refs/tags/")
        val pusher = e.obj.str("pusher", "name") ?: e.sender
        if (e.obj.bool("deleted") == true) return e.message("$ref deleted", pusher)
        val commits = e.obj.arr("commits")?.mapNotNull { (it as? JsonObject)?.str("message")?.lineSequence()?.first() }.orEmpty()
        return e.message(ref, listed(commits).ifEmpty { pusher }, e.obj.url("compare"))
    }

    private fun pullRequest(e: Event): NotificationPayload {
        val pr = e.obj.obj("pull_request")
        val merged = e.action == "closed" && pr?.bool("merged") == true
        val number = "#${pr?.int("number") ?: e.obj.int("number")}"
        return e.message(if (merged) "$number merged" else e.did(number), lines(pr?.str("title"), pr?.str("user", "login")), pr?.url("html_url"))
    }

    private fun workflowRun(e: Event): NotificationPayload {
        val run = e.obj.obj("workflow_run")
        // A run's name can be empty: the workflow's is the same.
        val name = run?.str("name") ?: e.obj.str("workflow", "name") ?: "workflow_run"
        val conclusion = run?.str("conclusion")
        val body = lines(run?.str("display_title"), run?.str("head_branch"))
        return e.message("$name ${conclusion ?: e.action.orEmpty()}".trim(), body, run?.url("html_url"), conclusionPriority(conclusion))
    }

    private fun conclusionPriority(conclusion: String?): Int = when (conclusion) {
        "failure", "timed_out", "startup_failure", "action_required" -> HIGH
        "cancelled", "skipped", "stale", "neutral" -> LOW
        else -> DEFAULT
    }
}
