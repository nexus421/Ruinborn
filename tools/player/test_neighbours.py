"""Tests for the automatic neighbours. Run: python3 -m unittest discover tools/player"""
import contextlib
import copy
import io
import json
import os
import pathlib
import stat
import sys
import tempfile
import unittest
from unittest import mock

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import neighbours as n  # noqa: E402
import ruinborn as r  # noqa: E402

BALANCE = json.loads((HERE.parent.parent / "shared/balance/balance.json").read_text())
FIXED = {"HQ": "HQ", "MAUER": "WALL", "LAGER": "WAREHOUSE", "KASERNE": "BARRACKS", "LAZARETT": "HOSPITAL", "SAMMELPUNKT": "RALLY_POINT"}


def state(hq=3, level=None, amount=5000, power=5000, troops=200, base=(10, 10), heroes=1, items=(), **more):
    level = hq if level is None else level
    buildings = [{"plot": p, "type": t, "level": hq if p == "HQ" else level} for p, t in FIXED.items()]
    buildings += [{"plot": f"R{i}", "type": t, "level": level} for i, t in enumerate(("FARM", "SAWMILL", "STEEL_MILL", "FARM"), 1)]
    return {
        "playerId": 1, "name": "Nachbar", "serverTime": 0, "gameSpeed": 1.0, "power": power, "buildings": buildings,
        "resources": [{"resource": x, "amount": amount, "capacity": 100_000, "perHour": 100} for x in r.RESOURCES],
        "timers": [], "research": [{"tech": t, "level": 0} for t in ("AGRICULTURE", "DRILL", "GATHERING", "CONSTRUCTION")],
        "troops": [{"type": "INFANTRY", "tier": 1, "home": troops, "wounded": 0}], "marches": [], "achievements": [], "daily": [], "newHqGifts": [],
        "heroes": [{"hero": f"H{i}", "unlocked": True} for i in range(heroes)],
        "items": [{"item": i, "count": c} for i, c in items], "base": {"x": base[0], "y": base[1]},
        "limits": {"buildQueues": 2, "marchSize": 1000, "maxZombieAttackLevel": 5}, **more,
    }


def base(pid, name, hq, x, y):
    return {"id": 1000 + pid, "kind": "BASE", "x": x, "y": y, "playerId": pid, "playerName": name, "hq": hq}


class FakeGame:
    """Answers with one fixed state and writes down every command."""
    def __init__(self, state, objects=(), powers=None, refuse=()):
        self.state, self.objects, self.powers, self.refuse, self.posts = state, list(objects), powers or {}, refuse, []

    def get(self, path):
        if path == "/api/state":
            return copy.deepcopy(self.state)
        if path == "/api/balance":
            return BALANCE
        if path == "/api/map":
            return {"objects": copy.deepcopy(self.objects), "marches": []}
        if path == "/api/rankings/player-power":
            return {"entries": [{"id": k, "value": v} for k, v in self.powers.items()]}
        raise AssertionError(path)

    def post(self, path, body=None):
        self.posts.append((path, body))
        if path in self.refuse:
            raise r.ApiError(409, "REFUSED: no")
        return self.state


OWNER = {"name": "Marvin", "hq": 5, "power": 10_000, "base": base(2, "Marvin", 5, 12, 12)}


