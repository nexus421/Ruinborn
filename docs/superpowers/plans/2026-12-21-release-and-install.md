# Release and one-step server install: implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A published GitHub release carries a signed APK, desktop apps with bundled Java, the server JAR and an
install script that sets up or updates a hardened Ruinborn server on Debian 13 in one command.

**Architecture:** Version numbers come from `ruinborn.versionName` only. The server learns a `proxy` setting and
rejects everything that does not come through it. The client asks the player for the server address and binds the
session token to that address. `lwjgl3` is packaged per OS with the Compose Multiplatform Gradle plugin (fallback:
plain `jpackage`). `deploy/install.sh` installs and updates. `release.yml` builds and attaches everything.

**Tech Stack:** Kotlin 2.4.20, Gradle 9.8, Ktor 3.6, libGDX 1.14.2, Compose Multiplatform Gradle plugin (latest
stable at implementation time), Bash, systemd, GitHub Actions, shellcheck, Docker (script test only).

**Spec:** `docs/superpowers/specs/2026-12-21-release-and-install-design.md`

## Global Constraints

- **Never `git commit` or `git push`.** The owner commits himself. "Stage" steps mean `git add -- <paths>`. Stage every
  new file right after creating it.
- The concept is binding: Task 1 updates it before any code changes. Deviations get `docs/DECISIONS.md` entries from
  E-29 on and lines in concept section 20.
- Repo conventions from `CLAUDE.md`: `runCatching` instead of `try/catch`, `.not()` instead of `!`, KDoc and comments
  in English, all client texts in `assets/i18n/strings.properties` (German), new DTO fields with defaults,
  `commonMain` without `java.*`.
- Server and `lwjgl3` stay Java 25 (Corretto 25 toolchain). `shared`, `client`, `core` stay JVM 17.
- `proxy` default `"127.0.0.1"`; `null` disables the checks (dev only).
- `versionCode = major * 10000 + minor * 100 + patch`; minor and patch must be ≤ 99.
- Release asset names (fixed, versionless): `ruinborn-server.jar`, `ruinborn.apk`, `install.sh`,
  `ruinborn-linux.deb`, `ruinborn-linux.tar.gz`, `ruinborn-windows.msi`, `ruinborn-macos.dmg`, each plus
  `<name>.sha256`.
- Paths on the server: `/opt/ruinborn/ruinborn-server.jar`, `/opt/ruinborn/VERSION`, `/etc/ruinborn/config.json`
  (0640 root:ruinborn), `/var/lib/ruinborn/{ruinborn.db,balance.json,backups/,apk/ruinborn.apk}` (0700 ruinborn).
- Config/balance errors exit with code 78 (`RestartPreventExitStatus=78`).
- GitHub Actions pinned to commit SHAs (look up the current SHAs of the versions `build.yml` uses).
- Releases URL for desktop update hints: `https://github.com/nexus421/Ruinborn/releases/latest`, Gradle property
  `ruinborn.releasesUrl`.

## Review Focus

1. A player types the address with spaces, a trailing `/`, upper case or without `https://` → normalized, or a clear
   German error, never a crash or a request to a half-typed host (tests in Task 4).
2. The proxy appends to an `X-Forwarded-For` that the player already filled (`"1.2.3.4, 203.0.113.9"`) → the server
   uses `203.0.113.9`, so faking the header does not escape the login limit (test in Task 3).
3. The peer is IPv6 loopback in another spelling (`0:0:0:0:0:0:0:1`) or the proxy is `::1` → treated like `::1`
   (test in Task 3).
4. A download breaks or a checksum is wrong during an update → the running server is untouched (test in Task 6).
5. A player switches from server A to server B → no request to B carries A's token (test in Task 4).

---

### Task 1: Concept and decisions first

**Files:**
- Modify: `Ruinborn – Spielkonzept v1.md` (sections 12, 13, 16, 20)
- Modify: `docs/DECISIONS.md`

