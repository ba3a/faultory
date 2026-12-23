---
paths:
  - "roto.json"
  - "palette/**"
  - "raw-art/**"
  - "editor/src/**/SyncSkin*.kt"
  - "editor/src/**/graphics/**"
---

# Roto workflow (sprite art)

Frames in `raw-art/` come from **roto**, a separate rotoscoping tool that knows nothing about
Faultory. Keep roto-specific code out of `core`.

- `roto.json`: `id` (the project's folder name in roto's library; keep it stable), `facings`,
  `actions` (`SpriteAction` ids), the 40x60 `canvas`, the `output` / `manifest` templates and
  `afterPublish`.
- `palette/faultory.gpl` is the only source of colour values. `palette/ramps.json` names ramps, dark
  to light. Add a colour to the palette before a ramp.
- A publish writes `raw-art/<profile>/<action>_<facing>/NNN.png` and `clip.json`, then runs
  `./gradlew :editor:syncSkin --args=<profile>`. That updates `assets/skins/<profile>.json` and bakes
  the atlas. Directories without `clip.json` are hand-authored and untouched.
- An action has one frame duration, so `syncSkin` averages roto's. Do not read `durationMs` anywhere
  else.
- `RotoClipManifest.FILE_NAME` must match the `manifest` template (`SyncSkinCliTest`). A manifest
  shape change also changes roto's publisher.
- `raw-art/` is gitignored. Commit only the atlas and the skin JSON.
- roto needs `ffmpeg` and `ffprobe` on `PATH`. If they are missing, say so; do not install them.
