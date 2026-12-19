# BlockTuber HUD

A client-side Fabric mod that draws your player model in the bottom-right corner of the HUD, the same figure the inventory screen shows (pose, held items, armour), facing you. By default it uses your own skin. You can point it at a custom skin PNG that is used for the HUD figure only; the player in the world keeps the account skin.

## Requirements

- Minecraft Java Edition 26.3
- Fabric Loader 0.20.1 or newer
- Fabric API 0.170.0+26.3 or newer for 26.3

## Install

Drop `blocktuberhud-0.1.0.jar` into the `mods/` folder.

## Config

`config/blocktuberhud.json` is created on first run:

```json
{ "enabled": true, "skinFile": "", "slim": null, "size": 40, "margin": 8 }
```

- `enabled`: `false` hides the figure.
- `skinFile`: empty uses the account skin. Otherwise a path to a PNG, absolute or relative to the `config/` folder. It must be a regular file of at most 1 MiB, a PNG, exactly 64x64. If it is rejected, a warning is logged and the account skin is used.
- `slim`: `null` auto-detects for a custom file (pixel (54,20) fully transparent means slim) and uses the account's own model for the account skin. `true` or `false` forces the arm width.
- `size`: figure scale, 8 to 160 (the inventory figure uses 30).
- `margin`: gap to the screen edges in GUI pixels, 0 to 64.

Out-of-range numbers are clamped. A malformed file is ignored with a warning and never overwritten.

Run `/blocktuberhud reload` in game to re-read the config and the skin file. It prints which skin is active, or why the file was rejected.

The figure is hidden with F1, while the F3 debug overlay is showing, and when `enabled` is false.

## Build

Needs JDK 25.

```
./gradlew build
```

The jar is `build/libs/blocktuberhud-0.1.0.jar`. `./gradlew test` runs the unit tests for the config and skin-file logic.

## Limits

- Legacy 64x32 skins are not supported (rejected like any non 64x64 file).
- Capes and elytra are not drawn for a custom skin.
- Client only; other players cannot see your custom skin.

Not affiliated with or endorsed by Mojang or Microsoft.
