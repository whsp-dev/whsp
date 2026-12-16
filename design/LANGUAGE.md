# whsp's design language: "Precision Terminal"

The rules every whsp client follows, in one place: the website and web app (`web/`) and the Android app (`mobile/`). They're
written from what the web ships today (`web/src/lib/components/`, `web/src/app.css`, `design/tokens.json`), measured, not taken
from a prototype in `design/`. Where the web disagrees with itself, this file doesn't pick a side: it lists the disagreement under
[Findings](#findings-for-the-owner) for the owner to decide (PLAN.md W9, MOBILE.md L4).

The look: sharp and terminal-like, not rounded SaaS. Square corners, 1 px hairlines, a phosphor green accent used sparingly, mono
type for everything the product says and a quiet sans for what people write.

## Where the values live

- **`design/tokens.json`** holds every value both clients share: colours for both themes, the priority colours, geometry, the
  type scale, tracking, weights and the spacing unit.
- **`node scripts/sync-tokens.mjs`** writes it out for both: `web/src/lib/styles/tokens.css` (CSS variables, and the type and
  spacing scale as Tailwind theme variables, so `text-sm` and `p-3` come from the JSON) and
  `mobile/shared/src/commonMain/kotlin/dev/whsp/ui/theme/Tokens.kt`. Neither output is edited by hand; `--check` fails when one
  is out of date, and `scripts/lint.sh` runs it.
- **`node scripts/sync-icons.mjs`** writes the Lucide icons the app uses as Compose `ImageVector`s, from the same `@lucide/svelte`
  package the web ships.
- The app reads everything through `WhspTheme` (`mobile/shared/.../theme/WhspTheme.kt`): `WhspTheme.colors`, `.type`,
  `.spacing`, `.geometry`. A CSS pixel is a dp, a rem is 16 of them, and text sizes are sp.

## Colour

| Token (`tokens.json`) | CSS variable / Tailwind | Compose (`WhspTheme.colors.`) | Dark | Paper light | For |
| --- | --- | --- | --- | --- | --- |
| `bgCanvas` | `--bg-canvas` / `bg-canvas` | `bgCanvas` | `#030604` | `#f3f6f3` | The page behind everything |
| `bgSurface` | `--bg-surface` / `bg-surface` | `bgSurface` | `#09110c` | `#ffffff` | Cards, outline buttons |
| `bgElevated` | `--bg-elevated` / `bg-elevated` | `bgElevated` | `#0f1b13` | `#ebf0ec` | Dialogs, sheets, picked toggles, tag chips |
| `bgSubtle` | `--bg-subtle` / `bg-subtle` | `bgSubtle` | `#060b08` | `#e4ebe5` | Wells: inputs, keys, code |
| `fgPrimary` | `--fg-primary` / `text-fg` | `fgPrimary` | `#e8f0ea` | `#0a140d` | Text |
| `fgMuted` | `--fg-muted` / `text-fg-muted` | `fgMuted` | `#8ca192` | `#3f5245` | Labels, meta, prose under headings |
| `fgQuiet` | `--fg-quiet` / `text-fg-quiet` | `fgQuiet` | `#74887a` | `#516557` | Hints, footnotes and a card title's gloss: text meant to sit back, still AA (4.7:1 or more) |
| `fgSubtle` | `--fg-subtle` / `text-fg-subtle` | `fgSubtle` | `#5c7062` | `#637869` | The quietest icons and glyphs; never text (3.3 to 4.4:1, under AA) |
| `border` | `--border-hairline` / `border-hairline` | `border` | `#182b1f` | `#c5d3c8` | Every hairline |
| `borderStrong` | `--border-strong` / `border-hairline-strong` | `borderStrong` | `#274532` | `#9ab09f` | Inputs, outline buttons, a card's top rule at rest |
| `accent` | `--accent-phosphor` / `phosphor` | `accent` | `#22d045` | `#0b5e26` | The one accent: primary buttons, the rule, the cursor, focus |
| `accentHover` | `--accent-hover` / `phosphor-hover` | `accentHover` | `#33e056` | `#08471c` | A primary button under a pointer or finger |
| `accentFg` | `--accent-fg` / `phosphor-fg` | `accentFg` | `#021206` | `#f5faf6` | Text on the accent |
| `accentMuted` | `--accent-muted` / `phosphor-muted` | `accentMuted` | `#0d2b15` | `#d9ecdf` | A live topic's badge, a switch that's on |
| `danger` | `--danger-color` / `danger` | `danger` | `#ef4444` | `#b91c1c` | Refusals, destructive actions, failure |
| `warning` | `--warning-color` / `warning` | `warning` | `#f59e0b` | `#b45309` | Something to fix elsewhere, a weak password |

**Priority** (`priority`, CSS `--prio-1` to `--prio-5`, Compose `prio1` to `prio5`): min and low are the subtle and muted greys,
default is the accent, high is warning and max is danger. A message's 2 px start rule takes its priority's colour, except the
default, which takes the strong hairline so an ordinary inbox isn't a wall of green. On a message's own page the heading's cursor
takes the priority's colour instead, the default's being the accent, so most pages keep the brand's cursor.

**Tints** are the token at a fixed alpha, never a new colour: a danger alert is `danger` at 60 % for its border on `danger` at
10 %; a `now` tag's border is the accent at 60 %; a live topic badge's border is the accent at 40 %; the dialog scrim is black at
70 %.

## Themes

- **The system's theme by default, dark when it gives none**; light or dark when picked (the three-way `ThemeToggle`). The web
  remembers the pick in `localStorage` `whsp.theme`; the app has the same choice in Settings, kept in its preferences, and draws
  the system bars to match. Every component and screen is in the screenshot tests in both themes.
- **The launcher icon** is the mark in the dark accent on the dark canvas whatever the theme, both from `tokens.json` (the
  generated `values/tokens.xml`); its monochrome layer is the same stroke, for Android's themed icons.
- **Dark** is a near-black green canvas with phosphor green. **Paper light** is a pale green-grey canvas, white surfaces and a
  deep green ink at 7:1 contrast, with no glow.
- Both pass WCAG 2.2 AA in every component (the web's axe checks); the light accent is chosen for AAA on text.

## Type

Two families, both bundled (the web from `@fontsource-variable`, the app from the fonts' own releases with their SIL Open Font
Licences in `mobile/shared/src/commonMain/composeResources/files/licences/`):

- **JetBrains Mono** for the product's own voice: chrome, headings, controls, labels, keys, tags, code. The page's base font.
  Ligatures are off in code, keys and commands (`code`, `kbd`, `pre`, `samp` on the web; `type.key` and `type.code` in the app),
  so `--pub` reads as two hyphens.
- **Inter** for what people write and for prose: message titles and bodies, the sentence under a heading, alerts, empty states,
  dialog text.

The scale (`text` in the tokens; Tailwind's names, the app's `WhspTextScale`):

| Step | Size / line height | Compose |
| --- | --- | --- |
| `xs` | 12 / 16 | `xs` |
| `sm` | 14 / 20 | `sm` |
| `base` | 16 / 24 | `base` |
| `lg` | 18 / 28 | `lg` |
| `xl` | 20 / 28 | `xl` |
| `2xl` | 24 / 32 | `xl2` |
| `3xl` | 30 / 36 | `xl3` |

Weights 400, 500 (`medium`, controls and labels) and 600 (`semibold`, headings and names). Tracking: `tight` −0.025em for headings
and the logo, `wide` 0.025em for buttons and labels, `widest` 0.1em for capitalised section labels. `relaxed` (1.625) is prose's
line height.

The styles, by what they're for (`WhspTheme.type.`, and the web classes they match):

| Style | Web | For |
| --- | --- | --- |
| `heading` | `text-2xl font-semibold tracking-tight` (`text-3xl` from 640 px) | A page's `h1`, with the cursor |
| `title` | `text-base font-semibold` | A card's name (a topic) |
| `strong` | `text-sm font-semibold` | The first line of an empty state or dialog; the logo |
| `small` | `text-sm` | Field text, list text |
| `button` / `buttonSmall` / `buttonXs` | `text-sm` / `0.8rem` / `text-xs`, `font-medium tracking-wide` | Buttons by size |
| `label` | `text-xs font-medium tracking-wide leading-none` | A field's label |
| `caption` | `text-xs` | Meta, times, steps, counts, statuses, tabs: the product's own words, never a sentence of help |
| `overline` | `text-xs tracking-widest uppercase` | Section labels (`Messages 3`, `TOPIC ID`) |
| `prose` | `font-sans text-sm leading-relaxed` | The sentence under a heading, at most 65ch wide |
| `sentence` | `font-sans text-sm` | Alerts, empty states, dialog text |
| `note` | `font-sans text-xs` | A hint or a footnote (with `fg-quiet`): see Quiet text |
| `messageTitle` / `messageBody` | `font-sans text-sm` (`font-semibold` for the title) | A message |
| `key` / `code` | `text-xs` (`leading-relaxed` for code), no ligatures | Keys, ids, commands |

### Quiet text

Everything that isn't content or a control's own text is quiet text, and it does one of five jobs. The job decides the look; a
line never borrows another job's look because it sits in the same place.

| Job | What it is | Look | Examples |
| --- | --- | --- | --- |
| Lead | The sentence under a page's heading or a sheet's title: what this place is | `prose` (`font-sans text-sm leading-relaxed`), `fg-muted`, at most 65ch | "Each topic has its own keys…", a sheet's intro |
| Label | Names a control, a group of controls or a section | A field's or a row of chips': `label`. A card's or sheet's title strip: `caption`, lower case in English. A list's: `overline` capitals. All `fg-muted` | "Search messages", "Show", "publish key", `MESSAGES 3` |
| Status | A fact the product reports, which can change while you look | `caption` (mono `text-xs`), `fg-muted`; words and figures, never a sentence of help | "20:14", "added 7 Dec 2026", "Expires 14 Dec, 09:41", "Live", "Opening your messages…", "3 matches in 120 messages" |
| Hint | Help for one control | `note` (`font-sans text-xs`), `fg-quiet`, 6 px under the control, its width, from its edge | "Words, or #tag. Searched here…", a name's limit, "Saving your vault…" in the hint's place |
| Footnote | Closes a page or a list | A dashed hairline, 16 px above; a 14 px glyph in `fg-subtle`; `note` in `fg-quiet`, from the start edge | "Names and keys are sealed on this device…" (lock), "No older messages…" (history), what muting does (bell-off) |

- **Nothing quiet is centred.** Every line starts at the edge of what it belongs to, the end of a list too.
- **A card's title strip** is a label at its start and, optionally, its gloss at its end: a status (an email) or a few words on
  the card ("can send, can't read"). The gloss is `caption` in `fg-quiet`, so the label leads. A sheet's strip is the same: its
  title, lower case in English like a card's, and the close button.
- **Lower case** in title strips follows each language: German keeps its nouns' capitals, and scripts without case have none.
- **A status is never a lead.** A page's facts ("added 7 Dec 2026 · muted") are `caption` under the heading, as a message's
  page has them, not the heading's sentence.
- **A lead is always `prose`**, relaxed line height included, wherever it's placed; a page passes it to `PageHeading` rather than
  repeating its look. Empty states, dialogs and alerts are not leads: their sentences are `sentence`, as they stand inside a frame.
- **Footnotes, by glyph:** lock for what stays sealed, history for the end of a list, terminal for a note on using the command
  line, bell-off for muting. A page's chrome (the web app's footer line) is not a footnote.
- **Danger** takes a hint's place for why a field's value won't do (`danger`, read out at once); everything else that went wrong
  is an alert. `fg-subtle` never carries text.

Line height is CSS's: half the leading above the line and half below, never trimmed (the app sets `LineHeightStyle` to match).

## Space and size

- **One unit, 4 px** (`spacing`), Tailwind's scale: `p-3` is 12 px, `WhspSpacing.three` in the app. Steps in use: 0.5, 1, 1.5, 2,
  3, 4, 5, 6, 8, 10, 14.
- **Recurring insides:** a card's body `p-4` (`p-5` from 640 px); a card's label strip and a well's text `px-3 py-2` / `px-4 py-2`;
  a message `px-4 py-3`; an empty state `p-6`; a dialog `p-5`. Gaps: 8 between a label and its field, 12 inside a message and
  under a heading, 16 between a dialog's parts.
- **Control heights:** buttons 24 (`xs`), 32 (`sm`), 36 (default, the inputs' height so a field and its button line up) and 40
  (`lg`); icon buttons 24, 32 and 36; inputs 36; tabs 30; theme toggle cells 30, so 32 in its frame: the `sm` button's height,
  which it stands beside in both web headers. Controls side by side in a row are the same height.
- **The page:** the web's content is `max-w-5xl px-4` (1024 px, 16 px gutters), the header 56 px; the app's screens keep the
  16 px gutter.
- **Touch (app only):** a control keeps its web size and spacing on screen, and its touch area reaches 48 dp, as Android and Apple
  ask: Compose widens a smaller control's touch area itself, to the nearest control where two meet. A control that is a line of
  its own (a toggle's row, a tab) also reserves the 48 dp in the layout (`touchTarget()`).

## Lines, frames and the accent

- **0 px corners everywhere** (`radius`). No shadows, no gradients except the logo's fade and the app's status-bar scrim (solid `bgCanvas` over the top inset, fading out over 16 dp below it so scrolled content never collides with the status bar), no `backdrop-filter` on anything that
  scrolls, no ripple on Android.
- **Hairlines are 1 px** (`borderWidth`), drawn inside the box (`border-box`). A dash is 3 px on, 2 px off, as Chromium draws
  `border-dashed` (WebKit leaves 3 px gaps). Solid for a frame's outside; **dashed** for a
  frame's inner dividers (a card's label strip, its footer), for empty states and for things that don't work (a muted topic, a
  planned tag, an unsafe link).
- **The 2 px accent** (`accentWidth`) is the one emphasis a frame has:
  - a card's **top rule**: phosphor when active, the strong hairline at rest; the web's topic card lights it on hover and focus;
  - a dialog's top rule in **danger** for a destructive question;
  - a message's **start rule** in its priority's colour;
  - the **underline** of the picked tab and the current header link;
  - the **inset top rule** of an outline button under a pointer.
- **The dot grid** (22 px, the hairline colour, fading out down the page) sits behind the web app's top. The app leaves it out:
  on a phone it fights the content.

## States

| State | Web | App |
| --- | --- | --- |
| Rest | As above | The same |
| Hover | Primary: `accentHover`. Outline: the inset 2 px phosphor top rule. Ghost: `bgSubtle` (50 % in dark). Destructive: danger at 85 %. Tabs and links: text to `fgPrimary`. | A pointer (a mouse on a tablet or Chromebook) gets the same |
| Pressed | `translate-y-px`: the button drops 1 px | The hover look and the 1 dp drop: on a phone, a press is the only hover there is |
| Focus | A ring just outside: 1 px phosphor on fields, tabs (inset), links and toggles; 3 px phosphor at 50 % on buttons, whose border turns phosphor too | The same rings, drawn only for keyboard or switch focus, never on a tap (`FocusRingIndication`). A focused field: phosphor border plus the 1 px ring |
| Disabled | 50 % opacity, no pointer events | 50 % opacity, no clicks |
| Busy | A spinner in place of the icon, `aria-disabled` so the button keeps focus; a `role="status"` line with a spinner and a sentence (`Busy`) | `Button(busy = true)`, `Busy`; the line is a polite live region |
| Error | About one field: its border in danger (`aria-invalid`) and the sentence in a danger `FieldHint` under that field, read out at once. Anything else (no connection, a refusal about the whole form): a `FormAlert` under the form, no field marked. A confirm is a form: refused, it stays open with the `FormAlert` under its text | `TextField(isError = true)` in a `FieldWithError`; `FormAlert` is an assertive live region |
| Selected | Tabs: phosphor underline, `fgPrimary`. Theme toggle: `bgElevated`, `fgPrimary` | The same; a switch that's on: phosphor border and thumb on `accentMuted`. A segmented choice (below) |

**Buttons, which look.** The same rule on the site, the web app and the app:

- **Primary** (phosphor) is a screen's or sheet's one main action, at most one in view: a form's submit (Sign in, Add topic,
  Send), the step that moves a flow on. A screen keeps it in the same place whether its list is empty or not, so nothing moves
  when the first item arrives.
