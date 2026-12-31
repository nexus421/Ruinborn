# Implementation log Ruinborn v1

Chronological log of all steps. Each entry states what was done, why, and how it was verified. Fundamental decisions and
deviations from the concept are collected in [DECISIONS.md](DECISIONS.md), the plan is in
[superpowers/plans/2026-09-30-ruinborn-v1.md](superpowers/plans/2026-09-30-ruinborn-v1.md).

## 0. Initial inventory (30.09.2026)

- Found: `Ruinborn – Spielkonzept v1.md` (1,227 lines, 19 sections) and a supplied asset package (ready-made libGDX atlas with 292 frames on a 2:1 iso grid of 128 × 64, Kotlin loading code, Python generator, raw images, preview).
- Backed up the original concept before implementation started. All later changes are listed in section 20 of the concept.
- Recalculated all examples in the concept (HQ 10/20, warehouse 20, farm 20, research 10, zombie 20, battle example in section 7): all correct. HQ 20 takes 17,543.04 s → rounded up 17,544 s = 4 h 52 min 24 s as in the concept.
- Environment: Corretto 25.0.4 installed, Gradle caches present, access to Maven Central and `maven.kickner.bayern` works. Noto Sans is installed locally.
- Python dependencies of the sprite generator (Pillow 12.3, NumPy 2.5, SciPy 1.18) installed in a venv in the scratch directory (the system Python has no `ensurepip`, therefore `get-pip.py` from PyPA).

## 1. Version research (30.09.2026)

Sources: `maven-metadata.xml` from Maven Central, Gradle Plugin Portal, `services.gradle.org`, `maven.kickner.bayern`, source code of gdx-liftoff (master).

| Component | Concept (25.09.) | Used | Note |
| --- | --- | --- | --- |
| Gradle | 9.7.1 | **9.8.0** | current since 24.09.2026, used by gdx-liftoff 1.14.2.3 |
| Kotlin | 2.4.20 | 2.4.20 | 2.4.21 only RC, 2.5.0 only beta |
| Ktor | 3.6.0 | 3.6.0 | server, client and Gradle plugin |
| Exposed | 1.x | **1.5.0** | latest 1.x |
| sqlite-jdbc | 3.53.4.0 | 3.53.4.0 | |
| kotlinx.serialization | none | 1.11.0 | 1.12.0 only RC |
| kotlinx.coroutines | none | 1.11.0 | |
| libGDX | 1.14.2 | 1.14.2 | |
| KTX | "as in gdx-liftoff" | **1.14.2-rc2**, group `io.github.quillraven.libktx` | KTX is now maintained by Quillraven under a new Maven group. rc2 is newer than the rc1 in gdx-liftoff |
| LWJGL | none | 3.4.3 | as in gdx-liftoff (fixes Java 25 warnings) |
| Klogger | 0.1.0 | **0.2.0** | latest version in the own repository |
| KotNexLib | 4.3.0 | **4.4.1** | latest version in the own repository |
| slf4j-api | (from Ktor) | 2.0.20 | for the custom SLF4J bridge. 2.1.0 only alpha |
| Foojay resolver | none | 1.0.0 | toolchain provisioning in CI |
| JDK | Corretto 25 | Corretto 25 | toolchain `languageVersion = 25`, `vendor = AMAZON` |

## 2. Plan (task 0)

- Implementation plan created with the skill `superpowers:writing-plans`: `docs/superpowers/plans/2026-09-30-ruinborn-v1.md` (20 tasks in 11 phases). Executed natively in one session because the user delegated all intermediate decisions.

## 3. Phase A: skeleton (task 1)

- `settings.gradle.kts` with the modules `shared`, `client`, `core`, `lwjgl3`, `server`, `tools`. Central repositories (Maven Central + `maven.kickner.bayern/releases`, restricted to the group `bayern.kickner`). Foojay resolver for the toolchain.
- `gradle/libs.versions.toml` with all versions from section 1.
- Gradle wrapper 9.8.0 generated with the locally installed 9.7.1.
- `shared` and `client` are KMP modules (`jvm()` target, code in `commonMain`), the others Kotlin/JVM.
- Bytecode: `shared`, `client`, `core` JVM 17 (`-Xjdk-release=17`, so only JDK 17 APIs are used), `server`, `lwjgl3`, `tools` JVM 25. Toolchain everywhere Corretto 25.
- `core` generates `BuildInfo.kt` from `gradle.properties` (`ruinborn.versionCode`, `ruinborn.versionName`, `ruinborn.serverUrl`).
- Replaced the Gradle 9.8 deprecation `val x by tasks.registering` with `tasks.register(...)`.
- Check: `./gradlew build` → BUILD SUCCESSFUL, no deprecation warnings.

## 4. Phase B: game rules in `shared` (tasks 2 to 6)

- `model/Enums.kt`: all IDs and states from sections 3 to 15. Slots keep the German IDs of the concept (`HQ`, `MAUER`, …, `R1` to `R10`), building types use English names as in the balance example (`FARM`, …).
- `shared/balance/balance.json`: complete default balance with every number from sections 2 to 11. A Gradle task embeds it as `DefaultBalance.JSON` (single source. The file at `balancePath` only holds the values an admin changed, E-59).
- `balance/Balance.kt` + `BalanceValidator.kt`: one data class per top-level key. Required fields without default values, unknown keys are an error. `validate()` checks the completeness of all maps and the value ranges.
- `rules/Rules.kt`: all formulas (costs, durations, production, capacities, troop tiers, healing, hero experience, zombies, nests, fields, zones, travel times, helps, speed-ups, power). `floorSafe`/`ceilSafe` guard against floating point artifacts.
- `rules/Bonuses.kt`: bonuses per kind, additive. Research, hero, catch-up bonus.
- `rules/Resources.kt`: materialization using formula B(t). **Deviation:** amounts as decimals (see DECISIONS.md E-07).
- `combat/Combat.kt`: combat algorithm, split between hospital and death, loot, split by shares.
- `rules/Validation.kt`, `dto/*` (including sealed `ReportPayload` and `WsEvent` with discriminator `type`), `ApiJson`, `Log` facade.
- Tests (`./gradlew :shared:allTests`): 43 tests, all green. Among them HQ 10/20, farm 20, warehouse 20, research 10, zombie 20, battle example (1,851.85 / 482.14 / 3 rounds / 9 losses), counter bonus, 20 round limit, empty base, hospital order, loot without division by 0, WebSocket format exactly as in the concept.

## 5. Phases C to G: server (tasks 7 to 16)

- Configuration (`ServerConfig`, `dev/config.json`), Klogger setup, SLF4J→Klogger bridge (`META-INF/services`), `Db` with separate write and read connections (pragmas, WAL at startup), custom migrations (`db/index.txt`, `V001__init.sql`, 29 tables + indexes), Exposed tables.
- Engine: one thread, one `Channel`, alarm job. Every command is one transaction, side effects run after the commit. Idempotency via `processed_request`. Overdue events are processed at startup.
- Game logic as `Ctx` extensions: accounts/sessions/hashing (KotNexLib), starting state, `settle`, economy, build/demolish/research/training/healing/cancel/speed-ups/items, daily tasks/achievements/rewards, marches, battles, alliances, rallies/nests/gifts, chat, admin commands with audit log, spawn, daily reset, cleanup, backup, rankings, profile, cosmetics, `--new-world`, balancing simulation.
- HTTP routes for all endpoints from section 15, WebSocket hub, rate limits, `X-Server-Time`, 426 check.
- Trial start: `./gradlew :server:run --args="--config dev/config.json"` → health, version and registration via `curl` successful.

