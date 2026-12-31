# Operations

Based on concept section 16. The server runs as a fat JAR with systemd on Debian 13 behind a reverse proxy, without
Docker. An LXC container and a VPS work the same way. `install.sh` sets it up and updates it, everything comes ready
made from the GitHub release.

## Install a server

Requirements: Debian 13 with systemd, Java 25 or newer already installed (for example the newest Amazon Corretto LTS),
and a reverse proxy with TLS in front. The script installs no Java and creates no container. As root:

```bash
curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh && bash install.sh
```

The first run asks for the public address (`https://…`), the admin user name, the IP of the reverse proxy (default
`127.0.0.1`) and the port (default `8080`). Unattended: `--public-url`, `--admin`, `--proxy`, `--port`. It then

1. checks root, Debian 13, systemd, `curl`, `sha256sum` and Java 25 (prints the Corretto commands if Java is missing),
2. downloads `ruinborn-server.jar` and `ruinborn.apk` and compares both with their `.sha256` file,
3. creates the user `ruinborn` and the directories, writes `/etc/ruinborn/config.json` with a random invite code,
4. installs the systemd unit, starts the service and waits for `GET /api/health`,
5. prints the target for the reverse proxy, the invite code, the APK link and where the config lives.

Then register in the app with the admin name. That account gets the admin role.

The checksum protects against broken downloads, not against a compromised release: both files come from the same
GitHub release.

| Path | Content |
| --- | --- |
| `/opt/ruinborn/ruinborn-server.jar` | program (`ruinborn-server.jar.prev` after an update) |
| `/opt/ruinborn/VERSION` | installed version |
| `/etc/ruinborn/config.json` | configuration, 0640 root:ruinborn |
| `/etc/ruinborn/rules.txt` | server rules shown at registration, written once, edit freely (restart afterwards) |
| `/var/lib/ruinborn/ruinborn.db` | database |
| `/var/lib/ruinborn/balance.json` | your own balance values, empty (`{}`) after the installation |
| `/var/lib/ruinborn/balance.default.json` | all default values of the running version, only to look them up. Rewritten at every start |
| `/var/lib/ruinborn/backups/` | daily backups and `before-update-<version>.db` |
| `/var/lib/ruinborn/apk/ruinborn.apk` | current Android app, served at `/download/ruinborn.apk` |
| `/etc/systemd/system/ruinborn.service` | unit, written by the script |

```bash
systemctl status ruinborn
journalctl -u ruinborn -f
```

The unit runs with `UMask=0077`, no core dumps and systemd sandboxing (`ProtectSystem=strict`, `ProtectHome`,
`PrivateTmp`, `NoNewPrivileges`), writable is only `/var/lib/ruinborn`. The script owns the unit and writes it
on every run, so never edit it. Put changes into a drop-in, which the script never touches:

```bash
systemctl edit ruinborn          # opens /etc/systemd/system/ruinborn.service.d/override.conf
```

In an unprivileged LXC container the sandboxing can fail with `status=226/NAMESPACE`. Then enable
`security.nesting` for the container, or switch the failing options off in the drop-in, for example:

```ini
[Service]
ProtectSystem=no
ProtectHome=no
PrivateTmp=no
```

On such a container create the drop-in before the first install (`mkdir -p /etc/systemd/system/ruinborn.service.d`
and write `override.conf` there), otherwise the first start fails. A broken `config.json` or `balance.json` stops the server with exit code 78, which
systemd does not restart (`RestartPreventExitStatus=78`).

## Reverse proxy

Point the public address at `http://<machine>:<port>` with WebSocket support. The proxy must **append** the visitor IP
to `X-Forwarded-For` (Caddy, Zoraxy and nginx with `$proxy_add_x_forwarded_for` do).

- `proxy` in `config.json` is the proxy's IP. The server answers only that address and reads the visitor IP from the
  **last** `X-Forwarded-For` entry. Earlier entries come from the visitor and are ignored, so nobody escapes the
  login limit with a made-up header.
- Proxy on the same machine (`127.0.0.1`): the server listens on `127.0.0.1` only.
- Proxy on another machine: the server listens on all addresses but answers only the proxy. From loopback it answers
  only `/api/health` (for the install script and monitoring on the machine itself).
- Do not put a forwarder in front that hides the real source address, for example an Incus proxy device without
  `nat=true` or `ssh -L`. Every connection would look like loopback. Let the proxy reach the machine's own address, or
  use `nat=true` for Incus proxy devices.

Caddy:

```
ruinborn.example.com {
    encode gzip
    reverse_proxy <machine>:8080
}
```

