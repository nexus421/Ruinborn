#!/bin/bash
# Ruinborn server: install or update on Debian 13, in an LXC container or on a VPS (concept section 16, E-33).
#
#   curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh && bash install.sh
#
# First run: asks for the public address, the admin name, the reverse proxy IP and the port, then installs and
# starts the service. Every later run updates to the newest release and never touches config or database.
# Java 25 or newer must already be installed. The reverse proxy (TLS, WebSockets) is set up separately.
#
# Options: --public-url URL  --admin NAME  --proxy IP  --port N  --version vX.Y.Z
# Environment: RUINBORN_REPO (default nexus421/Ruinborn), RUINBORN_BASE_URL (download assets from
# $RUINBORN_BASE_URL/<name> instead of GitHub, needs --version), RUINBORN_HEALTH_TIMEOUT (seconds, default 60).
set -euo pipefail

REPO=${RUINBORN_REPO:-nexus421/Ruinborn}
BASE_URL=${RUINBORN_BASE_URL:-}
HEALTH_TIMEOUT=${RUINBORN_HEALTH_TIMEOUT:-60}
OPT=/opt/ruinborn
ETC=/etc/ruinborn
DATA=/var/lib/ruinborn
CFG=$ETC/config.json
UNIT=/etc/systemd/system/ruinborn.service
JAR=$OPT/ruinborn-server.jar

PUBLIC_URL=""
ADMIN=""
PROXY=""
PORT=""
VERSION=""

# Never fails: after a lost connection there is no terminal left to write to, and the update has to go on.
say() { printf '%s\n' "$*" 2>/dev/null || true; }
die() { printf 'Fehler: %s\n' "$*" >&2; exit 1; }

usage() {
    say "Aufruf: bash install.sh [--public-url URL] [--admin NAME] [--proxy IP] [--port N] [--version vX.Y.Z]"
}

while [ $# -gt 0 ]; do
    case "$1" in
        --public-url) PUBLIC_URL=${2:?}; shift 2 ;;
        --admin) ADMIN=${2:?}; shift 2 ;;
        --proxy) PROXY=${2:?}; shift 2 ;;
        --port) PORT=${2:?}; shift 2 ;;
        --version) VERSION=${2:?}; shift 2 ;;
        -h|--help) usage; exit 0 ;;
        *) usage; die "Unbekannte Option: $1" ;;
    esac
done

# ------------------------------------------------------------------ Checks

[ "$(id -u)" = 0 ] || die "Bitte als root ausführen: sudo bash install.sh"
# Some steps run as the service user, who may not enter the caller's directory (usually /root). find fails there.
cd /
# In a subshell: os-release defines VERSION itself, which would overwrite --version.
# shellcheck disable=SC1091
os=$(. /etc/os-release && printf '%s %s' "${ID:-}" "${VERSION_ID:-}")
[ "$os" = "debian 13" ] || die "Das Skript ist für Debian 13 gedacht (gefunden: ${os:-unbekannt})."
{ [ -d /run/systemd/system ] && command -v systemctl >/dev/null; } || die "systemd läuft nicht."
# After a lost connection an update goes on unseen (E-96). A second one at the same time would overwrite its way back.
exec 9> /run/ruinborn-install.lock
flock -n 9 || die "install.sh läuft bereits, vielleicht nach einer abgebrochenen Verbindung. Warte ein paar Minuten und starte es dann erneut."
for tool in curl sha256sum od; do
    command -v "$tool" >/dev/null || die "$tool fehlt (apt install $tool)."
done

