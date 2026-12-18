# Embersmith — design brief

The screen design follows **unslop** by Damir Sokolovsky ([@heydamir](https://x.com/heydamir)),
CC BY 4.0. This file is the direction and the tokens the code implements.

Embersmith is greenfield, so there is no slop to remove. The passes were run forward: spacing,
color, icons, copy, type, layout, details, visuals, motion.

---

## Direction

- **Product.** A phone workspace where a coding agent writes and changes Android apps, using
  model keys you already own.
- **Character.** Exact, workmanlike, a little warm.
- **World.** A night workshop: anodized graphite metal, bench light, an ember at rest.
- **Moments.** The code block inside a reply, and the provider rail under the title.
- **Signature.** A block caret in ember, at the end of streaming text and in the composer.

Nothing glows. There are no gradients, no purple, no sparkles. The chrome is graphite; the
ember accent appears three or four times per screen at most.

---

## Color

One warm graphite ramp, dark and light. Surfaces never read as a color.

| Role | Dark | Light |
| --- | --- | --- |
| Deepest (code surface) | `#12110F` | `#ECE6DB` |
| Page background | `#161513` | `#F7F4EE` |
| Card / composer | `#1C1A18` | `#FDFBF7` |
| Raised (user bubble, field) | `#262421` | `#EFE9DF` |
| Primary text | `#EFE9DE` | `#1F1B16` |
| Secondary text | `#AAA398` | `#5E554A` |
| Muted text and meta | `#8A847A` | `#7B7266` |
| Hairline | primary at 8% | primary at 10% |
| Accent (ember) | `#E8A33D` | `#E8A33D` |
| Accent ink on light surfaces | `#E8A33D` | `#8F530A` |
| Text on accent | `#1A1712` | `#1A1712` |
| Positive | `#4CC38A` | `#16A34A` |
| Negative | `#E5484D` | `#DC2626` |
| Syntax keyword | `#E8A33D` | `#8F530A` |
| Syntax string | `#9DC98A` | `#2F7D4F` |
| Syntax comment | `#7F796F` | `#8A8277` |
| Syntax number | `#8FB4E8` | `#2F5FA8` |
| Syntax annotation | `#D3A4D9` | `#8B4E9E` |

- Ember carries dark text (`#1A1712`) at roughly 8:1, so a filled button never needs white.
- Accent as text uses `accentInk`: ember on dark, `#8F530A` on light, both above 4.5:1.
- Depth is surface steps plus a hairline. No shadows except the bottom sheet's scrim.

---

## Type

One interface family and one partner:

- **Inter** 400/500/600 — titles, body, labels.
- **JetBrains Mono** 400/500 — model ids, code, metadata, version.

| Role | Size / line | Weight |
| --- | --- | --- |
| Screen title | 18 / 24 | 500 |
| Body (chat, rows) | 15 / 23 | 400 |
| Row secondary | 14 / 20 | 400 |
| Section label, meta | 12 / 16 mono | 400 |
| Code | 13 / 20 mono | 400 |
| Button | 14 / 20 | 500 |

Sentence case everywhere. No uppercase tracked labels, no italic, no negative tracking under
16sp. Numbers and ids use tabular figures.

---

## Spacing and shape

- 4px grid: 2, 4, 8, 12, 16, 20, 24, 32, 40, 48.
- Page padding 20; section gap 24; rows 64 tall; nav/top bar 56; controls 36–44.
- Radii: 6 keycap, 10 control, 12 card, 16 composer/panel, 20 sheet.
- Nested: a 12 radius card with 12 padding holds 4-radius children at most.

---

## Components

- **Top bar.** Menu icon, title, then a tappable mono rail with a 6px status dot: green when
  a model is live, muted when none, plus a small chevron opening the model switcher. New
  session and settings icons 18, secondary tint.
- **User turn.** Raised card, 12 radius, 16/12 padding, max width 320, right aligned. The
  last ask gets a quiet "Edit" text action beneath it.
- **Assistant turn.** No bubble. Mono metadata line (model, time, optional token counts),
  then text at 15/23 on the page. Copy and Regenerate text actions sit below completed
  replies; failed replies get a negative dot, error line, action hint, Retry (with cooldown
  countdown), Switch model and optional "Use <fallback model>".
- **Markdown prose.** Headings at 1.25em/1.08em semibold, ember list markers, muted quote
  bar, mono inline code on raised surface, underlined ember links, hairline rule glyph.
- **Code block.** Deepest surface, hairline, 12 radius. Header with the language in mono 11
  and a copy icon; the code scrolls horizontally at 13/20 with syntax tokens from the table
  above.
- **Diff card.** Surface card, 12 radius, hairline; file path in mono, status and `+N −M`
  meta, "Approve all". Each hunk is a 10-radius bordered block with a raised header row,
  Approve/Reject text toggles (positive/negative border when chosen) and mono diff lines
  tinted at 8–14% alpha. Footer shows Apply (ember ink) or "Applied" plus Undo; errors show
  in a dismissible banner above the composer.
- **Caret.** 2×16 block in ember, blinks only while text is arriving.
- **Composer.** Surface panel, hairline, 16 radius. 36 folder button on the left (ember ink
  when a workspace is open), one field, one 36 button. Send is ember with dark arrow; while
  streaming it becomes Stop on a raised surface. Attached files appear as raised keycap
  chips with a small close icon above the field.
- **Session drawer.** 316 wide background sheet, 20 end radius. Title "Sessions", new-session
  icon, raised search field, then rows with title, message count/time meta, one-line preview
  and an overflow menu (Rename, Export as Markdown, Delete). Active row is raised with an
  ember dot.
- **Model switcher sheet.** Surface sheet with drag handle. Provider sections show label,
  quota note, refresh icon (spinner while refreshing) or "No key", followed by radio rows
  with mono model names and an ember-tinted "Active" keycap. Unconfigured providers are muted
  and non-selectable. Model errors show a negative-tinted banner with Dismiss.
- **Workspace sheet.** A small file manager, not a system picker passthrough. Top: current
  folder name and path meta, a "Device folder" picker and an "Embersmith storage" option. While
  open: parent, new-folder, refresh and close icons, a raised search field, a scrollable
  listing (folders navigate on tap; files carry a 32px checkbox and an ember "Needs vision"
  note when the active model cannot see images), and a "Build command" row with Copy.
  Folder creation is an inline field; empty folders show one quiet line.
- **Tool run row.** A hairline card under the assistant turn: tool name in mono, a status
  dot (ember running, positive done, negative failed), one-line detail, and an expandable
  result. The raw `ember_tool` JSON never appears in the reply.
- **Agent sheet.** Settings → EmberAgents. Name field, mission field (multi-line), model row
  opening the grouped switcher, preset chips for Coder / Debugger / Designer, Save and
  Delete. Rows in Settings show name, model and mission preview.
- **Vision attachments.** Image chips reuse the file chips but gain a small "image" label;
  a non-vision model shows one actionable line instead of attaching silently.
- **Dialogs.** Rename uses an AlertDialog on surface with a raised input box; Delete uses the
  same shape with negative confirm text.
- **Settings rows.** 64 tall, hairline divider inset 20, trailing text instead of a chevron
  where the state is the information ("Connected", "Add key").
- **Bottom sheet.** Surface, 20 top radius, drag handle 32×4 in the hairline color, fields
  on raised surfaces with an ember focus ring.

Icons: Material Symbols Outlined (the Android line set), one size 18, one tint role. No emoji
anywhere, including the launcher.

---

## Copy

- Titles name the context: "New session", "Settings", "Providers".
- Short labels: "Add key", "Save key", "Retry", "Describe a change".
- Errors say what happened in one line, then one quiet hint naming the action (update the
  key, wait out the countdown, switch model, start a new session). No raw JSON, no stack
  traces, no provider prose.
- No exclamation marks, no "seamless", no "supercharge", no fake counts.
- Placeholder text is an instruction, not a question: "Describe a change".

---

## Motion

One curve, `cubic-bezier(0.22, 1, 0.36, 1)` (Compose: `FastOutSlowInEasing` for the same
feel), 120–180 ms for feedback, 300 ms for sheets.

- Keep: caret blink while streaming, sheet slide, press states.
- Never: looping glows, pulsing badges, bouncy springs, cards that scale on press.

---

## Launcher

The 0.3.1 icon is the "First Cut" mark: one compact isometric ingot in three warm-graphite
planes with an ember caret slot chiselled through its top face and a single graphite chip
lifting off the cut, on flat `#161511`. It drops the old anvil silhouette, which was too
close to the previous icon at 48 dp. Cut to a transparent adaptive foreground held inside
the 66 dp safe circle. Source, prompt and build script: `artwork/embersmith-logo.md` and
`artwork/make-icons.py`.
