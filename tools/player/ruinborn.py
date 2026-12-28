#!/usr/bin/env python3
"""Plays one ordinary account through the HTTP API, meant for Claude as a relaxed fellow player (see GUIDE.md).

The script only offers what a friendly player needs: it cannot attack other players, and it refuses to grow further
while the account is clearly ahead of everyone else. Only the Python standard library is needed.

Access comes from the environment and is never stored in the repository:
  RUINBORN_URL, RUINBORN_USER, RUINBORN_PASSWORD
Optional: RUINBORN_OWNER, the player whose progress is the measure. Without it everybody else counts, which only works
as long as no automatic neighbours (neighbours.py) are around.
"""
import argparse
import getpass
import hashlib
import json
import math
import os
import pathlib
import secrets
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

HQ_LEAD = 2         # no HQ upgrade while this many levels ahead of the best other player
POWER_LEAD = 1.3    # no training above this multiple of the strongest other player's power
LOGIN_ATTEMPTS = 6
LOCAL_HOSTS = ("localhost", "127.0.0.1")
TRAINERS = {"BARRACKS": "INFANTRY", "FACTORY": "VEHICLE", "RANGE": "SHOOTER"}
RESOURCES = ("FOOD", "WOOD", "STEEL")
PRODUCERS = {"FOOD": "FARM", "WOOD": "SAWMILL", "STEEL": "STEEL_MILL"}


class ApiError(Exception):
    def __init__(self, status, message):
        super().__init__(message)
        self.status = status


def check_url(url):
    """The password must never travel unencrypted, except to a test server on this machine."""
    parts = urllib.parse.urlsplit(url)
    if not parts.hostname or parts.scheme not in ("https", "http"):
        sys.exit("The server address must look like https://ruinborn.example.org")
    if parts.scheme == "http" and parts.hostname not in LOCAL_HOSTS:
        sys.exit("Only https:// is allowed, http:// works for localhost only.")
    return url.rstrip("/")


class NoRedirect(urllib.request.HTTPRedirectHandler):
    """A redirect could carry the session to another server."""
    def redirect_request(self, *args):
        return None


OPENER = urllib.request.build_opener(NoRedirect)


def send(url, method, path, body=None, token=None):
    """One request. After a lost connection it is repeated once with the same id, so nothing happens twice (E-76)."""
    headers = {"User-Agent": "ruinborn-player", "X-Request-Id": str(uuid.uuid4())}
    data = None
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = "Bearer " + token
    for attempt in (1, 2):
        try:
            with OPENER.open(urllib.request.Request(url + path, data, headers, method=method), timeout=30) as r:
                return json.load(r)
        except urllib.error.HTTPError as e:
            # Too many requests per second: refused before anything happened. The login limit counts per minute.
            if e.code == 429 and token and attempt == 1:
                time.sleep(2)
                continue
            text = e.read().decode(errors="replace")
            try:
                error = json.loads(text)
                message = f"{error['code']}: {error.get('message', '')}"
            except (ValueError, KeyError, TypeError):
                message = f"HTTP {e.code}"
            raise ApiError(e.code, message) from None
        except (urllib.error.URLError, TimeoutError, ConnectionError) as e:
            # Registration and login have no replay protection and are not repeated.
            if attempt == 2 or not token:
                raise ApiError(0, f"No connection to the server: {getattr(e, 'reason', e)}") from None
            time.sleep(2)


class Game:
    def __init__(self):
        missing = [k for k in ("RUINBORN_URL", "RUINBORN_USER", "RUINBORN_PASSWORD") if not os.environ.get(k)]
        if missing:
            sys.exit("Missing environment variables: " + ", ".join(missing))
        self.url = check_url(os.environ["RUINBORN_URL"].strip())
        self.user = os.environ["RUINBORN_USER"].strip()
        # The session is kept between calls because the server allows only five logins per minute.
        key = hashlib.sha256(f"{self.url} {self.user}".encode()).hexdigest()[:16]
        self.session = pathlib.Path(tempfile.gettempdir()) / f"ruinborn-{os.getuid()}-{key}"
        self.token = self.load_token()

    def load_token(self):
        try:
            info = self.session.lstat()
            if info.st_uid == os.getuid() and not self.session.is_symlink() and info.st_mode & 0o077 == 0:
                return self.session.read_text().strip()
        except OSError:
            pass
        return None

    def login(self):
        body = {"username": self.user, "password": os.environ["RUINBORN_PASSWORD"].strip()}
        for attempt in range(LOGIN_ATTEMPTS):
            try:
                self.token = send(self.url, "POST", "/api/auth/login", body)["token"]
                break
            except ApiError as e:
                # The server allows five logins per minute and address. Several players may share one.
                if e.status != 429 or attempt == LOGIN_ATTEMPTS - 1:
                    raise
                time.sleep(20)
        self.session.unlink(missing_ok=True)
        with os.fdopen(os.open(self.session, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), "w") as f:
            f.write(self.token)

    def call(self, method, path, body=None):
        fresh = self.token is None
        if fresh:
            self.login()
        try:
            return send(self.url, method, path, body, self.token)
        except ApiError as e:
            if e.status != 401 or fresh:
                raise
            self.login()
            return send(self.url, method, path, body, self.token)

    def get(self, path):
        return self.call("GET", path)

    def post(self, path, body=None):
        return self.call("POST", path, body)

    def logout(self):
        if self.token:
            self.post("/api/auth/logout")
        self.session.unlink(missing_ok=True)


