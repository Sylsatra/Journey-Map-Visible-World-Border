# JourneyMap Border Overlay Options

Use these steps inside JourneyMap to change the add-on settings:

1. Open the JourneyMap menu (press `J` by default).
2. Click **Options** → **Mods** → **JMV World Border**.
3. Every setting listed below lives in that panel. Changes apply immediately.

## Overlay Basics
- **Enabled** – Turn the entire border overlay on or off. If you ever want vanilla behaviour back, toggle this off.

## Shaded Areas
- **Shade outside current border** – Shows a translucent **red** cap that marks the area already outside the live border.
  - **Outside border opacity** – Slider (0–1). Higher value = darker red.
- **Shade outside final border** – Shows a **gray** fill that represents where the border will end up after it shrinks.
  - **Final border opacity** – Controls how strong the gray shading appears.

## Border Lines
- **Current border line** (toggle + opacity + width) – Draws a bright red outline exactly where the border stands right now.
- **Final border line** (toggle + opacity + width) – Draws a gray outline for the final contraction size.
  - Width values are in map pixels. Use higher numbers if you play zoomed-out.

## Direction Line to Safety
These settings control the animated guide line that tells you which way to run.
- **Direction line enabled** – Master switch for the guide line.
- **Direction line mode** – Choose **Edge** (points to the closest border wall) or **Center** (points straight to world spawn / border center).
- **Direction line width (blocks)** – How thick the ribbon looks on the map (1–32).
- **Direction line color (#RRGGBB)** – Type any hex color such as `#00FF00` for neon green or `#FF8800` for orange.
- **Direction line opacity** – Final “glow” strength for both the static ribbon and the moving pulses.

## Click-to-Place Shared Markers
These options control the middle-click marker feature on the fullscreen map.
- **Fullscreen click-to-place waypoint** – Enables the tool. Middle-click anywhere on the big map while it is open.
- **Click-to-place audience** – `All` shares with everyone in your dimension, `Team` limits it to teammates.
- **Click-to-place color (RGB)** – Integer color picker for icon tint. Use the UI arrows or type a decimal value (e.g., `65280` for green).
- **Expires after (seconds)** – Base lifetime when you middle-click normally. Defaults: normal `120s`, Shift+click `30s`, Ctrl+click `300s`.
  - Set any of these to `0` if you want a marker that does not expire automatically.

Tip: All color fields accept copy/paste. For the hex text box you can type values like `#FF0000`. For the slider-style boxes you can type numbers such as `16711680` (also red).