- **Secondary** (outline) is everything else: going somewhere, retry, close, copy beside text, and every empty state's button,
  even when it starts the main action somewhere else ("Add topic" in the inbox opens Topics).
- **Destructive** (danger) only inside the confirm that asks about it; the row or icon that opens the confirm stays plain.
- **Ghost** for an action inside a row or a bar (an icon button, the inbox's Topics).

**Confirms, the rules.** One way to delete, the same for a message, a topic and a device, on the web and in the app:

- **A Delete button asks first**: a confirm (`ConfirmDialog` on both) with a danger top rule, a
  question, what it costs, then Keep it and the destructive verb. **A swipe deletes without asking**: the inbox's row goes at once
  and comes back, with why, if the server refuses. There's no undo anywhere.
- **Only the confirm's own button spins** while it goes, in place of its action's icon (a trash to delete, an X to remove a
  device, a turning arrow for a new URL); Keep it is disabled, and the confirm can't be dismissed (Back, the back
  gesture, a press outside, Escape) until it's done. The button that opened it never spins.
- **The page underneath stays exactly as it was** until it's done; then the confirm and the page close together (beside a list,
  the pane says nothing is open). An item that vanishes while its confirm is open (expired, deleted elsewhere) closes the confirm,
  and the page says it's gone.
