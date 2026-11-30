# MONAZZEM 3D — Phase 5 (v36): Three Robot Forms

**Date:** 2026-11-30 · **Blender:** 4.0.2 headless · **Source:** `3d-source/MONAZZEM_Character.blend`
(derived in-house, same as the original — see `MONAZZEM_3D_Production_Report.md`).
**Build script (reproducible):** `3d-source/build_character_variants.py`
(`blender --background --python 3d-source/build_character_variants.py`).

## The three forms — measured silhouettes, not tints

All three share the original rig (22 joints), the same 5 animations
(IDLE / GREETING / ENCOURAGEMENT / ACHIEVEMENT / THINKING) and the same
10 shape keys. Dimensions are read from the GLB POSITION accessors
(glTF coords: X = width, Y = height, Z = depth).

| Form | GLB | Size (B) | Triangles | Dims W×H×D (m) | What makes it different |
|---|---|---|---|---|---|
| الأساسي (default) | `MONAZZEM_Companion.glb` | 1,375,736 | 19,796 | 0.784 × 1.747 × 0.327 | The original — untouched by this phase. |
| بوت مدمج (compact) | `MONAZZEM_Companion_Compact.glb` | 1,375,152 | 19,796 | 0.847 × 1.310 × 0.353 | Whole body squashed Z ×0.75, widened X/Y ×1.08 — short and stocky. |
| بوت مداري (orbital) | `MONAZZEM_Companion_Orbital.glb` | 1,412,800 | 20,436 | 0.990 × 1.457 × 0.932 | Wider + shorter (X/Y ×1.18, Z ×0.82), floated +0.25 m, head ×1.18, plus a Teal orbital ring (torus) joined to the chest. |
| درويد المساعد (droid) | `MONAZZEM_Companion_Droid.glb` | 1,480,792 | 21,592 | 0.784 × 1.934 × 0.390 | Original proportions + in-house detail parts joined into the skinned mesh: antenna + tip, ear discs, shoulder pads, chest panel, backpack. |

Total new assets: ~4.27 MB GLB + ~0.60 MB fallback PNGs (512×512 RGBA, transparent).
The original GLB and `companion_static.png` are byte-identical to before this phase.

## Fallback renders (per form)

| Form | PNG | Size (B) |
|---|---|---|
| الأساسي | `companion/fallback/companion_static.png` (1024×1024, pre-existing) | 724,327 |
| بوت مدمج | `companion/fallback/companion_compact.png` (512×512) | 186,522 |
| بوت مداري | `companion/fallback/companion_orbital.png` (512×512) | 203,494 |
| درويد المساعد | `companion/fallback/companion_droid.png` (512×512) | 206,518 |

512 px is enough: the app decodes the fallback at most at 512 px
(`CompanionNotificationIcon.decode`, maxPx 512). All four PNGs are RGBA
(color type 6) with a transparent background.

## Source & license

No external assets, no downloads, no copied character. Every vertex and
every added part is built in-house from Blender primitives, exactly like
the original character (production report §2). The three variants are
mechanical derivations of the original `.blend` (proportion transforms
applied to every shape-key block + matching bone-rest edits, and parts
joined into the single skinned mesh with per-bone vertex groups). No
license is needed for any of the four GLBs.

## Verification (all measured, 2026-11-30)

- `verify_glb.py` (stdlib GLB parser): all 4 GLBs — glTF 2.0, 5 animations,
  22 joints, triangle counts above. Bounding boxes prove the silhouettes
  differ (compact −25% height, orbital +26% width and 2.8× depth from the
  ring, droid +11% height from the antenna).
- Blender GLB re-import: each variant loads as armature + skinned mesh
  with all 10 actions (5 rig + 5 morph). (The 42-vertex `Icosphere` in the
  re-import is the known Blender-importer artifact, also present for the
  original — production report §5.4 — and not in the GLB.)
- Renders inspected visually: compact reads short/stocky, orbital's ring
  reads clearly, droid's antenna/ears/pads/panel are all placed correctly.
- Unit tests (`AssistantCharacterTest`): GLB headers, animation names,
  joints, size/triangle bounds, silhouette differences, fallback PNGs
  (existence, 512×512, RGBA), and the original GLB's exact size
  (1,375,736 B — untouched guard).

## Honest limits

- The 5 GLB animations are the only motion clips. The character system's
  10 states map to the nearest existing clip; Listening / Speaking /
  Error / Sleeping have no dedicated clip — they use the IDLE clip plus a
  text/ring indicator in the UI. There is **no lip-sync** (no voice-driven
  mouth motion exists), and the UI says so.
- The colour theme is a presentation accent (gradient + ring), not a
  recolouring of the GLB materials — the materials are baked in the file.
- On the emulator the capability gate forces the static fallback
  (SwiftShader), so emulator screenshots prove the fallback + settings UI
  only — never real 3D. Real 3D on a real device is still Ahmed's Xiaomi
  check (open on his side).
- No FPS / memory / battery numbers were measured on a real device in this
  phase; the app pauses rendering when the screen is stopped (Lifecycle
  STOP → static) and when the character leaves the screen, and sleeps
  after 5 idle minutes — but those are design mitigations, not measurements.
