# Windsor design

Windsor uses a graphite dashboard with mint accents. The Home screen puts the vehicle and its current status above battery level and range. Security, cabin, tyres, the 12 V battery, today's driving, and location sit together below those readings. Alerts with a vehicle action stay above the vehicle artwork.

## Screens

| Screen | What it shows |
|---|---|
| Home | Connection, battery, range, and current vehicle status |
| Controls | Lock, climate, and other supported vehicle commands |
| Trips | Route planning and driving history |
| Charging | Charging sessions, cost, and the charge curve |
| Health | Warnings, tyres, and battery health |
| Settings | Preferences, notifications, and account settings |

## Color and type

| Role | Color |
|---|---|
| Background | `#10161D` |
| Raised panel | `#19232D` |
| Selected surface | `#253442` |
| Main text | `#F1F6F8` |
| Secondary text | `#B2C2CE` |
| Interactive mint | `#91E5C5` |
| Live charging | `#B8ED89` |
| Healthy | `#A1E2B4` |
| Caution | `#FFCA82` |
| Urgent | `#FFA3A2` |

Instrument Sans provides headings, readings, and body text. IBM Plex Mono marks units, timestamps, and compact labels. Pair each status color with a readable label or recognizable icon. `Theme.kt` defines the palette and fonts.

## Components

- The bottom navigation uses labels and icons, with a tinted background and heavier label for the selected tab. Settings and command search remain in the top bar.
- Cards use 20 dp corners with a fine border. Tiles use 16 dp corners. Use dividers to separate related rows within a card.
- The Home battery panel moves its two metrics onto separate rows on narrow screens or at larger text sizes. Its segmented gauge shows charge level at a glance, with caution and urgent colors at low levels.
- Header icon buttons and switches have 48 dp touch targets. Switches show position, color, and a progress indicator while a command is pending.
- The vehicle image uses the MG artwork when available and the included Celadon Blue Windsor illustration as a fallback. The Home artwork and battery gauge honor the system's reduced-motion setting.
