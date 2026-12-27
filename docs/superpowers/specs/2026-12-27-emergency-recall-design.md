# Emergency recall: design

Date: 27.12.2026. Agreed with the owner in conversation.

## Intent

Whoever is attacked can react in time today and still loses, because the troops need minutes to get home. One button brings
them home at once.

## What changes

- **"Notfall-Rückruf"**, from HQ 10 on, once every 4 hours. Attack and gathering marches are home within 3 seconds, whether
  they are on their way out, gathering or already coming back. Loot and what was gathered come along.
- **Who stays:** garrisons, reinforcements, everything that belongs to a rally, scouts. The single recall still works for them.
  Once such troops are on their way back nobody relies on them any more, then they come too.
- **Where:** a button "Alle zurückbeordern" in the red banner of an attack, and a card with "Rückruf" at the top of the list
  "Märsche". Both ask first and say who comes and who stays. The window for HQ 10 announces it.
- The banner only has the button if it would do something right now. With several attacks only the first one has it.
  Scouts and attacks on outposts do not count, troops at home are of no use there.
- The card shows the remaining time while the recall is not ready.

## What stays

- Battles are decided at the moment of arrival, there are no running battles to interrupt.
- The recall of a single march and its rules.

## Approaches

- **One hour of cooldown:** the button would save every way home, and an attacker would nearly always meet the whole army.
- **Everything comes home, garrisons too:** loses outposts by accident and lets down allies.
- **A fixed button on the main screen:** too easy to tap by accident, needed too rarely.
- **Troops at home without a march (0 seconds):** the map would show marches that vanish. Three seconds can be seen and use the
  normal way home.

## Numbers

`marches.emergencyRecall` in `balance.json`: `unlockHq` 10, `cooldownHours` 4, `returnSec` 3. Real time, independent of the game speed.

## Data

`player.emergency_recall_at` (migration `V003`): last use, 0 = never. `PlayerState.emergencyRecallAt`: ready from this time on, `null` =
not unlocked yet or an older server.
