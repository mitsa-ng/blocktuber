# BlockTuber HUD

A client-side Fabric mod that draws your player model on the HUD (bottom-right by default, anywhere you drag it), the same figure the inventory screen shows (pose, held items, armour), facing you. By default it uses your own skin. You can point it at a custom skin PNG that is used for the HUD figure only; the player in the world keeps the account skin. Optionally the figure follows your head, eyes and mouth from your webcam (see Camera), or your pose live from the BlockTuber desktop app (see Tracking).

## Requirements

- Minecraft Java Edition 26.3
- Fabric Loader 0.20.1 or newer
- Fabric API 0.170.0+26.3 or newer for 26.3

## Install

Drop `blocktuberhud-0.1.0.jar` into the `mods/` folder.

## Config

## Settings screen

Run `/blocktuberhud`, or press H (the key "Open BlockTuber HUD settings" under Controls, category "BlockTuber HUD"). The screen has Show figure, Arm width (Auto, Classic, Slim), Size, Margin, Facing, Edit position, Skin file (empty uses the account skin; if the file is rejected the reason shows in red under the box), Source, Calibrate, and a switch for each tracked part: Head, Eyes, Mouth, Arms (a part switched off stays at rest). A camera problem shows on the same red line.

Source says where the figure's movement comes from:

- Off: the figure copies your in-game pose.
- Camera: the mod tracks your webcam itself (see Camera). Nothing else needs to run.
- App: the BlockTuber desktop app tracks the webcam and sends the result (see Tracking). Use it for what only the app has: its poses (keys 1 to 9), the microphone driving the mouth, and the face pixels you picked there.

Calibrate (also `/blocktuberhud calibrate`, or the "Calibrate BlockTuber head" key, unbound by default under Controls) makes the head pose of the next tracked frame count as straight ahead. Switching to Camera calibrates on the first face by itself. Cancel in the settings screen also undoes a calibration made there. With Source Off there is nothing to calibrate, so the button is greyed out.

Edit position opens the game view with the figure outlined: drag it with the left mouse button to move it (partly past an edge too, for a half-body view), scroll to make it bigger or smaller, and drag with the right button to turn it. Done goes back to the settings screen (whose Done saves), Cancel or Escape goes back without the changes. The HUD figure previews every change live. Done saves `config/blocktuberhud.json`; Cancel and Escape restore what you had before. English and Traditional Chinese are included.

## Config

`config/blocktuberhud.json` is created on first run (the settings screen writes it too):

```json
{ "enabled": true, "skinFile": "", "slim": null, "size": 40, "margin": 8, "facing": 0, "x": 1.0, "y": 1.0, "trackingUrl": "ws://127.0.0.1:8765/relay", "source": "app", "head": true, "eyes": true, "mouth": true, "arms": true }
```

- `enabled`: `false` hides the figure.
- `skinFile`: empty uses the account skin. Otherwise a path to a PNG, absolute or relative to the `config/` folder. It must be a regular file of at most 1 MiB, a PNG, 64x64 or legacy 64x32 (converted the way the game does it). If it is rejected, a warning is logged and the account skin is used.
- `slim`: `null` auto-detects for a custom file (pixel (54,20) fully transparent means slim) and uses the account's own model for the account skin. `true` or `false` forces the arm width.
- `size`: figure scale, 8 to 160 (the inventory figure uses 30).
- `margin`: smallest gap to the screen edges in GUI pixels, 0 to 64.
- `facing`: which way the figure faces, in degrees, -180 to 180. 0 faces you, positive turns it toward the right edge of the screen.
- `source`: `"off"`, `"camera"` or `"app"`. Files from before it use the old `tracking` and `camera` switches: `camera: true` becomes camera, otherwise `tracking: false` becomes off and anything else app.
- `trackingUrl`: the BlockTuber relay. Only `ws://` with host `127.0.0.1`, `localhost` or `[::1]` is accepted (any path, port optional); anything else logs a warning and tracking stays off.
- `x`, `y`: where the figure sits. 0 is the left or top edge, 1 the right or bottom edge (the default, bottom-right corner). From -0.75 to 0 and from 1 to 1.75 it goes past that edge by that much of its own size, so `"y": 1.5` shows only the upper half; a quarter always stays on screen.
- `head`, `eyes`, `mouth`, `arms`: `false` keeps that part at rest whatever the source sends.

Out-of-range numbers are clamped. A malformed file is ignored with a warning and never overwritten.

Run `/blocktuberhud reload` in game to re-read the config and the skin file (and restart the tracking connection). It prints which skin is active, or why the file was rejected.

The figure is hidden with F1, while the F3 debug overlay is showing, and when `enabled` is false.

## Tracking

With `source` set to `"app"` (the default), the mod keeps a WebSocket open to the local BlockTuber relay (`ws://127.0.0.1:8765/relay`, the port the desktop app prints) from a background thread, retrying every 5 seconds while the app is not running; connect and disconnect are logged once each. It connects to this machine only: the URL must be a loopback address and nothing else is ever contacted. Choose another Source to close the socket.

While rig messages from BlockTuber keep arriving (the last one less than 1 second old), the HUD figure, and only the HUD figure, copies them. Otherwise it shows the normal in-game pose as before.

Animated: head yaw, pitch and roll; body yaw and roll (the torso, head and arms turn around the hips); both arms (forward/back and sideways); both legs; blinking of each eye and the mouth, painted into a private copy of the skin of the HUD figure (custom skin or account skin) using the face pixels you picked in BlockTuber; if you picked none, the mod finds the eyes and mouth of its own skin (a guess from the colours, with the default pixels as fallback). Not animated: nametag, camera, cape (it does not follow the body tilt), and the skin BlockTuber sends (ignored). Messages are size limited and validated; malformed ones are dropped.

## Camera

With `source` set to `"camera"`, the mod opens the first camera of the computer itself, no BlockTuber app needed. It runs MediaPipe's face and pose models (the same `face_landmarker` and `pose_landmarker_lite` files the app uses, inside the jar) through OpenCV on a background thread and drives the head (yaw, pitch, roll), both eyes, the mouth and both upper arms (from MediaPipe's pose model; an arm the camera cannot see hangs down), mirrored like the app. The pose when the camera first sees your face counts as straight ahead; press Calibrate to set it again. Legs and body tilt are not tracked, and the arms only once your face is found (the pose model's own body finder uses a model format OpenCV cannot read, so the body is located from the face). 

- macOS asks for camera access the first time. The game keeps retrying every 3 seconds, so allowing it is enough. If no request appears, the launcher you start Minecraft from may not be able to ask for the camera; allow it under System Settings > Privacy & Security > Camera, or use the app instead.
- The camera light stays on while the camera is on, also in menus.
- OpenCV is included for macOS (Apple silicon and Intel), Windows x64 and Linux x64, which is why the jar is about 100 MB. On other systems the camera reports that OpenCV could not load.
- Tested on a MacBook Air (Apple silicon) with its built-in camera. Not tested on Windows or Linux, or with the official Minecraft Launcher.

## Build

Needs JDK 25.

```
./gradlew build
```

The jar is `build/libs/blocktuberhud-0.1.0.jar`. `./gradlew test` runs the unit tests for the config, skin-file, URL, message-parsing, face-patch and camera-math logic. `./gradlew runClientGameTest` takes the verification screenshots (not part of the jar).

## Limits

- Capes and elytra are not drawn for a custom skin.
- Client only; other players cannot see your custom skin.

Not affiliated with or endorsed by Mojang or Microsoft.