Bugs found and fixed during testing:

1. Exposed switched the read-only SQLite connection to "writable" (sqlite-jdbc forbids that) → `DatabaseConfig.defaultReadOnly` set per database.
2. SQLite reused deleted IDs: the new return-home event got the ID of the deleted arrival event and was removed along with it → `AUTOINCREMENT` (E-14), and the engine now removes first, then adds.
3. The engine loop could die from an exception → every message is guarded individually. Additionally a guard against engine commands from inside the engine (deadlock) and a 60 s timeout for tests.
4. Registration and login shared one rate limit → separated (E-15).

Tests (`./gradlew :server:test`): **55 tests, all green**, among them:

- Starting state exactly as in section 2. Build queues, HQ/wall rule, 50 % cancel refund, speed-ups with excess loss, offline days with a full warehouse, exact production across timer boundaries, research/lab, training, healing, items, daily tasks, beginner protection up to HQ 6.
- Map: spawn amounts per zone, battle example of section 7 end to end (3 rounds, 9 wounded, 400 food), zombie level lock, a lost battle leaves the zombies in place, gathering up to load, recall, **restart catches up on arrival and return home**, **two arrivals in the same millisecond ordered by march ID**, relocation, scouting, PvP with loot, a shield turns a running attack around, recovery shield after 3 defeats, attack on a gathering march, nest only via rally, march size.
- Alliances: founding rules, rights per rank, 12 h join lock, help (−60 s, once per timer, daily task), reinforcement, **rally with 3 participants defeats nest 1**, gifts also for non-participants, joining too late, cancellation, **leaving with a waiting rally march and a stationed reinforcement**.
- System: **daily reset exactly once at 04:00 on both DST change days** (25 h and 23 h interval), catch-up bonus with median, inactivity shield, migration of an empty DB → 29 tables, backup keeps 14, chat limits and admin commands, dev commands only with `devMode`, rankings, new world, simulation.
- HTTP (ktor-server-test-host): public endpoints, registration/login rules without revealing wrong names, login rate limit, 401/426, **duplicate `X-Request-Id` → one execution, same response**, balance with ETag/304, invalid JSON → 400, admin commands via chat including `/password`, WebSocket receives `state_changed`.

## 6. Balancing simulation

- `./gradlew :server:runSim` (option `-Psim.days=N`): real engine, controllable clock, two bots per player type, logins between 8:00 and 22:00. Result `sim-result.csv` (day, type, HQ, power, resources, zombie wins, speed-ups, units) and an evaluation of the target values. 60 days take about one minute.
- Bot behavior made more realistic step by step (upgrade the scarcest resource first, HQ reserve for side buildings, a fifth into the military continuously).
- Result with the concept's starting values: normal HQ 10/15/20 on day 9/17/30, casual 12/25/45, active 7/13/21.
- Parameter study (60 days each): zombie reward growth 1.15 to 1.30, gathering rate 1,000 to 4,000/h, time growth 1.30 to 1.42, drop chance 5 to 25 %, HQ cost growth 1.40 to 1.52. None of the values moves HQ 20 noticeably without pushing HQ 10 out of the target range. The late game is limited by the login rhythm (E-20). The default balance therefore keeps the concept's starting values. Fine tuning follows in M6 with beta data.

## 7. Phase H: assets (task 17)

- Moved the generator of the supplied assets to `tools/sprites/` (paths and Kotlin package adjusted: raw images to
  `assets-raw/sprites/`, catalog to `core/.../render/gfx/SpriteCatalog.kt`).
- Added in the style of the supplied set: buildings `wall`, `factory`, `range`, `rally_point` (animated flag), `alliance_center`
  (animated flags). Map objects `nest` (pulsing), `field_food`, `field_wood`, `field_steel`. Unit `shooter`.
  28 new icons (shield, chest, book, relocation, sword, clock, binoculars, chat, report, alliance, gear, padlock,
  research, hospital, gift, star, trophy, task, map, base, troops, help, power, five hero figures).
  Result: 390 frames. Visual check via contact sheet.
- `:tools:packTextures` (libGDX TexturePacker, settings from `pack.json`) → `assets/atlas/game.atlas` (2 pages ≤ 2048).
- `:tools:generateFonts` (FreeType + BitmapFontWriter in a headless application) → Noto Sans 16/20/28 and bold 20/28,
  each at 1.5x, with umlauts, ß, €, typographic characters. License (OFL) in `assets-raw/fonts/OFL.txt`.

## 8. Phase I: client layer `client` (KMP, task 18)

- `ApiClient` for all endpoints (Ktor client, engine from the launcher), `X-Request-Id` for write commands with one
  retry after a timeout, 10 s timeout, server time offset, balance via ETag, callbacks for 401/426.
- `GameSocket` reconnecting after 1, 2, 5, 10, then every 30 s. After every reconnect `GameClient` reloads state,
  map, balance and chat. `GameState`/`GameStore` immutable, only replaced on the render thread.
- Additional DTO field `PlayerState.gameSpeed` so the client computes costs and durations exactly like the server.
- Tests: 6 unit tests (backoff, server time, map changes, chat merging, store, URL encoding) and
  one end-to-end test in the server module (real client against a real CIO server: registration, loading, building, timer,
  chat over WebSocket).

## 9. Phase J: libGDX client `core` and `lwjgl3` (task 19)

- `RuinbornGame` (KtxGame), Klogger only with `logToCustom` → `Gdx.app.log`, SLF4J bridge in the client as well.
- Skin built entirely in code (ktx style) with rounded nine-patches from pixmaps. Virtual resolution 720 × 1280
  (`ExtendViewport`), desktop window 540 × 960.
- Screens: login (log in/register, version check, update dialog on 426), base (isometric, 20 slots,
  level badges, construction sites with progress and workers, padlocks with HQ level, skin tint), map (zone ground,
  decoration, objects with levels, marches as a line with an animated unit, zoom via mouse wheel/two fingers, center base).
- HUD: resources with production, power, protection and catch-up bonus icon, "next goal", banners (attack with
  countdown, connection lost, announcement, update), timer bar with countdowns (reloads at 0), navigation with counters.
- Dialogs: building (info, upgrade, demolish, build menu), training, research, hospital, heroes, inventory, timer actions
  (speed up, help, cancel), tile info with actions, march (hero, slider per type/tier, maximum,
  combat power, load, travel time), march actions (recall), alliance (search, founding, overview, members with
  rights, requests, help, rallies, gifts), chat (world/alliance, report, admin delete, admin commands),
  reports (list, battle/scout/gathering/system report), tasks & achievements, rankings, profile & cosmetics,
  settings (password, log out), more menu. Confirmation for orders over 1 h and actions against players.
- Texts: 400+ keys in `assets/i18n/strings.properties`.
- Visual check: every screen and every dialog captured via `--screenshot` against the running dev server and
  reviewed. Fixed along the way: double mirrored screenshots, dialogs sized too low, wrapping labels with
  full text width (new `WrapLabel`), headings too long, too many tabs in one row, dialogs built before the
  first game state, missing glyph "⚔".