- **Refused** (nothing was deleted), the confirm stays open with a `FormAlert` under its text, to try again or keep it.
- **Focus** goes to the row that took the deleted one's place: the next, else the one before, else the list's heading.

**Busy, the rules.** Every action that waits on the server or the keys says so, the same way everywhere:

- **Where.** Every busy button spins *inside* itself, in place of its icon, and stays at full strength: never faded like a
  disabled one, and it keeps its focus (`aria-disabled`, `aria-busy`; the app's `Button(busy = true)`). Its fields are
  disabled meanwhile. Only the slow forms, which derive keys from a password and go through steps (sign in, unlock, sign up,
  recover, pair, delete the account, and Account's notification switches), say what's happening in a `Busy` line *beside* the
  button, in its row, with the words alone (`spinner` off: one spinner, not two). Everything else (Add topic, Save a rename, a
  confirm's Delete, the inbox's notification offers) has no words on screen; they're read out from the button.
- **Size.** A button that can be busy has an icon, so its spinner never changes its size: the spinner swaps in for the icon,
  never in front of the word. The app's `Button` takes `busy` only with an `icon`; the web's `conventions.test.ts` fails on a
  spinner that's only added.
- **How long.** Once shown, a busy state stays at least `MIN_BUSY_MS`, 700 ms (`web/src/lib/app/busy.ts`: wrap the awaited work in
  `atLeast(...)`), and its button stays busy for the same time. Most answers take milliseconds; without it "Saving…" flashes
  past and reads as a glitch. One value for the whole app: no screen sets its own.
- **No silent actions.** A press that waits must show one of the two; disabling the button alone isn't feedback.
- **Done.** When what a press did happens out of sight (a test sent), the button says so for 2 s, a check and its word in place
  of its own ("Sent"), keeping its size (`min-w-28`), and the status line beside it says what happened and where to see it,
  until the next press. While it goes, the button reads "Sending…" with its spinner and the line beside it has the words alone
  (one spinner, not two). A form that sends (a test) clears once it went, so the next one starts fresh. Never an alert, which is
  for what went wrong or what's worth turning on. The app's send sheet and the web's send form do it, and so does Add topic,
  which reads Added (its status line read out, not shown): the new topic joins a list that may be out of view. In the app the
  sheet closes, so the Add topic button it was opened from says it.
- **Exceptions.** A toggle whose own look is the result (the mute bell) shows no spinner and has no minimum: a quick second press
  must not be ignored. Paging ("Load older messages") has no minimum, as it runs itself while you scroll. Opening a page (`Busy`
  while a screen loads) has none either: it's not a press.
- **The app** keeps the same rules: `Button(busy = true)` for the in-button spinner, `Busy` beside the button, and 700 ms
  (`mobile/shared/src/commonMain/kotlin/dev/whsp/ui/common/Busy.kt`: the ViewModel wraps the awaited work in `atLeast { ... }`).

**Alerts, the rules.** One alert, drawn alike on both clients (`Notice.svelte`, and `FormAlert.svelte` under a form; the app's
`FormAlert` with `AlertTone`):

| Part | Value |
|---|---|
| Frame | A 1 px hairline of the tone at 60 %, a fill of it at 10 %; square, like every frame here |
| Inside | 12 either side, 8 above and below (`px-3 py-2`); the icon 8 from the text (`gap-2`) |
| Text | Inter `text-sm` (14/20) in `fgPrimary`: a sentence, never a label |
| Icon | 16, the 1.5 px stroke, in the tone, nudged 2 down to sit on the first line. By tone: a circled `!` for danger and warning, a check for accent. A caller may name what it's about instead: info for a fact (on the web, a vault saved by a newer whsp than its own), a bell or an eye for the notification offers |
| Tones | **Danger**: a refusal, the form's own (`role="alert"`, read out at once). **Warning**: something to watch or fix elsewhere. **Accent** (phosphor): something worth turning on (read out politely). **Muted**: a choice the reader made that changes what they see (the inbox showing a muted topic): the muted look, a dashed `hairline-strong` line, no fill, a bell-off and the text in `fgMuted`, never read out (it follows their own pick). Something done is never an alert: see Done, under Busy |
| Dashed | A passing state (the connection coming back): a dashed line of the tone, no fill, no icon, the text in `fgMuted`. The web's inbox only: the app shows its connection in the status line |
| Action | A button at the end of the line, wrapping under the sentence when there's no room (the sentence's basis is 240): Retry now, Turn on, Unmute, Open topics. On the app, so far the muted note's Unmute and the gone topics' Open topics |

A form's refusal sits under the form, after its button, with the field's border in danger: never a toast, never inside the field.

**Paused.** A topic past its plan's topic cap takes no messages until there's room (docs/PROTOCOL.md §6, Plans). It has the
muted look, drawn in colours and never faded, so it reads as well as any topic: the dashed frame, the badge in grey
(`hairline-strong` on `bgElevated`) with Lucide's circle-pause in place of its lock or webhook, the name in `fgMuted`, and a
`paused` tag after the name (`Tag`, plain). Where the topic itself is open (the web's card, the app's topic page) a warning alert
with the circle-pause says why and what turns it back on, and Send a test message waits; the inbox still shows what it received.
The web's card and the app's row and page say it alike, in the same words.

**Not on the server.** A sealed topic the server lost is registered again without a word; one it won't take back (the account's
topic cap, an id another account holds: docs/PROTOCOL.md §3, Sync) takes nothing until it's deleted.
It looks like a paused one, with Lucide's cloud-off in the badge and a `not on the server` tag, and wins over paused. Its card or
page has a warning alert with the cloud-off saying so, and Send a test message waits. The inbox has a warning alert with the
cloud-off naming them all (one sentence for one topic, another for several, the names joined as the language joins a list) and an
Open topics button (`Button` outline, `sm` on the web; Secondary, Sm on the app).

