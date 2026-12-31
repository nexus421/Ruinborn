# Handover for testing: feedback of 2026-12-31

What was built is in `2026-12-31-feedback.md` (plan) and `../specs/2026-12-31-feedback-design.md` (rules). Every change has its own tests. The owner asked for the thorough
testing to be done separately, so this is what nobody has done yet.

## Never tried

- **Messages on Android** (`HomeAlarms`, `HomeReceiver`): compiled and linted only. Switch on, refuse each of the two permissions, leave the app, message in time with the screen off,
  tap opens the app, recall and emergency recall before leaving, swipe the app away, take a permission away later. Android 8, 13 and 16 behave differently.
- **Lightning attack in a real game**: two accounts, victim online with a shield at hand, one attack from two devices at once, the same request sent again after a lost answer.
- **An old app against the new server**: 0.4.0 shows the times of the way there correctly, its way home is computed by the server.
- **Update of a real database** to V008.
- **Speed on a phone** with many marches on the map at night. A jeep is 48 small rectangles, only visible marches count.
- **Desktop packages, install script, Python tests**: nothing in there was changed.

## Worth a closer look

- Light on the map while a fight is shown, a march turns around, or the display is dimming at 20:00 and 8:00.
- The top bar with real numbers on narrow displays, round corners and a cutout.
- The keyboard over the search of the help.
- The help texts against the real rules, they were written from the concept and the balance.
- Three marches that come home within a minute of each other, and one that comes home while the settings page for exact alarms is open.

## Known

- `PlayerActionsTest.everyActionReachesTheServer` fails in a full run and passes alone, with and without these changes: on a warm machine it reaches `startSiege` within a second, the banner
  then says „noch 1:00:00“, and the test expects two groups of digits. An alarm that ends in 59 minutes would do, but changing the test needs the owner's approval.
- `SecurityTest.loginTakesAsLongForUnknownNames` measures time and fails on a busy computer.