# ---------------------------------------------------------------- Rules (the same formulas as shared/rules/Rules.kt)

def late_growth(growth, level, start, per_level):
    return growth ** (min(level, start) - 1) * (1 + per_level * max(0, level - start))


def costs(base, factor):
    return [math.floor(c * factor + 1e-9) for c in base]


def building_cost(balance, kind, level):
    b = balance["buildings"][kind]
    return costs(b["baseCost"], late_growth(b["costGrowth"], level, b["lateFrom"], balance["late"]["costPerLevel"]))


def research_cost(balance, level):
    r = balance["research"]
    return costs(r["baseCost"], late_growth(r["costGrowth"], level, r["lateFrom"], balance["late"]["costPerLevel"]))


def unit_power(balance, kind, tier):
    u = balance["units"][kind]
    return (u["atk"] + u["def"] + u["hp"] / 10) * balance["tiers"]["statGrowth"] ** (tier - 1)


def affordable_wounded(balance, state):
    """All wounded, or the same share of every kind if the resources do not reach for all of them."""
    wounded = [(t, costs(balance["units"][t["type"]]["cost"], balance["tiers"]["statGrowth"] ** (t["tier"] - 1))) for t in state["troops"] if t["wounded"]]
    share = 1.0
    for i, r in enumerate(state["resources"]):
        total = sum(t["wounded"] * cost[i] for t, cost in wounded) * balance["hospital"]["healCostShare"]
        share = min(share, r["amount"] / total) if total else share
    units = [{"type": t["type"], "tier": t["tier"], "count": math.floor(t["wounded"] * share)} for t, _ in wounded]
    return [u for u in units if u["count"]]


def zombie(balance, level):
    """Number of zombies of a level and the factor for their values (`laterGrowth` in shared/rules/Rules.kt)."""
    z = balance["zombies"]
    late, above = z["late"], max(0, level - z["late"]["from"])
    count = z["countBase"] * z["countGrowth"] ** (level - above - 1) * late["countGrowth"] ** above
    return math.floor(count + 1e-9), z["statGrowth"] ** (level - above - 1) * late["statGrowth"] ** above


def zombie_losses(balance, troops, level):
    """Own losses against zombies with bad luck and without bonuses, or None for a defeat (shared/combat/Combat.kt)."""
    z, cfg = balance["zombies"], balance["combat"]
    enemy, stats = zombie(balance, level)
    own = []
    for t in troops:
        u, s = balance["units"][t["type"]], balance["tiers"]["statGrowth"] ** (t["tier"] - 1)
        own.append([t["count"], u["atk"] * s, u["def"] * s, u["hp"] * s])
    start, base = sum(o[0] for o in own), cfg["defenseConstant"]
    for _ in range(cfg["maxRounds"]):
        if enemy < 1 or sum(o[0] for o in own) < 1:
            break
        hp = sum(n * h for n, _, _, h in own)
        killed = sum(n * atk for n, atk, _, _ in own) * (1 - cfg["luck"]) * base / (base + z["defBase"] * stats) / (z["hpBase"] * stats)
        share = enemy * z["atkBase"] * stats * (1 + cfg["luck"]) / hp
        for o in own:
            o[0] = max(0, o[0] - o[0] * share * base / (base + o[2]))
        enemy -= killed
    left = sum(o[0] for o in own)
    return None if enemy >= 1 or left < 1 else math.ceil(start - left)


