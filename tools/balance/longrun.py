#!/usr/bin/env python3
"""Estimates how many years the way to HQ 100 takes (E-53).

The real engine needs about two seconds per simulated day, so five years are out of reach for `runSim`. This model
keeps only what decides the pace: build queues, resources, warehouse, speed-ups and research. Every game number comes
from shared/balance/balance.json, only the behavior of the three player types is assumed here. It ignores wars, alliances
and events, so read the result as an order of magnitude. Up to HQ 26 the engine was slower: about 20 % for the
normal, 30 % for the casual and 60 % for the very active player (docs/DEVLOG.md, section 16).

Usage: python3 tools/balance/longrun.py [balance.json]
"""
import concurrent.futures
import json
import math
import pathlib
import sys

FIXED = ["HQ", "WALL", "WAREHOUSE", "BARRACKS", "HOSPITAL", "RALLY_POINT", "LAB", "FACTORY", "RANGE", "ALLIANCE_CENTER"]
# Type per resource plot, chosen like a careful player would: four farms, three sawmills, three steel mills.
PLOTS = {"R1": "FARM", "R2": "SAWMILL", "R3": "STEEL_MILL", "R4": "STEEL_MILL", "R5": "FARM", "R6": "SAWMILL",
         "R7": "FARM", "R8": "SAWMILL", "R9": "FARM", "R10": "STEEL_MILL"}
RESOURCE = {"FARM": 0, "SAWMILL": 1, "STEEL_MILL": 2}
HQ, WALL, WAREHOUSE, LAB = 0, 1, 2, 6
TARGETS = (10, 15, 20, 30, 40, 50, 60, 70, 80, 90, 100)
MAX_DAYS = 3300

# Name: logins per day, zombie wins per day, share of the day the marches gather.
PLAYERS = {"Gelegenheit": (2, 4, .35), "Normal": (4, 10, .5), "Aktiv": (8, 20, .6)}
MILITARY = .2     # share of the income spent on troops
MARCHES = 5       # one per hero, reached at HQ 14
ALARMS = 1.0      # share of the weekly alarms that are won (E-162). They can be tried again as often as one likes
TRAINING = 1.2    # factor of research levels per day in the early game: logins * TRAINING research orders
LATE_RESEARCH = 22  # late research orders take this many times longer to come around


def late_growth(base, factor, level, start, per_level):
    """Same curve as `lateGrowth` in Rules.kt."""
    return base * factor ** (min(level, start) - 1) * (1 + per_level * max(0, level - start))


def later_growth(base, factor, level, start, later):
    """Same curve as `laterGrowth` in Rules.kt."""
    return base * factor ** (min(level, start) - 1) * later ** max(0, level - start)


