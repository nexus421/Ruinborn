"""
Takes the trembling out of simulated cloth: what every point of a garment does against the skin below it is evened out over a few pictures, what the body does
stays as it is. Runs with the Python of the system on finished performances, once for every one:
  python3 calm.py rescue-father ...
"""
import sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import numpy as np

CAST = Path.home() / ".cache/ruinborn-film/cast"
WIDTH = 1.8                                           # pictures


def even(x, width=WIDTH, loop=False):
    """[x]: (pictures, points, 3), a soft mean over the time."""
    r = int(3 * width + 0.5)
    k = np.exp(-0.5 * (np.arange(-r, r + 1) / width) ** 2)
    k /= k.sum()
    p = np.concatenate((x[-r:], x, x[:r])) if loop else np.concatenate((np.repeat(x[:1], r, 0), x, np.repeat(x[-1:], r, 0)))
    out = np.zeros_like(x)
    for i, w in enumerate(k):
        out += w * p[i:i + len(x)]
    return out


def jerk(x):
    """How much points shake, in meters per picture², for the median and for the worst hundredth."""
    a = np.linalg.norm(x[2:] - 2 * x[1:-1] + x[:-2], axis=2)
    return np.median(a), np.percentile(a, 99)


def calm(name):
    from scipy.spatial import cKDTree
    path = CAST / f"{name}.npz"
    with np.load(path) as d:
        data = {k: d[k] for k in d.files}
    if "calm" in data:
        return f"{name}: schon ruhig"
    body, loop, said = data["body"], name.startswith(("home-", "walk-", "guard")), []
    for k in data:
        if not k.endswith((".sweater", ".trousers")) or data[k].shape[0] < 8:
            continue
        x = data[k]
        _, near = cKDTree(body[0]).query(x[0], k=4)
        below = body[:, near].mean(2)
        new = (below + even(x - below, loop=False)).astype(np.float32)
        said.append(f"{k.split('.')[1]} {1000 * jerk(x)[1]:.1f} -> {1000 * jerk(new)[1]:.1f} mm")
        data[k] = new
    del loop
    data["calm"] = np.array(1)
    half = path.with_suffix(".half.npz")
    np.savez(half, **data)
    half.replace(path)
    return f"{name}: " + ", ".join(said)


if __name__ == "__main__":
    with ProcessPoolExecutor(3) as e:
        for line in e.map(calm, sys.argv[1:]):
            print(line, flush=True)