def army(balance, state, limit):
    """Strongest troops at home first, up to [limit] units."""
    result, left = [], limit
    for t in sorted(state["troops"], key=lambda t: -unit_power(balance, t["type"], t["tier"])):
        n = min(left, t["home"])
        if n > 0:
            result.append({"type": t["type"], "tier": t["tier"], "count": n})
            left -= n
    return result


# ---------------------------------------------------------------- Output helpers

def minutes(ms):
    m = max(0, math.ceil(ms / 60_000))
    return f"{m // 60}h{m % 60:02d}" if m >= 60 else f"{m}min"


def price(cost, state):
    have = [r["amount"] for r in state["resources"]]
    return f"{cost[0]}/{cost[1]}/{cost[2]}" + ("" if all(h >= c for h, c in zip(have, cost)) else " (too expensive)")


def hq_of(state):
    return next(b["level"] for b in state["buildings"] if b["plot"] == "HQ")


def distance(state, o):
    return math.hypot(o["x"] - state["base"]["x"], o["y"] - state["base"]["y"])


def others(game, state):
    """Every other player with HQ level and power: name, hq, power, base."""
    power = {e["id"]: e["value"] for e in game.get("/api/rankings/player-power")["entries"]}
    bases = [o for o in game.get("/api/map")["objects"] if o["kind"] == "BASE" and o.get("playerId") != state["playerId"]]
    return [{"name": b.get("playerName", "?"), "hq": b["hq"], "power": power.get(b["playerId"], 0), "base": b} for b in bases]


def measured(game, state):
    """The players who limit the growth: the owner if RUINBORN_OWNER is set, otherwise everyone else."""
    owner, players = os.environ.get("RUINBORN_OWNER", "").strip(), others(game, state)
    if not owner:
        return players
    found = [o for o in players if o["name"].lower() == owner.lower()]
    if not found:
        sys.exit(f"The player {owner} from RUINBORN_OWNER does not exist.")
    return found


def free_zombies(state, world):
    """Zombies this player may attack and nobody is heading for, nearest first."""
    taken = {m.get("targetId") for m in world["marches"]}
    found = [o for o in world["objects"] if o["kind"] == "ZOMBIE" and o["id"] not in taken and o["level"] <= state["limits"]["maxZombieAttackLevel"]]
    return sorted(found, key=lambda o: distance(state, o))


def free_fields(balance, state, world):
    """Fields nobody gathers on and whose level the own production allows (E-49), nearest first."""
    taken = {m.get("targetId") for m in world["marches"]}
    need = {int(k): v for k, v in balance["fields"]["minProductionLevel"].items()}
    best = {r: max((b["level"] for b in state["buildings"] if b["type"] == t), default=0) for r, t in PRODUCERS.items()}
    found = [o for o in world["objects"] if o["kind"] == "FIELD" and not o.get("occupiedByMarchId") and o["id"] not in taken
             and best[o["resType"]] >= need.get(o["level"], 0)]
    return sorted(found, key=lambda o: distance(state, o))


# ---------------------------------------------------------------- Commands