`encode gzip` mainly compresses the map request (about 150 KB JSON).

## Configuration (`config.json`)

| Key | Meaning | Default |
| --- | --- | --- |
| `bindHost`, `port` | address the server listens on. The install script needs `127.0.0.1`, `::1`, `0.0.0.0` or `::` to check the server, `proxy` keeps everybody else out | `127.0.0.1`, `8080` |
| `publicUrl` | public URL (used for `apkUrl`) | `http://localhost:8080` |
| `proxy` | IP of the reverse proxy, `null` only for local development | `127.0.0.1` |
| `dbPath` | SQLite file | required |
| `balancePath` | file with your own balance values. If it is missing, an empty one is created | required |
| `backupDir`, `backupKeep` | backup directory, number of daily backups kept | required, `14` |
| `apkPath` | current app | required |
| `inviteCode` | first invite code for registration. It has no limit and is valid until an admin switches it off in the app | required |
| `admins` | user names with the admin role, also for accounts that already exist. Whoever is removed here loses the role at the next start | `[]` |
| `maxPlayers` | maximum number of accounts | `50` |
| `gameSpeed` | divides all durations, multiplies rates (protection, reset and jobs excluded) | `1.0` |
| `timezone`, `dailyResetTime` | day boundary | `Europe/Berlin`, `04:00` |
| `backupTime`, `cleanupTime` | daily jobs | `03:30`, `03:45` |
| `minClientVersion` | older apps get 426 and must update. The server also has a built-in minimum (0.4.0 for this version), the higher one counts | `1` |
| `latestClientVersion` | newer app available hint. Leave it out: it then is the version of the running server | server's `versionCode` |
| `logLevel` | `DEBUG`, `INFO`, `WARN`, `ERROR` | `INFO` |
| `devMode` | enables `/give`, `/res`, `/finish`, `/alarm` | `false` |
| `passwordIterations` | iterations of password hashing. **Do not change after the first start** | `100000` |
| `rulesPath` | file with the server rules (E-43). Without it a built-in German default applies | none (script: `/etc/ruinborn/rules.txt`) |

The configuration is fully validated at startup. If it contains errors, the server does not start. The same applies to
`balance.json`. Changes require `systemctl restart ruinborn`.

**`balance.json` only holds what you want to change.** Everything else comes from the server program, so updates also bring new and
improved default values. Look up names and defaults in `balance.default.json` next to it. Example:

```json
{
  "hqMaxGap": 8,
  "buildings": { "FARM": { "prodPerHour": 150 } },
  "rally": { "waitMinutes": [5, 60] }
}
```

- Objects are merged, single values and lists (`[...]`) are replaced as a whole. `null` removes an entry, e.g. a start item.
- A name that does not exist is an error, so a typo does not go unnoticed. If an update removes a value you had changed, the
  server refuses to start (exit code 78) and names it, the update rolls back, and you delete that line.

**Changing `balance.json` in a running world** works at any time and needs no new world. Running timers keep their end time, and
nobody loses buildings, troops or levels, even above a lowered maximum. New rates and costs count from the restart, a new
production rate also for the time since the player's last action. Apps load the new values themselves. Exceptions:

- A smaller `map` needs a new world (`--new-world`), bases outside of it would stay there. A larger map is fine.
- A moved map centre or changed zones only affect objects that spawn afterwards.
- Any change in the part `siege` ends all open runs of the minigame, because app and server have to compute the same. Records and finds stay. An alarm goes
  on, only a started attempt is over. The strengths of the alarms in `siege.alarm.list` fit the built-in numbers. With own numbers an alarm may
  become too hard or too easy.

Outposts (`outposts.sites` in `balance.json`): added and removed sites take effect at the restart. A removed outpost sends its
garrison home. Changing `x` or `y` does not move an existing outpost; give the site a new `id` instead. The only exception is the first start
of 0.4.0: it moves every outpost once to the place named in `balance.json`, with its owner and garrison. The landscape is painted
for the nine built-in sites and a map of 100 × 100 tiles. With own sites or another size everything still works: the server keeps the
3 × 3 tiles around every outpost free. Only the painted yards, roads and special places stay where they are.

## Updates

As root, from any directory. One command loads the newest script and runs it, so an old copy is never used:

```bash
curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh && bash install.sh
```