class BrakeTest(unittest.TestCase):
    def test_other_neighbours_do_not_count(self):
        game = FakeGame(state(), [base(2, "Marvin", 4, 1, 1), base(3, "Bot", 30, 2, 2)], {2: 900, 3: 99_000})
        with mock.patch.dict(os.environ, {"RUINBORN_OWNER": "marvin"}):
            self.assertEqual([("Marvin", 4, 900)], [(o["name"], o["hq"], o["power"]) for o in r.measured(game, state())])

    def test_without_an_owner_everybody_counts(self):
        game = FakeGame(state(), [base(2, "Marvin", 4, 1, 1), base(3, "Bot", 30, 2, 2)])
        with mock.patch.dict(os.environ):
            os.environ.pop("RUINBORN_OWNER", None)
            self.assertEqual(2, len(r.measured(game, state())))

    def test_a_missing_owner_stops_the_session(self):
        with mock.patch.dict(os.environ, {"RUINBORN_OWNER": "Marvin"}), self.assertRaises(SystemExit):
            r.measured(FakeGame(state(), [base(3, "Bot", 30, 2, 2)]), state())

    def test_hq_stops_at_the_lead_of_the_style(self):
        for name, highest in (("hunter", 6), ("gatherer", 5), ("easygoing", 3), ("builder", 4), ("nightowl", 5)):
            with self.subTest(name):
                self.assertTrue(n.hq_allowed(highest - 1, OWNER, n.STYLES[name]))
                self.assertFalse(n.hq_allowed(highest, OWNER, n.STYLES[name]))

    def test_training_never_passes_the_power_limit(self):
        s = state(hq=8, power=9_000, amount=90_000)
        order = n.next_training(BALANCE, s, OWNER, n.STYLES["gatherer"])
        self.assertEqual(("BARRACKS", 2), (order["building"], order["tier"]))
        self.assertGreater(order["count"], 0)
        self.assertLessEqual(9_000 + order["count"] * r.unit_power(BALANCE, "INFANTRY", 2), 10_000)
        self.assertIsNone(n.next_training(BALANCE, state(power=10_000), OWNER, n.STYLES["gatherer"]))

    def test_running_orders_count_as_power(self):
        s = state(hq=3, power=9_000, timers=[{"id": 1, "kind": "TRAIN", "target": "FACTORY", "unitType": "VEHICLE", "tier": 1, "count": 100}])
        self.assertIsNone(n.next_training(BALANCE, s, OWNER, n.STYLES["gatherer"]))


class BuildTest(unittest.TestCase):
    def plots(self, s, allowed=True, refused=()):
        order = n.next_build(BALANCE, s, allowed, set(refused))
        return order and order["plot"]

    def test_hq_comes_first(self):
        self.assertEqual("HQ", self.plots(state()))

    def test_the_wall_comes_first_when_it_blocks_the_hq(self):
        s = state()
        next(b for b in s["buildings"] if b["plot"] == "MAUER")["level"] = 2
        self.assertEqual("MAUER", self.plots(s))

    def test_a_missing_building_that_blocks_the_hq_is_built(self):
        self.assertEqual("FABRIK", self.plots(state(hq=8, amount=1_000_000)))

    def test_nothing_is_higher_than_the_hq_and_the_brake_holds(self):
        s = state(hq=2)
        self.assertEqual({"FABRIK"}, {self.plots(s, allowed=False)})
        self.assertIsNone(self.plots(s, allowed=False, refused=("FABRIK",)))

    def test_free_plots_get_the_scarcest_resource(self):
        s = state(hq=3)
        s["resources"][2]["amount"] = 1500
        self.assertEqual({"plot": "R5", "type": "STEEL_MILL"}, n.next_build(BALANCE, s, False, set()))

    def test_unimportant_buildings_leave_the_hq_reserve_alone(self):
        s = state(hq=3, amount=1000)
        self.assertNotIn(self.plots(s, refused=("R5",)), ("FABRIK", "SCHIESSSTAND", "LABOR"))

    def test_full_queues_and_running_plots(self):
        timer = {"id": 1, "kind": "BUILD", "target": "HQ", "plot": "HQ", "endsAt": 1}
        self.assertNotEqual("HQ", self.plots(state(timers=[timer])))
        self.assertIsNone(self.plots(state(timers=[timer, {**timer, "plot": "MAUER"}])))

    def test_a_refused_order_does_not_stop_the_session(self):
        game = FakeGame(state(), refuse=("/api/build",))
        with contextlib.redirect_stdout(io.StringIO()):
            n.build(game, BALANCE, OWNER, n.STYLES["hunter"])
        plots = [b["plot"] for p, b in game.posts]
        self.assertEqual(len(plots), len(set(plots)))

    def test_a_lost_connection_stops_the_session(self):
        game = FakeGame(state())
        game.post = mock.Mock(side_effect=r.ApiError(0, "No connection"))
        with self.assertRaises(r.ApiError):
            n.build(game, BALANCE, OWNER, n.STYLES["hunter"])


