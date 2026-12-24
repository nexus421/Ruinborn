# Release notes

## 0.1.0

**Wichtig:** Datenbanken aus Vorabversionen sind nicht kompatibel. Server neu aufsetzen: Dienst stoppen,
`/var/lib/ruinborn/ruinborn.db*` und `/var/lib/ruinborn/balance.json` löschen (bzw. `dev/data/` lokal), neu starten. Eigene
Änderungen an der `balance.json` vorher sichern: Die Datei enthält ab jetzt nur noch die eigenen Werte, siehe
`docs/OPERATIONS.md`. Ab 0.1.0 gibt es Migrationen.

Neu:

- Releases mit Server, signierter Android-App, Desktop-Apps für Linux, Windows und macOS (mit eingebautem Java) und
  `install.sh`, das einen Server auf Debian 13 mit einem Befehl einrichtet und aktualisiert.
- `balance.json` enthält nur noch eigene Änderungen. Neue Standardwerte kommen mit jedem Update von selbst an.
- Die Server-Adresse gibt man in der App ein. Eine App funktioniert mit jedem Server.
- Der Server antwortet nur seinem Reverse Proxy und liest die Besucher-IP sicher aus.
- Angriffsgrenze bis HQ 15, Offline-Schild nach 7 Tagen (fällt nach 60), Löschung inaktiver Konten nach 120 Tagen.
- Neue Schilde (1 h, 3 Tage, 7 Tage), seltene Schild-Drops, zwei 7-Tage-Schilde zum Jahresanfang.
- Allianz-Fortschritt durch Spenden: bis 10 Plätze und Boni für Sammeln, Produktion, Angriff und Verteidigung.
- Ehrenabzeichen für Allianz-Unterstützung und ein Shop.
- Serverregeln, die bei der Registrierung bestätigt werden.
- Admins können allen Spielern gleichzeitig etwas schenken (`/gift`); `/shield` entfällt.
- Neulingsschutz 7 Tage oder bis HQ 10, Allianzen starten mit 5 Plätzen. Einen Aufholbonus gibt es nicht mehr.
- Ausbau bis HQ 100 (geschätzt fünf Jahre oder mehr für normale Spieler), Forschung bis 50, Helden bis 100, Truppen T6 bis T8.
- Der HQ-Ausbau verlangt, dass kein festes Gebäude mehr als 5 Stufen zurückliegt.
- Zombies (bis Stufe 50) und Nester (bis Stufe 10) geben Vorratskisten statt direkter Rohstoffe. Verbündete teilen die
  Beute eines Nests nach Kampfkraft. Monster geben fast nur noch kleine Beschleuniger.
- Ressourcenfelder bis Stufe 10. Ab Stufe 5 braucht man selbst eine starke Produktion derselben Ressource.
- Allianz-Gebiete: neun Außenposten mit Bonus für die ganze Allianz. Zombies halten sie zuerst, danach kämpfen Allianzen
  täglich zwischen 18 und 21 Uhr darum. Sonntags um 12 Uhr greifen Horden an, die mit jeder Abwehr stärker werden.
- Mehr Umzugsgutscheine: für HQ 10, HQ 15 und die erste Eroberung eines Außenpostens sowie einmal pro Woche im Shop.
- Meilensteine alle 10 HQ-Stufen mit neuen Skins und Profilrahmen. Schwache Zombies sterben nicht mehr aus, und
  nachts wandern Zombies und Felder. So bleibt auch auf kleinen Servern immer etwas in Reichweite.
