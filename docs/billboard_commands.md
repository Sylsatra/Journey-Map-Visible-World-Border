# JourneyMap Billboard & Waypoint Command Reference

> **Note:** Players run these via `/jwbwp ...`. The dedicated-server console (or command blocks routed through the server dispatcher) must use `/jwbwp_server ...`.

---

## Waypoint creation commands

### Create a waypoint at fixed coordinates
```
/jwbwp create_pos WolfHome 128 70 -32 @a
```
Creates waypoint **WolfHome** at the specified coordinates and sends it to all players.

### Create a waypoint with optional icon/color/origin/persistence
```
/jwbwp create_pos WolfHome 128 70 -32 @a "journeymap:ui/img/marker-chevron-32.png" 00ffcc nether true true
```
Order after `<players>` is: `wp_icon`, `wp_color`, `wp_origin`, `wp_persistent`, `wp_announce`. This example uses a custom icon, teal color, origin `nether`, marks it persistent, and announces creation to the recipients.

### Keyword-style variant (name → pos → players)
```
/jwbwp name WolfHome pos 128 70 -32 players @p[tag=staff]
```
Useful if you prefer explicit keywords before each argument group.

### Create a waypoint at entities
```
/jwbwp create_entity Wolf @e[type=minecraft:wolf,limit=5,sort=furthest] @a
```
Creates a waypoint named **Wolf** at up to five farthest wolves and sends it to all players.

### Create an entity waypoint with optional fields
```
/jwbwp create_entity Wolf @e[type=minecraft:wolf,limit=5] @a death ff0000 overworld false true
```
After `<players>` you may append `wp_icon`, `wp_color`, `wp_origin`, `wp_persistent`, `wp_announce`, mirroring the positional variant.

### Delete a waypoint by name (server picks closest match per player)
```
/jwbwp delete_pos WolfHome @a false
```
Deletes the closest matching waypoint named **WolfHome** for each player, without an announcement.

### Delete a specific waypoint position
```
/jwbwp delete_pos WolfHome 128 70 -32 @a true
```
Deletes the waypoint at that exact position and announces the removal.

---

## Billboard commands (world position)

### Spawn a texture billboard at a position
```
/jwbwp billboard texture alertIcon ~ ~ ~ @s "journeymap:ui/img/waypoint-death-icon.png"
```
Places a billboard named **alertIcon** at the caller's location with the specified JourneyMap texture.

### Spawn a texture billboard with TTL
```
/jwbwp billboard texture alertIcon ~ ~ ~ @s "journeymap:ui/img/waypoint-death-icon.png" 30
```
Adds an explicit TTL (seconds) after the texture path so the billboard expires automatically.

### Use a vanilla Minecraft texture
```
/jwbwp billboard texture testTex ~ ~ ~ @s "minecraft:textures/item/compass.png"
```
Places a texture billboard that uses the Minecraft compass texture.

### Scale the billboard 5× with a Minecraft texture
```
/jwbwp billboard texture testTex 5 ~ ~ ~ @s "minecraft:textures/item/compass.png"
```
Same as above, but renders at five times the normal size (scale argument before the position).

### Spawn a text billboard at a position with TTL
```
/jwbwp billboard text testSign ~ ~ ~2 @s ttl 10 Hello World
```
Creates a text billboard named **testSign** two blocks above the caller, visible for 10 seconds and showing “Hello World”.

### Use dynamic placeholders (player name + scoreboard)
```
/jwbwp billboard text scoreBoard01 ~ ~ ~ @p ttl 60 "&aTop scorer: ${name} (${score:points})"
```
Replaces `${name}` with the targeted player’s name and `${score:points}` with their `points` scoreboard value while keeping §-color codes via `&`.

### Reference selectors inside text
```
/jwbwp billboard text teamPeek ~ ~ ~ @p ttl 60 "Nearby: ${e:@e[type=minecraft:zombie,sort=nearest]}"
```
Shows a comma-separated list of the nearest zombies (capped for readability) using the `${e:...}` placeholder plus any vanilla selector syntax.

### Using Color Codes with Dynamic Data
```
/jwbwp billboard text ~ ~ ~ @a "&cHealth: &e${score:Health of @p}"
```
You can use standard Minecraft color codes (`&c`, `&e`, etc.) to format text. This example displays "Health:" in red and the dynamic score value in yellow.

### Remove every billboard whose ID matches a pattern
```
/jwbwp billboard remove_all teamPeek @a
```
Sends the `remove_all` action to every player, deleting all billboard IDs that match the case-insensitive pattern `.*teamPeek.*` on the client.

---

## Billboard commands (existing waypoints)

### Attach a texture billboard to a stored waypoint
```
/jwbwp billboard waypoint Wolf texture @s "journeymap:ui/img/waypoint-death-icon.png"
```
Targets the waypoint named **Wolf** and adds a texture billboard using the JourneyMap death icon for the executing player.

### Attach a texture billboard with scale + TTL
```
/jwbwp billboard waypoint Wolf texture 3 @s "journeymap:ui/img/waypoint-death-icon.png" 45
```
Adds the billboard at 3× scale that expires after 45 seconds.

### Attach a text billboard to a stored waypoint
```
/jwbwp billboard waypoint Wolf text @s ttl 20 Danger Nearby
```
Shows a see-through text billboard for the stored waypoint, expiring after 20 seconds.
