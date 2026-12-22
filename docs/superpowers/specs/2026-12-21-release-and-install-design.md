# Release and one-step server install: design

Date: 21.12.2026. Status: draft for review.

## Intent

Setting up a Ruinborn server today means building the JAR and the APK by hand, signing the APK, creating users and
directories, writing `config.json` and a systemd unit and keeping versions in sync (docs/OPERATIONS.md). The owner
wants to start a server with one command and update it by running the same command again, and anyone else should be
able to host their own server the same way. Strangers will join, so the result has to be safe by default.

Players get ready-made apps for Android, Windows, Linux and macOS from the GitHub release. They type the server
address themselves at login. The owner announces in the README that people can ask him for access to his test server.

## Goals

1. Publishing a GitHub release builds, tests and attaches everything: server JAR, signed APK, desktop apps for
   Windows, Linux and macOS with a bundled Java runtime, the install script, and a SHA-256 file per artifact.
2. `install.sh` sets up or updates a server on Debian 13, inside an LXC or on a VPS alike. One run on a fresh machine
   gives a running, hardened service. Running it again updates it and never touches config or data.
3. Players enter the server address on the login screen. One set of apps works with every server.
4. The server only talks to its reverse proxy and reads the client IP safely from it.
5. Version numbers no longer need manual upkeep after a release.

## Non-goals

- Creating containers or VMs. The script runs inside whatever Debian 13 machine it is given.
- Installing Java. Java must already be installed (the owner always uses the newest Corretto LTS, now 25). The script
  only checks it.
- Configuring the reverse proxy or TLS. The script prints what to point the proxy at.
- Paid code signing for Windows and macOS. Players see a warning on first start, the docs explain it.
- A server list or server discovery in the app. Auto-update of desktop apps. An uninstall command.
- Docker.

## Anti-goals (a failure even if it works)

- A rerun that overwrites `config.json`, the database or the invite code.
- A server reachable and usable while bypassing the proxy, or a client IP that a player can spoof to escape the
  login rate limit.
- A session token of server A ever being sent to server B.
- An update that leaves the server down with no way back.
- Secrets (keystore, passwords, invite code) printed in CI logs.

## Constraints

- The concept is binding: change concept sections 12, 13 and 16 first and record the deviations in section 20 and in
  `docs/DECISIONS.md` (new entries from E-29).
- Server and desktop launcher stay on Java 25 (toolchain Corretto 25). `core`, `shared`, `client` stay JVM 17 for
  Android.
- Repo conventions from `CLAUDE.md` apply (style, all client texts in `assets/i18n/strings.properties`, new DTO
  fields with defaults, no numbers in code for game rules).
- GitHub Actions pinned to commit SHAs, as in the Dirl release workflow (`nexus421/Dirl`, `.github/workflows/release.yml`).

## Approaches considered

Desktop packaging (the only real choice):

| Approach | Trade-off | Decision |
| --- | --- | --- |
| Compose Multiplatform Gradle plugin (`org.jetbrains.compose`, `nativeDistributions`) on one runner per OS | Wraps `jpackage` and `jlink`, gives installers (`.deb`, `.msi`, `.dmg`) and a nice DSL. One more Gradle plugin. No cross-building, so three runners. Unknown whether it works cleanly in a module without Compose UI. | **Chosen by the owner.** |
| `jpackage` directly from a Gradle `Exec` task, one runner per OS | Same result, no extra plugin, more hand-written build code. | Fallback if the Compose plugin needs the Compose compiler or runtime in `lwjgl3` or otherwise fights libGDX. |
| Construo (libGDX community plugin), all OSes from one Linux runner | One runner, extra third-party dependency. | Rejected. |
| Plain `installDist` zip | Players must install Java themselves. | Rejected: costs the players. |

Server delivery: Java preinstalled by the owner (decided), JAR and APK from the release (decided), install script
instead of a Debian package or Docker (decided, follows Dirl).

## Design

