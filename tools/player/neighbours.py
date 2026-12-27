#!/usr/bin/env python3
"""Automatic neighbours: three ordinary accounts that play by fixed rules, without any AI.

They build, research, train, hunt zombies and gather. They never attack players and measure their growth against the
owner, so nobody runs away. A systemd timer starts the logins. The game server needs no change.

  sudo python3 neighbours.py setup     create the accounts and the timers, again to update the program
  python3 neighbours.py play STYLE     one session with the access from the environment (see ruinborn.py)
"""
import argparse
import datetime
import getpass
import os
import pathlib
import random
import re
import secrets
import shutil
import subprocess
import sys
import time
import typing
import zoneinfo

import ruinborn as r

TIMEZONE = "Europe/Berlin"
ROUNDS = 3                   # short orders finish during a session, then the queues are filled again
PAUSE_SEC = (240, 360)
MAX_DISTANCE = 40            # tiles, farther targets are not worth the way
MAX_LOSS = 0.1               # share of a march that a fight may cost
NEAR = (5, 10)               # tiles between a new neighbour and the owner
FAR = 15                     # a neighbour farther away than this moves
SETTLED_HQ = 4               # from here on nobody moves any more
MILITARY_PER_DAY = 0.8       # sum of the shares of the stock that go into troops on one day
MIN_ORDER = 5
FIXED_PLOTS = {"MAUER": "WALL", "LAGER": "WAREHOUSE", "KASERNE": "BARRACKS", "FABRIK": "FACTORY", "SCHIESSSTAND": "RANGE",
               "LAZARETT": "HOSPITAL", "LABOR": "LAB", "SAMMELPUNKT": "RALLY_POINT", "ALLIANZ": "ALLIANCE_CENTER"}


class Style(typing.NamedTuple):
    hq_lead: int             # highest HQ level compared to the owner
    power: float             # highest power compared to the owner
    hunts: int               # zombie marches per round, the other heroes gather
    hours: tuple             # hours of the day with a login
    techs: tuple             # favourites among equally high technologies


STYLES = {
    "hunter": Style(1, 1.1, 99, (8, 12, 16, 19, 21), ("ZOMBIOLOGY", "DRILL", "CONSTRUCTION")),
    "gatherer": Style(0, 1.0, 0, (9, 13, 18, 22), ("GATHERING", "AGRICULTURE", "WOODWORKING", "METALLURGY")),
    "easygoing": Style(-2, 0.8, 1, (11, 20), ("CONSTRUCTION", "STORAGE")),
}


def distance(a, b):
    return ((a["x"] - b["x"]) ** 2 + (a["y"] - b["y"]) ** 2) ** 0.5


def attempt(game, text, path, body):
    """Sends a command. A refusal by the game rules is normal, everything else ends the session."""
    try:
        game.post(path, body)
        print("  " + text)
        return True
    except r.ApiError as e:
        if e.status not in (400, 404, 409):
            raise
        return False


# ---------------------------------------------------------------- Decisions

def hq_allowed(hq, owner, style):
    return hq + 1 <= owner["hq"] + style.hq_lead


def can_pay(state, cost, reserve=(0, 0, 0)):
    return all(have["amount"] - keep >= c for have, keep, c in zip(state["resources"], reserve, cost))


def scarcest(state):
    """Resources sorted by how long the stock lasts compared to the production."""
    return [x["resource"] for x in sorted(state["resources"], key=lambda x: x["amount"] / (x["perHour"] + 1))]


def hq_plan(balance, state, allowed):
    """Buildings that keep the HQ from growing (Rules.hqBlocker), and the resources to save for the next step."""
    if not allowed:
        return [], [0, 0, 0]
    hq = r.hq_of(state)
    following = hq + (2 if any(t.get("plot") == "HQ" for t in state["timers"]) else 1)
    if following > balance["buildings"]["HQ"]["maxLevel"]:
        return [], [0, 0, 0]
    levels = {b["plot"]: b["level"] for b in state["buildings"]}
    blockers = [plot for plot, kind in FIXED_PLOTS.items() if balance["buildings"][kind]["unlockHq"] < following
                and levels.get(plot, 0) < (following - 1 if kind == "WALL" else following - balance["hqMaxGap"])]
    reserve = r.building_cost(balance, "HQ", following)
    if "MAUER" in blockers:
        reserve = [a + b for a, b in zip(reserve, r.building_cost(balance, "WALL", levels.get("MAUER", 0) + 1))]
    return blockers, reserve


