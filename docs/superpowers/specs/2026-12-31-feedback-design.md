# Feedback of 2026-12-31: Design

Eleven points the owner collected on 2026-12-31 and agreed to one by one. Texts for the player are German and final where they are quoted.
The list of help texts is `2026-12-31-feedback/help-texts.md`.

## 1. A message when troops come home (Android)

- Purpose: nobody forgets to send troops out again. Not a push service, no warning of attacks, nothing changes on the server.
- The app computes when each own march is home, from the march, the map and the rules. It counts: attacks, gathering marches, scouts, and everything on its way back.
  Not: garrisons, reinforcements and rallies that stay, and attacks on outposts.
- The phone's alarms are set when the app is left and removed when it is opened. So nothing is ever shown while the app is open, and every recall, emergency recall,
  logout or deleted account is covered without code of its own. A state that still arrives in the 30 seconds after leaving sets them anew.
- Marches that come home within 60 seconds share one message, at the time of the last one.
- Switch in the settings, off at first: „Benachrichtigung bei Heimkehr“, below it „Dein Handy rechnet die Zeit selbst aus. Was bei geschlossener App passiert, weiß es nicht,
  zum Beispiel einen verlorenen Kampf um ein Feld.“ Switching on asks for notifications and for exact alarms. If one is refused, the switch stays off.
- Message: „Deine Truppen sind zurück“, below it e.g. „2 Märsche und dein Späher sind zu Hause.“ A tap opens the app.
- After a restart of the phone the alarms are gone until the app was opened again. Accepted, it saves a permission.
- Only on Android. On the desktop the switch is not shown.

## 2. Recommendation for gathering

„Empfehlung“ in the march dialog also on fields: as few units as are needed to carry everything that lies there, the lowest tiers first, so that the strong ones stay
free. If all of them are not enough: the maximum. Not on a field where somebody else gathers, there the march has to fight.

## 3. Research

It works, measured with the real engine. What was missing is a test over the whole chain: research level, command, travel time, healing cost.

## 4. and 5. March times

- Seconds per tile: infantry 6, shooters 5, vehicles 3 (half of before), for every target, attacks on players included.
- The way back takes half as long as the way there: new value `marches.returnTime` = 0.5. A march recalled on its way out needs half the time it has walked.
  The emergency recall stays at 3 seconds.
- Scouts are always exactly twice as fast as vehicles, by base value. `scouting.secPerTile` follows from the vehicles when a balance is loaded, whatever a file says.
  The field stays because released apps need it.

- Loot of zombie groups 20 % lower (`zombies.rewardBase` 320), only if the owner agrees. Simulated for 30 days with players who send troops out again all the time (three runs), power of the normal
  player: 1.8 M before, 3.3 M with the new times, 2.3 M with less loot as well. Whoever sends troops once per login notices neither.

## 6. Night

- Brighter: ambient light 0.43, 0.475, 0.63, the same for map and base. No setting.
- Headlights: a beam on the ground in front of every moving jeep, red tail lights, in the base and on the map. Everything in front of the beam covers it.
- Small lights: the first of a march carries a torch, a gatherer has a lamp at his field. Abandoned places stay dark.
- Lights start exactly at the lamp of the picture. In the saver mode the lights stay, only nothing moves.

## 7. Help

See `help-texts.md`. Search, categories, articles, and a „?“ in dialogs that opens the right article.

## 8. Sights

- PLANE_WRECK: 212 Passagiere, ein Biss in Reihe 14. Der Pilot verriegelte das Cockpit und versuchte eine Notlandung. Die Cockpittür ist immer noch zu. Von innen klopft es.
- FUNFAIR: Am letzten Abend gab es einen Preis für das beste Zombiekostüm. Der Sieger trug keins.
- SHIP: Flussaufwärts schloss jemand das Stauwehr, damit keine Toten mehr angeschwemmt werden. Die Mannschaft erfuhr es als Letzte, und zwar vom Knirschen unter dem Kiel.
- TRAIN: Der letzte Evakuierungszug. Alle Türen waren von außen verschweißt, damit niemand hineinkommt. An die Leute drinnen dachte keiner.
- BRIDGE: Die Armee lockte die Horde auf die Brücke und sprengte sie mit allen darauf. Aber Tote ertrinken nicht. Am nächsten Morgen stiegen sie am anderen Ufer aus dem damals noch vollen Fluss.
- VILLAGE: Der Bäcker war gebissen worden und sagte es niemandem. Am nächsten Morgen ging er wie immer von Haus zu Haus. Semmeln hatte er keine dabei.
- WIND_FARM: Das Quietschen der Windräder lockte die Toten aus dem ganzen Umland an. Also sprengten Überlebende eines nach dem anderen. Beim letzten ging ihnen der Sprengstoff aus. Es quietscht bis heute.
- CHECKPOINT: Hier wurde jeder kontrolliert: Fieber, Augen, Bisswunden. Wer Symptome hatte, kam in die Zelte hinter der Sperre. Dann überrannte eine Horde das gesamte Militär. Niemand hat überlebt.
- PIT_EXCAVATOR: Der Baggerführer floh mit der größten Maschine der Gegend. Höchstgeschwindigkeit: 5 km/h. Er kam beachtliche 1.300 Meter weit, dann holten ihn die ersten Zombies zu Fuß ein.
- RADIO_TELESCOPE: Früher lauschte es ins All. Seit dem Ausbruch sendet es, Tag und Nacht, immer dieselben zwei Worte: „Nicht landen“.
- CAMP_SITE: Die Urlauber ruderten auf den See hinaus, weil Zombies nicht schwimmen können. Das stimmt. Sie laufen unten.

## 9. Lightning attack („Blitzangriff“)

- From HQ 15, once in 72 hours, real time. The march arrives after 3 seconds, however far it is. If it would be there sooner anyway, it is not slower.
- Targets: bases of other players, fields where another player gathers, the boss. Not: zombies, nests, outposts, rallies.
- All rules of a normal attack stay: shields, newcomer protection, attack limit, warning, recovery shield, alliance for the boss. Way back as usual.
- Used up as soon as the march has started, even if the victim shields. A refused command does not use it up. Never for sale.
- The cooldown is computed from the time of the last use, so that an event can shorten it later. Events are not part of this.
- App: a second button in the march dialog, „Blitzangriff“, only where it is allowed and from HQ 15. Before that time it shows when it is ready. It asks once: „In 3 Sekunden am Ziel.
  Danach ist der Blitzangriff erst in 72 h wieder bereit.“ If the own protection ends too, the same question says so.

## 10. Bars

- One bar at the top, on the map and in the base: food, wood, steel, power. Icons 36, second line „+13,7k“, „voll“ (yellow) or „Macht“.
- Map: no protection, no goal, no tile for relocating. Tiles „Märsche“ and „Späher“.
- Base: one slim line with the next goal (no title) and the protection.
- A gift button with the number of waiting rewards, bottom right, on the map above the home button with a gap of 10. Only there while something waits. Opens the tab with the reward.
- A tap on the red banner of an attack on the own base opens the shields.
- From one billion on: „1,2 Mrd“. „Nachrichten“ in the bottom bar becomes „Post“.

## 11. No question before actions against players

`confirm.pvp` is gone. Only if the own protection would end: „Dein Schutz endet damit sofort. Trotzdem fortfahren?“