class SpeedupTest(unittest.TestCase):
    def pick(self, left_min, **items):
        timers = [{"id": 7, "kind": "BUILD", "target": "HQ", "plot": "HQ", "endsAt": left_min * 60_000}]
        return n.next_speedup(BALANCE, state(timers=timers, items=items.items()))

    def test_the_biggest_that_wastes_nothing(self):
        self.assertEqual((7, "SPEED_15M", 2), self.pick(40, SPEED_5M=9, SPEED_15M=5, SPEED_60M=1))

    def test_a_small_rest_is_ended_with_the_smallest(self):
        self.assertEqual((7, "SPEED_5M", 1), self.pick(3, SPEED_5M=2, SPEED_8H=1))

    def test_a_big_one_is_not_wasted(self):
        self.assertIsNone(self.pick(20, SPEED_8H=1))
        self.assertIsNone(self.pick(20))

    def test_hq_before_longer_timers(self):
        timers = [{"id": 7, "kind": "BUILD", "plot": "HQ", "endsAt": 600_000}, {"id": 8, "kind": "BUILD", "plot": "R1", "endsAt": 9_000_000}]
        self.assertEqual(7, n.next_speedup(BALANCE, state(timers=timers, items=[("SPEED_5M", 1)]))[0])


class ZombieTest(unittest.TestCase):
    """The same numbers as in server/src/test/resources/numbers.txt (E-122)."""

    def test_strength_of_the_levels(self):
        self.assertEqual([60, 4163, 4987, 25351], [r.zombie(BALANCE, level)[0] for level in (1, 20, 21, 30)])
        self.assertAlmostEqual(472.01209, BALANCE["zombies"]["atkBase"] * r.zombie(BALANCE, 30)[1], places=4)

    def test_losses_grow_with_the_level(self):
        troops = [{"type": "INFANTRY", "tier": 8, "count": 60_000}]
        lost = [r.zombie_losses(BALANCE, troops, level) for level in (20, 25, 30)]
        self.assertTrue(0 < lost[0] < lost[1] < lost[2], lost)
        self.assertIsNone(r.zombie_losses(BALANCE, [{"type": "INFANTRY", "tier": 5, "count": 60_000}], 30))


class MarchTest(unittest.TestCase):
    ZOMBIE = {"id": 50, "kind": "ZOMBIE", "x": 12, "y": 10, "level": 1}
    FIELD = {"id": 60, "kind": "FIELD", "x": 10, "y": 14, "level": 1, "resType": "FOOD", "amount": 30_000}

    def marches(self, objects, style="hunter", **kw):
        game = FakeGame(state(**kw), objects)
        # The troops of a march have left, otherwise every hero would send the same ones.
        plain = game.post

        def post(path, body=None):
            plain(path, body)
            for t in body["troops"]:
                game.state["troops"][0]["home"] -= t["count"]
            next(h for h in game.state["heroes"] if h["hero"] == body["heroId"])["marchId"] = 1
        game.post = post
        with contextlib.redirect_stdout(io.StringIO()):
            n.march(game, BALANCE, n.STYLES[style])
        return [b for _, b in game.posts]

    def test_players_are_never_a_target(self):
        taken = {**self.FIELD, "occupiedByMarchId": 9}
        self.assertEqual([], self.marches([base(2, "Marvin", 1, 11, 10), taken, {"id": 3, "kind": "OUTPOST", "x": 9, "y": 9, "level": 1}]))

    def test_hunters_attack_and_others_gather(self):
        self.assertEqual(["ATTACK"], [m["kind"] for m in self.marches([self.ZOMBIE, self.FIELD])])
        self.assertEqual(["GATHER"], [m["kind"] for m in self.marches([self.ZOMBIE, self.FIELD], style="gatherer")])

    def test_costly_and_far_fights_are_left_alone(self):
        self.assertEqual([], self.marches([{**self.ZOMBIE, "level": 4}]))
        self.assertEqual([], self.marches([{**self.ZOMBIE, "x": 90}]))

    def test_gatherers_share_the_troops(self):
        sent = self.marches([self.FIELD, {**self.FIELD, "id": 61, "x": 11}], style="gatherer", heroes=2)
        self.assertEqual([100, 100], [sum(t["count"] for t in m["troops"]) for m in sent])
        self.assertEqual(2, len({(m["x"], m["y"]) for m in sent}))

    def test_rich_fields_need_own_production(self):
        self.assertEqual([], self.marches([{**self.FIELD, "level": 5}]))