It downloads and checks the newest release while the service keeps running, then stops the service, copies the
database to `backups/before-update-<old version>.db` (the newest three are kept), replaces JAR and APK, starts and
checks `/api/health`. If the new version does not come up, it puts the old JAR **and** the copied database back
(migrations only run forward) and starts the old version again. Actions taken in the seconds the new version ran are
lost in that case. The old app comes back with it. The same rollback happens if anything fails after the service was stopped (for example a full
disk). A lost SSH connection or Ctrl+C does not stop the update once the service is down, it finishes on its own (E-96).
Starting the script a second time meanwhile is refused. After a power loss in the middle, start the same command again: it
still knows the last version that worked and its database (E-116).
Config and database are never rewritten by a successful update. A `config.json` without the `proxy` key
(written before E-30) is refused: add the proxy IP first.

- `--version vX.Y.Z` installs a specific release. The same version again only checks the service. An older version
  is refused. For a downgrade stop the service, restore the backup of the older version (below) but do not start the service,
  delete `/opt/ruinborn/VERSION` and run the script with `--version`. An older server refuses the database of a newer one.
- Players: Android shows a hint with a link to `/download/ruinborn.apk`, desktop apps a link to the release page.
  `minClientVersion` in `config.json` forces an update (426) when DTOs change incompatibly.

## Players who stay away

- After 7 days without login a base gets an offline shield ("Zz" on the map). It ends at the next login, at the latest
  60 days after the last login.
- Accounts without login for 120 days are deleted with their base during the daily cleanup (03:45). Admins from
  `admins` are never deleted. For banned accounts the 120 days start at the end of a temporary ban, or at the start of
  a permanent ban. Time in which the server is off does not count, however long it is. After a new world they start over for everybody. Every deletion is in the audit log
  (`action = delete`). The name becomes free again.

## Backups

- Daily at `backupTime` via `VACUUM INTO` to `backupDir/ruinborn-YYYY-MM-DD.db` (on a separate connection outside
  the engine). The newest `backupKeep` backups are kept. An existing backup is never replaced. While it is written it is called
  `unfinished.db`, so a full disk never leaves half a backup behind. After a downtime the server
  makes one backup with the date of today.
- Before every update the script copies the stopped database to `backups/before-update-<version>.db`.
- Restore: `systemctl stop ruinborn`, copy the backup to `/var/lib/ruinborn/ruinborn.db` (owner `ruinborn`), delete
  `ruinborn.db-wal` and `ruinborn.db-shm`, `systemctl start ruinborn`. The server processes overdue events at
  startup.

## New world

With the service stopped:

```bash
sudo -u ruinborn java --enable-native-access=ALL-UNNAMED -jar /opt/ruinborn/ruinborn-server.jar --config /etc/ruinborn/config.json --new-world
```

A backup is created first, then the input `NEUE WELT` is required. All game progress and sessions are deleted,
accounts are kept. Every player gets the starting state at the next login. Monitoring: `GET /api/health` returns
`ok` (from the proxy, or from loopback on the machine).

## Releases

Version: `ruinborn.versionName` in `gradle.properties`, format `MAJOR.MINOR.PATCH` with minor and patch at most 99.
`versionCode` is computed as `MAJOR * 10000 + MINOR * 100 + PATCH` (0.1.0 → 100) for Android, the
`X-Client-Version` header and the server. The macOS package shows the `versionCode` as its version, because macOS
refuses versions that start with 0. No other number has to be raised by hand.

After raising the version the build asks for the data formats of the new version. This command stores them, commit the new file
with the version. If something changes before the release, delete the file and run it again. Never change the file of a released version.

```bash
./gradlew :server:test --tests '*CompatibilityTest*' -Pruinborn.record
```

Publishing a GitHub release with the tag `v` + version runs `.github/workflows/release.yml`. It checks the tag,
builds and tests everything, signs the APK, runs `deploy/test/run.sh` and attaches:

| File | Content |
| --- | --- |
| `ruinborn-server.jar` | server |
| `ruinborn.apk` | signed Android app |
| `install.sh` | install and update script |
| `ruinborn-linux.deb`, `ruinborn-linux.tar.gz` | desktop app for Linux with bundled Java |
| `ruinborn-windows.msi` | desktop app for Windows with bundled Java (installs per user) |
| `ruinborn-macos.dmg` | desktop app for macOS on Apple Silicon with bundled Java |

Each with a `<file>.sha256`. The release apps start with an empty server field. The desktop apps are not signed:
Windows shows a SmartScreen warning ("Weitere Informationen" → "Trotzdem ausführen"), macOS calls the app damaged
until `xattr -dr com.apple.quarantine /Applications/Ruinborn.app` is run once.

One-time setup of the signing key:

```bash
keytool -genkeypair -v -keystore ruinborn.jks -alias ruinborn -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 ruinborn.jks
```

Add the repository secrets `RUINBORN_KEYSTORE_BASE64` (the base64 output), `RUINBORN_STORE_PASSWORD`,
`RUINBORN_KEY_ALIAS` (`ruinborn`) and `RUINBORN_KEY_PASSWORD`. Keep the keystore safe outside the repository: without
it installed apps can no longer be updated. Without the secrets the release fails instead of shipping an unsigned APK.

Local builds: `./gradlew :server:buildFatJar` (`server/build/libs/ruinborn-server.jar`),
`./gradlew :android:assembleRelease` (signed with `ruinborn.storeFile` etc. from `~/.gradle/gradle.properties`,
otherwise unsigned), `./gradlew :desktop:packageDistributionForCurrentOS` (package for the current OS under
`desktop/build/compose/binaries/main/`).

## Administration in the app

Admins find "Verwaltung" under "Mehr". No login to the server is needed for:

- **Invite codes:** copy or share the server's code, switch it off, create own codes with a number of uses, an end and a note. The
  list shows who joined with which code.
- **Players:** last visit, mute, ban, rename, new password. Reported chat messages are on the same page.
- **Gift:** items for all accounts, never for single players (E-41).
- **Announcement:** a message to everybody.

The panel runs the commands below, so everything is in the audit log.

## Admin commands (in chat, starting with `/`)

| Command | Effect |
| --- | --- |
| `/ban <name> <duration> [reason]` | blocks login, ends all sessions, the base gets a shield for the duration. The ranking of the minigame leaves the player out until the ban is over |
| `/unban <name>` | lifts the ban |
| `/mute <name> <duration>`, `/unmute <name>` | chat ban |
| `/del <message-id>` | deletes a chat message (also by tapping the message) |
| `/rename <old> <new>` | renames a player |
| `/password <name> <new-password>` | sets a new password and ends all sessions. The audit log stores no password |
| `/gift <item-id> <count> [text]` | gives every account the same items (1 to 100) with a report. Never to single players (E-41) |
| `/announce <text>` | announcement as report, banner and system message |
| `/reports`, `/resolve <id>` | show or resolve open chat reports |
| `/give <name> <item-id> <count>`, `/res <name> <f> <w> <s>`, `/finish <name>`, `/alarm <name> [fog\|pack\|tank\|twins]` | only with `devMode=true` |

Durations: `30m`, `12h`, `7d` or `perm`. Every admin action is written to the audit log (`audit_log`).

## Local development

- `dev/config.json`: `bindHost` `0.0.0.0`, `proxy` `null` (direct access from the emulator or a phone in the LAN),
  paths under `dev/data/`, `balancePath` `dev/balance.json`, invite code `dev`, admin `admin`, `gameSpeed` 20,
  `logLevel` `DEBUG`, `devMode` on.
- The login screen has a server field. Development builds prefill it with `ruinborn.serverUrl`
  (`http://localhost:8080`), the Android debug build with `ruinborn.androidServerUrl`
  (`-Pruinborn.androidServerUrl=http://10.0.2.2:8080` for the emulator). Plain `http://` is accepted only for
  `localhost`, `127.0.0.1` and `10.0.2.2`. The session token belongs to one server and is dropped when the server
  changes.
- Desktop launch options: `--server URL` (preset of the server field), `--profile NAME` (own preferences, for several
  clients), `--login NAME:PASSWORD`, `--register INVITE_CODE` (with `--login`), `--screen map`, `--dialog NAME` (e.g.
  `research`, `alliance`, `tile:24:79`, `march:28:89:GATHER`, `lastreport`), `--screenshot FILE.png` with
  `--shot-delay SECONDS`, `--size 540x960`, `--edges 75:65` (simulated camera cutout and corner radius in pixels). Via Gradle: `./gradlew :lwjgl3:run -Pruinborn.args="--profile a"`.
- Several clients at the same time (one profile per window):

  ```bash
  ./gradlew :lwjgl3:installDist
  cd assets && ../lwjgl3/build/install/ruinborn/bin/ruinborn --profile anna
  cd assets && ../lwjgl3/build/install/ruinborn/bin/ruinborn --profile bert --login bert:secret123 --register dev
  ```

- Install script test: `deploy/test/run.sh` (Docker; `DOCKER="docker --context default"` to pick a context). It runs
  `install.sh` in Debian 13 containers against fake release assets: first install, rerun, update, wrong checksum,
  failed update with rollback, refused downgrade, lost connection, interactive install with a remote proxy.
