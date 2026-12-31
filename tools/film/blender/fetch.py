#!/usr/bin/env python3
"""
Loads the models, surfaces and skies of the intro from Poly Haven (https://polyhaven.com, all CC0) into ~/.cache/ruinborn-film, about 1 GB. They do not
belong into the repository. What is there already stays, every file is checked against its checksum.
"""
import concurrent.futures
import hashlib
import json
import os
import urllib.request
from pathlib import Path

CACHE = Path(os.environ.get("FILM_CACHE", Path.home() / ".cache/ruinborn-film"))
AGENT = {"User-Agent": "film-asset-fetch/1.0"}
MODELS = {m: "2k" for m in ("fir_tree_01", "fir_sapling_medium", "dead_tree_trunk", "dead_tree_trunk_02", "grass_medium_01", "grass_medium_02", "fern_02", "moss_01", "dry_branches_medium_01",
                            "rock_moss_set_01", "modular_electricity_poles", "vintage_suitcase")}
SURFACES = {m: "2k" for m in ("asphalt_02", "worn_asphalt", "road_damaged_clean", "forrest_ground_01", "brown_mud_leaves_01", "pine_bark", "cotton_jersey", "knitted_fleece", "wool_boucle", "denim_fabric", "brown_leather",
                              "rough_linen")}
MAPS = ("Diffuse", "nor_gl", "Rough", "Displacement")
SKIES = {"narrow_moonlit_road": "4k", "kloppenheim_02": "4k", "moonless_golf": "4k"}


def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=AGENT), timeout=60) as r:
        return r.read()


def files_of(name):
    return json.loads(get(f"https://api.polyhaven.com/files/{name}"))


def wanted():
    """(url, target, size, md5) of everything."""
    out = []
    for name, res in MODELS.items():
        b = files_of(name)["blend"][res]["blend"]
        out.append((b["url"], f"models/{name}/{name}.blend", b["size"], b["md5"]))
        out += [(i["url"], f"models/{name}/{p}", i["size"], i["md5"]) for p, i in b.get("include", {}).items()]
    for name, res in SURFACES.items():
        d = files_of(name)
        for m in MAPS:
            if m in d and res in d[m]:
                q = d[m][res]
                kind = "jpg" if "jpg" in q else sorted(q)[0]
                out.append((q[kind]["url"], f"surfaces/{name}/{m.lower()}.{kind}", q[kind]["size"], q[kind]["md5"]))
    for name, res in SKIES.items():
        q = files_of(name)["hdri"][res]["hdr"]
        out.append((q["url"], f"skies/{name}.hdr", q["size"], q["md5"]))
    return out


def load(job):
    url, target, size, md5 = job
    path = (CACHE / target).resolve()
    if CACHE.resolve() not in path.parents:
        raise ValueError(f"außerhalb des Ordners: {target}")
    if path.exists() and hashlib.md5(path.read_bytes()).hexdigest() == md5:
        return 0
    data = get(url)
    if hashlib.md5(data).hexdigest() != md5:
        raise ValueError(f"Prüfsumme falsch: {url}")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return len(data)


if __name__ == "__main__":
    jobs = wanted()
    total = sum(j[2] for j in jobs)
    print(f"{len(jobs)} Dateien, {total / 1e6:.0f} MB")
    if total > 1.3e9:
        raise SystemExit("mehr als 1,3 GB, abgebrochen")
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        print(f"geladen: {sum(pool.map(load, jobs)) / 1e6:.0f} MB nach {CACHE}")