- Played through (API + client): registration, HQ upgrade, zombie attack with march line and battle report, founding/joining
  an alliance, requesting help, world and alliance chat.
- Test `AssetsTest` (without OpenGL): every sprite of the catalog with frame count and size in the atlas, pages ≤ 2048,
  fonts with umlauts/ß/€, base layout complete and without overlaps, every text key used in code and all
  dynamic keys present.

## 10. Phase K: wrap-up (task 20)

- `README.md`, `CLAUDE.md`, operations guide, decisions document (then E-01 to E-24), concept section 20.
- GitHub Actions workflow `.github/workflows/build.yml` (Corretto 25, `./gradlew build`. Actions in their current
  versions checkout v7, setup-java v6, setup-gradle v6).
- Started the fat JAR `server/build/libs/ruinborn-server.jar` standalone (migration from the JAR, default balance
  written, registration with 100,000 hash iterations in ~0.25 s) and played through `--new-world`.

## 11. Phase L: Android app (01.10.2026)

Added at the user's request (the app is the actual target, E-02 revised).

- Versions: Android Gradle Plugin **9.4.1** (ships its own Kotlin support, no `kotlin-android` plugin),
  `gdx-backend-android` 1.14.2, `ktor-client-okhttp` 3.6.0. compileSdk and targetSdk **37** (targetSdk 36 since E-54) instead of 36 from gdx-liftoff,
  because OkHttp 5.5 (from Ktor 3.6) requires at least compileSdk 37 (the AAR metadata check failed) (E-25).
- Module `android`: `AndroidLauncher` (immersive mode, no sensors, OkHttp engine, server URL from `BuildConfig`),
  manifest (only `INTERNET`, portrait, `singleTask`), debug manifest with cleartext HTTP, theme without bars
  (display cutout from API 27 in `values-v27`), launcher icons from the HQ sprite, no backup/device transfer
  (only the session token in the preferences), signing from `ruinborn.storeFile` etc., unsigned
  release APK without a key. Assets directly from `assets/`, natives via the task `copyAndroidNatives` for four ABIs.
- The module is only included if an Android SDK is found (`ANDROID_HOME`, `ANDROID_SDK_ROOT`,
  `local.properties`, `~/Android/Sdk`) and `-Pruinborn.skipAndroid` is not set. Desktop and server therefore build
  without an SDK as well, and a failure in the Android module does not affect them (E-26).
- `core`: the back key (Android) or Esc closes the topmost dialog. On the map it leads to the base, in the base
  nothing happens (E-27).
- Lint: initially 1 error (display cutout only from API 27) and 4 warnings. Fixed or disabled with a reason
  (portrait is intentional). Result "No issues found".
- Quirk of the build sandbox (not of the project): the JVM writes a cgroup warning to stdout there,
  which breaks AGP's `JdkImageTransform` ("Could not determine Java version"). Workaround when building:
  `export JAVA_TOOL_OPTIONS="-Xlog:os+container=off"`.
- Emulator test (Pixel profile API 36, 1080 × 2400) against the dev server (`-Pruinborn.androidServerUrl=http://10.0.2.2:8080`):
  login and registration with the on-screen keyboard, base, HQ upgrade with construction site, map, tile info, march with
  slider, battle report, all entries in the more menu, heroes, alliance, chat (send, tap a message, profile,
  "show on map"), log out, back key, app to the background and back.

## 12. Full code review (01.10.2026)

All modules reviewed file by file, then desktop and Android clicked through by hand again. Found and fixed:

| Area | Bug | Fix |
| --- | --- | --- |
| Server `settle` | If the catch-up bonus ended after a finished timer, resources were materialized up to the bonus end first and the timer applied afterwards: a production upgrade counted too late (too few resources). | The bonus end is a breakpoint before every timer and before "now". Test `timerDuringCatchupBonusCountsFromItsEnd` (fails with the old code: 2375 instead of 2406). |
| Server API | `X-Forwarded-For` was trusted from anyone. Whoever reached the server directly could have bypassed the login limit with made-up headers. | The header only counts if the connection comes from loopback/a private network (Caddy) (E-28). |
| Server WebSocket | When a session ended, the connection could close before "session ended" was sent. | Closing is a marker in the outgoing buffer after the last message. |
| Server backup | The backup "before new world" sorted as the newest and permanently took one of the 14 slots. | Rotation only over files `ruinborn-YYYY-MM-DD.db`. Test extended. |
| Server admin | After `/unban` the report "shield ended" still arrived later. | The `SHIELD_END` event is removed when lifting the ban. |
| Client | A `state_changed` that arrived during a running request was lost (stale state until the next event). | Merging via a `CONFLATED` channel: after a running request exactly one more follows. |
| Client | On timeout the registration was retried as well (without `X-Request-Id`). The account had been created, the user saw "name taken". | Only reads and commands with `X-Request-Id` are retried. |
| core (all platforms) | **Crash:** entries in the more menu and "profile" on a chat message closed the dialog and then used its (now empty) stage. | Keep the stage beforehand. `GameDialog.show` also accepts `null` and then does nothing. |
| core Android | Panels and buttons were unmanaged textures and would turn black after a GL context loss. | `PixmapTextureData(managed = true)`, pixmaps are kept until `dispose`. |
| core Android | An unexpected error in a background coroutine would have terminated the process. | A `CoroutineExceptionHandler` logs it. |
| core Android | The on-screen keyboard stayed open over the base after login/registration. | It is closed on screen changes and when a dialog with input focus closes. |
| core Android | After returning from the background the state could be stale (WebSocket dropped silently). | `resume()` reloads state and map. |
| core login | On tall screens the scene was behind the form. | Form at the top (the keyboard does not cover it), scene at a fixed distance from the bottom edge. |
| core | Debug output via `RUINBORN_UI_DEBUG` in the dialog layout. | Removed. |

Checked without findings: engine loop and transactions, event order, idempotency, combat, loot, hospital,
gathering, rallies, leaving an alliance, daily reset and cleanup, migrations, rate limits, admin commands,
validation, formulas in `Rules`.

Result: `./gradlew build` green, **111 tests** (shared 43, client 6, core 5, server 57) also with `--rerun`,
Android lint without findings, debug and unsigned release APK built, `-Pruinborn.skipAndroid` builds without Android.

## 13. Preparation for publication (01.10.2026)

- Translated all KDoc, code comments and documentation (except the concept and in-game texts) to English. A comparison of
  all source files with comments removed showed no code changes apart from the two below.
- `tools/sprites/generate.py`: translated the comment templates for the generated `SpriteCatalog.kt`.
- `tools/sprites/verify/VerifyAssets.kt`: imports now point to the project package instead of the package of the
  original asset package.
- AGP lowered from 9.4.1 to 9.1.0 because IntelliJ IDEA does not support newer versions (E-25). Debug and release APK
  build, lint reports 0 errors. Tested on the emulator on 22.12.2026 (section 16).
- `gradle/gradle-daemon-jvm.properties` pins the Gradle daemon to Corretto 25, because Gradle 9.8 does not run on Java 27.
- Removed the archived original concept, the original asset package and its README, and references to third-party
  product names. Added `LICENSE` (MIT).

