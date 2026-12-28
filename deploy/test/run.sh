#!/bin/bash
# Runs deploy/install.sh in throwaway Debian 13 containers against fake release assets (see scenarios.sh).
# Needs Docker. Builds the server JAR first unless RUINBORN_TEST_JAR points to one.
# Usage: deploy/test/run.sh            (DOCKER="docker --context default" to pick a Docker context)
set -euo pipefail
repo=$(cd "$(dirname "$0")/../.." && pwd)
read -ra docker <<< "${DOCKER:-docker}"
jar=${RUINBORN_TEST_JAR:-$repo/server/build/libs/ruinborn-server.jar}
if [ -z "${RUINBORN_TEST_JAR:-}" ]; then (cd "$repo" && ./gradlew :server:buildFatJar -q); fi
[ -f "$jar" ] || { echo "Server JAR not found: $jar" >&2; exit 1; }

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp "$jar" "$work/ruinborn-server.jar"
cp "$repo/deploy/install.sh" "$repo/deploy/test/scenarios.sh" "$work/"
chmod -R a+rX "$work"

"${docker[@]}" build -q -t ruinborn-install-test "$repo/deploy/test" >/dev/null
for scenario in main proxy recover; do
    echo "=== $scenario"
    "${docker[@]}" run --rm -v "$work:/work:ro" ruinborn-install-test bash /work/scenarios.sh "$scenario"
done
echo "All install script scenarios passed."
