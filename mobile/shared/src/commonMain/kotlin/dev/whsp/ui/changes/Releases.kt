// Generated from changelog/ by scripts/sync-changelog.mjs. Do not edit by hand: change the JSON and run the script.
package dev.whsp.ui.changes

import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.changelog_app_devices_row_fits
import dev.whsp.ui.resources.changelog_app_field_above_keyboard
import dev.whsp.ui.resources.changelog_app_foreground_notifications
import dev.whsp.ui.resources.changelog_app_keyboard_tap_away
import dev.whsp.ui.resources.changelog_app_mac_device_name
import dev.whsp.ui.resources.changelog_app_mac_fields
import dev.whsp.ui.resources.changelog_app_mac_larger
import dev.whsp.ui.resources.changelog_app_message_at_once
import dev.whsp.ui.resources.changelog_app_message_text_selectable
import dev.whsp.ui.resources.changelog_app_muted_topics_readable
import dev.whsp.ui.resources.changelog_app_new_topic_opens
import dev.whsp.ui.resources.changelog_app_notification_beside_inbox
import dev.whsp.ui.resources.changelog_app_password_manager
import dev.whsp.ui.resources.changelog_app_priority_labels
import dev.whsp.ui.resources.changelog_app_priority_picker_clearer
import dev.whsp.ui.resources.changelog_app_send_test
import dev.whsp.ui.resources.changelog_app_send_test_lifetime
import dev.whsp.ui.resources.changelog_app_settings_instant
import dev.whsp.ui.resources.changelog_app_share_topic_key
import dev.whsp.ui.resources.changelog_app_status_bar_scrim
import dev.whsp.ui.resources.changelog_app_topic_pane_title
import dev.whsp.ui.resources.changelog_app_topic_tags_ellipsis
import dev.whsp.ui.resources.changelog_app_topics
import dev.whsp.ui.resources.changelog_app_topics_registered_again
import dev.whsp.ui.resources.changelog_busy_in_button
import dev.whsp.ui.resources.changelog_delete_asks_first
import dev.whsp.ui.resources.changelog_devices_list
import dev.whsp.ui.resources.changelog_form_errors_on_their_field
import dev.whsp.ui.resources.changelog_inbox_search_fixes
import dev.whsp.ui.resources.changelog_inbox_search_pauses
import dev.whsp.ui.resources.changelog_live_status_quiet_connect
import dev.whsp.ui.resources.changelog_message_expiry
import dev.whsp.ui.resources.changelog_paused_topics
import dev.whsp.ui.resources.changelog_recovery_key_check_row
import dev.whsp.ui.resources.changelog_topic_added_confirm
import dev.whsp.ui.resources.changelog_update_when_too_old
import dev.whsp.ui.resources.changelog_webhook_ntfy_settings
import dev.whsp.ui.resources.changelog_webhook_templates
import dev.whsp.ui.resources.changelog_webhook_topics
import dev.whsp.ui.resources.changelog_wording_device_limit
import dev.whsp.ui.resources.changelog_wording_several_languages

/** The app's releases, newest first, each change with the platforms it reaches. */
internal val RELEASES: List<Release> = listOf(
    Release(
        version = "1.4.2",
        date = "2026-12-16",
        changes = listOf(
            Change(
                id = "app-topic-tags-ellipsis",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_topic_tags_ellipsis,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-status-bar-scrim",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_status_bar_scrim,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
        ),
    ),
    Release(
        version = "1.4.1",
        date = "2026-12-11",
        changes = listOf(
            Change(
                id = "inbox-search-pauses",
                kind = ChangeKind.Better,
                text = Res.string.changelog_inbox_search_pauses,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "inbox-search-fixes",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_inbox_search_fixes,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-topics-registered-again",
                kind = ChangeKind.New,
                text = Res.string.changelog_app_topics_registered_again,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "message-expiry",
                kind = ChangeKind.New,
                text = Res.string.changelog_message_expiry,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-new-topic-opens",
                kind = ChangeKind.Better,
                text = Res.string.changelog_app_new_topic_opens,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-message-text-selectable",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_message_text_selectable,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-mac-device-name",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_mac_device_name,
                notable = false,
                platforms = setOf(ChangePlatform.Ios),
            ),
            Change(
                id = "app-settings-instant",
                kind = ChangeKind.Better,
                text = Res.string.changelog_app_settings_instant,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "live-status-quiet-connect",
                kind = ChangeKind.Better,
                text = Res.string.changelog_live_status_quiet_connect,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
        ),
    ),
    Release(
        version = "1.4.0",
        date = "2026-12-10",
        changes = listOf(
            Change(
                id = "paused-topics",
                kind = ChangeKind.New,
                text = Res.string.changelog_paused_topics,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-send-test-lifetime",
                kind = ChangeKind.Better,
                text = Res.string.changelog_app_send_test_lifetime,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "webhook-templates",
                kind = ChangeKind.New,
                text = Res.string.changelog_webhook_templates,
                notable = true,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-mac-fields",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_mac_fields,
                notable = false,
                platforms = setOf(ChangePlatform.Ios),
            ),
            Change(
                id = "app-mac-larger",
                kind = ChangeKind.Better,
                text = Res.string.changelog_app_mac_larger,
                notable = false,
                platforms = setOf(ChangePlatform.Ios),
            ),
        ),
    ),
    Release(
        version = "1.3.1",
        date = "2026-12-09",
        changes = listOf(
            Change(
                id = "webhook-topics",
                kind = ChangeKind.New,
                text = Res.string.changelog_webhook_topics,
                notable = true,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "webhook-ntfy-settings",
                kind = ChangeKind.Better,
                text = Res.string.changelog_webhook_ntfy_settings,
                notable = true,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-notification-beside-inbox",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_notification_beside_inbox,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "update-when-too-old",
                kind = ChangeKind.New,
                text = Res.string.changelog_update_when_too_old,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-field-above-keyboard",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_field_above_keyboard,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-devices-row-fits",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_devices_row_fits,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "topic-added-confirm",
                kind = ChangeKind.Better,
                text = Res.string.changelog_topic_added_confirm,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-message-at-once",
                kind = ChangeKind.Fixed,
                text = Res.string.changelog_app_message_at_once,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-topic-pane-title",
                kind = ChangeKind.Better,
                text = Res.string.changelog_app_topic_pane_title,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "app-priority-picker-clearer",
                kind = ChangeKind.Better,
                text = Res.string.changelog_app_priority_picker_clearer,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "delete-asks-first",
                kind = ChangeKind.Better,
                text = Res.string.changelog_delete_asks_first,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
            Change(
                id = "busy-in-button",
                kind = ChangeKind.Better,
                text = Res.string.changelog_busy_in_button,
                notable = false,
                platforms = setOf(ChangePlatform.Android, ChangePlatform.Ios),
            ),
        ),
    ),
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