def cmd_status(game, args):
    s, balance = game.get("/api/state"), game.get("/api/balance")
    now, hq = s["serverTime"], hq_of(s)
    print(f"{s['name']}: HQ {hq}, power {s['power']}, base {s['base']['x']}/{s['base']['y']}, highest zombie allowed {s['limits']['maxZombieAttackLevel']}")
    print("Resources: " + ", ".join(f"{r['resource']} {r['amount']}/{r['capacity']} (+{r['perHour']}/h)" for r in s["resources"]))

    print(f"\nRunning ({s['limits']['buildQueues']} build queues, one research, one training per building):")
    for t in s["timers"]:
        what = f"{t['kind']} {t['target']}" + (f" to {t['level']}" if t.get("level") else "") + (f" x{t['count']}" if t.get("count") else "")
        print(f"  timer {t['id']}: {what}, {minutes(t['endsAt'] - now)} left")
    for m in s["marches"]:
        end = m.get("gatherEndAt") or m["arriveAt"]
        print(f"  march {m['id']}: {m['kind']} {m['state']} to {m['toX']}/{m['toY']}, {m['troopCount']} units, {minutes(end - now)} left")
    if not s["timers"] and not s["marches"]:
        print("  nothing")

    print("\nBuildings, cost of the next level as food/wood/steel:")
    built = {b["plot"]: b for b in s["buildings"]}
    for b in s["buildings"]:
        top = b["level"] >= balance["buildings"][b["type"]]["maxLevel"]
        capped = b["plot"] != "HQ" and b["level"] >= hq
        note = "max level" if top else "needs a higher HQ" if capped else price(building_cost(balance, b["type"], b["level"] + 1), s)
        print(f"  {b['plot']} {b['type']} {b['level']}: {note}")
    fixed = {"FABRIK": "FACTORY", "SCHIESSSTAND": "RANGE", "LABOR": "LAB", "ALLIANZ": "ALLIANCE_CENTER", "LAZARETT": "HOSPITAL",
             "KASERNE": "BARRACKS", "SAMMELPUNKT": "RALLY_POINT", "LAGER": "WAREHOUSE", "MAUER": "WALL"}
    free = [f"{p} ({price(building_cost(balance, t, 1), s)})" for p, t in fixed.items() if p not in built and balance["buildings"][t]["unlockHq"] <= hq]
    free += [f"{p} (FARM, SAWMILL or STEEL_MILL)" for p, need in balance["resourcePlots"].items() if p not in built and need <= hq]
    print("  Free: " + (", ".join(free) or "none"))

    lab = built.get("LABOR", {}).get("level", 0)
    if lab:
        b = balance["buildings"]["LAB"]
        ready = [r for r in s["research"] if r["level"] < balance["research"]["maxLevel"] and b["labPerResearchLevel"] * (r["level"] + 1) + b["labOffset"] <= lab]
        print("\nResearch possible: " + (", ".join(f"{r['tech']} {r['level'] + 1} ({price(research_cost(balance, r['level'] + 1), s)})" for r in ready) or "none"))

    print("\nTroops: " + (", ".join(f"{t['type']} T{t['tier']} {t['home']} home, {t['wounded']} wounded" for t in s["troops"]) or "none"))
    for kind in TRAINERS:
        b = next((b for b in s["buildings"] if b["type"] == kind), None)
        if b:
            tier = sum(b["level"] >= need for need in balance["tiers"]["unlockLevels"])
            u = balance["units"][TRAINERS[kind]]
            unit = costs(u["cost"], balance["tiers"]["statGrowth"] ** (tier - 1))
            size = balance["buildings"][kind]
            print(f"  {kind}: up to {size['orderBase'] + size['orderPerLevel'] * (b['level'] - 1)} per order, one T{tier} costs {unit[0]}/{unit[1]}/{unit[2]}")
    print("Free heroes: " + (", ".join(h["hero"] for h in s["heroes"] if h["unlocked"] and not h.get("marchId")) or "none") + f", march size {s['limits']['marchSize']}")
    print("Items: " + (", ".join(f"{i['item']} x{i['count']}" for i in s["items"] if i["count"]) or "none"))
    if s["incoming"]:
        print("INCOMING: " + ", ".join(f"{i['attacker']} {i['kind']} in {minutes(i['arriveAt'] - now)}" for i in s["incoming"]))

    print("\nOther players:")
    for o in sorted(others(game, s), key=lambda o: -o["power"])[:10]:
        print(f"  {o['name']}: HQ {o['hq']}, power {o['power']}, base {o['base']['x']}/{o['base']['y']}, distance {distance(s, o['base']):.0f}")


def cmd_routine(game, args):
    """The chores of every login: rewards, chests, hero books and wounded troops."""
    s, done = game.get("/api/state"), []

    def attempt(label, path, body=None):
        try:
            game.post(path, body)
            done.append(label)
        except ApiError as e:
            if e.status in (0, 401, 403, 429):
                raise
            done.append(f"{label} not possible ({e})")

    for a in s["achievements"]:
        if a["completed"] and not a["claimed"]:
            attempt(f"achievement {a['id']}", f"/api/achievements/{a['id']}/claim")
    for d in s["daily"]:
        if d["task"] != "BONUS" and not d["claimed"] and d["progress"] >= d["target"]:
            attempt(f"daily task {d['task']}", f"/api/daily/{d['task']}/claim")
    bonus = next((d for d in game.get("/api/state")["daily"] if d["task"] == "BONUS"), None)
    if bonus and not bonus["claimed"] and bonus["progress"] >= bonus["target"]:
        attempt("daily bonus", "/api/daily/BONUS/claim")
    s = game.get("/api/state")
    for r in RESOURCES:
        if any(i["item"].startswith(f"RES_{r}_") and i["count"] for i in s["items"]):
            attempt(f"{r} chests", "/api/items/open-chests", {"resource": r})
    for i in s["items"]:
        if i["item"].startswith("HERO_XP_") and i["count"]:
            attempt(f"{i['item']} x{i['count']}", "/api/items/use", {"item": i["item"], "count": i["count"], "heroId": "RHEA"})
    if not any(t["kind"] == "HEAL" for t in s["timers"]):
        units = affordable_wounded(game.get("/api/balance"), game.get("/api/state"))
        if units:
            attempt(f"healing {sum(u['count'] for u in units)}", "/api/heal", {"units": units})
    if s["newHqGifts"]:
        attempt("HQ gifts seen", "/api/hq-gift/seen")
    print("Done: " + (", ".join(done) or "nothing to do"))