java_missing() {
    cat >&2 <<'EOF'
Fehler: Java 25 oder neuer fehlt. Zum Beispiel Amazon Corretto 25:
  apt install -y wget gpg
  wget -O - https://apt.corretto.aws/corretto.key | gpg --dearmor -o /usr/share/keyrings/corretto-keyring.gpg
  echo "deb [signed-by=/usr/share/keyrings/corretto-keyring.gpg] https://apt.corretto.aws stable main" > /etc/apt/sources.list.d/corretto.list
  apt update && apt install -y java-25-amazon-corretto-jdk
EOF
    exit 1
}
# Not resolved further: /usr/bin/java follows the alternatives, so switching to the next Java LTS keeps the unit valid.
JAVA=$(command -v java) || java_missing
java_version=$("$JAVA" -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java\.specification\.version = //p')
[ "${java_version%%.*}" -ge 25 ] 2>/dev/null || java_missing

# ------------------------------------------------------------------ Version

if [ -n "$BASE_URL" ]; then
    [ -n "$VERSION" ] || die "Mit RUINBORN_BASE_URL ist --version nötig."
elif [ -z "$VERSION" ]; then
    # GitHub redirects .../releases/latest to .../releases/tag/<tag>.
    location=$(curl -fsSI "https://github.com/$REPO/releases/latest" | tr -d '\r' | sed -n 's/^[Ll]ocation: *//p' | tail -n 1)
    VERSION=${location##*/}
fi
[[ $VERSION =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "Ungültige Version: '$VERSION'"

asset_url() {
    if [ -n "$BASE_URL" ]; then say "$BASE_URL/$1"; else say "https://github.com/$REPO/releases/download/$VERSION/$1"; fi
}

current=""
[ -f "$OPT/VERSION" ] && current=$(cat "$OPT/VERSION")
first_install=true
[ -f "$CFG" ] && first_install=false

# Everything inside $DATA belongs to the service user. Root never touches files there: a symlink planted by a
# compromised service must not make root write anywhere else. As the service user it can only hurt itself.
as_svc() { runuser -u ruinborn -- "$@"; }
# Half a copy must never look like a whole one.
svc_copy() { as_svc rm -f "$2" && { as_svc cp -p "$1" "$2" || { as_svc rm -f "$2"; return 1; }; }; }

# Newer of two versions (vX.Y.Z), compared numerically.
newer() { printf '%s\n%s\n' "$1" "$2" | sort -V | tail -n 1; }

config_value() { sed -n "s/.*\"$1\" *: *\"\{0,1\}\([^\",]*\)\"\{0,1\}.*/\1/p" "$CFG" | head -n 1; }

health_url() {
    local host
    host=$(config_value bindHost)
    case "$host" in
        ::1) host="[::1]" ;;
        127.*) ;;
        *) host=127.0.0.1 ;;
    esac
    say "http://$host:$(config_value port)/api/health"
}

wait_healthy() {
    local url i
    url=$(health_url)
    for ((i = 0; i < HEALTH_TIMEOUT; i++)); do
        [ "$(curl -fsS --max-time 2 "$url" 2>/dev/null || true)" = ok ] && return 0
        sleep 1
    done
    return 1
}

# On any other address the server does not answer the health check, and every update would be rolled back.
if [ "$first_install" = false ]; then
    case "$(config_value bindHost)" in
        "" | localhost | 127.* | 0.0.0.0 | :: | ::1) ;;
        *) die "bindHost in $CFG muss 127.0.0.1, ::1, 0.0.0.0 oder :: sein, sonst kann das Skript nicht prüfen, ob der Server läuft. Fremde Zugriffe sperrt \"proxy\"." ;;
    esac
fi

# Configs from before E-30 have no "proxy" key. The default 127.0.0.1 would lock out a proxy on another machine.
if [ "$first_install" = false ] && ! grep -q '"proxy"' "$CFG"; then
    die "$CFG hat keinen Schlüssel \"proxy\". Trage die IP des Reverse Proxys ein (z. B. \"proxy\": \"127.0.0.1\") und starte das Skript erneut."
fi

if [ "$first_install" = false ] && [ -n "$current" ]; then
    if [ "$current" = "$VERSION" ]; then
        wait_healthy || die "Ruinborn $VERSION ist installiert, antwortet aber nicht. Details: journalctl -u ruinborn -n 100"
        say "Ruinborn $VERSION ist bereits installiert und läuft."
        exit 0
    fi
    [ "$(newer "$current" "$VERSION")" = "$VERSION" ] ||
        die "$VERSION ist älter als die installierte Version $current. Ein Downgrade geht nur über eine Sicherung von Hand."
fi

# ------------------------------------------------------------------ Download (the service keeps running)

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