def next_build(balance, state, allowed, refused):
    """The next building order or None: HQ, what blocks it, warehouse and production, then the rest from the surplus."""
    running = {t["plot"] for t in state["timers"] if t["kind"] == "BUILD"}
    if len(running) >= state["limits"]["buildQueues"]:
        return None
    built, hq = {b["plot"]: b for b in state["buildings"]}, r.hq_of(state)
    blockers, reserve = hq_plan(balance, state, allowed)
    rank = scarcest(state)
    producers = [r.PRODUCERS[x] for x in rank]
    important = (["HQ"] if allowed and not blockers else []) + blockers + ["LAGER"]
    important += [p for p, need in balance["resourcePlots"].items() if p not in built and need <= hq]
    important += sorted((p for p in built if p in balance["resourcePlots"]), key=lambda p: (producers.index(built[p]["type"]), built[p]["level"]))
    rest = sorted((p for p in FIXED_PLOTS if p not in important), key=lambda p: built.get(p, {"level": 0})["level"])
    for plot in important + rest:
        if plot in running or plot in refused:
            continue
        kind = built[plot]["type"] if plot in built else FIXED_PLOTS.get(plot, producers[0])
        level = built.get(plot, {"level": 0})["level"] + 1
        if plot != "HQ" and level > hq or balance["buildings"][kind]["unlockHq"] > hq or level > balance["buildings"][kind]["maxLevel"]:
            continue
        if can_pay(state, r.building_cost(balance, kind, level), reserve if plot in rest else (0, 0, 0)):
            return {"plot": plot, **({} if plot in built or plot in FIXED_PLOTS else {"type": kind})}
    return None


