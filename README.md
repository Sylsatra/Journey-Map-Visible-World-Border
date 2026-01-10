# JourneyMap Visible World Border

JourneyMap Visible World Border (JMVWB) is a Minecraft 1.20.1 Forge mod that extends JourneyMap with automation-friendly commands for creating, sharing, and annotating waypoints. It also adds billboard overlays (text or textures) that stay visible through walls, making it easier for staff teams and event hosts to guide players.

## Features

- **World border overlay**
  - Draws current vs. final JourneyMap border rings, optional shaded regions for outside-the-border areas, and an animated “run-to-safety” direction ribbon.
  - Integrates with JourneyMap’s fullscreen map so shared waypoints and border visuals stay in sync while the world border shrinks or expands.
  - Highly configurable via JourneyMap → Options → Mods → **JMV World Border** (see [configuration guide](docs/configuration.md)).
- **Waypoint automation**
  - `/jwbwp create_pos` creates fixed-position waypoints with optional icon, color, origin, persistence, and announcement flags.
  - `/jwbwp create_entity` snapshots entities (e.g., wolves) into waypoints and broadcasts them to selected players.
  - `/jwbwp delete_pos` removes waypoints either by exact coordinates or, when no coordinates are provided, **all** matching names/origins per recipient.
- **Billboard overlays**
  - `/jwbwp billboard texture` and `/jwbwp billboard text` spawn free-floating billboards at any coordinates with optional TTLs and up to 5× scale adjustment.
  - `/jwbwp billboard waypoint ...` attaches billboards to previously created waypoints.
  - Text billboards support regex-powered templating: color codes via `&`, `${name}` / `${uuid}`, scoreboard lookups `${score:objective}`, and selector dumps `${e:@e[...]}`.
  - Supports both `journeymap:`, vanilla `minecraft:` texture paths and any other mod, but the texture should be smaller than 256x256.
  - Rendered with see-through depth settings so the billboard remains visible through walls (including shader/culling setups).
  - Deletion tools include `/jwbwp billboard remove` for single IDs and `/jwbwp billboard remove_all <pattern>` to nuke every matching ID via regex.
- **Safe command aliases**
  - Players issue commands with `/jwbwp ...` to avoid JourneyMap’s `/jm` interception.
  - Dedicated-server console (and server-side command blocks) should use `/jwbwp_server ...`.
- **JourneyMap integration**
  - Waypoint packets use JourneyMap’s JSON schema so client HUD/minimap refresh automatically.
  - Billboard packets rate-limit per-player to avoid spamming or packet drops.

> For a detailed list of command combinations, see [`docs/billboard_commands.md`](docs/billboard_commands.md).

## Requirements

- Minecraft **1.20.1**
- Forge **47.4.0** to **47.4.10** (higher version not tested)
- JourneyMap 1.20.1 (both client and server need the same version for shared waypoints)
- Java 17+ for running; Java 21+ to build (per Gradle toolchain)

## Building the mod

1. Install JDK 17 or newer and ensure `JAVA_HOME` is set.
2. Clone or extract this repository.
3. From the project root run one of the following depending on IDE:
   - IntelliJ IDEA
     ```sh
     ./gradlew genIntellijRuns
     ```
   - Eclipse
     ```sh
     ./gradlew genEclipseRuns
     ```
4. Import the project via *File → Open* (IntelliJ) or *Import → Existing Gradle Project* (Eclipse).
5. To build the distributable JAR:
   ```sh
   ./gradlew build
   ```
   The mod JAR will be produced under `build/libs/`.

Useful Gradle tips:
- `./gradlew --refresh-dependencies` if your IDE reports missing libraries.
- `./gradlew clean` to reset generated files before re-importing the project.

## Installation

1. Copy the built JAR into the `mods/` folder on both the client and server.
2. Install the matching JourneyMap version everywhere (the server component enables shared waypoints/billboards).
3. Start Minecraft/Forge as usual.

## World border overlay

Open JourneyMap (`J`), then **Options → Mods → JMV World Border** to access these controls (see [configuration.md](docs/configuration.md) for screenshots and details):

- **Overlay basics** – Toggle the entire overlay on/off.
- **Shaded areas** – Show translucent red tint outside the current border, and gray tint outside the future/final border with independent opacity sliders.
- **Border lines** – Separate style/width/opacity controls for current vs. final border outlines.
- **Direction line to safety** – Animated ribbon that points to the nearest safe edge or to the center, with customizable width, color (#RRGGBB), and opacity.
- **Click-to-place shared markers** – Middle-click on the fullscreen map to drop expiring waypoints with per-click TTLs, audience selection (all players vs. team), and RGB color options.

## Command quick reference

| Action | Example | Notes |
| --- | --- | --- |
| Create waypoint at position | `/jwbwp create_pos WolfHome 128 70 -32 @a` | Optional: `"icon" color origin persistent announce` arguments appended after the player selector. |
| Snapshot entities into waypoints | `/jwbwp create_entity Wolf @e[type=minecraft:wolf,limit=5] @a` | Same optional fields as `create_pos` after `<players>`. |
| Delete waypoint | `/jwbwp delete_pos WolfHome @a false` | Without coordinates it deletes **all** matching names for each player; add coordinates to target a single waypoint. |
| Billboard text | `/jwbwp billboard text testSign ~ ~ ~2 @s ttl 10 Hello World` | `ttl` literal sets lifespan; inline `(ttl N)` suffix also works. |
| Billboard text (template) | `/jwbwp billboard text scoreBoard01 ~ ~ ~ @p ttl 60 "&aTop scorer: ${name} (${score:points})"` | Demonstrates `${name}` + scoreboard substitution with classic `&` color codes. |
| Billboard texture | `/jwbwp billboard texture icon 5 ~ ~ ~ @s "minecraft:textures/item/compass.png" 30` | Scale (5×) comes before position, TTL seconds after the texture path. |
| Billboard texture | `/jwbwp billboard texture icon 5 ~ ~ ~ @s "minecraft:textures/item/compass.png" 30` | Scale (5×) comes before position, TTL seconds after the texture path. |
| Waypoint billboard | `/jwbwp billboard waypoint Wolf texture @s "journeymap:ui/img/waypoint-death-icon.png"` | Uses stored waypoint position/color metadata. |
| Remove matching billboards | `/jwbwp billboard remove_all Wolf @a` | Broadcasts a regex (here `.*Wolf.*`) so every client removes IDs containing “Wolf”. |

Refer to the [billboard command guide](docs/billboard_commands.md) for more curated examples, including vanilla texture usage and combination flows.

## Troubleshooting

- **Commands rejected by client**: Always use `/jwbwp` instead of `/jm*` so JourneyMap doesn’t intercept the packet. From the server console use `/jwbwp_server`.
- **Waypoints not appearing**: Ensure the server sends packets to players that actually have JourneyMap installed. Check server logs for `[jmvwp]` entries to confirm command execution.
- **Billboards hidden behind walls**: The render handler mirrors JourneyMap’s see-through overlay, but shader packs may need a full reload (`F3 + T`). Verify that `BillboardManager.enabled` is true in client logs.
- **Textures missing**: Confirm the resource location exists. For vanilla animated items (compass/clock) the mod automatically maps to their frame textures (`compass_00.png`).

## Contributing

Pull requests are welcome. Please keep command UX and JourneyMap integration consistent with the existing patterns (e.g., safe prefixes, JSON payloads). For major changes, open an issue or start a discussion describing the intended workflow.
