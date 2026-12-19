# BlockTuber

A webcam VTuber app. Your face and arms drive a 3D block-style avatar textured with a 64x64 skin PNG you supply. It runs locally and can be captured in OBS.

## Requirements

Node 20 or newer, a webcam, and an internet connection on the first start (the tracking models are downloaded once).

## Run

    npm install
    npm start       # Electron window
    npm run web     # browser at http://127.0.0.1:8765

Both commands fetch the two MediaPipe models into `models/` if they are missing. `npm run models` does only that.

## Use

- Skin: drop a 64x64 PNG on the window, use Skin > Load skin PNG, or type a Minecraft player name and press Load player skin (this asks Mojang's servers for that player's skin, so it needs an internet connection). Arms are classic or slim; Auto reads it from the skin.
- Webcam: press Start webcam. The first start loads the models and can take several seconds.
- Calibrate: look straight at the camera and press C. That head position becomes neutral.
- Poses: keys 1 to 9 start a pose, 0 stops it. The Poses folder has the same buttons.
- Face pixels: Face pixels > Edit eyes and mouth chooses which pixels of the face close or open.
- Mouth: follow the face, the microphone, or both.
- Hotkeys: H hides or shows all controls (useful for window capture), C calibrates, 0 to 9 poses.
- Dropping a cape PNG (64x32, file name containing "cape") adds a cape. Any other image or a video becomes the background. A settings .json file is imported.
- Output > Record saves a .webm. Settings can be exported, imported and reset.

## OBS

- Window capture: capture the app window, hide the controls with H, set Background to chroma green, and add a Chroma Key filter.
- Browser source: while the app runs, add a browser source with the URL from Output > Copy OBS overlay URL (`http://127.0.0.1:8765/?overlay`). The background is transparent. The overlay follows the app's skin, cape, face pixels, name tag, camera and pose in real time.

## Tests

    npm test

## Known limits

- Only 64x64 and legacy 64x32 skins are accepted.
- Arms cannot be raised above horizontal.
- The skin, cape and background image or video are not saved. Other settings are saved in the browser's local storage.
- The models are downloaded on first start from Google's MediaPipe storage.

## Credits and notice

Uses three.js, MediaPipe Tasks Vision, lil-gui and ws.

Not affiliated with or endorsed by Mojang or Microsoft. Minecraft is a trademark of Mojang Synergies AB. No game assets are included; bring your own skin PNG or load one by player name from Mojang's public skin service.