- [ ] **Step 1:** In the concept, section 12: the login screen has a server address field; the token belongs to one
  server. Section 13: `versionCode` is computed from `versionName`; desktop apps are packaged per OS with bundled Java.
  Section 16: replace the manual Incus setup with the install script (Java 25 must be preinstalled, no container is
  created), new paths (`balance.json` under `/var/lib/ruinborn`), the `proxy` key, release assets, update and rollback.
  Keep the German style of the concept.
- [ ] **Step 2:** Add section 20 lines and `docs/DECISIONS.md` rows E-29 to E-35:
  E-29 server address entered by the player, token bound to it; E-30 `proxy` key with last `X-Forwarded-For` entry
  and loopback only for `/api/health` when the proxy is remote; E-31 `versionCode` computed, `latestClientVersion`
  defaults to the server's own; E-32 release assets and desktop packaging (no paid signing, macOS Apple Silicon
  only); E-33 install script (Java preinstalled, no container, rollback of JAR and database, no downgrade);
  E-34 `balance.json` moved to `/var/lib/ruinborn`; E-35 exit code 78 for config and balance errors.
- [ ] **Step 3:** Stage both files.

### Task 2: Computed versionCode and server build info

**Files:**
- Modify: `gradle.properties` (remove `ruinborn.versionCode`; set `ruinborn.serverUrl` comment: dev default only)
- Modify: `build.gradle.kts` (root)
- Modify: `core/build.gradle.kts` (`generateBuildInfo`)
- Modify: `android/build.gradle.kts`
- Modify: `server/build.gradle.kts` (new `generateServerBuildInfo`)
- Create (generated): `server/build/generated/buildinfo/bayern/kickner/ruinborn/server/ServerBuildInfo.kt`

**Interfaces:**
- Produces: root extra property `rootProject.extra["ruinbornVersionCode"]: Int`; generated
  `object ServerBuildInfo { const val VERSION_CODE: Int; const val VERSION_NAME: String }` in package
  `bayern.kickner.ruinborn.server`; `BuildInfo.VERSION_CODE` in `core` from the same value; new
  `BuildInfo.RELEASES_URL: String` from `ruinborn.releasesUrl` (add the property to `gradle.properties`).

- [ ] **Step 1:** In the root `build.gradle.kts`, compute the code from `ruinborn.versionName`: split `MAJOR.MINOR.PATCH`,
  fail the build with a clear message if the format is wrong or minor/patch > 99, store it in `extra`.
