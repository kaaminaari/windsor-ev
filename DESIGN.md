# Windsor design rules

"Paper and ink" (16 Nov 2026, from the redesign of 11 Nov). The app reads like a well-printed owner's
manual: warm paper, black ink, printed rules instead of boxes. No reference catalogue was available
(Mobbin needs a paid plan), so the structure follows what the leading EV apps share: one glanceable
home, controls as real switches, labelled navigation.

Tokens live in `app/src/main/java/com/anandu/windsor/ui/Theme.kt` (`Palette`, `Fonts`). Earlier looks
are kept in `_backup/` (AMOLED, instrument, Apple-style).

## Screens

Each screen answers one question.

| Tab | Question | Primary action |
|---|---|---|
| Home | Is my car OK right now? | Pull down to refresh; tap a tile to go deeper |
| Controls | Do something to the car | Slide to lock/unlock; switches for things that stay on |
| Trips | Where am I going, where have I been? | Plan a trip (Plan / History switch at the top) |
| Charging | What is charging costing me? | Tap a session to set its price |
| Health | Is anything wearing out or wrong? | Read the warnings at the top |
| Settings (gear) | Set it up once | — |

## Colors

| Role | Token | Value | Use |
|---|---|---|---|
| Page | `Palette.background` | #EDEAE3 | Warm paper behind everything |
| Raised paper | `Palette.surface` | #F7F5F0 | Tiles, sheets, fields |
| Pressed paper | `Palette.surfaceHigh` | #E2DED5 | Tracks, inputs, the off switch |
| Hairline | `Palette.hairline` | #D3CEC3 | Rules between rows |
| Outline | `Palette.outline` | #B9B3A6 | Borders on raised paper |
| Ink | `Palette.text` | #161513 | Text and anything selected |
| Ink, muted | `Palette.muted` | #6B675F | Secondary text, the off switch edge and knob |
| Ink, faint | `Palette.faint` | #9C978C | Footnotes, disabled |
| Signal orange | `Palette.lime` | #E2531A | Only things that are live: charging, cooling, the switch lamp, the tab lamp |
| Green | `Palette.green` | #1F7A47 | Good status, money saved |
| Amber | `Palette.amber` | #A86400 | Worth watching |
| Red | `Palette.red` | #C2321D | Act now |
| Blue | `Palette.blue` | #2B5BC4 | Public charging tag |

Status colours always come with words or an icon, never colour alone.

## Typography

| Role | Face | Use |
|---|---|---|
| Display | Instrument Serif (`Fonts.display`) | Page titles, section titles, big figures |
| Body | Instrument Sans (`Fonts.body`) | All reading text |
| Label | IBM Plex Mono (`Fonts.mono`), small caps | Labels, units, times, tags |

Line height follows text size. Sizes are in sp so they follow the phone's text-size setting.

## Layout

- A section is a black rule plus a mono caption, never a box.
- Only small tiles (home facts, command buttons, stat tiles) sit on raised paper. Lists are split by hairlines.
- Shapes: tiles 6, sheets 10–14, buttons 8, tags 3. Nothing is a pill.
- Touch targets are at least 48 dp, even when the drawn control is smaller.

## Components

- **Navigation:** a solid black strip at the foot. Every tab is an outline icon over a mono caption; the selected
  one is white with a small orange lamp above it. Settings is the gear, top right.
- **Switch (`WToggle`):** a squared track. On: black track, paper knob, orange lamp. Off: pressed-paper track with
  a muted ink edge and a muted ink knob, so it reads clearly on paper.
- **Commands:** one-off commands are tiles. Lock/unlock is a black slide strip with a paper key. Risky commands
  confirm in a sheet with a serif title and a black button.
- **Status banner (`WarningRow`):** a tinted row with a full hairline border in the status colour and a leading
  icon. No stripe down one side.
- **Battery scale:** 50 printed ticks, inked to the level, numbered 0–100. Ink normally, orange while charging,
  amber under 40 %, red under 20 %.
- **Charts:** ink lines on paper with faint gridlines labelled at the top and middle of the scale, and an ink baseline.
- **Icons:** Material Outlined everywhere; custom ones in `app/src/main/java/com/anandu/windsor/ui/Icons.kt`
  (`WIcons`) are drawn in the same outline style.

## Motion

Springs for things the finger moves; 200–400 ms ease-out for content; all skipped when animations are off.

## Don't

Glows, gradients, glass cards, pill chips, coloured icon squares, all-caps sans labels, a coloured stripe down one
side of a box, the same number twice on one screen, and one screen saying "all fine" while another warns.