def cmd_targets(game, args):
    s, balance, world = game.get("/api/state"), game.get("/api/balance"), game.get("/api/map")
    troops = army(balance, s, s["limits"]["marchSize"])
    print(f"Strongest march right now: {sum(t['count'] for t in troops)} units")
    pace = balance["units"]["INFANTRY"]["secPerTile"] * 1000 / s["gameSpeed"]

    def line(o, text):
        return f"  {o['x']}/{o['y']}: {text}, {distance(s, o):.0f} tiles, about {minutes(distance(s, o) * pace)} one way"

    print("Zombies you can beat, nearest two of the best levels:")
    shown, zombies = 0, free_zombies(s, world)
    for level in range(s["limits"]["maxZombieAttackLevel"], 0, -1):
        lost = zombie_losses(balance, troops, level) if troops else None
        found = [o for o in zombies if o["level"] == level]
        if lost is None or not found or shown == 4:
            continue
        shown += 1
        for o in found[:2]:
            print(line(o, f"level {level}, up to {lost} losses"))
    if not shown:
        print("  none right now")
    print("Free resource fields, nearest three of each kind:")
    fields = free_fields(balance, s, world)
    for r in RESOURCES:
        for o in [o for o in fields if o["resType"] == r][:3]:
            print(line(o, f"{r} level {o['level']}, {o.get('amount', 0)} left"))


def cmd_build(game, args):
    plot = args.plot.upper()
    if plot == "HQ":
        s = game.get("/api/state")
        best = max((o["hq"] for o in measured(game, s)), default=0)
        # Orders already running count, otherwise the lead could grow by one more level.
        if best and hq_of(s) + 1 > best + HQ_LEAD:
            sys.exit(f"Taking it easy: HQ {hq_of(s)} is far enough ahead of the best other player (HQ {best}).")
    game.post("/api/build", {"plot": plot, **({"type": args.type.upper()} if args.type else {})})
    print(f"Building {plot}.")


def cmd_research(game, args):
    game.post("/api/research", {"tech": args.tech.upper()})
    print(f"Researching {args.tech.upper()}.")


def cmd_train(game, args):
    s, balance, kind = game.get("/api/state"), game.get("/api/balance"), args.building.upper()
    best = max((o["power"] for o in measured(game, s)), default=0)
    if best and s["power"] > best * POWER_LEAD:
        sys.exit(f"Taking it easy: power {s['power']} is far enough ahead of the strongest other player ({best}).")
    level = next((b["level"] for b in s["buildings"] if b["type"] == kind), 0)
    tier = max(1, sum(level >= need for need in balance["tiers"]["unlockLevels"]))
    game.post("/api/train", {"building": kind, "tier": tier, "count": args.count})
    print(f"Training {args.count} T{tier} in {kind}.")


def cmd_speedup(game, args):
    game.post(f"/api/timers/{args.timer}/speedup", {"item": args.item.upper(), "count": args.count})
    print(f"Used {args.count} x {args.item.upper()}.")


def march(game, args, kind, target_kind):
    s, balance = game.get("/api/state"), game.get("/api/balance")
    target = next((o for o in game.get("/api/map")["objects"] if o["x"] == args.x and o["y"] == args.y), None)
    # Other players are never a target, neither their bases nor their marches on a field.
    if target is None or target["kind"] != target_kind or target.get("playerId") or target.get("occupiedByMarchId"):
        sys.exit(f"There is no free {target_kind} at {args.x}/{args.y}.")
    hero = next((h["hero"] for h in s["heroes"] if h["unlocked"] and not h.get("marchId")), None)
    troops = army(balance, s, min(args.units or s["limits"]["marchSize"], s["limits"]["marchSize"]))
    if hero is None or not troops:
        sys.exit("No free hero." if hero is None else "No troops at home.")
    if kind == "ATTACK" and zombie_losses(balance, troops, target["level"]) is None:
        sys.exit(f"{sum(t['count'] for t in troops)} units would probably lose against level {target['level']}.")
    game.post("/api/marches", {"kind": kind, "heroId": hero, "troops": troops, "x": args.x, "y": args.y})
    print(f"{hero} leads {sum(t['count'] for t in troops)} units to {args.x}/{args.y}.")