- [ ] **Step 2:** Use it in `core` (`generateBuildInfo`), `android` (`versionCode`) and the new server task (registered
  like `core`'s, output dir added to `sourceSets.main`, `compileKotlin` depends on it).
- [ ] **Step 3: Verify**
  Run: `./gradlew :core:generateBuildInfo :server:generateServerBuildInfo && grep -h VERSION_CODE core/build/generated/buildinfo/bayern/kickner/ruinborn/client/BuildInfo.kt server/build/generated/buildinfo/bayern/kickner/ruinborn/server/ServerBuildInfo.kt`
  Expected: both show `= 10000`.
  Run: `./gradlew help -Pruinborn.versionName=1.100.0`
  Expected: build fails with the format message.
- [ ] **Step 4:** Stage the changed files.

### Task 3: Server `proxy`, version default, exit code 78

**Files:**
- Create: `server/src/main/kotlin/bayern/kickner/ruinborn/server/api/ProxyGuard.kt`
- Modify: `server/src/main/kotlin/bayern/kickner/ruinborn/server/ServerConfig.kt`
- Modify: `server/src/main/kotlin/bayern/kickner/ruinborn/server/App.kt` (install the guard plugin first)
- Modify: `server/src/main/kotlin/bayern/kickner/ruinborn/server/api/Routes.kt` (`clientIp()` delegates to `ProxyGuard`; `/api/version` uses `effectiveLatestClientVersion`)
- Modify: `server/src/main/kotlin/bayern/kickner/ruinborn/server/Main.kt` (exit code 78)
- Modify: `dev/config.json` (`"proxy": null`)
- Test: `server/src/test/kotlin/bayern/kickner/ruinborn/server/ProxyGuardTest.kt`

**Interfaces:**
- Consumes: `ServerBuildInfo.VERSION_CODE` (Task 2).
- Produces:
  - `ServerConfig.proxy: String? = "127.0.0.1"`, `ServerConfig.latestClientVersion: Int? = null`,
    `val ServerConfig.effectiveLatestClientVersion: Int` (= `latestClientVersion ?: ServerBuildInfo.VERSION_CODE`).
  - `object ProxyGuard { fun allowed(peer: String, path: String, proxy: String?): Boolean; fun clientIp(peer: String, forwardedFor: String?, proxy: String?): String }`
  - `const val EXIT_CONFIG = 78` in `Main.kt`.

- [ ] **Step 1: Write the failing tests** in `ProxyGuardTest`:

```kotlin
@Test fun loopbackProxyAllowsLoopbackOnly() {
    assertTrue(ProxyGuard.allowed("127.0.0.1", "/api/state", "127.0.0.1"))
    assertTrue(ProxyGuard.allowed("0:0:0:0:0:0:0:1", "/api/state", "127.0.0.1"))
    assertFalse(ProxyGuard.allowed("192.168.1.20", "/api/state", "127.0.0.1"))
}
@Test fun remoteProxyAllowsOnlyItAndHealthFromLoopback() {
    assertTrue(ProxyGuard.allowed("10.0.0.5", "/ws", "10.0.0.5"))
    assertTrue(ProxyGuard.allowed("127.0.0.1", "/api/health", "10.0.0.5"))
    assertFalse(ProxyGuard.allowed("127.0.0.1", "/api/state", "10.0.0.5"))
    assertFalse(ProxyGuard.allowed("10.0.0.6", "/download/ruinborn.apk", "10.0.0.5"))
}
@Test fun nullProxyAllowsEverything() = assertTrue(ProxyGuard.allowed("203.0.113.9", "/api/state", null))
@Test fun clientIpUsesLastForwardedEntryFromProxyOnly() {
    assertEquals("203.0.113.9", ProxyGuard.clientIp("127.0.0.1", "1.2.3.4, 203.0.113.9", "127.0.0.1"))
    assertEquals("192.168.1.20", ProxyGuard.clientIp("192.168.1.20", "1.2.3.4", "10.0.0.5"))
    assertEquals("127.0.0.1", ProxyGuard.clientIp("127.0.0.1", "  ", "127.0.0.1"))
    assertEquals("::1", ProxyGuard.clientIp("::1", null, "::1"))
}
@Test fun configRejectsNonIpProxy() =
    assertTrue(baseConfig().copy(proxy = "proxy.example.com").problems().any { "proxy" in it })
@Test fun latestClientVersionDefaultsToServerBuild() =
    assertEquals(ServerBuildInfo.VERSION_CODE, baseConfig().effectiveLatestClientVersion)
```

  (`baseConfig()` builds a valid `ServerConfig` like `TestWorld` does.)
- [ ] **Step 2: Run** `./gradlew :server:test --tests '*ProxyGuardTest*'` → fails to compile (no `ProxyGuard`).
- [ ] **Step 3: Implement.** `ProxyGuard` compares addresses with `InetAddress.getByName` on IP literals only
  (no DNS). A loopback `proxy` matches any loopback peer. `ServerConfig.problems()` rejects a `proxy` that is not an IP
  literal and a `minClientVersion` above `effectiveLatestClientVersion`. A Ktor application plugin answers 403 with
  `ErrorCode.FORBIDDEN` (message "Zugriff nur über den Proxy.") when `allowed` is false, before
  any route. `Main.kt` uses `EXIT_CONFIG` for missing/invalid config and invalid balance.
- [ ] **Step 4: Run** `./gradlew :server:test` → all server tests pass (existing tests use loopback peers).
- [ ] **Step 5:** Stage the new and changed files.

### Task 4: Server address in the client

**Files:**
- Create: `client/src/commonMain/kotlin/bayern/kickner/ruinborn/client/net/ServerAddress.kt`
- Create: `client/src/commonMain/kotlin/bayern/kickner/ruinborn/client/ServerSelection.kt`
- Modify: `client/src/commonMain/kotlin/bayern/kickner/ruinborn/client/GameClient.kt` (`useServer`)
- Modify: `core/src/main/kotlin/bayern/kickner/ruinborn/client/RuinbornGame.kt` (prefs wiring, no version check before an address exists)
- Modify: `core/src/main/kotlin/bayern/kickner/ruinborn/client/screen/LoginScreen.kt` (server field)
- Modify: `core/src/main/kotlin/bayern/kickner/ruinborn/client/dialog/Common.kt` and `ui/Hud.kt` (desktop update link)
- Modify: `lwjgl3/src/main/kotlin/bayern/kickner/ruinborn/lwjgl3/Lwjgl3Launcher.kt`, `android/src/main/kotlin/bayern/kickner/ruinborn/android/AndroidLauncher.kt`
- Modify: `assets/i18n/strings.properties`
- Test: `client/src/commonTest/kotlin/bayern/kickner/ruinborn/client/ServerSelectionTest.kt`

**Interfaces:**
- Produces:
  - `sealed interface ServerAddress { data class Ok(val url: String) : ServerAddress; enum class Error : ServerAddress { EMPTY, NOT_HTTPS, INVALID } }`
    and `fun parseServerAddress(input: String): ServerAddress`.
  - `interface KeyValueStore { fun get(key: String): String?; fun put(key: String, value: String?) }`
  - `class ServerSelection(store: KeyValueStore) : TokenStorage { val server: String?; fun select(url: String) }`.
    Keys `server` and `token`. `select` with a different URL removes the token first.
  - `GameClient.useServer(url: String)`: calls `ServerSelection.select`, sets `api.baseUrl`, clears `api.token`.
  - `LaunchOptions.serverUrl: String?` (null = use stored or prefill).

- [ ] **Step 1: Write the failing tests:**

```kotlin
@Test fun normalizesAddress() {
    assertEquals(ServerAddress.Ok("https://ruinborn.example.de"), parseServerAddress("  HTTPS://Ruinborn.Example.de/ "))
    assertEquals(ServerAddress.Ok("https://ruinborn.example.de"), parseServerAddress("ruinborn.example.de"))
    assertEquals(ServerAddress.Ok("https://example.de:8443/game"), parseServerAddress("https://example.de:8443/game/"))
}
@Test fun rejectsBadAddresses() {
    assertEquals(ServerAddress.Error.EMPTY, parseServerAddress("   "))
    assertEquals(ServerAddress.Error.NOT_HTTPS, parseServerAddress("http://ruinborn.example.de"))
    assertEquals(ServerAddress.Error.INVALID, parseServerAddress("https://"))
    assertEquals(ServerAddress.Error.INVALID, parseServerAddress("https://exa mple.de"))
}
@Test fun allowsHttpForLocalTesting() {
    listOf("http://localhost:8080", "http://127.0.0.1:8080", "http://10.0.2.2:8080").forEach {
        assertEquals(ServerAddress.Ok(it), parseServerAddress(it))
    }
}
@Test fun switchingServerDropsToken() {
    val s = ServerSelection(MapStore())
    s.select("https://a.example"); s.save("tok-a")
    s.select("https://a.example"); assertEquals("tok-a", s.load())
    s.select("https://b.example"); assertNull(s.load()); assertEquals("https://b.example", s.server)
}
```

  (`MapStore` is a small in-memory `KeyValueStore` in the test file.) Normalization rule: no scheme → prepend
  `https://`; scheme and host lower case; path kept, trailing `/` removed.
- [ ] **Step 2: Run** `./gradlew :client:jvmTest` → fails (missing types).
- [ ] **Step 3: Implement** the two files and `GameClient.useServer`.
- [ ] **Step 4: Run** `./gradlew :client:jvmTest` → passes.
- [ ] **Step 5: Wire the UI.** `PrefsTokenStorage` becomes a `KeyValueStore` over libGDX `Preferences`. Old
  installs have a token but no server, so `ServerSelection` drops a token without a stored server and those players
  log in once more. Login screen: "Server" field above the user name, prefilled from `ServerSelection.server`, else
  `LaunchOptions.serverUrl`, else `BuildInfo.SERVER_URL` (empty in release builds). On submit: parse, show the
  mapped German error (`login.server`, `login.server.empty`, `login.server.https`, `login.server.invalid`), call
  `useServer`, run `checkVersion`, then log in or register. At startup the version check and session resume run only
  if a server is stored. Desktop update hint and update dialog open `BuildInfo.RELEASES_URL` when
  `Gdx.app.type != Android`, otherwise the APK link as today.
- [ ] **Step 6: Run** `./gradlew :core:test :client:jvmTest :server:test` → passes (`AssetsTest` finds the new keys).
- [ ] **Step 7: Manual check:** `./gradlew :server:run --args="--config dev/config.json"` and
  `./gradlew :lwjgl3:run -Pruinborn.args="--screenshot /tmp/claude-login.png"` → the login shows the server field
  prefilled with `http://localhost:8080`; registering with invite `dev` works.
- [ ] **Step 8:** Stage the new and changed files.

### Task 5: Desktop packaging

**Files:**
- Modify: `gradle/libs.versions.toml` (Compose plugin, newest stable compatible with Kotlin 2.4.20; note the research
  date in the comment like the other entries)
- Modify: `lwjgl3/build.gradle.kts`
- Create: `lwjgl3/icons/ruinborn.ico`, `lwjgl3/icons/ruinborn.icns`, `lwjgl3/icons/ruinborn.png`
- Modify: `tools/sprites/` (small Pillow script `make_icons.py` that produces the three icons from
  `android/src/main/res/mipmap-xxxhdpi/ic_launcher.png`)

**Interfaces:**
- Produces: Gradle tasks `:lwjgl3:packageDistributionForCurrentOS` and `:lwjgl3:createDistributable`, outputs under
  `lwjgl3/build/compose/binaries/main/` (`deb/`, `msi/`, `dmg/`, `app/Ruinborn/`). Task 7 renames them to the asset
  names.

- [ ] **Step 1: Spike.** Apply `org.jetbrains.compose` to `lwjgl3` without any Compose dependency, configure
  `compose.desktop.application` (`mainClass`, `jvmArgs += "--enable-native-access=ALL-UNNAMED"`, `packageName =
  "Ruinborn"`, `packageVersion` from `ruinborn.versionName`, vendor, `licenseFile`, icons, Windows `upgradeUuid`
  (generate one UUID and keep it forever), `targetFormats(Deb, Msi, Dmg)`), then run
  `./gradlew :lwjgl3:createDistributable`.
  Expected: an app image under `lwjgl3/build/compose/binaries/main/app/Ruinborn/`. If the plugin demands the Compose
  compiler or runtime, or breaks the existing `run` task, switch to the fallback: a `jpackage` `Exec` task per format
  with the same outputs, and record that in E-32.
- [ ] **Step 2:** When building on macOS, add `-XstartOnFirstThread` to the JVM args.
- [ ] **Step 3:** Set the JDK modules from `./gradlew :lwjgl3:suggestModules` (or `jdeps`) explicitly.
- [ ] **Step 4: Verify on Linux:**
  Run: `./gradlew :lwjgl3:createDistributable && xvfb-run lwjgl3/build/compose/binaries/main/app/Ruinborn/bin/Ruinborn --screenshot /tmp/claude-desktop.png --shot-delay 3`
  Expected: exit code 0 and a PNG of the login screen (no `ClassNotFoundException` in the output).
  Run: `./gradlew :lwjgl3:packageDeb` → a `.deb` under `deb/`.
- [ ] **Step 5:** `./gradlew :lwjgl3:run` still works. Stage the changed and new files.

### Task 6: Install script

**Files:**
- Create: `deploy/install.sh`
- Create: `deploy/test/Dockerfile` (debian:13 + Corretto 25 from the Corretto apt repo + curl + python3)
- Create: `deploy/test/systemctl` (stub, see below)
- Create: `deploy/test/run.sh` (builds the JAR, serves fake release assets, runs the scenarios)
- Modify: `.github/workflows/build.yml` (add `shellcheck deploy/install.sh deploy/test/*.sh deploy/test/systemctl`)

**Interfaces:**
- Consumes: asset names and paths from Global Constraints; `ServerConfig` keys incl. `proxy` (Task 3); exit code 78.
- Produces: `install.sh [--public-url URL] [--admin NAME] [--proxy IP] [--port N] [--version vX.Y.Z]`, environment
  `RUINBORN_REPO` (default `nexus421/Ruinborn`) and `RUINBORN_BASE_URL` (overrides the whole download base, used by
  the test). Exit 0 on success, non-zero with a German message otherwise.

- [ ] **Step 1: Write the test scenarios** in `deploy/test/run.sh`. The container gets the stub as
  `/usr/local/bin/systemctl`: `daemon-reload`/`enable` do nothing, `start` reads `ExecStart` and `User` from the
  installed unit and runs it in the background as that user (pid file), `stop` kills it, `is-active` checks the pid.
  A `python3 -m http.server` serves a directory with `ruinborn-server.jar`, `ruinborn.apk` (dummy file) and their
  `.sha256`. Scenarios, each asserting with plain `test`/`grep`:
  1. First install with `--public-url https://ruinborn.test --admin anna`: exit 0, `/api/health` answers `ok`,
     `config.json` has a 32-hex `inviteCode`, `"proxy": "127.0.0.1"`, `"bindHost": "127.0.0.1"`, mode 0640, the
     summary printed the invite code once.
  2. Rerun with the same version: exit 0, `config.json` and the database unchanged (`sha256sum` before/after).
  3. Update to a "new" JAR: `VERSION` changed, `backups/before-update-*.db` exists, health ok.
  4. Wrong checksum on the served JAR: exit non-zero, the running server still answers, `VERSION` unchanged.
  5. Update to a JAR that exits immediately (a tiny JAR whose main exits 1): rollback, old `VERSION`, database equals
     the backup, health ok.
  6. `--version` older than installed: refused, nothing changed.
  7. `--proxy 10.0.0.5`: `bindHost` `0.0.0.0`, health still ok via loopback.
- [ ] **Step 2: Run** `deploy/test/run.sh` → fails (no `install.sh`).
- [ ] **Step 3: Implement `deploy/install.sh`** per design section 5: `set -euo pipefail`; checks (root, Debian 13,
  systemd, curl, sha256sum, `java` ≥ 25 via `java -XshowSettings:properties -version` → `java.specification.version`,
  print the Corretto apt commands if missing); download to a temp dir and verify before touching anything; first
  install vs. update by the presence of `/etc/ruinborn/config.json`; invite code from `/dev/urandom` (`od -An -tx1`);
  the unit embedded as a heredoc with the absolute `java` path; health check polls
  `http://127.0.0.1:<port>/api/health` for up to 60 s; rollback restores JAR and database; `VERSION` written last;
  keep 3 `before-update-*.db`. The target version is `--version` if given, otherwise the tag from the redirect target
  of `https://github.com/$RUINBORN_REPO/releases/latest` (`curl -sI`, `location:` header). With `RUINBORN_BASE_URL`
  set, `--version` is required and assets are read from `$RUINBORN_BASE_URL/<name>`. Versions compare numerically
  (`sort -V`) against `/opt/ruinborn/VERSION`.
- [ ] **Step 4: Run** `shellcheck deploy/install.sh` → no findings; `deploy/test/run.sh` → all 7 scenarios pass.
- [ ] **Step 5:** Stage the new and changed files.

### Task 7: Release workflow

**Files:**
- Create: `.github/workflows/release.yml`

**Interfaces:**
- Consumes: Task 2 (version), Task 5 (desktop outputs), Task 6 (`deploy/install.sh`, `deploy/test/run.sh`).
- Produces: the release assets from Global Constraints.

- [ ] **Step 1:** Job `check`: tag must equal `v` + `ruinborn.versionName`.
- [ ] **Step 2:** Job `server-and-android` (needs `check`, ubuntu): fail early with a clear message if any of
  `RUINBORN_KEYSTORE_BASE64`, `RUINBORN_STORE_PASSWORD`, `RUINBORN_KEY_ALIAS`, `RUINBORN_KEY_PASSWORD` is empty;
  decode the keystore to `$RUNNER_TEMP`; install platform 37 with `sdkmanager` if missing; run
  `./gradlew build :server:buildFatJar :android:assembleRelease -Pruinborn.serverUrl= -Pruinborn.androidServerUrl= -Pruinborn.storeFile=… …`;
  run `deploy/test/run.sh` against the built JAR; copy and rename to `ruinborn-server.jar`, `ruinborn.apk`,
  `install.sh`; `sha256sum` each into `<name>.sha256`; `gh release upload --clobber`. Never echo secrets.
- [ ] **Step 3:** Job `desktop` (needs `check`, matrix ubuntu/windows/macos): `./gradlew :lwjgl3:packageDistributionForCurrentOS -Pruinborn.serverUrl=`
  (plus `:lwjgl3:createDistributable` and a `tar.gz` on Linux), the Linux smoke run from Task 5 Step 4 under
  `xvfb-run`, rename to the asset names, checksum, upload.
- [ ] **Step 4: Verify** with `actionlint` if available (otherwise review by eye). The real test is a pre-release
  that the owner publishes himself (no pushing or publishing by the agent); all 14 files must appear on it.
- [ ] **Step 5:** Stage the file. Tell the owner the one-time setup: create the keystore (`keytool` command from
  OPERATIONS.md) and add the four secrets.

### Task 8: Operations docs and README

**Files:**
- Modify: `docs/OPERATIONS.md`, `README.md`, `CLAUDE.md` (commands: versionCode note, `deploy/test/run.sh`)

- [ ] **Step 1:** `OPERATIONS.md`: install and update with the two commands, flags, pinning a version, what the
  script does and does not do (Java preinstalled, no proxy/TLS), reverse proxy hints (WebSockets; the proxy must
  append to `X-Forwarded-For`; point it at the machine's address or use `nat=true` for Incus proxy devices),
  `226/NAMESPACE` hint for unprivileged LXC, restore and manual downgrade, new world with the new paths, release
  process and the one-time keystore and secrets setup, checksum note (protects against broken downloads, not against a
  compromised release).
- [ ] **Step 2:** README: "Spielen" with download links per platform and the first-start warnings (Windows
  SmartScreen "Trotzdem ausführen", macOS `xattr -dr com.apple.quarantine /Applications/Ruinborn.app`), "Eigenen
  Server betreiben" with the two commands, and a line that people can ask the owner for access to the test server.
  README stays English except quoted UI texts.
- [ ] **Step 3: Run** `./gradlew build` → green. Stage the files.
