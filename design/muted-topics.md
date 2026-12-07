# Muted topics stay readable

Mockups: `muted-topics.html` (same folder). Nothing changes on the server, the wire or the CLI.

## Behaviour

- **Filter:** every topic is pickable. Order: All unmuted (web only), the unmuted topics, then the muted ones, in vault order. Web:
  a **Muted** `optgroup` in the topic select (a native list can't be dashed), and the closed select shows a bell-off before a
  muted name. App: the muted chips last in the row, dashed (strong hairline) with a 13 dp bell-off.
- **All:** "All unmuted" (web) and no chip picked (app) show only unmuted topics, as today. Muting a picked topic no longer
  resets the filter: it stays picked and the note appears. Removing it still resets.
- **A muted topic picked:** its messages, with one quiet note above the list (dashed strong hairline, no fill, bell-off, the
  sentence in `fg-muted`) and **Unmute** at its end. Unmute keeps the topic picked: the note goes and the topic moves up.
- **Unread and badge:** unchanged. The web's Inbox badge counts only unmuted topics (`+layout.svelte` `followed`). The app has
  no app-icon badge (`unreadCount()` is used only in tests). A muted topic's messages keep their unread dot and count under Unread
  when it's picked.
- **Push:** unchanged. The server skips `muted_topic_ids`, the app's `PushWake` and `PushReader` drop muted topics, and the
  web's service worker keeps only unmuted topics' keys.

## Copy

English below. The 13 other locales (`web/messages/*.json`, `composeResources/values-*/strings.xml`) are translated with
the implementation, using `docs/GLOSSARY.md`'s terms. **Unchanged** rows are listed so the review is complete.

| Key | File | Current | Proposed |
| --- | --- | --- | --- |
| `topic_mute_hint` | web `en-GB.json` | Mute: stops notifications on your devices and browsers, and leaves your inbox and {command} with no topic | Mute: stops notifications on your devices and browsers, and leaves All unmuted and {command} with no topic; pick it in the inbox to read it |
| `topic_unmute_hint` | web | Unmute: brings back notifications on your devices and browsers, and returns to your inbox and {command} with no topic | Unmute: brings back notifications on your devices and browsers, and its messages to All unmuted and {command} with no topic |
| `topic_mute_help` | app `strings.xml` | Muted: no notifications, and its messages leave the inbox, on every device. | Muted: no notifications on any device, and its messages show in the inbox only when you pick it. |
| `inbox_intro` | web | Messages from your unmuted topics, opened here with the keys in your vault. Each stays… | Messages from your topics, opened here with the keys in your vault; a muted one’s only when you pick it. Each stays… (rest unchanged) |
| `inbox_all_muted_body` | web | Unmute one in {#link}your topics{/link} to see its messages here. | Pick one above to read its messages, or unmute one in {#link}your topics{/link}. |
| `inbox_all_muted_body` | app | Unmute one in Topics to see its messages here. | Pick one above to read its messages, or unmute one in Topics. |
| `inbox_muted_note` (new) | web, app | — | Muted: no notifications, and its messages show only when you pick it. |
| `inbox_unmute` (new) | web, app | — | Unmute |
| `inbox_filter_muted_group` (new) | web | — | Muted |
| `inbox_filter_muted_chip` (new) | app | — | %1$s, muted (the chip's content description) |
| `inbox_all_muted_title` | web, app | Every topic is muted. | unchanged |
| `inbox_filter_all` | web | All unmuted | unchanged (now sits above the Muted group) |
| `topic_added_muted` | web, app | added {date} · muted | unchanged |
| `topic_mute_label`, `topic_mute` | web, app | Mute {name} / Mute | unchanged |
| `sample_mute`, `sample_unmute` | app (catalogue) | Mute %1$s / Unmute %1$s | unchanged |
| `account_push_explainer` | web | …Muted topics send none. | unchanged |
| `inbox_push_content_prompt`, `account_push_content_explainer` | web | …your unmuted topics… | unchanged (only unmuted keys are kept) |
| `cli_step_follow`, `cli_muted_note` | web | Follow every unmuted topic… / The muted topic stays out of `whsp sub`… | unchanged (the CLI doesn't change) |

Docs with the old meaning: `docs/GLOSSARY.md` (`mute`, `unmute`, `inbox` definitions: "exclude from the main inbox" → "no
notifications, and left out of All"), `docs/MOBILE.md` (filter chips "each unmuted topic" → "each topic, muted ones last").

## Code changes

**Web**
- `routes/app/+page.svelte`: `chosen` checks `names.has(filter)` (any topic), not `followed`; `filterOptions` becomes
  groups (All unmuted, unmuted, then a **Muted** group); show the muted note above the list when `chosen` is muted, its
  Unmute calling `session.setTopicMuted(chosen, false)`; the all-muted empty state only when `chosen === 'all'`; `CliPanel`
  gets `chosen` only when it's unmuted (else `'all'`). The comment "A filter on a topic since muted…" becomes "…since removed".
- `FilterSelect.svelte`: options may carry a `group`, rendered as `<optgroup>`; an optional leading icon for the closed value.
- `Notice.svelte`: a `muted` tone (dashed `hairline-strong`, no fill, `fg-muted`, the bell-off) — the note; `TopicCard.svelte`
  needs no code change, only its two hint messages.
- Tests: `e2e/app/inbox.spec.ts` "muted topics are left out and the filter shows one topic" is rewritten (left out of All,
  still pickable); a new case for picking one and Unmute. The app's `InboxViewModelTest` "a muted topic's messages stay out of
  the list" gains a picked-muted-topic case and one for muting the picked topic.

**App**
- `InboxUiState.kt`: `InboxTopic` gets `muted`; the KDoc "an unmuted one" goes.
- `InboxViewModel.kt`: `publish()` lists unmuted then muted topics; `onVault` resets the filter only when the topic was removed
  (the `!it.muted` check goes); `emptiness` gives `AllMuted` only when `filter.topic == null`; `onUnmute()` calls
  `Topics.setMuted(id, false)` (the ViewModel gets `Topics`). `visible()` already lets a picked muted topic through
  (`|| it.topicId == shown.topic`): that dead branch becomes the feature, and its KDoc is updated.
- `FilterChip.kt`: a `muted` flag (dashed strong frame via `modifier/Dashed.kt`, bell-off) and a content description.
- `FormAlert.kt` / `AlertTone.kt`: the `Muted` tone and an optional action slot (LANGUAGE.md's Alerts table: "Action … the web's
  inbox only, so far" changes, and the new tone is added there).
- `InboxScreen.kt`: `Filters` draws muted chips last; the note above the list when the picked topic is muted. Roborazzi
  screenshots re-recorded for the inbox and the catalogue's chips and alerts.

## Decisions

The two open questions, settled as recommended:

1. **Unmute in the note.** It's where you notice you want the topic back, and it costs one button.
2. **The web keeps "All unmuted".** With a Muted group beneath it, it says exactly what it shows, and 13 translations don't
   change.