**Segmented choice.** One of a few values in a row of segments (the app's priority picker): the picked segment is set apart
from the elevated sheet it sits on, sunk to `bgCanvas` in dark and raised to `bgSurface` in light, in a 1 px `hairline-strong`
frame, its name in `fgPrimary` and semibold; the rest `fgMuted` on nothing, split by hairlines in a `hairline-strong` box. Quiet on
purpose, the owner's choice: never phosphor, which is the primary button's and would read as a second Send beside it. What carries
it is the name (`fgPrimary` and semibold against `fgMuted`, so not by colour alone); the fill and frame are quiet (fill 1.15:1 on
the sheet, frame 1.9:1 dark and 2.3:1 light), so it belongs on `bgElevated`, where a picked fill of `bgElevated` itself vanished.
Names are measured at the picked weight, so picking one never reflows the row. A web segmented choice, if one comes, takes the same
look.

## Motion

Nothing moves unless it means something, and nothing moves at all for a reader who asked for less (the web's `motion-safe`, the
app's `rememberReducedMotion()`: Android's "Remove animations", iOS's "Reduce Motion").

- **The cursor** blinks: a block half an em wide and 0.9em tall, 0.1em below the baseline, on for 0.55 s and off for 0.55 s
  (`steps(1)`, 1.1 s). After a heading it sits 4 px from the last word and wraps with it. With less motion it stays on. There's
  one on screen: where two headings show at once (the app's inbox beside a message), it marks the one you're in, and the other
  keeps its place without it. In the app it hides while its screen slides in or out, and blinks again once it
  settles.
- **The live dot** (the inbox's connection status): an 8 px square. Live: a steady phosphor dot with a halo that grows and fades
  every 2 s (`animate-ping`). Connecting or reconnecting: the dot itself pulses in warning (`animate-pulse`), but only once the
  connection has been down for a second (`LIVE_GRACE_MS`, the app's `LIVE_GRACE`); before that, a still `border-strong` dot
  and no words, so a quick (re)connect goes straight to Live, and the web's reconnecting banner waits for the same second. The app
  closes the connection in the background on purpose, so coming back connects rather than reconnects. Failed: a still danger
  dot. With less motion, all of them hold still. The app's (`LiveStatus.kt`) has live and waiting: a refused token locks it.
  Its halo pings once as it goes live, then the dot holds still: an endless animation in the app redraws the whole window every
  frame, where the browser's runs on its own.
- **The spinner** (Lucide `loader-circle`) turns once a second, linearly.
- **Dialogs** fade in and out over 150 ms, scrim and panel together; a sheet slides up from the bottom edge.
- **Screens** in the app move as Android's own activities do: 96 dp sideways over 450 ms (`fast_out_extra_slow_in`), the one on
  top fading in 83 ms; the back gesture scrubs the same motion. Between signed out and signed in, a quick fade.
- **Colour changes** on a card's rule take 300 ms; the inbox badge zooms in. Nothing else is animated.

## Icons

- **Lucide**, the same version on both sides (`@lucide/svelte` 1.88.0), at a **1.5 px stroke** on its 24-unit grid with round
  caps and joins: 1 px at 16 px. The app's are generated from the web's package (`scripts/sync-icons.mjs`), never drawn by hand.
- Sizes: 16 px in default buttons and alerts, 14 px in small buttons, tabs, chips and meta, 12 px in extra-small buttons.
- Colour is the text's (`currentColor`; the app tints with the content colour). An icon beside text is hidden from screen readers;
  an icon alone names its action (`aria-label`, the app's `label`), naming the subject too: "Delete alerts", not "Delete".

## Voice

From the copy the web ships (`web/messages/en-GB.json`, ready for translation like the app's). The app's copy is all in
`mobile/shared/src/commonMain/composeResources/values/strings.xml`, ready for translation; none is in its Kotlin.

- **Plain sentences, in the second person**, saying what happens and where: "Its keys leave your vault on every device." No
  marketing, no exclamation marks, no emoji.
- **A refusal says what happened, then what to do**: "That email and password don’t match an account.", "There’s already an
  account with this email. Sign in instead." Never blame the reader, never a raw error code.
- **Progress is the present continuous with an ellipsis**: "Opening your messages…", "Checking the code with the server…".
- **Buttons are verbs, specific to what they do**: "Delete topic", "Keep it", "Retry now", "Reveal secret key", "Send a test
  message". A destructive question names its subject: "Delete “alerts”?", except a message, whose title may be
  empty or long: "Delete this message?".
- **Sentence case** everywhere; capitals only through the `overline` style. Meta is lower case and joined with a middle dot:
  "added 4 Dec 2026 · muted".
- **Typography:** curly quotes and apostrophes (’ “ ”), a real ellipsis (…), and `whsp` always lower case.
- **Empty states teach**: they say where things come from and give the command to try (`whsp pub alerts "backup finished"`).
- **A command works where the words around it say it does.** `whsp pub <topic name>` needs a CLI signed in to the account;
  a machine holding only a publish key runs `whsp pub --pub <key>`. Name the right one, the same way on the web and in the app.
- **A tag is a status, never a date**: "available", "coming soon", "planned", "paused".
- **Plans are facts, not a pitch.** A limit is the account's ("the most this account can have", "this account's daily limit"),
  never the server's. "Upgrade" and a price appear only on the web, and only where the server sells Pro; the apps never sell, so
  their words never mention upgrading, a price or where to pay. A paused topic says what pauses it and what turns it back on:
  deleting one of the active topics turns on the oldest paused one, and (where Pro is sold) upgrading turns them all back on.

## Components

One look, one component, on both sides with the same name where one exists. The app's are in
`mobile/shared/src/commonMain/kotlin/dev/whsp/ui/components/`, built on compose-unstyled (behaviour and accessibility, no looks),
and shown in both themes by the debug build's catalogue (`dev.whsp.ui.catalogue`), which the screenshot tests pin.

| Component | Web | Compose | Notes |
| --- | --- | --- | --- |
| Logo | `app/Logo.svelte` | `brand/Logo.kt`, `brand/LogoMark.kt` | Master files in `design/logo/`; the app icon is the same mark |
| Cursor | `app/Cursor.svelte` | `brand/CursorBlock.kt`, `brand/CursorInlineContent.kt`, `brand/CursorText.kt` | |
| Button | `ui/button/button.svelte` | `button/Button.kt`, `button/IconButton.kt` (with `ButtonVariant`, `ButtonSize`, `IconButtonSize`) | Primary is the web's `default`, Secondary its `outline` |
| Text field | `ui/input/input.svelte` with `ui/label/label.svelte` | `field/TextField.kt` | State-based (`TextFieldState`) |
| Field with its button | An `Input` and a `Button` in a `flex gap-2` row under the `Label` (`app/RecoveryKeyStep.svelte`) | `field/TextFieldWithButton.kt` | A form of one short answer (the recovery key's last characters): the label over both, the well taking what the button leaves, both 36 tall. A form of several fields keeps its button under them |
| Text area | The send form's `textarea` | `field/TextArea.kt` | The text field's well, at least 80 dp and growing, in the sans face: a test's message |
| Password field | `app/PasswordInput.svelte` | `field/PasswordField.kt` | Foundation's `BasicSecureTextField`: compose-unstyled has none |
| Password strength | The meter and hint in `app/PasswordInput.svelte` (with `strength`) | `field/PasswordStrengthMeter.kt` | Four segments; the rating is `app/password.ts`, ported as `ui/signup/PasswordStrength.kt` |
| Text link | The underlined links of the app's pages (sign-in's "Other ways in") | `text/TextLink.kt` | Primary text over a thin phosphor underline |
| Human check | `app/Turnstile.svelte` | `platform/HumanCheckFrame.kt` | The app shows the server's `/human-check` page in a WebView |
| Tag | `site/Tag.svelte`; the chips in `app/MessageCard.svelte` | `text/Tag.kt` with `TagTone` | One component for the three chip looks |
| Card | `app/Panel.svelte` | `surface/Card.kt` | |
| Message page | None: the web shows messages only in its list (`app/MessageCard.svelte`) | `message/MessageDetail.kt` (with `PriorityLabel`, `MessageLinks`) | A message as a page, not a card: the meta line, the title as the page heading with its cursor in the priority's colour, the body as selectable prose, tags, the link and full-width actions, when it expires, and where it was opened. Delete sits at the end of the back bar; beside the inbox on a wide window the page fills its pane and the bar has no back arrow |
| Message row | `app/MessageCard.svelte`, in the list | `message/MessageRow.kt` | A message in the app's list: the card's frame and rule, the title on one line and the body on two, a phosphor square while unread; tags, links and expiry wait for its page. Selected (its message open beside the list): the elevated surface in a strong frame |
| Message expiry | `app/MessageExpiry.svelte`, at the start of `app/MessageCard.svelte`'s footer, before Delete | `message/MessageExpiry.kt`, on `MessageDetail`, before its footnote | When the relay removes a message, a status: Lucide's hourglass at 14 px in `fg-subtle`, "Expires" and the day, month and time in `caption`, `fg-muted` (the web titles it with the full date). Absent for a message cached before servers said. The CLI's `whsp sub` closes a message's lines with `expires:` and the time |
| Swipe actions | None | `message/SwipeActions.kt` | Towards the start deletes, towards the end marks read; both are accessibility actions too |
| Topic row | The header of `app/TopicCard.svelte` | `topic/TopicRow.kt` | The app lists topics; their keys open on the topic's own screen (A5). Selected (its topic open beside the list): the elevated surface in a strong frame, as the message row's. The badge says how the topic receives messages, a lock (sealed) or Lucide's webhook, a bell-off over either while muted, a circle-pause over all of them while paused (Paused, under States); the added line names the way, "sealed" or "webhook", titled with why it can't change (H4) |
| Device list | The account page's devices panel (L5): `app/DevicesPanel.svelte`, `app/DeviceRow.svelte`, `app/DeviceMeter.svelte` | `device/DeviceRow.kt`, `device/DeviceMeter.kt`, `device/DevicePips.kt`, `device/FreePlaceRow.kt`, `device/SuggestionCard.kt` | `design/devices.html`: a device's glyph (the app, or a browser's globe; phosphor for this one, dashed when idle), name, what it is and when it was added, when it was last active (amber when idle), an ×; the places as the password meter's segments or pips, amber when full, words alone past 20 or with no limit; the suggestion under an amber rule with one wide Replace |
| Plan | `app/PlanPanel.svelte`, on the account page | The plan card in `settings/SettingsScreen.kt` | The account's plan, Free or Pro, when Pro renews or ends, and what it uses of its caps, as facts. The web's also sells Pro (two payment links, a sentence on checkout), waits for Stripe after paying, says how to cancel, and counts paused topics; the app's never sells, names a price or links to a payment. Neither shows on a server that sells nothing while the account is Free: there's no other plan to tell it from |
| Limit list | `LimitList.svelte`: names in `fgMuted` and figures on the right, between dashed rules | `SettingRow`s in the plan card | A plan's limits: what one gives (the landing's plan cards) or what the account uses of them ("3 of 5") |
| Page heading | `app/PageHeading.svelte` | `text/PageHeading.kt` | |
| Notice | `app/Notice.svelte` (`tone` danger, warning, accent or muted, an `icon`, `dashed`, an `action`) | `feedback/FormAlert.kt` with `AlertTone`, an `icon` and an `action` | The inbox's banners: a refused connection, reconnecting, topics the server no longer carries (with Open topics), a muted topic picked (with Unmute). Alerts, the rules (States) |
| Form alert | `app/FormAlert.svelte`, a `Notice` read out at once | `feedback/FormAlert.kt` with `AlertTone` | |
| Empty state | `app/EmptyState.svelte` (a title, a sentence, the command to try) | `feedback/EmptyState.kt` | |
| Footnote | `app/Footnote.svelte` | `text/Footnote.kt` | A glyph and a note over a dashed rule, closing a page or a list (Quiet text): what stays sealed (a lock: a message's page, Topics), the end of the inbox's history (history). The web's vault line under its topics is a status, not a footnote |
| Live status | `app/LiveStatus.svelte` | `feedback/LiveStatus.kt` with `LiveState` | The inbox's live dot |
| Filter select | `app/FilterSelect.svelte` (options in groups, an `icon` before the closed value) | `selection/FilterChip.kt` (`muted`, a `description`) | The app filters with a row of chips that scrolls sideways instead: picked, a chip takes the theme toggle's picked look. A muted topic comes last: on the web under a Muted group with a bell-off before it once picked (a native list can't be dashed), on the app a dashed `hairline-strong` chip with a 13 bell-off |
| Search field | The inbox's `message-search` input | `field/SearchField.kt` | The text field with the search icon at its start, and a hint under it |
| Field hint | `app/FieldHint.svelte` | `field/FieldHint.kt`, `field/FieldWithError.kt` | What a field takes, or, in danger and read out at once, why what's in it won't do (the search field's hint, a topic's name); `field/FieldWithError.kt` sets the danger one under its field |
| List heading | The inbox's `messages-heading` | `text/ListHeading.kt` | Muted capitals spaced wide, a count after it in phosphor; the app's day headings too |
| Or divider | The inbox's "or" line above `CliPanel` (`inbox_cli_or`) | `text/OrDivider.kt` | "or" in `caption` between two hairlines: two ways to do one thing, so the second doesn't read as a step after the first (a topic's command, then Send a test message) |
| Load older | `app/LoadOlder.svelte` | None | The end of a paged list: presses itself when scrolled to, says when the history ends |
| Tabs | `ui/tabs/` | `navigation/Tabs.kt` (with `TabItem`) | |
| Setting row | None | `navigation/SettingRow.kt` | A label, a value or a control at the end, a chevron when it opens something; rows edge to edge in a `Card(padded = false)` |
| Back bar | None | `navigation/BackBar.kt` | A ghost back arrow above a screen opened from another, 12 dp above its heading as the inbox's top bar is; the web has the browser's |
| Toggle | None | `selection/Toggle.kt` | An on/off switch, drawn from the tokens |
| Theme toggle | `app/ThemeToggle.svelte` | `selection/ThemeToggle.kt` | |
| Segmented choice | The send form's `select`s | `selection/SegmentedChoice.kt` | A few options as segments in one box, a field's width, the picked one in the segmented choice's look (States); names never break, all set smaller together when they don't fit; the web keeps its selects |
| Priority picker | The send form's priority `select` | `selection/PriorityPicker.kt` | A segmented choice of the five priorities, min to max |
| Dialog | `ui/alert-dialog/` | `overlay/Dialog.kt`, `overlay/DialogPanelContent.kt` | |
| Confirm | `app/ConfirmDialog.svelte` (on `ui/alert-dialog/`) | `overlay/ConfirmDialog.kt`, `overlay/ConfirmActions.kt` | Confirms, the rules (Buttons) |
| Bottom sheet | None | `overlay/BottomSheet.kt`, `overlay/SheetPanelContent.kt` | The dialog's frame from the bottom edge |
| Busy | `app/Busy.svelte` | `feedback/Busy.kt`, `feedback/Spinner.kt` | |
| Copy button | `app/CopyButton.svelte` | `code/CopyButton.kt` | |
| Share button | None | `code/ShareButton.kt`, through `platform/ShareText.kt` | A key field's or code block's one button (`share = true`) in place of copy, for what's meant to leave the app (a topic's publish key and its `whsp pub` line, the recovery key into a password manager): the system's share sheet, which has Copy too, anchored to the button on an iPad. A phone has no room for both. The web has none: it copies (and saves the recovery key as a file) |
| Key field | `app/KeyField.svelte`, with `app/Masked.svelte` for the hidden rest | `code/KeyField.kt`, `code/RevealButton.kt` | `conceal` keeps the start and masks the rest until an eye button before Copy reveals it: a webhook topic's URL, which anyone holding can post with; its tail stays shown after the dots (a service's `?template=`) |
| Choice cards | `app/ChoiceCards.svelte` | `selection/ChoiceCards.kt` | A fieldset of two or more equal cards, one picked: each a square radio (a phosphor dot when picked), an icon, a label and a sentence; picked, the elevated surface in a strong frame with the icon in phosphor, as a selected row. A hint under them. Side by side and of equal height once the window is 640 wide (the web's `sm`, 640 dp in the app), stacked on a phone. The add form's choice of how a topic receives messages |
| Code block | `site/CodeBlock.svelte` | `code/CodeBlock.kt` | |
| Section | `site/Section.svelte` | None | The landing page's band; no app twin |
| Site frame | `site/SiteHeader.svelte`, `site/SiteFooter.svelte`, `site/NavLink.svelte`, `site/RepoNavLink.svelte`, `site/RepoLink.svelte`, `site/GithubMark.svelte` | None | The website's and the web app's header and footer; the app has its own navigation |
| Website pages | `site/GetStarted.svelte`, `site/SealDemo.svelte`, `site/StoreLinks.svelte`, `site/StoreMark.svelte`, `site/DistroMark.svelte`, `site/LegalPage.svelte`, `site/DocsPage.svelte`, `site/Prose.svelte`, `site/TableScroll.svelte`, `site/PageHead.svelte` | None | The landing, legal pages and docs are the website's (a document's prose and tables are `Prose` and `TableScroll`, on the legal pages and the docs alike); the app's About and Licence link to them |
| Release | `app/ReleasePanel.svelte`, `app/ChangeKindTag.svelte` | `changes/ReleaseCard.kt`, `changes/ChangeList.kt`, `changes/ChangeKindTag.kt` | What's new: a release and its changes, each with its kind's tag (design/changelog.md) |
| What's new pop-up | `app/WhatsNewDialog.svelte` | `WhatsNewSheet` in `ui/changes/` | Once after an update with a notable change: a dialog on the web, a bottom sheet in the app |
| Send form | `app/SendForm.svelte` | `SendTestSheet` in `ui/topic/` | A test message sealed on the device, as `whsp pub` would: inside the web's topic card, a bottom sheet in the app. Priority, then Keep for: the lifetimes from an hour up to the account's longest (its plan's `max_ttl_seconds`), three days picked, or the longest when that's less |
| Button pair | Two `Button`s in a `flex flex-wrap gap-2` row | `layout/ButtonPair.kt` | Buttons sharing a row, each half of it; stacked when a label doesn't fit |
| CLI panel | `app/CliPanel.svelte` | None | Reading the inbox in a terminal, the commands to copy: for a computer, not a phone |
| Language switcher | `app/LanguageSwitcher.svelte` | None | The app follows the phone's language setting |

## Findings for the owner

Where the shipped web disagrees with itself or with this file. Each open one is for W9 (the web side of the inventory); W6 (the
paged inbox) resolved 5, 6, 11 and 12.
The app matches each component's web twin as it is today.

1. **Two focus rings.** Fields, tabs, links and toggles use `ring-1 ring-phosphor` (13 places); buttons use shadcn's `ring-3
   ring-ring/50` and turn their border phosphor (3 places plus the base class); the logo uses `ring-3 ring-ring/50` too. Pick one
   width and alpha.
2. **Two names for the same colours.** `text-fg` (39 uses) and `text-foreground` (9), `border-hairline` (62) and `border-border`,
   `bg-phosphor` (7) and `bg-primary` (2): whsp's names and shadcn's both point at the same tokens. Settle on whsp's.
3. **Unused button variants.** `secondary` and `link` exist in `ui/button` but nothing uses them; `outline` does the secondary
   job (14 uses). The app calls it Secondary.
4. **Three chip looks.** The site's `Tag` (`text-fg-muted`), a message's topic chip (`text-fg`) and a message's tags (`bg-elevated
   text-fg-muted`) share their box but not their colours, and only the first is a component. The app has one `Tag` with tones;
   the web could too.
5. **Alerts copied inline.** Resolved in W6: `Notice` holds the alert's frame and tones (danger, warning, dashed for
   reconnecting); `FormAlert` and the inbox's banners are built on it.
6. **Empty states aren't a component.** Resolved in W6: `EmptyState` (a title, a sentence, the command in a `pre`). Its
   command still scrolls where the site's `CodeBlock` wraps.
7. **Section labels vs field labels.** Capitalised labels use `tracking-widest` (12 places); field labels use `tracking-wide
   font-medium`. Fine as two styles, but neither is a component: `overline` in the app.
8. **Spacing from the breakpoint.** `Panel` is `p-4 sm:p-5` and headings `text-2xl sm:text-3xl`; the app takes the phone's values.
   Decide whether tablets get the larger ones: the app's tablet layouts (docs/MOBILE.md, A9) keep the phone's for now.
9. **The 2 px accent isn't a token on the web.** It's `border-t-2` / `border-l-2` / `border-b-2` / an inset shadow by hand in
   each component. `tokens.json` now has `accentWidth` (`--accent-width`), which nothing on the web reads yet.
10. **No switch.** The web has no on/off control; the app's `Toggle` is new. If the web gets one (notification settings), it
    should match.
11. **The `select` in the inbox filter** Resolved in W6: `FilterSelect`, a native `select` with its own chevron.
12. **The live dot** Resolved in W6: `LiveStatus`, and its twin in the app's inbox (A4).
13. **Weak picked looks.** The theme toggle (both clients) and the app's filter chips still mark the picked one with `bgElevated`
    and `fgPrimary` alone, which barely shows on `bgSurface` or `bgCanvas` in dark. The segmented choice (States) sets the picked
    one apart from its surface and sets its name semibold; they could take the same idea, the web's and the app's together, to
    stay twins.