def cmd_attack(game, args):
    march(game, args, "ATTACK", "ZOMBIE")


def cmd_gather(game, args):
    march(game, args, "GATHER", "FIELD")


def cmd_relocate(game, args):
    game.post("/api/items/use", {"item": "RELOCATE", "count": 1, "x": args.x, "y": args.y})
    print(f"The base now stands at {args.x}/{args.y}.")


def cmd_reports(game, args):
    now = game.get("/api/state")["serverTime"]
    for r in game.get("/api/reports?limit=20"):
        print(f"  {minutes(now - r['createdAt'])} ago, {r['kind']}{'' if r['read'] else ', new'}: {r['title']}")
    game.post("/api/reports/read-all")


def cmd_chat(game, args):
    if args.text:
        game.post("/api/chat/world", {"text": args.text})
        print("Sent.")
        return
    now = game.get("/api/state")["serverTime"]
    for m in sorted(game.get("/api/chat/world?limit=15"), key=lambda m: m["id"]):
        print(f"  {minutes(now - m['createdAt'])} ago, {json.dumps(m['senderName'], ensure_ascii=False)} wrote: {json.dumps(m['text'], ensure_ascii=False)}")


def cmd_logout(game, args):
    game.logout()
    print("Signed out.")


def register():
    """Run by the owner, not by Claude: creates the account and prints the access for the cloud environment."""
    if not sys.stdin.isatty():
        sys.exit("Please run this yourself in a terminal.")
    url = check_url(input("Server address (https://...): ").strip())
    print("\n" + send(url, "GET", "/api/rules")["text"] + "\n")
    if input("Do you accept these server rules for the new account? (yes/no) ").strip().lower() not in ("yes", "y", "ja", "j"):
        sys.exit("Nothing was created.")
    name = input("Player name (letters, digits, _): ").strip()
    invite = getpass.getpass("Invite code (stays hidden): ").strip()
    password = secrets.token_urlsafe(18)
    access = f"RUINBORN_URL={url}\nRUINBORN_USER={name}\nRUINBORN_PASSWORD={password}"
    try:
        token = send(url, "POST", "/api/auth/register", {"username": name, "password": password, "inviteCode": invite, "rulesAccepted": True})["token"]
    except ApiError as e:
        if e.status == 0:
            print(f"The answer got lost, the account may exist. Keep this access until you have checked:\n\n{access}\n")
        raise
    print(f"\nAccount created. Copy these lines into the cloud environment and into your password manager:\n\n{access}\n")
    send(url, "POST", "/api/auth/logout", token=token)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)

    def add(name, text, *params):
        p = sub.add_parser(name, help=text)
        for param, options in params:
            p.add_argument(param, **options)

    number = {"type": int}
    units = ("--units", {"type": int, "help": "fewer units than the march size"})
    add("status", "base, costs, troops and the other players")
    add("routine", "collect rewards, open chests, heal")
    add("targets", "zombies and resource fields nearby")
    add("build", "build or upgrade", ("plot", {}), ("type", {"nargs": "?", "help": "FARM, SAWMILL or STEEL_MILL on a free resource plot"}))
    add("research", "research the next level", ("tech", {}))
    add("train", "train the best tier", ("building", {"help": "BARRACKS, FACTORY or RANGE"}), ("count", number))
    add("speedup", "shorten a timer", ("timer", number), ("item", {}), ("count", number))
    add("attack", "attack zombies", ("x", number), ("y", number), units)
    add("gather", "gather on a free field", ("x", number), ("y", number), units)
    add("relocate", "move the base to a free tile, costs a voucher", ("x", number), ("y", number))
    add("reports", "the last 20 reports")
    add("chat", "read the world chat, or write with a text", ("text", {"nargs": "?"}))
    add("logout", "end the session")
    add("register", "create the account (for the owner, interactive)")
    args = parser.parse_args()
    try:
        if args.command == "register":
            register()
        else:
            globals()["cmd_" + args.command](Game(), args)
    except ApiError as e:
        sys.exit(str(e))


if __name__ == "__main__":
    main()