fetch() {
    local name=$1 expected actual
    curl -fsSL --retry 3 -o "$tmp/$name" "$(asset_url "$name")" || die "Download von $name fehlgeschlagen."
    curl -fsSL --retry 3 -o "$tmp/$name.sha256" "$(asset_url "$name.sha256")" || die "Download von $name.sha256 fehlgeschlagen."
    # Compare the hash only, never let the checksum file name another file.
    expected=$(awk '{print $1; exit}' "$tmp/$name.sha256")
    actual=$(sha256sum "$tmp/$name" | awk '{print $1}')
    [ -n "$expected" ] && [ "$expected" = "$actual" ] || die "Prüfsumme von $name stimmt nicht. Nichts wurde geändert."
}
say "Lade Ruinborn $VERSION ..."
fetch ruinborn-server.jar
fetch ruinborn.apk

# ------------------------------------------------------------------ First install: questions and config

ask() {
    local prompt=$1 default=$2 answer=""
    if [ -n "$default" ]; then printf '%s [%s]: ' "$prompt" "$default" >&2; else printf '%s: ' "$prompt" >&2; fi
    read -r answer || true
    say "${answer:-$default}"
}

is_ip() {
    [[ $1 =~ ^([0-9]{1,3})\.([0-9]{1,3})\.([0-9]{1,3})\.([0-9]{1,3})$ ]] &&
        [ "${BASH_REMATCH[1]}" -le 255 ] && [ "${BASH_REMATCH[2]}" -le 255 ] &&
        [ "${BASH_REMATCH[3]}" -le 255 ] && [ "${BASH_REMATCH[4]}" -le 255 ] && return 0
    [[ $1 == *:* && $1 =~ ^[0-9a-fA-F:.]+$ ]]
}

if [ "$first_install" = true ]; then
    [ -n "$PUBLIC_URL" ] || PUBLIC_URL=$(ask "Öffentliche Adresse des Servers (https://...)" "")
    PUBLIC_URL=${PUBLIC_URL%/}
    [[ $PUBLIC_URL =~ ^https://[A-Za-z0-9.-]+(:[0-9]+)?(/[A-Za-z0-9._~/-]*)?$ ]] || die "Die öffentliche Adresse muss mit https:// beginnen: '$PUBLIC_URL'"
    [ -n "$ADMIN" ] || ADMIN=$(ask "Benutzername des Admins" "")
    [[ $ADMIN =~ ^[A-Za-z0-9_]{3,16}$ ]] || die "Der Admin-Name muss 3 bis 16 Zeichen aus A-Z, a-z, 0-9 und _ haben."
    [ -n "$PROXY" ] || PROXY=$(ask "IP-Adresse des Reverse Proxys" "127.0.0.1")
    is_ip "$PROXY" || die "Der Proxy muss als IP-Adresse angegeben werden: '$PROXY'"
    [ -n "$PORT" ] || PORT=$(ask "Port des Servers" "8080")
    [[ $PORT =~ ^[0-9]+$ ]] && [ "$PORT" -ge 1 ] && [ "$PORT" -le 65535 ] || die "Ungültiger Port: '$PORT'"

    case "$PROXY" in
        127.*) BIND=127.0.0.1 ;;
        ::1) BIND=::1 ;;
        *) BIND=0.0.0.0 ;;
    esac

    id ruinborn >/dev/null 2>&1 || useradd --system --home-dir "$DATA" --shell /usr/sbin/nologin ruinborn
    install -d -m 0755 "$OPT"
    install -d -m 0750 -o root -g ruinborn "$ETC"
    install -d -m 0700 -o ruinborn -g ruinborn "$DATA"
    as_svc install -d -m 0700 "$DATA/backups" "$DATA/apk"

    INVITE=$(od -An -tx1 -N16 /dev/urandom | tr -d ' \n')
    (
        umask 027
        cat > "$CFG" <<EOF
{
  "bindHost": "$BIND",
  "port": $PORT,
  "publicUrl": "$PUBLIC_URL",
  "proxy": "$PROXY",
  "dbPath": "$DATA/ruinborn.db",
  "balancePath": "$DATA/balance.json",
  "backupDir": "$DATA/backups",
  "backupKeep": 14,
  "apkPath": "$DATA/apk/ruinborn.apk",
  "inviteCode": "$INVITE",
  "admins": ["$ADMIN"],
  "maxPlayers": 50,
  "gameSpeed": 1.0,
  "timezone": "Europe/Berlin",
  "dailyResetTime": "04:00",
  "minClientVersion": 1,
  "logLevel": "INFO",
  "devMode": false,
  "rulesPath": "$ETC/rules.txt"
}
EOF
    )
    chown root:ruinborn "$CFG"
    chmod 0640 "$CFG"
    # Server rules (E-43): written once, the admin edits them afterwards. Updates never touch the file.
    if [ ! -f "$ETC/rules.txt" ]; then
        (
            umask 027
            cat > "$ETC/rules.txt" <<'RULES'
Serverregeln

Ruinborn lebt von Fairplay. Mit der Registrierung akzeptierst du diese Regeln.

1. Ein Konto pro Person. Zweitkonten, die dich selbst versorgen oder schützen, sind verboten.
2. Konten werden nicht geteilt, verliehen oder verkauft.
3. Fehler im Spiel werden gemeldet, nicht ausgenutzt. Melde sie dem Admin.
4. Im Chat gehen wir respektvoll miteinander um: keine Beleidigungen, keine Hetze, kein Spam.
5. Keine Schikane: Greif nicht immer wieder denselben deutlich schwächeren Spieler an.
6. Bei Streit entscheidet der Admin. Er kann Spieler stummschalten oder sperren.

Viel Spaß beim Überleben!
RULES
        )
        chown root:ruinborn "$ETC/rules.txt"
        chmod 0640 "$ETC/rules.txt"
    fi
