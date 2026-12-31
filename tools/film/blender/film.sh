#!/bin/bash
# Renders the intro in stages: film.sh 4 works for four hours and stops, the next call goes on where it was. When everything is there it makes the video.
# The graphics card starts at the beginning, the processor at the end, they meet somewhere in the middle. Only one process may use the graphics card, two of them
# can block each other. Whoever has not finished a picture for ten minutes is started again.
set -u
HOURS=${1:-4}
HERE=$(cd "$(dirname "$0")" && pwd)
BLENDER=${BLENDER:-$HOME/.cache/ruinborn-film/run.sh}
OUT=${OUT:-$HERE/../out}
PATIENCE=${PATIENCE:-600}
mkdir -p "$OUT/blender-full"
rm -f "$OUT"/blender-full/*.lock "$OUT"/blender-full/*.part.png          # of somebody who was switched off
END=$(($(date +%s) + $(printf '%.0f' "$(echo "$HOURS * 3600" | bc)")))
trap 'trap - INT TERM; kill 0' INT TERM

# work NAME OPTIONS...: renders until the time is up or nothing is left
work() {
  local log=$OUT/$1.log
  shift
  while :; do
    local left=$((END - $(date +%s)))
    [ "$left" -gt 60 ] || return 0
    "$@" --hours "$(echo "scale=4; $left / 3600" | bc)" >"$log" 2>&1 &
    local p=$!
    while kill -0 $p 2>/dev/null; do
      sleep 10
      if [ $(($(date +%s) - $(stat -c %Y "$log"))) -gt "$PATIENCE" ]; then
        kill -9 $p
        echo "$(date +%H:%M)  hing fest, neu gestartet: $log" >>"$OUT/film.log"
        rm -f "$OUT"/blender-full/*-$p.part.png
      fi
    done
    wait $p && return 0
    sleep 5
  done
}

work gpu nice -n 10 "$BLENDER" -b -P "$HERE/render.py" -- &
FILM_DEVICE=CPU work cpu nice -n 15 "$BLENDER" -b -t "$(($(nproc) - 4))" -P "$HERE/render.py" -- --backwards &
while [ -n "$(jobs -rp)" ]; do
  printf '\r%s  %d Bilder fertig   ' "$(date +%H:%M)" "$(find "$OUT/blender-full" -name '????.png' | wc -l)"
  sleep 20
done
echo
python3 "$HERE/cut.py" --out "$OUT" || echo "Beim nächsten Mal geht es weiter: $0 $HOURS"