### 1. Release workflow (`.github/workflows/release.yml`)

Trigger: release published. Same shape as Dirl's:

- **Check:** the tag must be `v` + `ruinborn.versionName` from `gradle.properties`, otherwise fail and attach nothing.
- **Job `server-and-android`** (ubuntu): `./gradlew build`, `:server:buildFatJar`, `:android:assembleRelease`.
  The keystore comes from secrets (`RUINBORN_KEYSTORE_BASE64`, `RUINBORN_STORE_PASSWORD`, `RUINBORN_KEY_ALIAS`,
  `RUINBORN_KEY_PASSWORD`), decoded to a temp file and passed as `-Pruinborn.storeFile=…` etc. Missing secrets fail
  the job with a clear message (no unsigned APK in a release). Installs Android platform 37 with `sdkmanager` if the
  runner lacks it. Attaches `ruinborn-server.jar`, `ruinborn.apk`, `install.sh`, each with `<name>.sha256`.
- **Job `desktop`** (matrix `ubuntu-latest`, `windows-latest`, `macos-latest`): builds the desktop package for the
  runner's OS and attaches it with its `.sha256`:
  - Linux: `.deb` plus a `.tar.gz` of the app image (for other distributions).
  - Windows: `.msi` with a fixed `upgradeUuid`, so a newer MSI replaces the old one.
  - macOS: `.dmg`, Apple Silicon only (the runner's architecture).
- Asset names are fixed and versionless (`ruinborn-server.jar`, `ruinborn.apk`, `ruinborn-linux.deb`,
  `ruinborn-linux.tar.gz`, `ruinborn-windows.msi`, `ruinborn-macos.dmg`, `install.sh`), so
  `https://github.com/<repo>/releases/latest/download/<name>` always points at the newest one.
- The existing `build.yml` (every push) stays as it is.

### 2. Desktop packaging (`lwjgl3`)

- Apply `org.jetbrains.compose` and configure `compose.desktop.application` with `mainClass`, the current
  `--enable-native-access=ALL-UNNAMED` JVM argument, `packageName` "Ruinborn", version from `ruinborn.versionName`,
  vendor, license file, icons per OS.
- **First step of the plan is a spike:** check that the plugin packages the libGDX launcher without Compose
  dependencies and that the packaged app starts on Linux. If not, switch to the `jpackage` fallback with the same
  outputs and the same asset names.
- macOS needs `-XstartOnFirstThread` for LWJGL3. Add it only when the build runs on macOS (packaging is per OS
  anyway).
- JDK modules: run `suggestModules` (or `jdeps`) once, set the list explicitly, and keep a smoke check in the workflow
  (start the packaged app headless or with `--screenshot` under `xvfb-run` on Linux). Choosing between an explicit
  list and `includeAllModules` is left to the builder, the requirement is that the app never fails with a missing
  class at runtime.
- Icons: generate `.ico`, `.icns` and `.png` from the existing launcher icon with the Python tooling in
  `tools/sprites` (Pillow), checked into the repo.

### 3. Server address on the login screen (`core`, launchers)

- The login screen gets a "Server" field above the user name. It is prefilled with the last used address. On the
  very first start it is empty in release builds. In debug and dev runs it is prefilled from `ruinborn.serverUrl` /
  `ruinborn.androidServerUrl` as today, and the desktop `--server` option still presets it.
- Accepted: `https://…`. `http://` only for `localhost`, `127.0.0.1` and `10.0.2.2` (local testing). Anything else
  shows a German error text. Normalize by trimming and removing a trailing `/`.
- The version check that runs at startup today runs after the address is known (on submit, or at startup if an
  address is stored).
- **Token belongs to a server:** preferences store `server` and `token` together. Changing the server clears the
  token before any request is sent. A stored token is only sent to the server it came from.
- The HTTP client has to use the address chosen at runtime (today `ApiClient` gets a fixed URL at startup). How to
  rebuild or rebind it is left to the builder.
- Update hint: Android keeps the APK link from `/api/version`. Desktop builds link to the GitHub releases page
  (`https://github.com/nexus421/Ruinborn/releases/latest`, a build property so forks can change it).
- Android release builds keep blocking cleartext (default). No manifest change needed.

### 4. Server changes (`server`)

- **New config key `proxy`** (string or null, default `"127.0.0.1"`): the address of the reverse proxy.
  - Requests whose peer is not `proxy` get HTTP 403. This includes `/ws` and `/download`. If `proxy` is a loopback
    address, every loopback address counts (`127.0.0.1`, `::1`).
  - Exception: `GET /api/health` is always answered for loopback peers, so the install script can check the service
    when the proxy sits on another machine. Nothing else is open to loopback in that case.
  - `X-Forwarded-For` is only read when the peer is `proxy`, and the **last** entry is used (the one the proxy
    appended), not the first. This closes the spoofing gap in `clientIp()` (`server/…/api/Routes.kt`).
  - `null` disables both checks. Only for local development: `dev/config.json` sets it to `null` so the emulator and
    phones in the LAN can connect directly.
  - Limit (documented, decided by the builder check, see below): a port forwarder that hides the real source address
    (an Incus proxy device without `nat=true`, `ssh -L`, Docker's userland proxy) makes every connection look like
    loopback. With `proxy` = `127.0.0.1` the server then cannot tell the proxy from anyone else. The docs say: point
    the proxy at the machine's own address, or use `nat=true` for Incus proxy devices. No shared secret header,
    because it would add a manual step to every proxy setup.
- **`latestClientVersion` becomes optional:** absent means the server's own `versionCode` (generated into the server
  at build time like `BuildInfo` in `core`). JAR and apps are always released together, so this is right without any
  upkeep. `minClientVersion` stays a manual setting for forced updates.
- **`versionCode` is computed** from `ruinborn.versionName` as `major * 10000 + minor * 100 + patch` (1.0.0 → 10000,
  above today's 1, so Android accepts it as an update). `ruinborn.versionCode` is removed from `gradle.properties`.
  The build fails if minor or patch exceed 99. Android, `core` and `server` all use the computed value, so forgetting
  to raise it is impossible.
- `bindHost` stays. The script sets it (see below).
- The server keeps exiting with code 1 on a bad config. Use a distinct exit code (78 as in Dirl) for config and
  balance errors so systemd can skip pointless restarts (`RestartPreventExitStatus=78`).

### 5. `install.sh` (repo root `deploy/install.sh`, attached to the release)

Usage, as root on Debian 13:

```bash
curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh
sudo bash install.sh
```

Optional flags for unattended runs: `--public-url`, `--admin`, `--proxy`, `--port`, `--version vX.Y.Z` (pin a
release instead of latest). `RUINBORN_REPO` overrides the repository for forks.

Checks first, then stops with a clear message instead of guessing:

- running as root, Debian 13 (`/etc/os-release`), `systemd` present, `curl` and `sha256sum` present;
- `java` on the PATH with major version ≥ 25. If missing, print the Corretto apt commands and exit.

**First install** (no `/etc/ruinborn/config.json`):

1. Ask for the public URL (`https://…` required), the admin user name, the proxy address (default `127.0.0.1`) and
   the port (default `8080`).
2. Create the system user `ruinborn` and `/opt/ruinborn` (0755), `/etc/ruinborn` (0750 root:ruinborn),
   `/var/lib/ruinborn` with `backups/` and `apk/` (0700 ruinborn).
3. Download JAR and APK, verify both against their `.sha256` (protects against broken downloads, not against a
   compromised release, say so in the docs).
4. Write `/etc/ruinborn/config.json` (0640 root:ruinborn): production values from concept section 16, a random
   invite code (32 hex characters from `/dev/urandom`), `bindHost` `127.0.0.1` if the proxy is loopback, otherwise
   `0.0.0.0`, `proxy` as entered, `balancePath` `/var/lib/ruinborn/balance.json` (the server writes the default
   there on first start; `/etc` is read-only for the service).
5. Install the systemd unit (embedded in the script, the only copy) and start the service.
6. Wait for `GET http://127.0.0.1:<port>/api/health` to answer `ok` (loopback is always allowed).
7. Print: proxy target `http://<this machine>:<port>` with "forward WebSockets", the invite code, the admin name
   ("register with this name to become admin"), the APK link `<publicUrl>/download/ruinborn.apk`, where the config
   lives.

**Update** (config exists): download and verify first (the service keeps running), then stop the service, copy the
database to `backups/before-update-<old version>.db` (keep the newest 3 of these), keep the old JAR as
`ruinborn-server.jar.prev`, install new JAR, APK and unit, start, health check. The installed version is recorded in
`/opt/ruinborn/VERSION`.

- Health check fails: stop, restore the previous JAR **and** the database copy (migrations only run forward, so the
  old JAR must not run on a migrated schema), start again, report the failure and the journal command. Actions taken
  in the few seconds the new version ran are lost, which only happens on a failed update.
- Same version as installed: nothing is replaced, only the health check runs.
- Older version than installed (`--version`): refused with a message. A downgrade means restoring a backup by hand
  (documented in OPERATIONS.md).
- Config and database are never rewritten by a successful update.

**systemd unit** (hardening as in Dirl's `deploy/dirl.service`):

```ini
[Service]
User=ruinborn
WorkingDirectory=/var/lib/ruinborn
ExecStart=/usr/bin/env java --enable-native-access=ALL-UNNAMED -Xmx512m -XX:+ExitOnOutOfMemoryError -jar /opt/ruinborn/ruinborn-server.jar --config /etc/ruinborn/config.json
Restart=on-failure
RestartSec=5
RestartPreventExitStatus=78
UMask=0077
LimitCORE=0
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ReadWritePaths=/var/lib/ruinborn
```

The script resolves the absolute path of `java` at install time and writes it into `ExecStart` (systemd needs an
absolute path; `/usr/bin/env` above is only illustrative). In unprivileged LXC containers sandboxing can fail with
`226/NAMESPACE`; document the fix as Dirl does.

The script must be idempotent, use `set -euo pipefail`, never print the invite code except in the final summary of a
first install, and be checked with `shellcheck` in CI.

### 6. Documentation

- Concept sections 12, 13, 16 updated first, deviations in section 20, `docs/DECISIONS.md` E-29 onwards (server
  address in the app, `proxy` key, `latestClientVersion` default, release assets, desktop packaging, install script,
  balance path).
- `docs/OPERATIONS.md` rewritten around the script: install, update, pinning a version, restore, new world,
  reverse proxy hints (WebSockets, and that the proxy must append to `X-Forwarded-For`).
- README: "Play" (download links per platform, the first-start warnings on Windows and macOS with the
  `xattr -dr com.apple.quarantine` fix) and "Host your own server" (the two commands above). Note that people can ask
  the owner for access to the test server.
- One-time owner setup: create the keystore with `keytool` and add the four secrets to the GitHub repository.

## Left to the builder

- How `ApiClient` gets the runtime address (recreate vs. mutable base URL).
- Exact JDK module list vs. `includeAllModules`, as long as the packaged app never misses a class.
- How the smoke check of the packaged desktop app works in CI.
- Wording of German UI texts and script messages (script messages may be German, as the game is German).
- Tests: server tests for the `proxy` rules (403 from a foreign peer, last `X-Forwarded-For` entry, loopback only for
  `/api/health` when the proxy is remote, `null` disables), the `latestClientVersion` default and the computed
  `versionCode`; a script test for the failed-update rollback (JAR and database); client tests for address validation and token clearing on
  server change; `shellcheck` for the script. A full install/update run of the script in a Debian 13 container is
  desirable before the first release.
