#!/bin/bash
# Install script scenarios, run inside the test container by run.sh. "main" covers install, rerun, update,
# broken download, failed update with rollback, downgrade and a lost connection. "proxy" covers the
# interactive first install with a remote proxy. "recover" covers updates that are started twice or interrupted, and
# first installs that did not finish. Each check prints PASS or stops the run with FAIL.
set -euo pipefail
mode=${1:?main, proxy or recover}
assets=/srv/assets
cfg=/etc/ruinborn/config.json
data=/var/lib/ruinborn

# Like a real admin: in root's home, which the service user may not enter.
chmod 0700 /root
cd /root

pass() { echo "PASS: $*"; }
die() { echo "FAIL: $*"; tail -n 30 /var/log/ruinborn-test.log 2>/dev/null || true; exit 1; }
health() { curl -fsS "http://127.0.0.1:8080/api/health" 2>/dev/null; }
installed() { cat /opt/ruinborn/VERSION; }
pid() { cat /run/ruinborn.pid; }
inst() {
    local version=$1
    shift
    RUINBORN_BASE_URL="http://127.0.0.1:8000/$version" RUINBORN_HEALTH_TIMEOUT=30 bash /work/install.sh --version "$version" "$@"
}

# Fake release: one directory per version with the assets and their checksums.
release() {
    mkdir -p "$assets/$1"
    cp "$2" "$assets/$1/ruinborn-server.jar"
    echo "apk $1" > "$assets/$1/ruinborn.apk"
    (cd "$assets/$1" && sha256sum ruinborn-server.jar > ruinborn-server.jar.sha256 && sha256sum ruinborn.apk > ruinborn.apk.sha256)
}
release v0.9.0 /work/ruinborn-server.jar
release v1.0.0 /work/ruinborn-server.jar
release v1.0.1 /work/ruinborn-server.jar
release v1.0.2 /work/ruinborn-server.jar
release v1.0.4 /work/ruinborn-server.jar
echo "0000000000000000000000000000000000000000000000000000000000000000  ruinborn-server.jar" > "$assets/v1.0.2/ruinborn-server.jar.sha256"
# v1.0.3 behaves like a release whose migration breaks the database and then dies.
mkdir -p /tmp/broken
cat > /tmp/broken/Main.java <<'JAVA'
public class Main {
    public static void main(String[] args) throws Exception {
        try (var f = new java.io.RandomAccessFile("/var/lib/ruinborn/ruinborn.db", "rw")) { f.write("BROKEN".getBytes()); }
        System.exit(1);
    }
}
JAVA
javac -d /tmp/broken /tmp/broken/Main.java
jar --create --file /tmp/broken.jar --main-class Main -C /tmp/broken Main.class
release v1.0.3 /tmp/broken.jar
python3 -m http.server 8000 --bind 127.0.0.1 --directory "$assets" >/dev/null 2>&1 &
sleep 1

