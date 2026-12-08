// Generated from changelog/ by scripts/sync-changelog.mjs. Do not edit by hand: change the JSON and run the script.
package dev.whsp.ui.changes

import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.changelog_app_foreground_notifications
import dev.whsp.ui.resources.changelog_app_keyboard_tap_away
import dev.whsp.ui.resources.changelog_app_muted_topics_readable
import dev.whsp.ui.resources.changelog_app_password_manager
import dev.whsp.ui.resources.changelog_app_priority_labels
import dev.whsp.ui.resources.changelog_app_send_test
import dev.whsp.ui.resources.changelog_app_share_topic_key
import dev.whsp.ui.resources.changelog_app_topics
import dev.whsp.ui.resources.changelog_devices_list
import dev.whsp.ui.resources.changelog_form_errors_on_their_field
import dev.whsp.ui.resources.changelog_recovery_key_check_row
import dev.whsp.ui.resources.changelog_wording_device_limit
import dev.whsp.ui.resources.changelog_wording_several_languages

/** The app's releases, newest first, each change with the platforms it reaches. */
internal val RELEASES: List<Release> = listOf(
    Release(
        version = "1.2.1",
        date = "2026-12-08",
        changes = listOf(
            Change(
                id = "app-keyboard-tap-away",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_keyboard_tap_away,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "form-errors-on-their-field",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_form_errors_on_their_field,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
        ),
    ),
    Release(
        version = "1.2.0",
        date = "2026-12-08",
        changes = listOf(
            Change(
                id = "devices-list",
                kind = ChangeKind.New,
                text = Res.string.changelog_devices_list,
                notable = true,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "wording-device-limit",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_wording_device_limit,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
        ),
    ),
    Release(
        version = "1.1.0",
        date = "2026-12-07",
        changes = listOf(
            Change(
                id = "app-topics",
                kind = ChangeKind.New,
                text = Res.string.changelog_app_topics,
                notable = true,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-send-test",
                kind = ChangeKind.New,
                text = Res.string.changelog_app_send_test,
                notable = true,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-share-topic-key",
                kind = ChangeKind.New,
                text = Res.string.changelog_app_share_topic_key,
                notable = true,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-muted-topics-readable",
                kind = ChangeKind.New,
                text = Res.string.changelog_app_muted_topics_readable,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "recovery-key-check-row",
                kind = ChangeKind.Better,
                text = Res.string.changelog_recovery_key_check_row,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-password-manager",
                kind = ChangeKind.Better,
                text = Res.string.changelog_app_password_manager,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-foreground-notifications",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_foreground_notifications,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-priority-labels",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_priority_labels,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "wording-several-languages",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_wording_several_languages,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
        ),
    ),
)