class MoveTest(unittest.TestCase):
    def waits(self, s, owner_at):
        owner = {**OWNER, "base": base(2, "Marvin", 5, *owner_at)}
        with contextlib.redirect_stdout(io.StringIO()):
            return n.settle_nearby(FakeGame(s, [owner["base"]]), BALANCE, owner)

    def move(self, s, owner_at, objects=()):
        owner = {**OWNER, "base": base(2, "Marvin", 5, *owner_at)}
        game = FakeGame(s, [owner["base"], *objects])
        with contextlib.redirect_stdout(io.StringIO()):
            n.settle_nearby(game, BALANCE, owner)
        return [b for _, b in game.posts]

    def test_a_new_neighbour_moves_close(self):
        (body,) = self.move(state(items=[("RELOCATE", 2)], base=(90, 90)), (12, 12))
        self.assertLessEqual(n.distance(body, {"x": 12, "y": 12}), 10)
        self.assertGreaterEqual(n.distance(body, {"x": 12, "y": 12}), 5)

    def test_only_allowed_zones(self):
        (body,) = self.move(state(items=[("RELOCATE", 2)], base=(95, 95)), (50, 40))
        self.assertGreater(n.distance(body, {"x": 50, "y": 50}), BALANCE["map"]["zone2MaxR"])

    def test_who_lives_close_or_has_no_voucher_stays(self):
        self.assertEqual([], self.move(state(items=[("RELOCATE", 2)], base=(14, 14)), (12, 12)))
        self.assertEqual([], self.move(state(base=(90, 90)), (12, 12)))

    def test_settled_neighbours_only_follow_a_real_move(self):
        self.assertEqual([], self.move(state(hq=9, items=[("RELOCATE", 1)], base=(12, 32)), (12, 12)))
        self.assertEqual(1, len(self.move(state(hq=9, items=[("RELOCATE", 1)], base=(90, 90)), (12, 12))))

    def test_marches_come_home_before_the_move(self):
        far = state(hq=9, items=[("RELOCATE", 1)], base=(90, 90), marches=[{"id": 1}])
        self.assertEqual([], self.move(far, (12, 12)))
        self.assertTrue(self.waits(far, (12, 12)))
        # Nobody waits for a move that is not possible or already done.
        self.assertFalse(self.waits(state(hq=9, base=(90, 90), marches=[{"id": 1}]), (12, 12)))
        self.assertFalse(self.waits(state(hq=9, items=[("RELOCATE", 1)], base=(90, 90)), (12, 12)))

    def test_the_land_of_alliances_is_left_out(self):
        outpost = {"id": 9, "kind": "OUTPOST", "x": 20, "y": 20, "site": 1, "allianceId": 5}
        (body,) = self.move(state(items=[("RELOCATE", 1)], base=(90, 90)), (20, 21), [outpost])
        self.assertGreater(n.distance(body, outpost), BALANCE["outposts"]["levels"]["1"]["radius"])
        (body,) = self.move(state(items=[("RELOCATE", 1)], base=(90, 90)), (20, 21), [{**outpost, "allianceId": None}])
        self.assertLessEqual(n.distance(body, {"x": 20, "y": 21}), 10)


class WanderTest(unittest.TestCase):
    DAY = 86_400_000

    def spots(self, name, days=3650):
        return [tuple(n.wander_spot(BALANCE, {"name": name, "serverTime": d * self.DAY}).values()) for d in range(days)]

    def test_a_wanderer_changes_the_place_twice_a_year(self):
        spots = self.spots("Baumeister")
        self.assertIn(sum(a != b for a, b in zip(spots, spots[1:])), (20, 21))

    def test_wanderers_move_on_different_days_to_different_places(self):
        one, two = self.spots("Baumeister", 366), self.spots("Nachteule", 366)
        self.assertTrue(set(one).isdisjoint(two))
        days = [{d for d in range(1, 366) if x[d] != x[d - 1]} for x in (one, two)]
        self.assertTrue(days[0].isdisjoint(days[1]))

    def test_every_place_is_open_to_beginners(self):
        for x, y in set(self.spots("Baumeister")):
            self.assertGreater(n.distance({"x": x, "y": y}, {"x": 50, "y": 50}), BALANCE["map"]["zone2MaxR"])

    def test_only_the_two_new_styles_wander(self):
        self.assertEqual(["builder", "nightowl"], [k for k, s in n.STYLES.items() if s.wanders])