def next_speedup(balance, state):
    """(timer, item, count): HQ and wall first, then the longest order, without wasting more than half of an item."""
    speed = {i["item"]: balance["items"]["speedups"][i["item"]] * 1000 / state["gameSpeed"] for i in state["items"]
             if i["item"] in balance["items"]["speedups"] and i["count"] > 0}
    owned = {i["item"]: i["count"] for i in state["items"]}
    timers = [t for t in state["timers"] if t["kind"] == "BUILD"]
    for t in sorted(timers, key=lambda t: (t["plot"] in ("HQ", "MAUER"), t["endsAt"]), reverse=True):
        left = t["endsAt"] - state["serverTime"]
        for item, ms in sorted(speed.items(), key=lambda x: -x[1]):
            if ms <= left:
                return t["id"], item, min(owned[item], int(left // ms))
        smallest = min(speed, key=speed.get, default=None)
        if smallest and left > 0 and speed[smallest] <= 2 * left:
            return t["id"], smallest, 1
    return None


def next_research(balance, state, style, reserve):
    lab = next((b["level"] for b in state["buildings"] if b["type"] == "LAB"), 0)
    if not lab or any(t["kind"] == "RESEARCH" for t in state["timers"]):
        return None
    b = balance["buildings"]["LAB"]
    for t in sorted(state["research"], key=lambda t: (t["level"], style.techs.index(t["tech"]) if t["tech"] in style.techs else 99)):
        level = t["level"] + 1
        if level <= balance["research"]["maxLevel"] and b["labPerResearchLevel"] * level + b["labOffset"] <= lab \
                and can_pay(state, r.research_cost(balance, level), reserve):
            return t["tech"]
    return None


def next_training(balance, state, owner, style):
    """An order for the rarest unit that keeps the power, including running orders, below the limit of the style."""
    running = [t for t in state["timers"] if t["kind"] == "TRAIN"]
    room = owner["power"] * style.power - state["power"] - sum(r.unit_power(balance, t["unitType"], t["tier"]) * t["count"] for t in running)
    count = {u: sum(t["home"] + t["wounded"] for t in state["troops"] if t["type"] == u) for u in r.TRAINERS.values()}
    level = {b["type"]: b["level"] for b in state["buildings"]}
    for kind in sorted((k for k in r.TRAINERS if k in level and k not in {t["target"] for t in running}), key=lambda k: count[r.TRAINERS[k]]):
        tier = sum(level[kind] >= need for need in balance["tiers"]["unlockLevels"])
        cost = r.costs(balance["units"][r.TRAINERS[kind]]["cost"], balance["tiers"]["statGrowth"] ** (tier - 1))
        share = MILITARY_PER_DAY / len(style.hours)
        b = balance["buildings"][kind]
        n = min([b["orderBase"] + b["orderPerLevel"] * (level[kind] - 1), int(room // r.unit_power(balance, r.TRAINERS[kind], tier))]
                + [int(have["amount"] * share // c) for have, c in zip(state["resources"], cost) if c])
        if n >= MIN_ORDER:
            return {"building": kind, "tier": tier, "count": n}
    return None


# ---------------------------------------------------------------- One session

def settle_nearby(game, balance, owner):
    """A new account stands anywhere on the map and moves close to the owner, as far as its HQ level allows."""
    state, home = game.get("/api/state"), owner["base"]
    vouchers = any(i["item"] == "RELOCATE" and i["count"] for i in state["items"])
    if not vouchers or r.hq_of(state) >= SETTLED_HQ or distance(state["base"], home) <= FAR or state["marches"]:
        return
    m, need = balance["map"], balance["relocation"]["minHqByZone"]
    occupied = {(o["x"], o["y"]) for o in game.get("/api/map")["objects"]}

    def zone(tile):
        d = distance(tile, {"x": m["centerX"], "y": m["centerY"]})
        return "3" if d <= m["zone3MaxR"] else "2" if d <= m["zone2MaxR"] else "1"

    tiles = [{"x": x, "y": y} for x in range(m["width"]) for y in range(m["height"]) if (x, y) not in occupied]
    tiles = [t for t in tiles if distance(t, home) >= NEAR[0] and need[zone(t)] <= r.hq_of(state)]
    random.shuffle(tiles)
    # Everything inside the wanted ring is equally good, outside of it the nearest tile wins.
    tiles.sort(key=lambda t: max(NEAR[1], distance(t, home)))
    if not tiles or distance(tiles[0], home) > distance(state["base"], home) - NEAR[1]:
        return
    for t in tiles[:5]:
        if attempt(game, f"moved to {t['x']}/{t['y']}", "/api/items/use", {"item": "RELOCATE", "count": 1, **t}):
            return


def build(game, balance, owner, style):
    refused = set()
    for _ in range(40):
        state = game.get("/api/state")
        order = next_build(balance, state, hq_allowed(r.hq_of(state), owner, style), refused)
        if order:
            if not attempt(game, f"builds {order['plot']}", "/api/build", order):
                refused.add(order["plot"])
            continue
        pick = next_speedup(balance, state)
        if pick is None or not attempt(game, f"uses {pick[2]} x {pick[1]}", f"/api/timers/{pick[0]}/speedup", {"item": pick[1], "count": pick[2]}):
            return


def research_and_train(game, balance, owner, style):
    state = game.get("/api/state")
    tech = next_research(balance, state, style, hq_plan(balance, state, hq_allowed(r.hq_of(state), owner, style))[1])
    if tech:
        attempt(game, f"researches {tech}", "/api/research", {"tech": tech})
    for _ in r.TRAINERS:
        order = next_training(balance, game.get("/api/state"), owner, style)
        if order is None or not attempt(game, f"trains {order['count']} in {order['building']}", "/api/train", order):
            return


def march(game, balance, style):
    """Only zombies are attacked and only free fields are visited. Players, nests and outposts are no targets."""
    hunts, tried = style.hunts, set()
    for _ in range(12):
        state, world = game.get("/api/state"), game.get("/api/map")
        heroes = [h["hero"] for h in state["heroes"] if h["unlocked"] and not h.get("marchId")]
        size = state["limits"]["marchSize"]
        troops = r.army(balance, state, size)
        if not heroes or not troops:
            return
        units, kind, target = sum(t["count"] for t in troops), "ATTACK", None
        if hunts > 0:
            near = [o for o in r.free_zombies(state, world) if o["id"] not in tried and r.distance(state, o) <= MAX_DISTANCE]
            for level in sorted({o["level"] for o in near}, reverse=True):
                lost = r.zombie_losses(balance, troops, level)
                if lost is not None and lost <= units * MAX_LOSS:
                    target = next(o for o in near if o["level"] == level)
                    break
        if target is None:
            kind, rank = "GATHER", scarcest(state)
            near = [o for o in r.free_fields(balance, state, world) if o["id"] not in tried and r.distance(state, o) <= MAX_DISTANCE]
            target = min(near, key=lambda o: (rank.index(o["resType"]), r.distance(state, o) - 5 * o["level"]), default=None)
            home = sum(t["home"] for t in state["troops"])
            troops = r.army(balance, state, min(size, max(1, home // len(heroes))))
        if target is None:
            return
        tried.add(target["id"])
        hunts -= kind == "ATTACK"
        attempt(game, f"{kind.lower()}s level {target['level']} at {target['x']}/{target['y']} with {sum(t['count'] for t in troops)}", "/api/marches",
                {"kind": kind, "heroId": heroes[0], "troops": troops, "x": target["x"], "y": target["y"]})


def play(name, rounds=ROUNDS):
    if not os.environ.get("RUINBORN_OWNER", "").strip():
        sys.exit("RUINBORN_OWNER is missing: the name of the player the neighbours keep pace with.")
    game, style = r.Game(), STYLES[name]
    try:
        balance = game.get("/api/balance")
        for i in range(rounds):
            if i:
                time.sleep(random.uniform(*PAUSE_SEC))
            owner = r.measured(game, game.get("/api/state"))[0]
            if i == 0:
                settle_nearby(game, balance, owner)
            r.cmd_routine(game, None)
            build(game, balance, owner, style)
            research_and_train(game, balance, owner, style)
            march(game, balance, style)
        state = game.get("/api/state")
        print(f"{state['name']} ({name}): HQ {r.hq_of(state)}, power {state['power']}. {owner['name']}: HQ {owner['hq']}, power {owner['power']}.")
    finally:
        try:
            game.logout()
        except r.ApiError:
            pass    # the original error matters more, an unused session expires on its own


# ---------------------------------------------------------------- Setup with systemd

PROGRAM = pathlib.Path("/opt/ruinborn-neighbours")
ACCESS = pathlib.Path("/etc/ruinborn-neighbours")
UNITS = pathlib.Path("/etc/systemd/system")

SERVICE = f"""# Written by neighbours.py setup.
[Unit]
Description=Ruinborn neighbour %i
Wants=network-online.target
After=network-online.target

[Service]
Type=oneshot
EnvironmentFile={ACCESS}/%i.env
ExecStart=/usr/bin/python3 -B -u {PROGRAM}/neighbours.py play --scheduled %i
TimeoutStartSec=30min
DynamicUser=yes
ProtectHome=yes
PrivateDevices=yes
CapabilityBoundingSet=
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX
MemoryMax=128M
"""

# The program itself skips the hours in which its style does not play.
TIMER = f"""# Written by neighbours.py setup.
[Unit]
Description=Logins of the Ruinborn neighbour %i

[Timer]
OnCalendar=*-*-* 08..22:00:00 {TIMEZONE}
RandomizedDelaySec=50min

[Install]
WantedBy=timers.target
"""


def write_private(path, text):
    """Only the owner of the file may read it, from the first moment on. An existing file is never replaced."""
    with os.fdopen(os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), "w") as f:
        f.write(text)


def create_account(url, owner, invite, style):
    """The access is stored before the account is created, so it cannot get lost together with an answer."""
    path = ACCESS / f"{style}.env"
    name = input(f"Name of the {style} neighbour (3 to 16 letters, digits, _): ").strip()
    if not re.fullmatch(r"[A-Za-z0-9_]{3,16}", name):
        print("This name is not possible.")
        return False
    password = secrets.token_urlsafe(18)
    write_private(path, f"RUINBORN_URL={url}\nRUINBORN_USER={name}\nRUINBORN_PASSWORD={password}\nRUINBORN_OWNER={owner}\n")
    try:
        body = {"username": name, "password": password, "inviteCode": invite, "rulesAccepted": True}
        token = r.send(url, "POST", "/api/auth/register", body)["token"]
    except r.ApiError as e:
        if e.status == 0:
            sys.exit(f"{e}\nThe account {name} may exist. If it does not, delete {path} and run setup again.")
        path.unlink()
        print(f"Not created. {e}")
        return False
    # Only players can see who else plays, so a typo shows up after the first account.
    players = [e["name"].lower() for e in r.send(url, "GET", "/api/rankings/player-power", token=token)["entries"]]
    r.send(url, "POST", "/api/auth/logout", token=token)
    if owner.lower() not in players:
        sys.exit(f"The account {name} was created, but there is no player {owner}. Correct RUINBORN_OWNER in {path} and run setup again.")
    return True


def setup():
    if os.geteuid() != 0 or not shutil.which("systemctl"):
        sys.exit("Please run this as root on a Linux system with systemd.")
    try:
        zoneinfo.ZoneInfo(TIMEZONE)
    except zoneinfo.ZoneInfoNotFoundError:
        sys.exit("The time zone data is missing. On Debian: apt install tzdata")
    ACCESS.mkdir(mode=0o700, exist_ok=True)
    missing = [s for s in STYLES if not (ACCESS / f"{s}.env").exists()]
    if missing:
        url = r.check_url(input("Server address (https://...): ").strip())
        print("\n" + r.send(url, "GET", "/api/rules")["text"] + "\n")
        if input("Do you accept these server rules for the new accounts? (yes/no) ").strip().lower() not in ("yes", "y", "ja", "j"):
            sys.exit("Nothing was created.")
        owner = input("Your own player name, the neighbours keep pace with it: ").strip()
        if not re.fullmatch(r"[A-Za-z0-9_]{3,16}", owner):
            sys.exit("This is not a player name.")
        invite = getpass.getpass(f"Invite code for {len(missing)} accounts (stays hidden): ").strip()
        for style in missing:
            tries = 3
            while not create_account(url, owner, invite, style):
                tries -= 1
                if not tries:
                    sys.exit("Stopped. Run setup again to continue.")

    PROGRAM.mkdir(mode=0o755, exist_ok=True)
    for file in ("neighbours.py", "ruinborn.py"):
        source = pathlib.Path(__file__).resolve().parent / file
        if source != PROGRAM / file:
            shutil.copyfile(source, PROGRAM / file)
        (PROGRAM / file).chmod(0o644)
    (UNITS / "ruinborn-neighbour@.service").write_text(SERVICE)
    (UNITS / "ruinborn-neighbour@.timer").write_text(TIMER)
    subprocess.run(["systemctl", "daemon-reload"], check=True)
    subprocess.run(["systemctl", "enable", "--now", *[f"ruinborn-neighbour@{s}.timer" for s in STYLES]], check=True)
    print("\nDone. The neighbours log in on their own between 8:00 and 23:00.\nWatch them: journalctl -u 'ruinborn-neighbour@*' -f")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("setup", help="create the accounts and the systemd timers")
    p = sub.add_parser("play", help="play one session")
    p.add_argument("style", choices=STYLES)
    p.add_argument("--scheduled", action="store_true", help="only in the hours of the style")
    p.add_argument("--rounds", type=int, default=ROUNDS)
    args = parser.parse_args()
    try:
        if args.command == "setup":
            setup()
        elif not args.scheduled or datetime.datetime.now(zoneinfo.ZoneInfo(TIMEZONE)).hour in STYLES[args.style].hours:
            play(args.style, args.rounds)
    except r.ApiError as e:
        sys.exit(str(e))


if __name__ == "__main__":
    main()
