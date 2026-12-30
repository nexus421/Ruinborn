# Living World Implementation Plan

**Goal:** Fluent figures, fights that leave traces, a gate that opens, guards that shoot, real smoke, fire and water, streets of different kinds, 60 pictures per second.

**Architecture:** Everything that moves is a function of the time in small classes without OpenGL (`render/motion`), so tests can look at any moment. The renderers
only draw what these classes say. More pictures come from `tools/sprites`, the packer sorts them into the atlases `world`, `people` and `horde`.

**Spec:** `docs/superpowers/specs/2026-12-30-living-world-design.md`. Carried out in the session of 30.12.2026, nothing is committed.

## Global constraints

- No page above 2048 × 2048. `world`, `people` and `horde` are one page each. Not more memory on the graphics card than 0.4.0.
- Existing tests are not touched. New files are staged at once. No change of server, rules, `tiles.txt` or DTOs.
- Texts German in `assets/i18n/strings.properties`, comments and docs English, concept German.

## Review focus

- The app was in the background for an hour: all motion continues at the right place, nobody runs to catch up.
- A phone with a clock that is wrong: marches and battles use the time of the server.
- Fifty battles at once: at most twelve battlefields are drawn.
- A base without a gate (first camp) and a fortress skin put on while the gate is open.
- Saver mode and "Blut und Tote" off, both at the same time.

## Tasks

### 1. Frame rate
Files: `core/.../FramePace.kt` (new), `RuinbornGame.kt`, `AndroidLauncher.kt`, `Lwjgl3Launcher.kt`. Test `FramePaceTest`.
`class FramePace { fun waitNs(now: Long, saver: Boolean): Long }`: how long to sleep so that two frames are 1/60 s apart, 1/30 s in the saver mode, a little less
so that the display and not the sleep sets the beat. Android asks the display for 60 Hz as well.

### 2. Poses and figures
Files: `tools/sprites/figures.py`, `gait.py` (new: poses per phase), `models.py`, `zombies.py`, `generate.py`.
`gait.pose(kind, action, phase) -> dict`, `HEADINGS` per unit and action. Seated pose for crews. `DIE` for all zombies and the soldier. Boss with 6 and 7 pictures.

### 3. Atlases
Files: `tools/.../PackTextures.kt`, `AtlasIndex.kt` (new: merges atlas files), `PaintScenery.kt`, `shrink.py`, `Assets.kt`, `GameSprites.kt`. Test `AtlasIndexTest` in `core`.
`GameSprites.anim(unit, action, yaw: Float)`, `GameSprites.simple(unit, action, dir)`. `base.atlas` has one page per stage, `StageAtlas.load(number)` loads one.

### 4. Motion
Files: `core/.../render/motion/{Yaw,Walker,Loiter,Fight,Gate,Guard,Puffs,Flock}.kt`. Tests `MotionTest`, `FightTest`, `GateTest`, `GuardTest`.
`Walker` moves there and keeps its behaviour for straight ways. `Yaw.turn(from, to, share)` takes the short way round. `Loiter(seed).yaw(time)`.

### 5. Base
Files: `BaseRenderer.kt`, `BaseStage.kt`, `BaseStageData.kt`, `BaseContent` (`training: Set<UnitType>`), `base_shapes.py`, `fortress_base.py`, `stages.py`.
Gate leaves, guards behind parapets, workers at scaffolds, shooters at the range, crews, flags and smoke as overlays. Test `BaseWaysTest`: nobody walks through anything.

### 6. Map
Files: `MapRenderer.kt`, `GameState.kt`, `GameClient.kt`, `DisplaySettings.kt`, `MoreDialogs.kt`. Tests `MapMotionTest`, `ConnectionTest` (one more case).
`GameState.battlefields(now)`: at most `MAX_BATTLEFIELDS = 12`, `AFTERMATH_MS = 60_000`.

### 7. Ground
Files: `CityGround.kt`, `BaseGround.kt`, `SiteGround.kt`, `WorldScenery.kt`, `Surface.kt`, `Waters.kt` (new, writes `assets/world/water.txt`).

### 8. Checks
Contact sheets of all figures, all stages and fortresses by day and night, the map in three zooms. Draw calls and memory before and after. All tests.

### 9. Handover
Concept, `DECISIONS.md` (E-138 on), `DEVELOPMENT.md`, `CLAUDE.md`, `RELEASE_NOTES.md`, test app, ZIP with patch.

### 10. Film
Folder `film` outside the game: scenes, camera, faces, family car, `render.py` that continues where it stopped. Then the player in the app.
