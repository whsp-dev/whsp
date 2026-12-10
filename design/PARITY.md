# Keeping the web and the app alike

whsp has two clients a person uses: the web app (`web/`) and the phone app (`mobile/`). They are one product. Someone who uses
both should never be able to tell which one a sentence, a size or a behaviour came from. This file says how that stays true.

## The rule

**A change a person sees or touches lands on both clients in the same commit.** That covers words, looks, sizes, icons, what
shows when, what refreshes when, and what's disabled or hidden. If the other side can't have it yet (the screen doesn't exist
there), the same commit adds a `PLAN.md` item naming the gap. Two clients never drift apart silently.

A difference is allowed only when it's written down under Deliberate differences below, with the reason.

## What checks it

Two tests fail when a component or screen has no entry: `web/src/lib/twins.test.ts` (in `npm run check`) for the web's, and
`TwinsTest` (in the app's unit tests) for the app's. Each also fails on an entry naming a file that's gone. An entry says what
the other side has, or "None" and why. They can't tell whether two twins look alike: that's still the steps below.

## Where the truth lives

- `design/tokens.json`: every colour, size and font, written into both clients by `scripts/sync-tokens.mjs`. Never edit the output.
- `design/LANGUAGE.md`: the looks, the words (Voice), the states, and the Components table that pairs each web component with its
  app twin.
- This file: which screen is which on each side, and the differences we keep on purpose.

## Before committing a change a person sees

1. **Find its twin.** Look up the component in LANGUAGE.md's Components table and the screen in the Screens table below.
2. **Change both sides.** The copy says the same sentence in `web/messages/en-GB.json` and the app's `values/strings.xml`, and in
   every locale of both.
3. **Measure both.** On the web, measure computed sizes in the browser. In the app, check the Roborazzi screenshots. Compare
   them side by side, in light and dark, at full resolution. Things next to each other in a row are the same height.
4. **Write down anything new.** A new look, state or component gets its LANGUAGE.md entry in the same commit. A new screen gets
   its row below.
5. **Record or fix any difference.** A difference you keep goes under Deliberate differences with why. Any other difference is
   a bug: fix it.
6. **Review asks one question:** where is the other side of this change?

## Screens

| Web (`web/src/routes/app/`) | App (`mobile/shared/.../ui/`) | Notes |
| --- | --- | --- |
| `+page.svelte` (inbox) | `inbox/`, `message/` | The app also opens a message as its own page |
| `topics/` | `topics/`, `topic/` | The web shows a card per topic; the app shows a list of rows, each opening a topic page |
| `account/` | `settings/`, `devices/`, `account/` | The web's one account page is the app's Settings, Devices and Delete account |
| `sign-in/`, `sign-up/`, `recover/` | `signin/`, `signup/`, `recovery/` | |
| `changes/` | `changes/` | What's new, from `changelog/` |
| `pair/` | None | Approving a CLI sign-in happens in a browser |
| `admin/` | None | For the server's admin only |
| The site's legal pages | `about/`, `licence/` | |
| None | `update/` | Asks for a newer app when the server needs one |

## Known gaps

Differences to fix, each a `PLAN.md` item until it's gone (U6 for the one below).

- **A test message's lifetime.** The web's send form offers how long to keep it, up to the server's longest; the app's send sheet
  always uses the server's default.

## Deliberate differences

- **Only the web sells Pro.** The apps never name a price, say "Upgrade" or link to a payment, as the app stores require. A
  paused topic's message in the app says how deleting a topic helps, never how paying does. The app's warning before deleting an
  account with Pro renewing doesn't name Stripe or link to it.
- **A plan that can't be read.** The web's account page shows an alert with Try again. The app's Settings leaves the plan card
  out, as it does with its other rows that couldn't be read.
- **Paused topics in the plan.** The web's plan panel counts paused topics. The app shows them on its Topics screen instead.
- **What only one side has**, because the platform differs: the app's swipe actions, share button and message page; the web's
  Load older button and admin page. LANGUAGE.md's Components table marks each one "None" on the side without it.