fi

# ------------------------------------------------------------------ Install

DB=$DATA/ruinborn.db
APK=$DATA/apk/ruinborn.apk
backup=""
# Exists while an update is not finished. Left over from an interrupted run it means: .prev and the backup belong to the
# last version that worked, so they must stay.
UPDATING=$OPT/UPDATING

started=false

# Brings the previous version back after any failure once the service was stopped. The database is only restored
# if the new version ran, because migrations only run forward and the old JAR must not see a migrated schema.
restore_previous() {
    # set -E also fires the trap inside pipelines and $(...). Only the main shell rolls back, otherwise it happens twice.
    [ "$BASH_SUBSHELL" = 0 ] || exit 1
    trap - ERR
    set +e
    say "Ruinborn $VERSION ließ sich nicht installieren oder starten, stelle ${current:-die vorige Version} wieder her ..." >&2
    systemctl stop ruinborn
    [ -f "$JAR.prev" ] && cp -p "$JAR.prev" "$JAR"
    # The new app does not work with the old server.
    [ -f "$APK.prev" ] && svc_copy "$APK.prev" "$APK"
    if [ "$started" = true ] && [ -n "$backup" ]; then
        as_svc rm -f "$DB-wal" "$DB-shm"
        # Without its database the old version would start with an empty world.
        svc_copy "$backup" "$DB" || die "Die Datenbank ließ sich nicht zurückspielen, der Dienst bleibt aus. Sie liegt unversehrt in $backup. Schaffe Platz und starte das Skript erneut."
        [ -f "$backup-wal" ] && svc_copy "$backup-wal" "$DB-wal"
    fi
    systemctl start ruinborn 9>&-
    wait_healthy || die "Auch die vorige Version startet nicht. Details: journalctl -u ruinborn -n 100"
    rm -f "$UPDATING"
    die "Update auf $VERSION fehlgeschlagen, ${current:-die vorige Version} läuft wieder. Details: journalctl -u ruinborn -n 100"
}

