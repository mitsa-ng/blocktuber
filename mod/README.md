# BlockTuber HUD

A client-side Fabric mod that draws your player model in the bottom-right corner of the HUD, the same figure the inventory screen shows (pose, held items, armour), facing you. By default it uses your own skin. You can point it at a custom skin PNG that is used for the HUD figure only; the player in the world keeps the account skin. Optionally the figure follows your pose live from the BlockTuber desktop app (see Tracking).

## Requirements

- Minecraft Java Edition 26.3
- Fabric Loader 0.20.1 or newer
- Fabric API 0.170.0+26.3 or newer for 26.3

## Install

Drop `blocktuberhud-0.1.0.jar` into the `mods/` folder.

## Config

## Settings screen

Run `/blocktuberhud`, or bind the key "Open BlockTuber HUD settings" (Controls, category "BlockTuber HUD"; unbound by default). The screen has Show figure, Size, Margin, Skin file (empty uses the account skin; if the file is rejected the reason shows in red under the box), Arms (Auto, Classic, Slim) and BlockTuber tracking. The HUD figure previews every change live. Done saves `config/blocktuberhud.json`; Cancel and Escape restore what you had before. English and Traditional Chinese are included.

## Config

`config/blocktuberhud.json` is created on first run (the settings screen writes it too):

```json
{ "enabled": true, "skinFile": "", "slim": null, "size": 40, "margin": 8, "tracking": true, "trackingUrl": "ws://127.0.0.1:8765/relay" }
```

- `enabled`: `false` hides the figure.
- `skinFile`: empty uses the account skin. Otherwise a path to a PNG, absolute or relative to the `config/` folder. It must be a regular file of at most 1 MiB, a PNG, exactly 64x64. If it is rejected, a warning is logged and the account skin is used.
- `slim`: `null` auto-detects for a custom file (pixel (54,20) fully transparent means slim) and uses the account's own model for the account skin. `true` or `false` forces the arm width.
- `size`: figure scale, 8 to 160 (the inventory figure uses 30).
- `margin`: gap to the screen edges in GUI pixels, 0 to 64.
- `tracking`: `false` never opens a connection. See Tracking.
- `trackingUrl`: the BlockTuber relay. Only `ws://` with host `127.0.0.1`, `localhost` or `[::1]` is accepted (any path, port optional); anything else logs a warning and tracking stays off.

Out-of-range numbers are clamped. A malformed file is ignored with a warning and never overwritten.

Run `/blocktuberhud reload` in game to re-read the config and the skin file (and restart the tracking connection). It prints which skin is active, or why the file was rejected.

The figure is hidden with F1, while the F3 debug overlay is showing, and when `enabled` is false.

## Tracking

With `tracking` on (the default), the mod keeps a WebSocket open to the local BlockTuber relay (`ws://127.0.0.1:8765/relay`, the port the desktop app prints) from a background thread, retrying every 5 seconds while the app is not running; connect and disconnect are logged once each. It connects to this machine only: the URL must be a loopback address and nothing else is ever contacted. Turn it off with the "BlockTuber tracking" button in the settings screen or `"tracking": false`; this closes the socket.

While rig messages from BlockTuber keep arriving (the last one less than 1 second old), the HUD figure, and only the HUD figure, copies them. Otherwise it shows the normal in-game pose as before.

Animated: head yaw, pitch and roll; both arms (forward/back and sideways); both legs; blinking of each eye and the mouth, painted into a private copy of the skin of the HUD figure (custom skin or account skin) using the face pixels BlockTuber sends, default eyes and mouth if none. Not animated: body yaw and roll (the torso, arms and head are separate parts in Minecraft's model, so tilting the body would need a hand-written pivot), nametag, camera, cape, and the skin BlockTuber sends (ignored). Messages are size limited and validated; malformed ones are dropped.

## Build

Needs JDK 25.

```
./gradlew build
```

The jar is `build/libs/blocktuberhud-0.1.0.jar`. `./gradlew test` runs the unit tests for the config, skin-file, URL, message-parsing and face-patch logic. `./gradlew runClientGameTest` takes the verification screenshots (not part of the jar).

## Limits

- Legacy 64x32 skins are not supported (rejected like any non 64x64 file).
- Capes and elytra are not drawn for a custom skin.
- Client only; other players cannot see your custom skin.

Not affiliated with or endorsed by Mojang or Microsoft.
