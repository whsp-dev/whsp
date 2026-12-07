# A5: topics in the app (plan)

The minimal A5 the owner chose: make, share, mute and delete topics in the app, and send a test, so someone who finds whsp in a
store never has to open the web app. Mockups: `a5-topics.html` (same folder).

## Scope

**In**
- **Topics list** (`ui/topics`): every topic as the existing `TopicRow`, muted ones dashed, then **Add topic**.
- **Add**: a name; the keys are made on the phone and saved in the vault, as the web does.
- **Topic screen**: the publish key (copy, share), the ready line `whsp pub --pub <key> "Hello from <name>"` (copy, share; it
  needs no signed-in CLI),
  **Send a test message**, **Mute**/**Unmute**, **Rename** and **Delete** (confirmed).
- **Send a test**: a sheet with title, message (filled with "Hello from <name>") and priority, sealed on the phone; after
  sending, a success alert and the button reads Sent for a moment, as on the web.
- **Inbox empty states** open these screens instead of the web.

**Out** (the web keeps them): the secret key, the topic id, choosing a lifetime (the server's default is used), a compose
screen for any topic (see question 2), topic icons.

## Screens and navigation

- New keys in `AppKey`: `Topics`, `Topic(id)` (an id only, as the rule says). Add and Send are **sheets** over their screen
  (`overlay/BottomSheet`), so they don't need keys; rename is the same sheet as Add, filled in.
- **Where Topics lives:** a **Topics** button in the inbox's top bar, between the logo and the settings gear (ghost, small, the
  word not an icon: the web's tab says "Topics" and an icon here would be one more thing to learn). Always there, messages or not.
- **Phone:** Inbox → Topics → Topic, ordinary pushes with `ScreenMotion`'s transitions and `BackBar`.
- **Tablet (≥ 800 dp):** the existing `ListDetail` scene gets a second pairing: `Topics` on the left (340/400 dp), the open
  `Topic` on the right with no back arrow, the open row selected (the `MessageRow` selected look: elevated surface, strong frame).
  Nothing open: the right pane says "Pick a topic to see its publish key." Same back-stack rule as messages: opening another
  topic replaces the open one. Sheets stay ≤ 512 dp and centred.
- **Share:** a new `components/platform/ShareText.kt` (`expect fun rememberShareText(): (String) -> Unit`): Android
  `Intent.ACTION_SEND` in `Intent.createChooser`; iOS `UIActivityViewController` from the key window's top controller (iPad needs
  its popover anchored to the button). Copy uses the existing `Clipboard` and `CopyButton`. What's shared is only the publish key
  or the `whsp pub` line: never the secret key.

## States

| Screen | Loading | Empty | Error | Offline |
| --- | --- | --- | --- | --- |
| Topics | None: the vault is in memory once unlocked. Opening it runs `refreshVault()` quietly | "No topics yet." + what a topic is, under the usual **Add topic** | An action's failure as a `FormAlert` above the list | The list shows; actions fail with the client's `Unreachable` text |
| Add / Rename sheet | Spinner in **Add**, the field read-only: "Making the topic's keys and saving your vault…" | n/a | Under the field: name taken, too long, `topic_limit`, `topic_taken` | `FormAlert` in the sheet, the name kept |
| Topic | None | n/a | `FormAlert` under the heading | Key, copy and share work (no network); mute/delete fail with the alert |
| Topic gone (deleted elsewhere) | n/a | "This topic was deleted on another device." + Back | n/a | n/a |
| Send sheet | Spinner in **Send**: "Sealing it here, then sending…" | n/a | `FormAlert` in the sheet | Same |

A vault saved by a newer whsp (`isEditable` false): the list and keys show, Add/Mute/Rename/Delete are hidden, and one
`FormAlert` says "Your topics were saved by a newer whsp. Update the app to change them." Send still works (it doesn't write the
vault).

## Buttons

One rule, the one the shipped screens already follow: **Primary (green) is a screen's or sheet's one main action**, at most
one per screen: Add topic on Topics, Send a test message on a topic, Add and Send in their sheets. **Everything else is
Secondary (outlined)**: going somewhere, copy, retry, and every empty state's button (the inbox's "Open your topics" is
Secondary today). Destructive (red) only inside a confirm. Topics keeps its Add button at the top whether the list is empty or
not, so its empty state is text only and the screen doesn't move when the first topic arrives. Worth a line in
`design/LANGUAGE.md` (States or Components) with A5, so the web's pages are checked against it too.

## Inbox empty states

- **No topics:** "No topics yet." / "Messages arrive on topics. Add one, then give its publish key to whatever sends alerts." /
  **Add topic**, Secondary (opens Topics with the Add sheet up). The `ExternalLink` icon and the Custom Tab go.
- **All muted:** body "Unmute one in Topics to see its messages here." / **Open topics** (no external icon).
- **No messages (topics exist):** "No messages." / "Open a topic to send a test, or to get the publish key for whatever should
  alert you." / **Open topics**. No button to send and no command here: both live on the topic's screen, so the empty state stays
  one sentence and one button. Today's signed-in-CLI line goes. MOBILE.md:24-25 is reworded to match.
- `InboxRoute` loses `TOPICS_PATH` and `LocalUriHandler`; `onOpenTopics` pushes `AppKey.Topics`.

## Data and crypto (nothing new on the wire)

All of it already exists in `core` and `client`; what's missing is that the vault-editing logic lives in the **CLI**
(`cli/.../Vault.kt`: `VaultChange`, the `expected_revision` retry on `vault_conflict`) and the app needs the same.

1. **Move it into `client/`** (`client/.../VaultEdit.kt`): `VaultChange` (`Add`, `Remove`, `SetMuted`, plus new `Rename`),
   `applyTo(json, nowMs)` keeping unknown fields, the name rules the web has (`web/src/lib/app/vault.ts`: trimmed, 1-64
   graphemes, unique ignoring case), and `editVault(read, write, change)` retrying up to 3 times. The CLI then uses it unchanged in
   behaviour (its tests cover it); the app gets it for free on Android and iOS.
2. **`Session.editVault(change)`** on `AccountSession`: applies the change to the JSON it holds, `WhspAccountCrypto.encryptVaultJson`
   under `vault_data_key`, `AccountClient.putVault(expectedRevision)`, then updates `revision` and `SessionState.Unlocked.vault`.
   The inbox's chips and `PushRegistrar` (muted topics → S2's `muted_topic_ids`) already follow that state, so mute needs nothing else.
3. **Add:** `WhspCrypto.generateTopicKeyPair()` → `registerTopic(id)` → `editVault(Add)`; if the vault write fails,
   `unregisterTopic(id)` (the CLI's and web's order, PROTOCOL §4). **Delete:** `editVault(Remove)` → `unregisterTopic`, which drops
   the stored messages; the cache drops them on the socket's `topic_removed`. **Send:** `WhspCrypto.seal(publicKey, payload)` →
   `RelayClient.publish(topicId, PublishEnvelope(ciphertext, priority = p))`.
4. A `data/Topics.kt` repository (interface + `AccountTopics`) wraps these for the ViewModels; tests pass a fake.

The server sees what it sees today: a topic id registered, an opaque vault blob, a ciphertext with a priority and TTL, the muted
ids a device asks not to be woken for. No key, name or plaintext.

## Files (MOBILE.md conventions)

- `ui/topics/`: `TopicsViewModel`, `TopicsUiState`, `TopicsRoute`, `TopicsScreen`, `TopicNameSheet` (add and rename).
- `ui/topic/`: `TopicViewModel`, `TopicUiState`, `TopicRoute`, `TopicScreen`, `SendTestSheet`, `NoTopicOpen` (tablet).
- New: `selection/PriorityPicker.kt` (five segments, the `ThemeToggle` look; the web uses a select) and `platform/ShareText.kt`
  (+ `.android.kt`, `.ios.kt`), each with its catalogue section. `KeyField` and `CodeBlock` get an optional `onShare`: a Share
  button attached beside Copy, the same look, so no new key component. Reused: `TopicRow`, `CodeBlock`, `KeyField`, `CopyButton`, `Button`, `TextField`, `BottomSheet`,
  `Dialog` (delete, danger rule), `FormAlert`, `EmptyState`, `BackBar`, `PageHeading`, `Card`, `SettingRow`, `Toggle`.
- Strings: about 45 new keys in `values/strings.xml` and all 13 `values-*` (14 locales); `TranslationParityTest` checks them.

## Tests

- ViewModel tests with real `SavedStateHandle` and a fake `Topics`: add (taken name, too long, server `topic_limit`,
  vault conflict retried, unregister after a failed write), rename, mute both ways, delete, send, newer vault read-only.
- `client` tests against the real server (`withRelay`): `editVault` retries on a concurrent write and keeps unknown fields.
- Roborazzi, both themes: topics, topics-empty, topics-muted, add-sheet (empty, busy, error), topic, topic-muted, delete-confirm,
  send-sheet, topic-gone, newer-vault; inbox no-topics and empty updated (re-recorded); `TabletScreenshotTest` topics pair.
  Language screenshots for `de` and `ja` on the topic screen (longest words, CJK).
- `HardcodedTextTest` and `TranslationParityTest` as they stand.

## Docs in the same commits

`docs/MOBILE.md`: A5 marked done (what shipped, what stayed web-only), "What the app is" Topics and empty-state bullets, A4's
"until A5" line; `design/LANGUAGE.md` inventory rows for `PriorityPicker`, the attached Share and the Topic row's selected look;
`README.md` only if it says the app can't make topics. No `PROTOCOL.md` change (no wire change).

## Commits

1. `refactor(client): move vault edits from the cli into the client` (CLI unchanged in behaviour; adds `Rename` and the name rules).
2. `feat(mobile): add the topics list, add and rename` (Session.editVault, Topics repo, screens, strings in 14 locales, screenshots).
3. `feat(mobile): add the topic screen with share, mute and delete` (Share on KeyField and CodeBlock, ShareText, tablet pair).
4. `feat(mobile): send a test message from a topic` (SendTestSheet, PriorityPicker).
5. `feat(mobile): point the inbox empty states at topics` (+ MOBILE.md A5 tick).

## Open questions (with my recommendation)

1. **Muted topics in the inbox filter.** Today they can't be read anywhere. *Recommend:* show a muted topic's chip at the end of
   the row, dashed; picking it shows its messages. Muting means "don't notify me and keep it out of the main list", not "hide it
   forever". Needs the same change on the web, so decide once for both; the mock shows it.
2. **Drop A5's general send screen?** MOBILE.md lists "a send screen: pick a topic…". *Recommend:* yes, drop it from v1. The
   topic's Send sheet does the same with one less screen; a compose button can come with "Share into whsp" (Later).
3. **Rename in v1?** *Recommend:* yes. It's one `VaultChange` and the Add sheet reused; leaving it out sends people to the web.
4. **Topics entry: word or icon?** *Recommend:* the word "Topics" in the top bar (as mocked). An icon is smaller, but a first-time
   user won't guess it.
