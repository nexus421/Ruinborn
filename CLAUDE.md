# Ruinborn: notes for working on the code

The binding specification is `Ruinborn – Spielkonzept v1.md` (German). Deviations are listed in `docs/DECISIONS.md`
and in section 20 of the concept. If a change deviates from the concept, update the concept first.

## Modules

| Module | Type | Content |
| --- | --- | --- |
| `shared` | Kotlin Multiplatform (`jvm`), `commonMain` only | DTOs, enums, balance data classes, formulas (`Rules`), resources, combat, validation, `Log` facade |
| `client` | Kotlin Multiplatform (`jvm`), `commonMain` only | `ApiClient` (Ktor), `GameSocket`, `GameClient`, `GameState` |
| `core` | Kotlin/JVM 17 | libGDX client: screens, HUD, dialogs, rendering, assets |
| `lwjgl3` | Kotlin/JVM 25 | desktop launcher (Ktor engine CIO) |
| `desktop` | no sources | packages `lwjgl3` per OS with bundled Java (Compose Multiplatform Gradle plugin, E-32) |
| `android` | Android (AGP 9, JVM 17) | Android launcher (Ktor engine OkHttp), manifest, icons. Only included if an Android SDK is found |
| `server` | Kotlin/JVM 25 | Ktor server, single-writer engine, SQLite/Exposed, jobs, admin, simulation |
| `tools` | Kotlin/JVM 25 | `paintScenery` (needs `shared`), `generateFonts`, `packTextures` (run it after the others) |

## Conventions

- Packages: `bayern.kickner.ruinborn.shared`, `…server.{api,engine,db,jobs,admin,sim,log}`, `…client.{net,state,screen,ui,render,dialog}`, `…tools`.
- Style: `runCatching` instead of `try/catch`, `.not()` instead of `!`, sealed classes against invalid states.
- Server: expected errors are `ResultOf2<T, GameError>` (KotNexLib). Helpers `ok()`, `fail()`, `ensure(...)?.let { return it }`, `orReturn { return it }`.
- Game logic consists of extension functions on `Ctx` (one engine transaction). Never call engine commands from inside the engine.
- Every game number lives in `shared/balance/balance.json` (embedded as `DefaultBalance.JSON`). No numbers in code. The `balance.json` of a server
  and `dev/balance.json` only hold values that differ from it (E-59).
- Time only via `Clock` (tests: `ManualClock`), randomness only via the injected `Random`.
- `commonMain` contains no `java.*` imports.
- New DTO fields always get a default value (older clients ignore unknown fields).
- The minigame (`shared/.../siege`) is played on the phone and again on the server (E-151). In there only + − × ÷ and `sqrt`, no other function of `kotlin.math`,
  no `kotlin.random`, no order out of a hash table. If a run comes out differently, raise `SIEGE_RULES` and `MIN_CLIENT_VERSION` (E-157).
- What may stand on a tile of the map comes from `WorldPlan`, which reads `shared/world/tiles.txt`. `paintScenery` writes that file together
  with the pictures, never edit it by hand (E-131). The server places objects only through `engine/Placement.kt` (E-133).
- Pictures: whatever stands still on the map belongs into the page `world`, so the map draws from one texture. People are in `people`, zombies in
  `horde`, `game.atlas` only lists all three. The app may load no page above 2048 × 2048. Order and overlaps are tested pixel by pixel
  (`BasePictureTest`, `WorldPictureTest`).
- On the map figures wait in `Later` until something touches them (E-148). Whatever else is drawn between them calls `later.touch` or `later.flush` first.
- Everything that moves is a pure function of the time (E-139): no state that is updated per frame. Who walks where is tested over minutes
  (`BaseWaysTest`, `FightTest`, `RanksTest`, `WatchTest`). In the saver mode nothing moves but what the game needs.