## 14. Release and one-step install (21.12.2026)

Spec `docs/superpowers/specs/2026-12-21-release-and-install-design.md`, plan
`docs/superpowers/plans/2026-12-21-release-and-install.md`, decisions E-29 to E-35.

- `versionCode` is computed from `ruinborn.versionName` (1.0.0 → 10000). The server knows its own version
  (`ServerBuildInfo`) and uses it as default `latestClientVersion`.
- Server: `proxy` key and `ProxyGuard`. Only the proxy gets in, the client IP is the last `X-Forwarded-For` entry,
  loopback reaches only `/api/health` when the proxy is remote. Config and balance errors exit with 78.
- Client: server address field on the login screen, `ServerSelection` binds the token to the server. Update hints link
  to the APK (Android) or the release page (desktop).
- New module `desktop`: packages `lwjgl3` with bundled Java as `.deb`, `.msi`, `.dmg` with the Compose Multiplatform
  Gradle plugin 1.13.0. The plugin needs the Kotlin Compose compiler plugin, which fails on any code without the
  Compose runtime and whose `run` task clashes with `application` in `lwjgl3`, so the module has no sources.
- `deploy/install.sh` installs and updates a server on Debian 13. `deploy/test/run.sh` tests it in containers
  (install, rerun, update, wrong checksum, failed update with rollback of JAR and database, refused downgrade, remote
  proxy). The scenarios found that sourcing `/etc/os-release` overwrote the script's `VERSION`.
- `.github/workflows/release.yml` builds, tests, signs and attaches all files to a published release.
- Found while checking by hand: the launch option `--register` skipped storing the server (session lost on restart),
  and the empty server field had focus in release builds, which hid its hint. Both fixed.

## 15. Fairness package (21.12.2026)

Spec `docs/superpowers/specs/2026-12-21-fairness-package-design.md`, plan
`docs/superpowers/plans/2026-12-21-fairness-package.md`, decisions E-36 to E-44. Schema changes went directly into
`V001__init.sql` (no migration before 1.0, `docs/RELEASE_NOTES.md`).

- Attack limit below HQ 15 (5 levels), checked when sending, joining a rally, at rally departure (strongest
  participant) and on arrival. The map DTO carries the owner's HQ so the tile dialog explains the limit.
- Offline shield after 7 days (own column, falls 60 days after the last login, "Zz" on the map). Accounts are
  deleted after 120 days, bans count from their end (permanent bans from their start); deletion hands over or
  dissolves the alliance, cancels rallies and sends hosted marches home. `/shield` is gone.
- Shields 1 h, 3 days and 7 days, rare drops, 7-day shields for HQ 15, HQ 20 and 200 zombie groups, year gift once
  per year (a new server starts with its current year).
- Alliance progress: five categories, donations with a daily limit, members 5 to 10, bonuses through the `Bonuses`
  sum; members are settled before production bonuses change (checked with a mutation of the settle call).
- Badges (help, rally fight, reinforcement in a fought defense, donation), shop with weekly limits (ISO week in the
  server zone), `/gift` to every account.
- Server rules: `rulesPath`, `GET /api/rules`, `rulesAccepted` at registration, install script writes
  `/etc/ruinborn/rules.txt` once (a test keeps its text equal to the built-in default).
- Client: alliance tab "Fortschritt", shop and rules in "Mehr", rules buttons on the register tab, level gap and
  offline hints in the tile dialog. Screenshots found two layout overflows (alliance tabs, rules buttons), fixed.

## 16. Long game (22.12.2026)

Spec `docs/superpowers/specs/2026-12-22-long-game-design.md`, plan `docs/superpowers/plans/2026-12-22-long-game.md`,
decisions E-45 to E-54. The catch-up column left `V001__init.sql` directly (no migration before 1.0).

- Levels up to 100 (research 50, heroes 100) with linear growth above the old maximum. Values up to the old maximum are
  unchanged. The validator refuses a balance in which a next level would not fit into the warehouse.
- The HQ needs every fixed building at most five levels below, the message names the building.
- Monster loot comes as supply chests, packed into the fewest chests. Lucky find 5 % × 5. A nest has one pot that
  grows up to three participants and is split by combat power. "Alle öffnen" opens all chests of one resource.
- Fields to level 10; from level 5 the own production of the same resource decides, checked when sending and on arrival.
- Zombies to 50, nests to 10. The spawn job fills up the rarest level of a zone. Before, a zone whose weak zombies were
  hunted lost them for good (test `spawnKeepsEveryLevel` was red with levels 1 and 2 missing).
- Troops T6 to T8, milestones every ten HQ levels, 5 skins and 6 frames as colours.
- Catch-up bonus removed from code, schema, DTOs, client and concept.
- Client: chests grouped by resource, field requirement and nest pot in the tile dialog, lucky find in the report.
  Screenshots with an HQ 52 base found the building dialog and the header bar cut off by amounts in the millions, fixed.
- Simulation: the bots never counted as active, chose the nearest field, healed last and left after two orders. With
  ten-minute logins the normal player reaches HQ 10 / 15 / 20 on day 9 / 18 / 32 (targets 7–11 / 14–21 / 25–36).