class ScheduleTest(unittest.TestCase):
    def test_everyone_sleeps_and_has_own_hours(self):
        hours = [s.hours for s in n.STYLES.values()]
        self.assertEqual(len(hours), len(set(hours)))
        self.assertTrue(all(8 <= h <= 22 for hs in hours for h in hs))

    def test_the_service_is_complete(self):
        self.assertIn("08..22", n.TIMER)
        self.assertIn(n.TIMEZONE, n.TIMER)
        self.assertIn("play --scheduled", n.SERVICE)
        self.assertIn("DynamicUser=yes", n.SERVICE)


class PlayTest(unittest.TestCase):
    def test_the_owner_is_required(self):
        with mock.patch.dict(os.environ), self.assertRaises(SystemExit):
            os.environ.pop("RUINBORN_OWNER", None)
            n.play("hunter")

    def test_a_scheduled_session_only_runs_in_its_hours(self):
        for hour, runs in ((11, True), (12, False)):
            clock = mock.Mock(**{"datetime.now.return_value.hour": hour})
            with mock.patch.object(n, "datetime", clock), mock.patch.object(n, "play") as play, \
                    mock.patch.object(sys, "argv", ["neighbours.py", "play", "--scheduled", "easygoing"]):
                n.main()
            self.assertEqual(runs, play.called)

    def test_the_session_is_closed_after_an_error(self):
        game = mock.Mock(**{"get.side_effect": r.ApiError(500, "INTERNAL")})
        with mock.patch.dict(os.environ, {"RUINBORN_OWNER": "Marvin"}), mock.patch.object(r, "Game", return_value=game), self.assertRaises(r.ApiError):
            n.play("hunter")
        game.logout.assert_called_once()


class LoginTest(unittest.TestCase):
    def login(self, *answers):
        access = {"RUINBORN_URL": "https://example.org", "RUINBORN_USER": "a", "RUINBORN_PASSWORD": "b"}
        with tempfile.TemporaryDirectory() as d, mock.patch.dict(os.environ, access), mock.patch.object(r.tempfile, "gettempdir", return_value=d), \
                mock.patch.object(r.time, "sleep") as sleep, mock.patch.object(r, "send", side_effect=answers):
            game = r.Game()
            game.login()
        return game.token, sleep.call_count

    def test_the_login_limit_of_the_server_is_waited_for(self):
        self.assertEqual(("t", 2), self.login(r.ApiError(429, "RATE_LIMITED"), r.ApiError(429, "RATE_LIMITED"), {"token": "t"}))

    def test_a_wrong_password_is_not_repeated(self):
        with self.assertRaises(r.ApiError):
            self.login(r.ApiError(401, "UNAUTHORIZED"), {"token": "t"})

    def test_waiting_has_an_end(self):
        with self.assertRaises(r.ApiError):
            self.login(*[r.ApiError(429, "RATE_LIMITED")] * 50)


class SetupTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = pathlib.Path(folder.name)
        (self.root / "units").mkdir()
        self.registered, self.refuse = [], {}

    def server(self, url, method, path, body=None, token=None):
        if path == "/api/auth/register":
            if body["username"] in self.refuse:
                raise self.refuse.pop(body["username"])
            self.registered.append(body["username"])
            return {"token": "t"}
        return {"text": "rules", "entries": [{"name": "Marvin"}]}

    def setup(self, *answers, ok=True):
        out = io.StringIO()
        with mock.patch.multiple(n, PROGRAM=self.root / "opt", ACCESS=self.root / "etc", UNITS=self.root / "units"), \
                mock.patch.object(n.os, "geteuid", return_value=0), mock.patch.object(n.shutil, "which", return_value="x"), \
                mock.patch.object(n.subprocess, "run", return_value=mock.Mock(returncode=0 if ok else 1)) as run, mock.patch.object(n.r, "send", self.server), \
                mock.patch("builtins.input", side_effect=answers), mock.patch.object(n.getpass, "getpass", return_value="code"), \
                contextlib.redirect_stdout(out):
            n.setup()
        return out.getvalue(), run

    NAMES = ("Anna", "Bert", "Carla", "Dora", "Emil")

    def commands(self, run):
        return [" ".join(map(str, c.args[0])) for c in run.call_args_list]

    def test_it_creates_five_private_accounts_and_the_timers(self):
        out, run = self.setup("https://example.org", "yes", "Marvin", *self.NAMES)
        self.assertEqual(list(self.NAMES), self.registered)
        for style in n.STYLES:
            path = self.root / "etc" / f"{style}.env"
            self.assertEqual(0o600, stat.S_IMODE(path.stat().st_mode))
            self.assertIn("RUINBORN_OWNER=Marvin\n", path.read_text())
            password = path.read_text().split("RUINBORN_PASSWORD=")[1].split("\n")[0]
            self.assertNotIn(password, out)
            self.assertTrue(any("enable --now" in c and f"ruinborn-neighbour@{style}.timer" in c for c in self.commands(run)))
        self.assertTrue((self.root / "opt" / "ruinborn.py").is_file())

    def test_every_neighbour_is_tried_with_the_limits_of_the_service(self):
        out, run = self.setup("https://example.org", "yes", "Marvin", *self.NAMES)
        trials = [c for c in self.commands(run) if c.startswith("systemd-run")]
        self.assertEqual(len(n.STYLES), len(trials))
        for limit in n.SANDBOX:
            self.assertIn(limit, trials[0])
            self.assertIn(limit, n.SERVICE)
        self.assertIn("EVERYTHING WORKS", out)

    def test_a_failed_trial_is_reported(self):
        with self.assertRaises(SystemExit) as e:
            self.setup("https://example.org", "yes", "Marvin", *self.NAMES, ok=False)
        self.assertIn("hunter", str(e.exception))

    def test_new_styles_join_an_existing_installation(self):
        self.setup("https://example.org", "yes", "Marvin", *self.NAMES)
        before = (self.root / "etc" / "hunter.env").read_text()
        for style in ("builder", "nightowl"):
            (self.root / "etc" / f"{style}.env").unlink()
        self.registered.clear()
        # Address and owner are known, an empty answer takes the suggested name.
        self.setup("yes", "", "Eule")
        self.assertEqual(["Baumeister", "Eule"], self.registered)
        self.assertIn("RUINBORN_URL=https://example.org\nRUINBORN_USER=Baumeister\n", (self.root / "etc" / "builder.env").read_text())
        self.assertIn("RUINBORN_OWNER=Marvin\n", (self.root / "etc" / "builder.env").read_text())
        self.assertEqual(before, (self.root / "etc" / "hunter.env").read_text())

    def test_running_it_again_only_updates_the_program(self):
        self.setup("https://example.org", "yes", "Marvin", *self.NAMES)
        before = (self.root / "etc" / "hunter.env").read_text()
        self.setup()
        self.assertEqual(5, len(self.registered))
        self.assertEqual(before, (self.root / "etc" / "hunter.env").read_text())

    def test_a_refused_name_can_be_tried_again(self):
        self.refuse["Max"] = r.ApiError(409, "NAME_TAKEN: taken")
        self.setup("https://example.org", "yes", "Marvin", "Max", "a b", *self.NAMES)
        self.assertIn("RUINBORN_USER=Anna\n", (self.root / "etc" / "hunter.env").read_text())

    def test_a_lost_answer_keeps_the_access(self):
        self.refuse["Anna"] = r.ApiError(0, "No connection")
        with self.assertRaises(SystemExit):
            self.setup("https://example.org", "yes", "Marvin", "Anna")
        self.assertIn("RUINBORN_USER=Anna\n", (self.root / "etc" / "hunter.env").read_text())

    def test_a_typo_in_the_own_name_creates_nothing_else(self):
        with self.assertRaises(SystemExit):
            self.setup("https://example.org", "yes", "Marwin", "Anna")
        self.assertEqual(["Anna"], self.registered)

    def test_access_files_are_never_overwritten(self):
        n.write_private(self.root / "a", "1")
        with self.assertRaises(FileExistsError):
            n.write_private(self.root / "a", "2")


if __name__ == "__main__":
    unittest.main()