if [ "$first_install" = false ]; then
    # Before the trap is set: a rollback must never find the JAR of an even older version here.
    interrupted=false
    # If the server answers, the interrupted update worked after all and somebody may have played since.
    if [ -f "$UPDATING" ] && ! HEALTH_TIMEOUT=1 wait_healthy; then interrupted=true; fi
    if [ -f "$JAR" ] && [ "$interrupted" = false ]; then cp -p "$JAR" "$JAR.prev"; fi
    # A lost SSH connection or Ctrl+C must not end the script while the service is down, nobody would start it again.
    trap '' HUP INT PIPE
    say "Stoppe den Dienst ..."
    # Missing if the first install did not get this far.
    if [ -f "$UNIT" ]; then systemctl stop ruinborn; fi
    copy=$DATA/backups/before-update-${current:-unknown}.db
    if [ "$interrupted" = true ] && [ -f "$copy" ]; then
        backup=$copy
        # The run before could not bring the database back.
        if [ ! -f "$DB" ]; then
            as_svc rm -f "$DB-wal" "$DB-shm"
            svc_copy "$backup" "$DB" || die "Die Datenbank ließ sich nicht zurückspielen, der Dienst bleibt aus. Sie liegt unversehrt in $backup. Schaffe Platz und starte das Skript erneut."
            if [ -f "$backup-wal" ]; then svc_copy "$backup-wal" "$DB-wal"; fi
        fi
        # Only for the case that somebody has played on this state already.
        copy=$DATA/backups/before-update-interrupted.db
    fi
    # From here on every failing command rolls back (set -E: also inside functions).
    set -E
    trap restore_previous ERR
    if [ "$interrupted" = false ]; then
        if [ -f "$APK" ]; then svc_copy "$APK" "$APK.prev"; else as_svc rm -f "$APK.prev"; fi
    fi
    if [ -f "$DB" ]; then
        svc_copy "$DB" "$copy"
        if [ -f "$DB-wal" ]; then svc_copy "$DB-wal" "$copy-wal"; else as_svc rm -f "$copy-wal"; fi
        backup=${backup:-$copy}
        # Keep the three newest update backups.
        as_svc find "$DATA/backups" -maxdepth 1 -name 'before-update-*.db' -printf '%T@ %p\n' | sort -rn | tail -n +4 |
            cut -d' ' -f2- | while read -r old; do as_svc rm -f "$old" "$old-wal"; done
    fi
fi

touch "$UPDATING"
install -m 0644 "$tmp/ruinborn-server.jar" "$JAR.new"
mv -fT "$JAR.new" "$JAR"
as_svc tee "$APK.new" < "$tmp/ruinborn.apk" > /dev/null
as_svc chmod 0600 "$APK.new"
as_svc mv -fT "$APK.new" "$APK"

cat > "$UNIT" <<EOF
[Unit]
Description=Ruinborn Game Server
After=network-online.target
Wants=network-online.target

[Service]
User=ruinborn
WorkingDirectory=$DATA
ExecStart=$JAVA --enable-native-access=ALL-UNNAMED -Xmx512m -XX:+ExitOnOutOfMemoryError -jar $JAR --config $CFG
Restart=on-failure
RestartSec=5
# 78: broken config.json or balance.json, a restart does not help.
RestartPreventExitStatus=78
UMask=0077
LimitCORE=0
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ReadWritePaths=$DATA

[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload
systemctl enable ruinborn >/dev/null 2>&1
say "Starte Ruinborn $VERSION ..."
started=true
# Restart: a server from a try before "Neu beginnen" may still run with the old config.
systemctl restart ruinborn 9>&-

if wait_healthy; then
    trap - ERR
    printf '%s\n' "$VERSION" > "$OPT/VERSION"
    rm -f "$UPDATING"
elif [ "$first_install" = true ]; then
    die "Ruinborn startet nicht. Details: journalctl -u ruinborn -n 100. Neu beginnen: rm $CFG, dann bash install.sh"
else
    restore_previous
fi

# ------------------------------------------------------------------ Summary

if [ "$first_install" = true ]; then
    target=127.0.0.1
    [ "$BIND" = 0.0.0.0 ] && target=$(hostname -I | awk '{print $1}')
    [ "$BIND" = ::1 ] && target="[::1]"
    cat <<EOF

Ruinborn $VERSION läuft.

Reverse Proxy:   $PUBLIC_URL  ->  http://$target:$PORT  (WebSockets weiterleiten,
                 Besucher-IP an X-Forwarded-For anhängen)
Einladungscode:  $INVITE
Admin:           Registriere dich in der App mit dem Namen "$ADMIN", dann bist du Admin.
Android-App:     $PUBLIC_URL/download/ruinborn.apk
Konfiguration:   $CFG (nach Änderungen: systemctl restart ruinborn)
Serverregeln:    $ETC/rules.txt (anpassen, dann systemctl restart ruinborn)
Update:          curl -fsSLO https://github.com/$REPO/releases/latest/download/install.sh && bash install.sh
EOF
else
    say "Ruinborn $VERSION läuft (vorher ${current:-unbekannt})."
fi
