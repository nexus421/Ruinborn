# Living world, realistic pictures and a film at the start: design

Date: 30.12.2026. Base: `master` 692896b (0.4.0) with the realistic pictures of 29.12.2026 on top. Status: approved by the owner on 30.12.2026 in the
conversation. Nothing is committed here, the result is handed over as a ZIP with a patch.

## Intent

The owner likes the realistic pictures. What still looks wrong is how things move: figures jump between four directions, their feet slide, smoke is a
still picture and nobody ever dies or opens a gate. The base and the map should feel alive, on every phone and without costing battery.

**Goals**
- Figures walk and turn fluently, all seven kinds of zombies and the boss included.
- What moves means something: workers hammer where something is built, shooters practise while troops are trained, the gate opens for own people.
- Clean overlaps everywhere. This is what the owner checks first.
- No more memory on the graphics card than today, at most 60 pictures per second, 30 in the saver mode.

**Not part of it:** rain and snow, sound (concept: after 1.0), any change of the rules, the server or the tile plan.

**Would make it a failure:** a figure that walks through a wall, a jump from one picture to the next, a warm phone.

## Approaches

1. **More pictures per figure, positions computed from the time (chosen).** 16 directions with 8 pictures each while walking, the picture follows the
   distance walked. Everything is a function of the time: nothing to store, nothing that can get stuck, and tests can look at any moment.
2. Bones moved on the phone. Fluent at any speed, but a renderer of its own, and the figures would no longer be lit like everything around them.
3. Keep four directions and blend between them. No new pictures, but two half figures instead of one that turns.

## How it works

**Directions.** `yaw` in degrees: 0 = down right (`se`), 90 = `sw`, 180 = `nw`, 270 = `ne`. Regions are `unit/<key>/<action>_<dir>`, the three directions
between two of them have a number: `se1`, `se2`, `se3`. `AnimSpec.headings` says how many there are (4, 8 or 16).

**Atlases.** `world` stays as it is: the landscape and simple figures, one page. `people` holds everybody who walks in the base, `horde` all zombies of
the map, one page each. `game.atlas` becomes the list of all pictures of the catalog on these pages, `game.png` disappears. `base.atlas` gets one page
per stage, and the app loads only the page it shows. Buildings have one picture instead of four, flags and smoke are drawn on top.

| Graphics card | Today | Afterwards |
| --- | --- | --- |
| landscape, icons | 43 MB | 43 MB |
| figures | 21 MB | 43 MB |
| walls and decoration of the base | 43 MB | 11 MB |
| moving buildings | 13 to 16 MB | 3 to 4 MB |

**Two levels of detail on the map.** Close up the zombies come from `horde`: they breathe, look around and turn one after the other. From far away and in
the saver mode they come from `world`, so a crowded map still needs only one texture.

**Walking.** Corners are round, at the end of a way people walk a half circle to the other side of it. The step fits the distance. On the map a march is
slower than any walk, soldiers there take short steps.

**Fights.** Attackers stand where their march came from, zombies turn towards them. The losers fall one after the other, lie there for eight seconds and
fade, with a dark stain below them. A thread of smoke stays for a minute. The setting "Blut und Tote" switches stain and dead off. At most twelve
battlefields are kept.

**Gate.** Closed, two leaves with pictures from closed to open. It opens for the jeep, for a patrol, and for own marches that set out or come home within
the last or next seconds. Every stage from the first real wall on and every fortress has leaves of its own material.

**Guards.** On the towers from stage 5 on and on every fortress. Whatever part of a tower is in front of the guard is drawn over him, cut out of the
picture of the tower by the renderer. Now and then a stray zombie comes too close: the guard turns, fires, it falls, lies there and is gone after a while.
At night a searchlight follows it.

**Smoke, fire, water, birds.** Soft puffs that rise, grow and drift, computed from the time. Fires burn in wrecks. Ponds get a shore, dark water and
glints that move, the dry river gets a thin stream. Crows circle over the ruins and fly up in front of a march. One wind turbine turns.

**Streets.** The plan of the city stays, only its look changes: boulevard with a green strip, main street with markings, residential street with a
pavement and patches, cobbled lane in the old town. The roads of the base get firm edges and kerbs with the stages.

**Film at the first start.** Computed with the same models and a real camera: a family in its car sees a horde, skids and crashes, soldiers rescue them, the
gate opens, the camera moves back until the whole base is in the picture. It goes over into the login screen and can be skipped. The owner computes it on
a stronger machine, so it comes as a package that runs by itself and can be continued.

## Checks

- Nobody walks through anything: for every stage and fortress all ways are sampled and compared with the ground of buildings, walls, trees and crates.
- The existing pixel tests for the order of walls, towers, houses and the landscape stay untouched and have to pass.
- Every figure and direction is looked at in full size, every stage, every fortress and the map by day and night on screenshots of the real app.
- Draw calls and memory are counted before and after.