if [ "$mode" = main ]; then
    out=$(inst v1.0.0 --public-url https://ruinborn.test --admin anna) || die "first install failed: $out"
    [ "$(health)" = ok ] || die "health after first install"
    [ "$(installed)" = v1.0.0 ] || die "VERSION after first install"
    grep -Eq '"inviteCode": "[0-9a-f]{32}"' "$cfg" || die "invite code"
    grep -q '"proxy": "127.0.0.1"' "$cfg" || die "proxy"
    grep -q '"bindHost": "127.0.0.1"' "$cfg" || die "bindHost"
    grep -q '"publicUrl": "https://ruinborn.test"' "$cfg" || die "publicUrl"
    grep -q '"admins": \["anna"\]' "$cfg" || die "admins"
    grep -q '"rulesPath": "/etc/ruinborn/rules.txt"' "$cfg" || die "rulesPath"
    [ "$(stat -c '%a %U %G' /etc/ruinborn/rules.txt)" = "640 root ruinborn" ] || die "rules permissions"
    [ "$(head -n 1 /etc/ruinborn/rules.txt)" = Serverregeln ] || die "default rules text"
    [ "$(stat -c '%a %U %G' "$cfg")" = "640 root ruinborn" ] || die "config permissions"
    [ "$(stat -c '%a %U' "$data")" = "700 ruinborn" ] || die "data permissions"
    [ "$(cat "$data/apk/ruinborn.apk")" = "apk v1.0.0" ] || die "apk"
    grep -q '^RestartPreventExitStatus=78$' /etc/systemd/system/ruinborn.service || die "unit exit 78"
    # The alternatives path, so a later Java LTS switch does not break the unit.
    grep -q "^ExecStart=$(command -v java) " /etc/systemd/system/ruinborn.service || die "unit java path"
    invite=$(sed -n 's/.*"inviteCode": "\([0-9a-f]*\)".*/\1/p' "$cfg")
    [ "$(grep -c "$invite" <<< "$out")" = 1 ] || die "invite code shown exactly once"
    pass "first install"

    code=0
    java -jar /opt/ruinborn/ruinborn-server.jar --config /nonexistent.json >/dev/null 2>&1 || code=$?
    [ "$code" = 78 ] || die "missing config exits with 78, got $code"
    pass "config error exits with 78"

    cfg_sum=$(sha256sum "$cfg")
    before=$(pid)
    inst v1.0.0 >/dev/null || die "rerun same version"
    [ "$(sha256sum "$cfg")" = "$cfg_sum" ] || die "rerun changed config"
    [ "$(pid)" = "$before" ] || die "rerun restarted the service"
    pass "rerun of the same version changes nothing"

    # The service user owns the data directory. A symlink planted there must not let root write elsewhere.
    echo secret > /root/victim
    ln -s /root/victim "$data/backups/before-update-v1.0.0.db"
    echo "Hausregel: Sonntags ist Ruhetag." >> /etc/ruinborn/rules.txt
    inst v1.0.1 >/dev/null || die "update"
    grep -q 'Hausregel' /etc/ruinborn/rules.txt || die "update overwrote the rules file"
    [ "$(installed)" = v1.0.1 ] || die "VERSION after update"
    [ "$(cat /root/victim)" = secret ] || die "update wrote through a symlink as root"
    [ -f "$data/backups/before-update-v1.0.0.db" ] && [ ! -L "$data/backups/before-update-v1.0.0.db" ] || die "backup before update"
    [ "$(sha256sum "$cfg")" = "$cfg_sum" ] || die "update changed config"
    [ "$(health)" = ok ] || die "health after update"
    pass "update"

    before=$(pid)
    if inst v1.0.2 >/dev/null 2>&1; then die "wrong checksum accepted"; fi
    [ "$(pid)" = "$before" ] || die "wrong checksum touched the running server"
    [ "$(installed)" = v1.0.1 ] || die "VERSION after wrong checksum"
    [ "$(health)" = ok ] || die "health after wrong checksum"
    pass "wrong checksum leaves the server alone"

    if inst v1.0.3 >/dev/null 2>&1; then die "broken release reported success"; fi
    [ "$(installed)" = v1.0.1 ] || die "VERSION after rollback"
    cmp -s /opt/ruinborn/ruinborn-server.jar "$assets/v1.0.1/ruinborn-server.jar" || die "JAR after rollback"
    [ "$(health)" = ok ] || die "health after rollback (database not restored?)"
    pass "failed update rolls back JAR and database"

    # A failure after the service was stopped (here: the APK cannot be written) must bring the old version back.
    mv "$data/apk/ruinborn.apk" /tmp/apk.keep
    mkdir "$data/apk/ruinborn.apk"
    if inst v1.0.4 >/dev/null 2>&1; then die "failing install step reported success"; fi
    [ "$(installed)" = v1.0.1 ] || die "VERSION after failing install step"
    [ "$(health)" = ok ] || die "service down after a failing install step"
    rmdir "$data/apk/ruinborn.apk"
    mv /tmp/apk.keep "$data/apk/ruinborn.apk"
    pass "error after stopping rolls back"

    # A failure while cleaning up old backups happens in a pipeline and before the new JAR is in place. The rollback
    # must run once and must keep the installed JAR, not the one from the update before.
    echo "older jar" > /opt/ruinborn/ruinborn-server.jar.prev
    mkdir -p /tmp/failing
    printf '#!/bin/sh\nexit 1\n' > /tmp/failing/cut
    chmod -R a+rx /tmp/failing
    if out=$(PATH=/tmp/failing:$PATH inst v1.0.4 2>&1); then die "failing backup cleanup reported success"; fi
    [ "$(grep -c '^Fehler:' <<< "$out")" = 1 ] || die "rollback ran more than once: $out"
    cmp -s /opt/ruinborn/ruinborn-server.jar "$assets/v1.0.1/ruinborn-server.jar" || die "JAR after failing backup cleanup"
    [ "$(health)" = ok ] || die "health after failing backup cleanup"
    pass "early error rolls back once and keeps the installed JAR"

    cp -p "$cfg" /tmp/cfg.keep
    sed -i '/"proxy"/d' "$cfg"
    if inst v1.0.4 >/dev/null 2>&1; then die "config without proxy accepted"; fi
    [ "$(installed)" = v1.0.1 ] || die "VERSION after refused config"
    cp -p /tmp/cfg.keep "$cfg"
    pass "config without proxy refused"

    if inst v0.9.0 >/dev/null 2>&1; then die "downgrade accepted"; fi
    [ "$(installed)" = v1.0.1 ] || die "VERSION after refused downgrade"
    pass "downgrade refused"

    [ "$(find "$data/backups" -name 'before-update-*.db' | wc -l)" -le 3 ] || die "more than 3 update backups"
    pass "update backups limited"

    # The SSH connection breaks right after the service was stopped: the terminal is gone and the shell gets SIGHUP.
    # Nobody is there to start the server again, so the update has to finish on its own.
    RUINBORN_BASE_URL="http://127.0.0.1:8000/v1.0.4" RUINBORN_HEALTH_TIMEOUT=30 python3 - <<'PY'
import os, pty
pid, terminal = pty.fork()
if pid == 0:
    os.execvp("bash", ["bash", "/work/install.sh", "--version", "v1.0.4"])
seen = b""
while b"Stoppe den Dienst" not in seen:
    seen += os.read(terminal, 1024)
os.close(terminal)
os.waitpid(pid, 0)
PY
    for _ in $(seq 1 10); do [ "$(health)" = ok ] && break; sleep 1; done
    [ "$(health)" = ok ] || die "service down after a lost connection"
    [ "$(installed)" = v1.0.4 ] || die "VERSION after a lost connection"
    pass "update finishes after a lost connection"
elif [ "$mode" = recover ]; then
    prev=/opt/ruinborn/ruinborn-server.jar.prev
    jar=/opt/ruinborn/ruinborn-server.jar
    accounts() { python3 -c "import sqlite3; print(sqlite3.connect('file:$data/ruinborn.db?mode=ro', uri=True).execute('select count(*) from account').fetchone()[0])"; }
    register() {
        curl -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' -H 'X-Forwarded-For: 198.51.100.1' \
            -d "{\"username\":\"$1\",\"password\":\"geheim123\",\"inviteCode\":\"$2\",\"rulesAccepted\":true}" http://127.0.0.1:8080/api/auth/register
    }
    old_version_runs() {
        [ "$(health)" = ok ] || die "$1: service down"
        [ "$(installed)" = v1.0.0 ] || die "$1: VERSION"
        cmp -s "$jar" "$assets/v1.0.0/ruinborn-server.jar" || die "$1: JAR"
        [ "$(accounts)" = "${2:-1}" ] || die "$1: players lost"
        [ "$(cat "$data/apk/ruinborn.apk")" = "apk v1.0.0" ] || die "$1: the APK does not fit the server"
    }

    # The disk was full after config.json was written: there is a config but no service yet. The stub does not know that
    # the real systemctl refuses to stop a unit that does not exist.
    mkdir -p /tmp/nospace
    printf '#!/bin/sh\ncase "$*" in *ruinborn-server.jar.new*) exit 1 ;; esac\nexec /usr/bin/install "$@"\n' > /tmp/nospace/install
    # shellcheck disable=SC2016 # the generated script expands them, not this one
    printf '#!/bin/sh\nif [ "$1" = stop ] && [ ! -f /etc/systemd/system/ruinborn.service ]; then exit 5; fi\nexec %s "$@"\n' "$(command -v systemctl)" > /tmp/nospace/systemctl
    chmod -R a+rx /tmp/nospace
    if PATH=/tmp/nospace:$PATH inst v1.0.0 --public-url https://ruinborn.test --admin anna >/dev/null 2>&1; then die "failed first install reported success"; fi
    rm /tmp/nospace/install
    out=$(PATH=/tmp/nospace:$PATH inst v1.0.0 2>&1) || die "second try of the first install failed: $out"
    [ "$(health)" = ok ] || die "health after the second try"
    pass "first install can be repeated after it failed"

    # "Neu beginnen: rm config.json" while the server of the first try is still running.
    rm "$cfg"
    ln -s /root "$data/link" && mv -T "$data/backups" "$data/backups.keep" && ln -s /root "$data/backups"
    chmod 0711 /root
    inst v1.0.0 --public-url https://ruinborn.test --admin anna >/dev/null 2>&1 || true
    [ "$(stat -c '%a %U' /root)" = "711 root" ] || die "root changed the owner behind a symlink of the service user"
    chmod 0700 /root
    rm -f "$data/backups" "$data/link" "$cfg" && mv -T "$data/backups.keep" "$data/backups"
    inst v1.0.0 --public-url https://ruinborn.test --admin anna >/dev/null || die "new start"
    code=$(sed -n 's/.*"inviteCode": "\([0-9a-f]*\)".*/\1/p' "$cfg")
    [ "$(register anna "$code")" = 200 ] || die "the printed invite code does not work"
    pass "starting over uses the new config"

    # The admin starts the same command again although the first run is still busy, unseen after a lost connection (E-96).
    inst v1.0.3 >/tmp/run1 2>&1 &
    first=$!
    for _ in $(seq 1 50); do grep -q 'Starte Ruinborn' /tmp/run1 && break; sleep 0.2; done
    if out=$(inst v1.0.3 2>&1); then die "second run reported success"; fi
    grep -q 'läuft bereits' <<< "$out" || die "second run was not refused: $out"
    if wait "$first"; then die "broken release reported success"; fi
    old_version_runs "after two runs at once"
    pass "a second run at the same time is refused"

    # Power loss while the new version is starting, then the same command again.
    setsid env RUINBORN_BASE_URL=http://127.0.0.1:8000/v1.0.3 RUINBORN_HEALTH_TIMEOUT=30 bash /work/install.sh --version v1.0.3 >/tmp/run2 2>&1 &
    for _ in $(seq 1 50); do grep -q 'Starte Ruinborn' /tmp/run2 && break; sleep 0.2; done
    pkill -9 -f 'install.sh --version v1.0.3'
    sleep 1
    if inst v1.0.3 >/dev/null 2>&1; then die "broken release reported success"; fi
    old_version_runs "after an interrupted update"
    cmp -s "$prev" "$assets/v1.0.0/ruinborn-server.jar" || die "the previous JAR was overwritten"
    pass "repeating an interrupted update keeps the way back"

    # The database cannot be copied back: an empty world must not start in its place. runuser sets its own PATH, so the
    # failing cp is simulated one step earlier.
    mkdir -p /tmp/failing
    # shellcheck disable=SC2016 # the generated script expands them, not this one
    printf '#!/bin/sh\nfor last; do :; done\n[ "$4 $last" = "cp %s" ] && exit 1\nexec %s "$@"\n' "$data/ruinborn.db" "$(command -v runuser)" > /tmp/failing/runuser
    chmod -R a+rx /tmp/failing
    if out=$(PATH=/tmp/failing:$PATH inst v1.0.3 2>&1); then die "failed restore reported success"; fi
    [ "$(systemctl is-active ruinborn || true)" = inactive ] || die "the service runs without its database: $out"
    grep -q 'before-update-v1.0.0.db' <<< "$out" || die "the message does not name the backup: $out"
    if inst v1.0.3 >/dev/null 2>&1; then die "broken release reported success"; fi
    old_version_runs "after repeating a failed restore"
    pass "a failed restore leaves the service off and can be repeated"

    # Power loss while a good version is starting: it runs after the reboot and everybody plays on. If a later update
    # fails, nobody may lose what happened since.
    setsid env RUINBORN_BASE_URL=http://127.0.0.1:8000/v1.0.1 RUINBORN_HEALTH_TIMEOUT=30 bash /work/install.sh --version v1.0.1 >/tmp/run3 2>&1 &
    for _ in $(seq 1 50); do [ -f /run/ruinborn.pid ] && grep -q 'Starte Ruinborn' /tmp/run3 && break; sleep 0.2; done
    pkill -9 -f 'install.sh --version v1.0.1' || die "the update was faster than the test"
    [ "$(installed)" = v1.0.0 ] || die "the update was faster than the test"
    systemctl restart ruinborn
    for _ in $(seq 1 30); do [ "$(health)" = ok ] && break; sleep 0.5; done
    code=$(sed -n 's/.*"inviteCode": "\([0-9a-f]*\)".*/\1/p' "$cfg")
    [ "$(register bert "$code")" = 200 ] || die "register after the reboot"
    if inst v1.0.3 >/dev/null 2>&1; then die "broken release reported success"; fi
    [ "$(health)" = ok ] || die "service down after the failed update"
    [ "$(accounts)" = 2 ] || die "a failed update took back what was played after an interrupted one"
    pass "an interrupted update that worked is not taken back later"

    # The health check asks 127.0.0.1, so a server on another address would be rolled back although it runs.
    cp -p "$cfg" /tmp/cfg.keep
    before=$(pid)
    sed -i 's/"bindHost": "127.0.0.1"/"bindHost": "192.0.2.7"/' "$cfg"
    if out=$(inst v1.0.1 2>&1); then die "unreachable bindHost accepted"; fi
    grep -q 'bindHost' <<< "$out" || die "the message does not name bindHost: $out"
    [ "$(pid)" = "$before" ] || die "the service was touched"
    cp -p /tmp/cfg.keep "$cfg"
    sed -i 's/"port": 8080/"port" : 8080/; s/"bindHost": /"bindHost" : /' "$cfg"
    inst v1.0.0 >/dev/null || die "a space before the colon breaks the health check"
    cp -p /tmp/cfg.keep "$cfg"
    pass "bindHost and port are read correctly"

    # The steps for a downgrade from docs/OPERATIONS.md.
    inst v1.0.1 >/dev/null || die "update"
    systemctl stop ruinborn
    runuser -u ruinborn -- cp "$data/backups/before-update-v1.0.0.db" "$data/ruinborn.db"
    rm -f "$data/ruinborn.db-wal" "$data/ruinborn.db-shm" /opt/ruinborn/VERSION
    inst v1.0.0 >/dev/null || die "documented downgrade"
    old_version_runs "after the documented downgrade" 2
    pass "downgrade by hand"
else
    out=$(printf 'https://ruinborn.test\nanna\n10.0.0.5\n\n' | inst v1.0.0) || die "interactive install failed: $out"
    grep -q '"bindHost": "0.0.0.0"' "$cfg" || die "bindHost for remote proxy"
    grep -q '"proxy": "10.0.0.5"' "$cfg" || die "proxy"
    grep -q '"port": 8080' "$cfg" || die "default port"
    [ "$(health)" = ok ] || die "health via loopback with remote proxy"
    [ "$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8080/api/version)" = 403 ] || die "loopback may only reach health"
    own=$(hostname -I | awk '{print $1}')
    [ "$(curl -s -o /dev/null -w '%{http_code}' "http://$own:8080/api/health")" = 403 ] || die "foreign peer must get 403"
    pass "remote proxy: only health from loopback, 403 for others"
fi
echo "Scenario $mode passed."