- Fixes after the independent review: a nest participant gets at most one share (one-soldier helpers no longer multiply the
  leader's loot), missing levels respawn even in a full zone, the validator refuses balances in which the HQ gets stuck, the
  arrival report names the missing production, the client says when the warehouse is too small.
- Found by the long simulation after that review: with six players nothing was left to hunt within 30 tiles after about 60
  days. A fifth of the map objects now moves every night (test `mapObjectsWanderAtNight`). In a 130-day run the normal
  player then kept winning 20 fights a day until the end.
- SQL statements are only formatted for the log if debug is on.
- Android test in two throwaway emulators (Android 17 with 16 KB pages, 1080 × 2424, and Android 12, 720 × 1280), signed
  release APK and a debug build with the release settings: installation, server rules, registration, login, session after a
  restart, late-game base (HQ 52), map, attack and report, inventory, chat, back key, background and return, airplane
  mode, server restart. Three faults found and fixed:
  - On Android 17 a server at a private address was unreachable and the app gave no reason. targetSdk is 36 now (E-54).
  - In a full chat the input field lay under the on-screen keyboard. On small screens so did the button for creating an
    account. Dialogs and the login form now move above the keyboard.
  - The keyboard stayed open over a dialog opened from the login screen.
- **Pace, engine against model.** The engine is slower than `longrun.py`, so read "about five years" as a lower estimate:

  | First day with HQ | Engine (100 days) | Model |
  | --- | --- | --- |
  | Casual, HQ 24 | 84 | 67 |
  | Normal, HQ 26 | 94 | 79 |
  | Very active, HQ 26 | 81 | 57 |

- **Activity and the HQ from HQ 22 on (cause found).** In earlier runs the very active bot was hardly faster than the
  normal one (HQ 26 on day 93 and 96), although it won about 50 % more fights. Two habits of the bots caused it, not the game: they only looked for
  targets within 30 tiles, and they started fights that cost up to a quarter of their soldiers. With more targets in reach
  the active bots had 90 to 95 % of their soldiers wounded and spent the loot on healing and training. With no radius and at
  most 10 % losses per fight the lead grows with the level (100 days, both bots of a type):

  | First day with HQ | 22 | 23 | 24 | 25 | 26 |
  | --- | --- | --- | --- | --- | --- |
  | Casual | 62–64 | 72–74 | 84–86 | 98–100 | – |
  | Normal | 45–46 | 54–56 | 67–68 | 79–80 | 94–96 |
  | Very active | 38 | 47 | 57 | 67 | 81–82 |

  Being active pays off, and fighting carelessly does not. No game value was changed.

## 17. Alliance territory (22.12.2026)

Spec `docs/superpowers/specs/2026-12-22-alliance-territory-design.md`, plan
`docs/superpowers/plans/2026-12-22-alliance-territory.md`, decisions E-55 to E-58. The owner left the decisions to the
implementer; the spec lists them. Table `outpost` and column `rally.versus_alliance` went directly into `V001__init.sql`.

- Nine fixed outposts from `balance.json`, created by the spawn job. `engine/Outposts.kt` holds everything about them:
  owner, bonuses, land, battle time, attack rules, garrison, horde and the view for the client.
- Bonuses go into the same `Bonuses` sum as research and alliance progress. All members are settled before an outpost
  changes hands. `PlayerState.allianceBonuses` carries everything the alliance gives, so the dialogs now also count the
  production bonus of the alliance progress, which they had left out.
- Taking is a rally. The winning marches become `GARRISON` marches in place. A rally remembers whether it was sent against
  zombies or an alliance and turns back if that changed meanwhile.
- The horde is a recurring event on Sunday 12:00. After downtime it runs once.
- Client: land tinted in the relation colour, outposts with a sprite per bonus, tile dialog, alliance tab "Gebiet", warnings
  with the outpost's name. A waiting rally now says "Aufbruch in" instead of a wrong arrival time. The tab bar no longer
  overflows when a counter is shown.
- Fixes after the independent review (nine findings, none critical, all fixed):
  - Two friendly alliances could avoid every horde by giving up, taking and giving up again. The lock is now kept per
    alliance (table `outpost_lock`), and the threat only falls after a full week in the hands of the zombies.
  - Marches of the former holder that were still on the way took places in the new garrison.
  - A rally that was already waiting ignored the lock, and members were warned of their own rally.
  - A site removed from `balance.json` stayed on the map until the next spawn job and would have crashed the app. A changed
    day or hour of the horde only counted after the next horde. Both are handled at server start now.
  - The validator refuses combat bonuses on outposts and a garrison smaller than a full rally.
  - Recalling a garrison did not update the other members, and a text said "24.0 Stunden".
- End-to-end run over HTTP against a local server with five accounts and two alliances (28 checks): taking from zombies,
  garrison, attack in the battle time, one attack per evening, warning, no relocation into foreign land, horde won and lost,
  gifts, giving up with lock, restart.
- Android test of the territory in two new throwaway emulators (Android 17 and Android 12), signed release APK over HTTPS and
  WSS with two members of one alliance: rally from the app, joining on the second phone, garrison, sending home, recall,
  warning, attack repelled, outpost lost and retaken, horde with gift, giving up with lock, foreign land, airplane mode,
  server restart. No crash. Found and fixed:
  - An open outpost dialog kept the old garrison after a repelled attack (`aRepelledAttackUpdatesTheOtherMembers`).
  - The font has no arrow, so march titles had a gap (`fontsCanDrawEveryText`), and long titles were cut off.
  - The rally dialog grew by a line when choosing troops and pushed its button half out of view.
  - Every server restart with players online logged "Unerwarteter Fehler" (`stoppingWithPlayersOnlineLogsNoError`).
- `balance.json` in a running world: 15 different changes with a restart and eight more days each, no crash. The rules are in
  `docs/OPERATIONS.md`.

## 18. Own balance values and test coverage (22.12.2026)

- `balance.json` of a server only holds the admin's own values and is merged over `DefaultBalance.JSON` (E-59). New default
  values arrive with every update. A typo, a wrong type or an invalid value stops the server with a message that names it.
- Question behind the new tests: 254 tests looked few for this many rules. Measured with small deliberate mistakes in the code of
  `server` and `shared` (a comparison turned around, a call left out, another return value) that the tests should notice:

  | | before | after |
  | --- | --- | --- |
  | Tests | 254 | 349 |
  | Executed lines | 91.0 % | 97.1 % |
  | Deliberate mistakes noticed | about 51 % | about 70 % |

  The last row comes from about 2,900 mistakes, 500 of the unnoticed ones were checked again with more tests (±2 points). Many
  of those left are doubled safety checks, exact boundaries or a refresh that another call already sends. Not each one was examined.
- New tests: access rules of every HTTP route (`ApiAccessTest`), battles down to the last unit (`BattleFlowTest`), life between
  players (`SocialFlowTest`), admin commands and engine errors (`AdminTest`), map and marches (`MapFlowTest`), rallies
  (`RallyTest`), leaving and deletion (`LeavingTest`), nightly jobs (`JobsTest`), limits of the formulas (`RuleLimitsTest`), every single number of the balance
  (`BalanceAndDtoTest.everyNumberIsChecked`).
- `RandomPlayTest` lets eight players and a spectator do random things and checks the basic rules after every step: nothing
  negative, no unit lost or created, no two objects on a tile, a refused command changes nothing, and every app knows the
  current state. Other games: `RANDOM_PLAY_SEED=1000 RANDOM_PLAY_GAMES=5 ./gradlew :server:test --tests '*RandomPlayTest'`.
- Bugs found on the way, all in what the apps showed, none in the rules themselves. Each has a test that failed first:
  - Allies kept seeing an open help request after its timer was cancelled or finished with speed-ups.
  - The attack warning at the target and the reinforcement at the host stayed after the march had turned back.
  - Marches kept the old alliance colour or name on other maps after joining, leaving or renaming.
  - A march kept its old size on other maps after losses.
  - When the host left the alliance, a reinforcement on its way jumped to the host's base before turning back.
- The validator now also refuses invalid start troops, start items and a missing HQ at the start, and non-positive effects of
  barracks, laboratory, rally point and alliance center, relocation levels and chest amounts.

## 19. First release is 0.1.0 (24.12.2026)

- `ruinborn.versionName` 0.1.0 instead of 1.0.0, `versionCode` 100. Migrations start after 0.1.0 (E-44).
- `jpackage` (JDK 25) refuses macOS versions that start with 0 and the Compose plugin passes the version on unchecked, so
  the macOS package carries the `versionCode` (E-31). Only the release workflow can prove it, there is no Mac here.

## 20. Display edges (24.12.2026)

- First test on a real phone: rounded corners cut off parts of the top and bottom bar. libGDX only knows cutouts and the app
  used neither. `SafeArea` computes the smallest margin at which the rounded bars fit into the display corners (E-60).
- Desktop option `--edges CUTOUT:CORNER` simulates such a display for screenshots.
- Version 0.1.1.

## 21. Faster marches (24.12.2026)

- March times cut to at most 5 seconds per tile (E-61). Only values in `balance.json` changed.
- 60 day simulation with old and new values: normal player HQ 10/15/20 on day 9/18/32 before and 9/18/31 now, casual
  12/24/44 before and 12/24/43 now, active unchanged. The bots hunt once per login, so long sessions are not covered.
- The outpost tests use their own slow pace, because many of them need marches that are still on their way.

## 22. Version 0.2.0 after the first playtest (25.12.2026)

The owner played 0.1.1 and wrote down about twenty points. The result is E-62 to E-76.

**Game**

- March times, luck, first wins, relocation, heroes, HQ gifts, donations and the round limit as described in `DECISIONS.md`.
- `V002` adds columns and a table for invite codes. An update from 0.1.1 with running timers, marches, sessions, reports and
  chat was compared before and after: nothing got lost.
- The rule "a little more than 5 % more troops always win" got its own test and failed at the high tiers. Cause was the limit of
  20 rounds (E-75).

**Graphics**

- Buildings come from `tools/sprites` and are written one file per shape to `assets/building`. `:tools:paintScenery` paints ground,
  walls and small things of the base and the world map.
- `:tools:packTextures` makes `game.atlas` and `ui.atlas`. The small fonts are packed into the ui atlas, so texts and icons
  need no texture change.

**Performance**

- Measured with libGDX's GLProfiler: base 219 → 126 draw calls, base with dialog 256 → 158, map 102 → 69.
- CPU load in the emulator at about 60 frames per second (debug build): base 76 → 51 %, map 37 → 21 %, map zoomed far
  out 101 → 27 %. With the battery saver 30 frames per second. A real phone has not been measured.
- What helped: skip everything outside the camera, draw trampled ground and rings in their own pass, leave out bushes and rocks
  when zoomed far out.

**Lost connections**

- `ConnectionTest` runs the real client against the real server through `FlakyProxy`, a line that can be cut, frozen or broken
  in the middle of an answer. 8 of the first 14 tests failed with the old client, that is where E-76 comes from. One test plays
  with random faults and compares client and server at the end.
- Also checked in the emulator: airplane mode while playing and at the start, a server that restarts, a server that stops
  answering, the app in the background.
- Screenshots with several clients of one account found dialogs that stayed on "loading" after one failed request. They now use
  `GameDialog.fetch`.

464 tests in total. `deploy/test/run.sh` was not run, `deploy/` did not change.

## 23. First real server update (26.12.2026)

The update from 0.1.0 to 0.2.0 stopped at the backup step and brought 0.1.0 back. `install.sh` ran in `/root`, and `find` runs
as the service user, who may not enter that directory. The containers started in `/`, so the scenarios never saw it.

- The script now changes to `/` first. The scenarios start in `/root` with mode 0700.
- The rollback ran twice, because `set -E` fires the trap inside pipelines too. Now only the main shell rolls back.
- A failure before the new JAR was in place could restore the JAR of an even older version. `ruinborn-server.jar.prev` is now
  written before the service stops. A new scenario covers both.

## 24. Feedback on 0.2.0 (26.12.2026)

- The inventory opens single supply chests again, all of one resource, or all at once (E-77).
- Factory and rally point swapped places (E-78). The ground stays the same, both places have the same size.
- The march dialog for gathering was up to 890 units wide with 660 available, because two texts shared a row. The same search
  found the member list of the alliance for leaders, the profile with a long name and one name in the cosmetics list.
- The number on "Mehr" stayed after looking at the news. Base and map have a bar of their own, and only the visible one was
  updated. Now both are. A free lab no longer counts there (E-81), that number stayed until the next research.
- Numbers from 10,000 on are short: `12,3k`, `10,7M` (E-80).
- New tests use the real app without a window (E-79). They found the lost button, the wide dialogs and the stale number before
  the fixes. Adding a command or a dialog without an entry in these tests makes them fail.

Known gap: the server can send a reinforcement home on behalf of its host (`send-home`), but the app never had a button for it.

## 25. Nothing changes unnoticed (26.12.2026)

Every check, number and format was changed on purpose in a copy to see whether a test notices. Many did not:

- 14 of the 132 checks that could be switched off, 15 of 196 refusals never happened in any test.
- About half of the balance values, changed by 10 %.
- A renamed field in an answer. All tests use the same classes on both sides, so they changed together.

Three new tests close these gaps (E-82):

- `RejectionTest` triggers the missing refusals and checks that the player's state stays the same. Two are left out: one needs a
  server that is just shutting down, the other cannot be reached because an earlier check always refuses first.
- `GameNumbersTest` compares all balance values and 750 computed ones with `numbers.txt`.
- `CompatibilityTest` compares with `compat/0.2.0.json`, recorded with the code of the tag `v0.2.0`.

The same changes again: all 25 switched off or changed refusals, all 170 changed values and all 8 breaks of the formats are noticed.
Harmless additions (optional fields, new events, new error codes) pass.

Pictures are still not compared. A drawing mistake on the base or the map only shows up on screen.

## 26. More feedback on 0.2.0 (27.12.2026)

- The light at 7:48 looked like day. The clock was right, but dawn ended at 8:00 instead of starting then (E-83). Checked with
  screenshots at eleven times of the day.
- "1 abholen" opened two dialogs, the wrong one in front. The tasks in the menu always opened the daily ones, and the number at
  the alliance always led to the overview. Now every hint opens its tab (E-84). `NewsTargetTest` taps all of them.
- Handbooks can be given one by one or all together (E-85). Before, the button gave one but read as if it gave all.
- Gathering marches name the resource and show its icon (E-86).

## 27. Security audit (27.12.2026)

An audit of server, apps and install script found seven gaps, all reproduced against the built server or found in the code.
`SecurityTest` has a test for each of them that failed before the fix.

- One request or WebSocket message without a login could end the server, it ran out of memory (E-87).
- Ktor 3.6.0 accepts requests with two contradicting lengths. Raised to 3.6.3 (E-87).
- The login limit did not work for IPv6, and there was no limit per name. The old password could be guessed with a stolen
  session, and the duration of a login told which names exist (E-88).
- Former admins kept their role, and a WebSocket stayed open after its session had ended (E-89).

The tests for this found one more mistake: with a slow connection, logging out could show "Bitte erneut anmelden." Another
request was refused before the answer to the logout arrived. The app now ignores that while it logs out.

Not changed: a WebSocket without a login is still opened and then closed with code 1008. The apps in use and `ApiAccessTest`
rely on it, and with the limit for its size it does no harm.

## 28. Second look (27.12.2026)

The whole server and all dialogs were read again. Nine mistakes could be reproduced, each has a test that failed before the fix.

- Restoring an old backup replaced the newer ones, and a long downtime pushed all real backups out of the rotation (E-90, `BackupTest`).
- Reinforcements of offline players fought without a finished hospital, so their wounded died (E-92, `BattleFlowTest`).
- Accounts that never came back after a new world were never deleted, and `/ban` failed for them (E-91, `NewWorldAccountsTest`).
- A base that reached HQ 15 or HQ 10 while its player was away stayed out of reach, on the server and on the map (E-92,
  `FairnessFlowTest`).
- The alliance dialog lost everything typed with every change of the game, and the chosen way to join with it. Its fields now survive a
  rebuild and keep the keyboard (`GameDialog.field`, `AllianceFormTest`).
- Very long bans overflowed and banned nobody, alliance names with umlauts were not unique, and the app thanked for a report the server
  had refused.

## 29. Playing alone (27.12.2026)

The game is made for many but will often be played by few. The owner wants nothing important to need a group.

- Outposts held by zombies can be attacked with a single march (E-93, `OutpostAttackTest`, `OutpostAttackDialogTest`). It shares the
  battle with the rally. The app rates the fight beforehand like against zombie groups.
- The threat has a limit per outpost level (E-94, `HordeLimitTest`). Before, every alliance lost every outpost in the end.
- "Kamerad", the won defense and the next goal work without other players (E-95, `SoloGoalsTest`, `NextGoalTest`).
- Rejected by the owner: several marches of one player in one rally, and zombies that keep their losses after a won defense.

Checked with a real server and the desktop app: an alliance of one, a lost and a won attack, the garrison afterwards.

## 30. Update rehearsal (27.12.2026)

A server built from the tag v0.2.0, with three players, was updated to the current state by the real `install.sh`, started in `/root`.
A local stand-in for GitHub served the files. Docker was not available, so this ran in a namespace with a `systemctl` stub.

- The script of 0.2.0 fails from `/root` as reported, the current one does not. Bases, troops, reports, chat and sessions were
  the same afterwards.
- A broken release, a missing `install.sh` and a `balance.json` the new server refuses all ended with 0.2.0 running again.
- A connection lost right after the service was stopped left the server off. Fixed (E-96) with a new scenario.
- The client code of 0.2.0 registered, built, fought, chatted and read its reports on the new server.

## 31. Feedback on 0.3.0 (27.12.2026)

- The inventory opens all supply chests of one size at once (E-97, `InventoryTest`).
- Emergency recall: brings attack and gathering marches home within 3 seconds (E-98, `EmergencyRecallTest` on both sides).
- The hospital in the base shows its wounded and warns when space runs out (E-99, `HospitalTest`).

## 32. Review of code and game (28.12.2026)

The whole repository was read again: server, apps, install script and, for the first time, the rules as a player would try to get around
them. Nothing gave access to other accounts or to the server. Every finding was reproduced before it was fixed, the tests failed first.

- Rules: `LoopholeTest` (E-101 to E-107), `NestTimesTest` (E-108), `CounterTriangleTest` (E-111).
- Server: `DowntimeTest` (E-110, E-118), `SmallServerFixesTest` (E-109, E-112, E-113).
- Heroes: `HermesTest` (E-117).
- App: `AppFixesTest` (E-112 to E-114), `MarchHelpTest` (E-115).
- Install script: scenario `recover` (E-116). Docker was not available, so all three scenarios ran in a namespace like in section 30.
  One mistake only showed up there: an interrupted update that worked after all would have been taken back weeks later.
- Simulation of 33 days with the old and the new values: the same result to the last number, normal player HQ 10/15/20 on day 7/16/26. The
  bots only train infantry and fight zombies, so it says nothing about players with many vehicles. For them `numbers.txt` shows about 7 %
  more losses against zombies.

Known and left as it is: from level 8 on the alliance center allows more helps than an alliance has members, only the space for
reinforcements grows (level 20: 21,000 units, level 100: 101,000).

## 33. Fields, zombie levels and the map boss (28.12.2026)

Plan and design: `docs/superpowers/plans/2026-12-28-map-boss.md` and `docs/superpowers/specs/2026-12-28-map-boss-design.md` (E-119 to E-124).

- Fields: `FieldRemnantTest`, `FieldFightTest`, `FieldFightDialogTest`. Hospital warning: `HospitalWarningTest`.
- Zombies: `ZombieLevelsTest`, `ZombieMigrationTest`. The figures moved from the approved draft into `tools/sprites/zombies.py`.
- Boss: `BossRulesTest`, `BossPlanTest`, `BossFightTest`, `BossRandomTest`, `BossDialogTest`.
- The atlas `game` was full. Frames the app never shows are gone (dying figures, most of the old big zombie), and packing now fails if it
  needs a second page. The boss has its own two pictures.
- Player scripts: `ruinborn.py` knows the new zombie values (`ZombieTest`). Installed neighbours have to be updated with the server.
- Bars inside rounded labels (boss, timers, hospital) have round ends now: `LabelBarsTest`.
- Simulation of 60 days: normal player HQ 10/15/20 on day 7/15/26, all targets met. The bots do not fight the boss.
- `longrun.py`: HQ 100 after 5.3 instead of 5.1 years for the normal player. Groups of the same strength give up to 40 % less loot between
  HQ 44 and 70, at level 30 it is the same as before.
- Found in the Android emulator and fixed, `BossOnThePhoneTest`: a tap on the figure of the boss opened the tile behind it (the same for roofs,
  heads and names of everything else), an open march dialog did not notice that its target was gone, and the badge of a battle covered the
  face of the boss. At night the light of a battle stayed until the next battle.
- Older and also fixed: libGDX 1.14.2 never ends rebuilding frame buffers (`GLFrameBuffer.invalidateAllFrameBuffers`) after Android has
  thrown away the graphics context. The light of the night is the only frame buffer, so the app frees it whenever it pauses.

## 34. World, fortresses, statistics, healing and upgrades (29.12.2026)

Plan and design: `docs/superpowers/plans/2026-12-29-world-and-fortresses.md` and `docs/superpowers/specs/2026-12-29-world-and-fortresses-design.md`
(E-125 to E-137). The pictures were drawn and approved before building.

- Rules: `HealingRulesTest`, `LightWoundsTest`, `UpgradeTest` (with random orders), `StatsTest`, `FieldFightTest`, `BossFightTest`.
- World: `WorldPlanTest`, `PlacementTest`, `ArrangeWorldTest` (a world of 0.3.0 with marches on their way).
- Pictures: `WorldPictureTest`, `BasePictureTest`. Run on the state before, the second one names every tower that stood in front of its wall.
- App: `UpgradeDialogTest`, `RankingsTest`, `ProfileTest`, `WorldMapTest`.
- One atlas for everything on the map. The city now needs about 20 instead of 35 draw calls, however many are marching. The app grew by 4.9 MB.
- Migration: `OldWorldTest` starts with a world that the server of 0.3.0 has written itself. In the review 11 more of them went through.
- Update tried with both real server JARs: a world played over HTTP on 0.3.0 was stopped with orders and marches running, then started with 0.4.0.
  Sessions, buildings, troops, orders, marches, reports, chat and alliance were the same, two bases on roads moved with a message. The way back with
  the backup works too, and a `balance.json` with a removed value stops the new server before it touches the database.
- Two fresh reviews, one of the server and one of the app, found among other things: a boss rally ignored who had left the alliance, one failing
  step at the start undid all others, lamps hung above their towers, tall buildings vanished at the edge of the display. All fixed with tests.
- Simulation of 28 days: normal player HQ 10/15/20 on day 7/14/24, before 7/15/26. HQ 20 is one day earlier than the target of day 25 to 36, because
  won fights cost less now. The owner does not mind a few days. `longrun.py`: HQ 100 after 5.3 years as before.
- Tried in the Android emulator (Android 17): login, base with a fortress, map, back from the background, dialogs.
- `RandomPlayTest` with seed 10 found an old mistake: whoever joined another alliance still counted as an open request at the first one.
- What this repository called 0.4.0 and 0.5.0 was never published. Both are part of 0.4.0 now.

## 35. Realistic pictures and a living world (30.12.2026)

Plan and design: `docs/superpowers/plans/2026-12-30-living-world.md` and `docs/superpowers/specs/2026-12-30-living-world-design.md` (E-138 to E-148).
The owner played a test app with the new pictures for a day before the rest was built.

- Pictures: path tracer in C++, all models, ground, city, outposts, places and icons rendered anew.
- Movement: people, all kinds of zombies and the boss with whole steps and 16 headings, battles as scenes, gate, guards, searchlights, builders, shooters,
  crews in the jeeps, flags, smoke, fire, crows, wind turbine, light on the water.
- Streets: four kinds in the city, roads of the base with edges in every stage. The tile plan did not change with them.
- Tests: `MotionTest`, `FightTest`, `RanksTest`, `WatchTest`, `BaseWaysTest`, `LivingWorldTest`, `MapMotionTest`, `LaterTest`, `IntroOnceTest`, `FramePaceTest`, `SceneryTest` (first tests
  of the module `tools`). No existing test was changed.
- `BaseWaysTest` found old mistakes: a way led through a tree, a hut and a rock, workers stood in each other at a crossing, the jeep ran over people.
- `SceneryTest` found crates, lamps and a container that stood on the wider roads of the last stages.
- Pink dots on one roof came from the palette, not from the model (E-146).
- An independent review of the finished code found twelve mistakes, all of them fixed with a test: a crash when the estimated server time steps back during a
  fight, rallies that jumped to another side, marches that a later fight on the same tile called back, zombies that defended outposts of an alliance,
  figures that vanished at the end of a fight, a wind turbine without blades and some more.
- Intro film: `tools/film` with a renderer, faces and seven shots, `IntroFilm` plays it at the very first start. The film itself is rendered by the owner
  on a faster computer, until then the app starts without it. Rebuilt with Blender later (E-150), the finished video lies in `android/src/main/assets`.
- All scenes checked for whether they make sense (E-149). Shooters aimed past their targets in seven of eight looks, somebody hammered on the plants of
  an acre, a settler turned her back to the fire and three stood around one that was no longer there, soldiers of the film fired towards the family.
  Tests: `PracticeTest`, `ShootingRangeTest`, additions to `BaseWaysTest` and `MapMotionTest`, and the first tests in Python for models and film.
- The steel fields became scrapyards, the richest one with a crane on tracks (`scrapyard.py`). `test_scrapyard.py` checks that its load does not hang over the worker.
- The intro was filmed once more, this time in Blender (E-150). The tests of its script found a camera that stood in an undead, a car that jumped and a gate that
  opened too late. Looking at hands from close up found fingers that bent backwards, and a long search for cloth that tore ended at finger bones that had grown
  to several meters because of rounding errors.
- Two more mistakes came up on the way: holes in three roofs from the palette (E-146), and headlights in the film that were too weak to be seen.
- `RankingsTest.aLateAnswerLeavesTheShownListAlone` can fail on a busy computer: it expects two requests that run at the same time in a fixed order.

## 36. Minigame "Zombie-Säuberung" and weekly zombie attack (31.12.2026)

In the code and in the plans they are called `siege` and `alarm`, in the plans and the design also "Abwehr" (E-154).

Plans and design: `docs/superpowers/plans/2026-12-30-siege.md`, `2026-12-30-siege-alarm.md` and `docs/superpowers/specs/2026-12-30-siege-design.md` (E-151
to E-162). Rules, numbers and pictures came from a prototype the owner had played, the server part was built and reviewed in a copy while the pictures of
section 35 were still in work.

- Rules in `shared/.../siege`: 30 recorded runs of the prototype and 28 runs in sections come out the same down to the last bit (`SiegeGoldenTest`,
  `SiegeSectionGoldenTest`), on the JVM and in the Android emulator.
- Server: `SiegeRunTest`, `SiegeCheatTest`, `SiegeRefereeTest`, `SiegeRankingTest`, `AlarmPlanTest`, `AlarmOutcomeTest`. Ten faults put in on purpose were all noticed,
  twice.
- Against cheating the seeds come in sections (E-158). The owner asked for more than a time limit.
- App: `SiegeSessionTest` and `SiegeReporterTest` for a run that is left, killed or cut off from the server at any point, `SiegeScreenTest`, `SiegeDialogTest` and
  `AlarmTest` with real taps, `SiegePainterTest` for order, places and at most eight render calls, `HordeTest` for the crowd before the gate.
- Two more shuffles in the daily reset changed none of the existing server tests.
- All windows looked at in full size on a long and a short display. That found a card that was wider than its place, a text cut off on the button for the next
  wave and a button that left the window at the end of a lost alarm. The last two have tests now.
- `longrun.py`: with every alarm won HQ 100 comes about two percent earlier.
- Tried in the Android emulator (Android 16) against a real server: a run, closing the app and going on, the background, an alarm from the banner to the
  first attempt. The landscape needed more than four seconds there because every pixel was read on its own through JNI. In blocks it takes about 0.35 s.
- A fresh review of alarm and app found nine mistakes, all fixed with tests: a run replaced on another device was praised as a record, two taps started two runs, a late
  answer opened the field although the player had left, a lost alarm could be shown as won, native memory of cancelled landscapes was never freed and some
  smaller ones. Each fix was broken once on purpose to see that a test notices.

## 37. Test of 0.5.0 before the release (31.12.2026)

A server of 0.4.0 with six accounts and marches on their way was updated with `install.sh`, the neighbours played against the new server, the app ran on
Android 12 and 16. What that found is fixed:

- Since Android 14 the switch for messages stayed off at the first try although everything was allowed: the answer to the first question comes right before
  `onResume`, which was taken for the way back from the settings (`HomeAlarms`). The module `android` has no tests, so this was only checked in the emulator.
- A short look into the app or a start without a connection threw away all planned messages (`HomeLeavingTest`).
- After a restart of the phone Android builds the window anew right after the very first start. The intro film was over then without having been shown (`IntroOnceTest`).
- A march without survivors was announced as "Deine Truppen sind zurück", and after a won fight for a field the message came hours too late: the app did not
  count what the winner takes over, and did not see that he goes home without the machines for the field (`HomecomingTest`).
- „Welle 1 starten“ and „Jetzt rufen +10“ were cut off on displays with round corners (`SiegeCallButtonTest`).
- The gift button of the old account stayed after logging out (`HudBarsTest`), shields that protect are „der Schild“ everywhere, one text key was there twice
  (`AssetsTest`).
- `MapMotionTest.theTurbineOfTheResearchCenterTurns` waited 0.4 s for a picture that is decoded in the background and failed on a busy computer. It now waits
  until the picture is there. All its checks are unchanged.

## Open items (after the v1 scope of this stage)

1. Balancing with beta data (M6). Simulation and findings exist (E-20). Watch how much zombie hunting in
   long sessions brings now that marches are short (E-61). Watch the strength of hordes and
   the battle time (section 17), no real alliance has fought for an outpost yet.
2. Testing on real Android devices (so far only the emulator) and beta with friends (M6).
3. Create the release signing key and add the four `RUINBORN_*` repository secrets (docs/OPERATIONS.md, Releases), then
   publish a pre-release to run `release.yml` for real (Windows and macOS packages are only built there).
