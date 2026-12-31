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


def drape(x, body, rest, radius=0.030, times=5, sink=0.0):
    """Wool hangs over the chest, it does not trace the body below it: the front of a sweater is evened out there, in every picture. [sink]: how
    far it goes into the body afterwards, for what is worn below and must not show."""
    from scipy.spatial import cKDTree
    size = np.ptp(rest[:, 2])
    r = rest[cKDTree(body[0]).query(x[0])[1]]
    z = (r[:, 2] - rest[:, 2].min()) / size
    soft = lambda v, a, b: np.clip((v - a) / (b - a), 0, 1)
    chest = (z > 0.62) & (z < 0.80) & (np.abs(r[:, 0]) < 0.10 * size)
    middle = r[chest, 1].min() + 0.45 * np.ptp(r[chest, 1]) if chest.any() else 0.0                     # what lies in front of it is the front
    much = soft(z, 0.60, 0.64) * (1 - soft(z, 0.80, 0.83)) * (1 - soft(np.abs(r[:, 0]) / size, 0.095, 0.12)) * soft(middle - r[:, 1], -0.005, 0.015)
    pick = np.nonzero(much > 0.01)[0]
    if not len(pick):
        return x
    near = cKDTree(x[0]).query(x[0][pick], k=40, distance_upper_bound=radius * (size / 1.7))
    w = np.where(np.isfinite(near[0]), 1.0, 0.0)
    at = np.where(np.isfinite(near[0]), near[1], 0)
    w /= w.sum(1, keepdims=True)
    out = x.copy()
    for _ in range(times):
        mean = np.einsum("nk,tnkc->tnc", w, out[:, at])
        out[:, pick] += (mean - out[:, pick]) * much[pick][None, :, None]
    if sink:
        inside = x[:, chest].mean(1, keepdims=True) - out[:, pick]
        inside /= np.maximum(np.linalg.norm(inside, axis=2, keepdims=True), 1e-6)
        out[:, pick] += inside * (sink * np.minimum(1, 3 * much[pick]))[None, :, None]
    return out


def calm(name):
    from scipy.spatial import cKDTree
    path = CAST / f"{name}.npz"
    with np.load(path) as d:
        data = {k: d[k] for k in d.files}
    if "drape" in data:
        return f"{name}: schon ruhig"
    still = "calm" in data
    much = (0.055, 14) if name.endswith(("daughter", "son")) else (0.030, 5)                    # on children it hangs like a sack
    body, loop, said = data["body"], name.startswith(("home-", "walk-", "guard")), []
    for k in data:
        if not k.endswith((".sweater", ".trousers")) or data[k].shape[0] < 8:
            continue
        x = data[k]
        _, near = cKDTree(body[0]).query(x[0], k=4)
        below = body[:, near].mean(2)
        new = x if still else (below + even(x - below, loop=False)).astype(np.float32)
        if k.endswith(".sweater"):
            new = drape(new, body, data["rest"], *much).astype(np.float32)
        said.append(f"{k.split('.')[1]} {1000 * jerk(x)[1]:.1f} -> {1000 * jerk(new)[1]:.1f} mm")
        data[k] = new
    del loop
    if (low := next((k for k in data if k.endswith(".lining")), None)) is not None:
        data[low] = drape(data[low], body, data["rest"], *much, sink=0.035).astype(np.float32)
    data["calm"], data["drape"] = np.array(1), np.array(1)
    half = path.with_suffix(".half.npz")
    np.savez(half, **data)
    half.replace(path)
    return f"{name}: " + ", ".join(said)


if __name__ == "__main__":
    with ProcessPoolExecutor(3) as e:
        for line in e.map(calm, sys.argv[1:]):
            print(line, flush=True)