- Dialogs: after `close()`, `stage` is null. Store it in a variable first if another dialog is opened afterwards.
- All client texts live in `assets/i18n/strings.properties` (German). The test `AssetsTest` checks that every key used exists.
- A new command needs an entry in `PlayerActionsTest`, a new dialog one in `DialogWidthTest` (E-79). Both use the real app through `TestApp`.
- KDoc, comments and documentation are written in English. The concept and in-game texts stay German.
- Version: only `ruinborn.versionName` in `gradle.properties`. `versionCode` is computed from it (E-31), never add it by hand.
- Server access goes through the reverse proxy (`proxy` in `config.json`, `ProxyGuard`, E-30). The client's session token is bound to the server address (`ServerSelection`, E-29).
- `deploy/install.sh` installs and updates servers. Change it only together with `deploy/test/scenarios.sh` and run `deploy/test/run.sh`.
- Every command carries a request id, and the client may send it again (E-76). Events only say that something changed. Changes to `ApiClient`,
  `GameSocket` or `GameClient` need `ConnectionTest`.
- `GameNumbersTest` fails on every changed game number, `CompatibilityTest` on everything released apps or saved games cannot handle (E-82).
  Renewing their files is part of the change, do it yourself and do not leave it to the user:
  - Intended change of game numbers: `./gradlew --no-daemon :server:test --tests '*GameNumbersTest*' -Pruinborn.record`, read the diff of
    `numbers.txt` and tell the user what changed. A difference nobody asked for is a bug, never record it.
  - Raised `ruinborn.versionName`: the same command with `'*CompatibilityTest*'` stores `compat/<version>.json`, it belongs into the same commit.
    If a format changes before the release, delete this file and record it again. Never touch the file of a released version.
  - New balance values are mandatory for newer apps, an older server does not send them. Servers are updated before the apps.
- A new refusal (`ensure`, `fail`) needs a test that triggers it, in `RejectionTest` if no other test fits.
- Migrations: new file `server/src/main/resources/db/V00N__….sql` and an entry in `db/index.txt`. Never change `V001` once a server runs with it.

## Tests (binding)

- Every change is covered by tests: new functions, bug fixes, changed rules, everything. Write the test first and watch it fail for the
  right reason. If something cannot be tested, say so and why.
- Existing tests are only changed after the user has explicitly approved it. Ask before editing: name the test, what should change and why.
  This also covers removing, disabling and loosening a test, and helpers if they change what existing tests check.
- A test that fails after a change means the change is wrong until the user has decided otherwise.
- Adding tests, and adding entries to the lists in existing ones (`PlayerActionsTest`, `DialogWidthTest`), needs no approval.
- `numbers.txt` and `compat/`: a change of numbers or a new version the user asked for includes the approval to record it (see above).
  Any other difference needs approval like every test.

## Common commands

```bash
./gradlew build                                         # build and test everything
./gradlew :server:run --args="--config dev/config.json" # local server (gameSpeed 20, devMode)
./gradlew :lwjgl3:run                                   # desktop client
./gradlew :android:installDebug -Pruinborn.androidServerUrl=http://10.0.2.2:8080   # app in the emulator
./gradlew :server:runSim                                # balancing simulation → sim-result.csv
python3 tools/balance/longrun.py                        # years to HQ 100, estimated from balance.json
python3 tools/sprites/generate.py                       # all sprites, only renders what has changed. Then paintScenery, then packTextures
./gradlew :tools:paintScenery                           # ground, walls, world map and shared/world/tiles.txt
./gradlew :tools:packTextures                           # pages world, people, horde and ui
python3 tools/sprites/shrink.py                         # palettes for the finished pages, before a commit
./gradlew :desktop:packageDistributionForCurrentOS      # desktop package for this OS with bundled Java
python3 -m unittest discover tools/player               # tests of the player scripts
python3 -m unittest discover tools/sprites              # tests of the models and palettes (numpy, scipy, Pillow), same for tools/film and tools/film/blender
deploy/test/run.sh                                      # install script scenarios in Debian 13 containers (Docker)
```