def zombie_level(z, hq):
    """Level a player hunts at this HQ. From HQ 40 on the strength of the zombies grows by 17 % of level 20 for every second HQ level (E-122)."""
    if hq <= 40:
        return min(20, hq) if hq >= 12 else min(6, hq)
    steps = math.log(1 + .17 * (hq // 2 - 20)) / math.log(z["late"]["countGrowth"])
    return min(z["maxLevel"], 20 + int(steps + 1e-2))


def chest_value(b, item):
    return b["items"]["chests"][item]["amount"]


def simulate(balance, player, rush_hq):
    """First day per HQ level. `rush_hq`: build only what the HQ requires, otherwise keep everything level."""
    logins, wins, gathering = PLAYERS[player]
    late, buildings, z, f = balance["late"], balance["buildings"], balance["zombies"], balance["fields"]
    daily, speed_sec = balance["daily"], balance["items"]["speedups"]
    types = FIXED + list(PLOTS.values())
    unlock = [buildings[t]["unlockHq"] for t in FIXED] + [max(buildings[t]["unlockHq"], balance["resourcePlots"][p]) for p, t in PLOTS.items()]
    top = max(buildings["HQ"]["maxLevel"], 1)
    levels_range = range(top + 1)

    def curve(value, growth, rate, t):
        return [0 if l == 0 else late_growth(value, growth, l, buildings[t]["lateFrom"], rate) for l in levels_range]

    cost = [[curve(c, buildings[t]["costGrowth"], late["costPerLevel"], t) for c in buildings[t]["baseCost"]] for t in types]
    hours = [curve(buildings[t]["baseTimeSec"] / 3600, buildings[t]["timeGrowth"], late["timePerLevel"], t) for t in types]
    production = [None] * 10 + [curve(buildings[t]["prodPerHour"], buildings[t]["prodGrowth"], late["yieldPerLevel"], t) for t in types[10:]]
    wh = buildings["WAREHOUSE"]
    capacity = curve(wh["capacityBase"], wh["capacityGrowth"], late["costPerLevel"], "WAREHOUSE")
    techs = balance["research"]
    build_speed = techs["techs"]["CONSTRUCTION"]["BUILD_SPEED"]
    prod_bonus = techs["techs"]["AGRICULTURE"]["PROD_FOOD"]
    storage_bonus = techs["techs"]["STORAGE"]["STORAGE"]
    gather_bonus = techs["techs"]["GATHERING"]["GATHER_SPEED"]
    zombie_speedup = sum(speed_sec[d["item"]] / 3600 * d["chance"] for d in z["drops"] if d["item"] in speed_sec)
    lucky = 1 + z["luckyChance"] * (z["luckyFactor"] - 1)
    rewards = [r for t in daily["tasks"].values() for r in t["rewards"]]
    daily_speedup = sum(speed_sec[r["item"]] / 3600 * r.get("count", 1) for r in rewards if r.get("item") in speed_sec)
    daily_chests = [sum(r.get("count", 1) for r in rewards if r.get("chest") == name) for name in ("FOOD", "WOOD", "STEEL")]

    # An alarm brings the gift of the HQ level once more, every week.
    gifts = [(g["maxHq"], g["chestAmount"], sum(speed_sec[i["item"]] / 3600 * i.get("count", 1) for i in g["items"] if i["item"] in speed_sec)) for g in balance["hqGifts"]["byLevel"]]
    alarm_from = balance["siege"]["alarm"]["fromHq"]

    level = [1 if t in ("HQ", "WALL", "WAREHOUSE", "BARRACKS", "HOSPITAL", "RALLY_POINT") else 0 for t in types]
    for i in (10, 11, 12):
        level[i] = 1
    stock = [float(balance["start"][r]) for r in ("food", "wood", "steel")]
    queue, bank, research, last, reached = [], 0.0, 0.0, 0.0, {}

    def finish(now):
        for job in [j for j in queue if j[0] <= now]:
            queue.remove(job)
            level[job[1]] += 1

    def start(i, now, speed):
        nxt = level[i] + 1
        if nxt > top or any(j[1] == i for j in queue):
            return False
        if i == HQ:
            others = min(level[k] for k in range(2, 10) if level[HQ] >= unlock[k])
            if level[WALL] < nxt - 1 or others < nxt - balance["hqMaxGap"]:
                return False
        elif nxt > level[HQ] or level[HQ] < unlock[i]:
            return False
        price = [cost[i][r][nxt] for r in range(3)]
        if any(stock[r] < price[r] for r in range(3)):
            return False
        for r in range(3):
            stock[r] -= price[r]
        queue.append([now + hours[i][nxt] / speed, i])
        return True

    for step in range(MAX_DAYS * logins):
        day, i = divmod(step, logins)
        now = day * 24 + 8 + 14 * i / (logins - 1)
        passed, last = now - last, now
        hq = level[HQ]
        # Research: one queue for all lines, so the average level grows slowly after the early levels.
        research = min(techs["maxLevel"], (level[LAB] + 1) // 2,
                       research + (1 / (logins * TRAINING) if research < techs["lateFrom"] else 1 / (logins * LATE_RESEARCH)))
        effective = min(research, techs["lateFrom"]) + late["bonusShare"] * max(0, research - techs["lateFrom"])
        income = [0.0, 0.0, 0.0]
        for k in range(10, 20):
            income[RESOURCE[types[k]]] += production[k][level[k]] * (1 + prod_bonus * effective) * passed
        target = zombie_level(z, hq)
        reward = later_growth(z["rewardBase"], z["rewardGrowth"], target, z["late"]["from"], z["late"]["rewardGrowth"]) * wins / logins * lucky
        field = max([l for l in range(f["minLevel"], f["maxLevel"] + 1)
                     if max(level[10:]) >= f["minProductionLevel"].get(str(l), 1 if l == 1 else 8 if l == 2 else 11 if l == 3 else 14)])
        rate = (f["rateBase"] + f["ratePerLevel"] * (min(field, f["lateFrom"]) - 1)) * (1 + f["lateRatePerLevel"] * max(0, field - f["lateFrom"]))
        gathered = MARCHES * gathering * rate * passed * min(1, hq / 14) * (1 + gather_bonus * effective)
        chest = next(c["amount"] for c in daily["chestAmounts"] if hq <= c["maxHq"])
        _, gift_chest, gift_speedup = next(g for g in gifts if hq <= g[0])
        weekly = ALARMS / 7 / logins if hq >= alarm_from else 0
        limit = capacity[level[WAREHOUSE]] * (1 + storage_bonus * effective)
        for r in range(3):
            share = z["steelShare"] if r == 2 else 1
            gather_share = f["steelShare"] if r == 2 else 1
            income[r] += reward * share + gathered / 3 * gather_share + chest * daily_chests[r] / logins + gift_chest * weekly
            stock[r] = min(limit, stock[r] + income[r] * (1 - MILITARY))
        bank += wins / logins * zombie_speedup + daily_speedup / logins + gift_speedup * weekly
        finish(now)
        speed = 1 + build_speed * effective
        for _ in range(30):
            if len(queue) < balance["timers"]["buildQueues"]:
                rest = sorted(range(2, 20), key=lambda k: (level[k], k))
                order = [HQ, WALL, WAREHOUSE] + sorted(range(10, 20), key=lambda k: level[k]) + rest if rush_hq else rest + [WALL, HQ]
                if not any(start(k, now, speed) for k in order):
                    break
            else:
                # Speed-ups: HQ and wall first, then the longest timer.
                queue.sort(key=lambda j: (j[1] not in (HQ, WALL), -j[0]))
                for job in queue:
                    used = min(bank, max(0, job[0] - now))
                    job[0] -= used
                    bank -= used
                running = len(queue)
                finish(now)
                if len(queue) == running:
                    break
        for t in TARGETS:
            if level[HQ] >= t and t not in reached:
                reached[t] = day + 1
        if level[HQ] >= top and (rush_hq or min(level) >= top):
            reached["alles"] = day + 1
            break
    return reached


def job(args):
    return args[1], args[2], simulate(*args)


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else pathlib.Path(__file__).parents[2] / "shared/balance/balance.json"
    balance = json.loads(pathlib.Path(path).read_text(encoding="utf-8"))
    jobs = [(balance, p, rush) for p in PLAYERS for rush in (True, False)]
    print("Tage bis HQ-Stufe (ab 50: Jahre)")
    print("Spieler".ljust(26) + "".join(str(t).rjust(6) for t in TARGETS))
    with concurrent.futures.ProcessPoolExecutor() as pool:
        for player, rush, r in pool.map(job, jobs):
            def cell(t):
                return "–" if t not in r else str(r[t]) if t < 50 else f"{r[t] / 365:.1f}"
            print((player + (", nur HQ" if rush else ", alles gleich")).ljust(26) + "".join(cell(t).rjust(6) for t in TARGETS))


if __name__ == "__main__":
    main()
