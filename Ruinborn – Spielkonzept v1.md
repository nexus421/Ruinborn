# Ruinborn – Spielkonzept v1

Sep 25, 2026 · @Marvin

## 1. Überblick und Leitprinzipien

Ruinborn (Arbeitstitel) ist ein Aufbau- und Strategiespiel für Android nach dem Vorbild eines bekannten Mobile-Strategiespiels mit Zombie-Setting. Es läuft auf einem eigenen Server für bis zu 50 Freunde. Jeder Fortschritt ist ausschließlich erspielbar, Geld kauft höchstens Aussehen.

**Leitprinzipien**

1. KISS: Jede Mechanik lässt sich in einem Satz erklären. Jede Zahl steht in der Balance-Datei `balance.json`.
2. Der Server ist die einzige Wahrheit. Der Client zeigt an und sendet Befehle.
3. Kämpfe sind nachvollziehbar. Zufall gibt es beim Erscheinen von Kartenobjekten, bei Item-Drops und als kleines Kampfglück von höchstens ±5 % je Seite (Abschnitt 7).
4. Gelegenheitsspieler werden nicht bestraft: zwei, ab HQ 10 drei kostenlose Bauwarteschlangen, Schutz vor Dauerangriffen. Eine Aufholhilfe gibt es nicht: Wer Zeit investiert, darf stärker sein.
5. Alle Zahlen in diesem Dokument sind Startwerte. Die Feinjustierung erfolgt per Simulation (Abschnitt 17) nur in `balance.json`, ohne Codeänderung.

**Fairness-Charta (verbindlich)**

- Alles, was Kampfkraft, Ressourcen, Zeit oder Fortschritt beeinflusst, ist nur durch Spielen erhältlich.
- Es gibt keine Premium-Währung, kein VIP-System, keine Lootboxen und kein Gacha.
- Niemals kaufbar: Warteschlangen, Beschleuniger, Ressourcen, Helden, Heldenerfahrung, Schilde, Umzüge, Truppen.
- Kaufbar wäre, falls das Spiel je öffentlich wird, ausschließlich Kosmetik ohne Spielwerte. In v1 gibt es keine Bezahlfunktion, Kosmetik wird über Erfolge freigeschaltet.
- Admins können einzelnen Spielern keine Items, Ressourcen oder Schilde geben. Einzige Ausnahmen: ein Geschenk an alle Spieler gleichzeitig (`/gift`, Abschnitt 11) und der Entwicklungsmodus `devMode`, der auf dem Produktivserver aus ist.

**Umfang v1**

| Bereich | Inhalt |
| --- | --- |
| Basis | 13 Gebäudetypen, 10 feste Plätze plus 10 Ressourcenplätze, 2 Bauwarteschlangen, ab HQ 10 eine dritte |
| Wirtschaft | Nahrung, Holz, Stahl; Lagerhaus mit Plünderschutz |
| Forschung | 15 Technologien mit je 50 Stufen |
| Militär | 3 Truppentypen mit je 8 Stufen, Lazarett, 7 Helden |
| Weltkarte | 100 × 100 Felder, 3 Zonen, Zombies, Zombie-Nester, Ressourcenfelder, 9 Außenposten, 11 besondere Orte, dreimal pro Woche ein Boss |
| PvP | Angriff, Aufklärung, Plündern, Schilde |
| Allianzen | Ränge, Hilfe, Verstärkung, Sammelangriffe, Gebiete, Allianzchat, Allianzgeschenke |
| Motivation | Tagesaufgaben, Erfolge als Tutorial, Ranglisten, Kosmetik, Minispiel „Zombie-Säuberung“ |
| Betrieb | Einladungscodes, Verwaltung in der App für Admins, tägliche Backups, Update-Hinweis in der App |

**Bewusst nicht in v1:** Saisons und Events außer dem Boss, Privatnachrichten, Push-Benachrichtigungen vom Server (geplant für v1.1, die Meldung bei Heimkehr rechnet das Handy selbst aus), Sound, iOS, Echtgeldzahlungen, andere Sprachen als Deutsch (Englisch geplant, wenn das Spiel auf 1.0 zugeht), Ausdauer- oder Energiesystem.

## 2. Setting, Spielschleife und Grundregeln

Zwanzig Jahre nach dem Ausbruch einer Seuche sind die Städte Ruinen voller Zombies. Jeder Spieler führt einen Außenposten von Überlebenden und baut ihn zur Festung aus.

**Spielschleife**

1. Produktionsgebäude erzeugen Ressourcen, auch während der Spieler offline ist.
2. Ressourcen fließen in Gebäude, Forschung und Truppen.
3. Truppen unter einem Helden besiegen Zombies und sammeln auf Ressourcenfeldern. Das bringt Ressourcen, Heldenerfahrung und Items.
4. Stärkere Spieler bekämpfen höhere Zombies, greifen mit der Allianz Zombie-Nester und den Boss an und kämpfen gegen andere Spieler.
5. Tagesaufgaben und Erfolge geben Ziele und belohnen mit Beschleunigern, Ressourcen und Schilden.

**Startzustand eines neuen Spielers**

| Bereich | Wert |
| --- | --- |
| Gebäude | Hauptquartier 1, Mauer 1, Lagerhaus 1, Kaserne 1, Lazarett 1, Sammelpunkt 1; Farm 1 auf R1, Sägewerk 1 auf R2, Stahlwerk 1 auf R3 |
| Ressourcen | 2.000 Nahrung, 2.000 Holz, 1.000 Stahl |
| Truppen | 200 Infanterie T1 |
| Helden | Athene, Stufe 1 |
| Items | 5 × Beschleuniger 5 min, 2 × Umzugsgutschein |
| Schutz | Neulingsschutz 7 Tage (Regeln in Abschnitt 8) |
| Position | zufälliges freies Feld in Zone 1, euklidischer Abstand zur nächsten Basis mindestens 3 Felder; gibt es kein solches Feld mehr, genügt ein beliebiges freies Feld in Zone 1 |

**Globale Rechenregeln**

- Zeit: Server-Uhr, UTC, Millisekunden seit Epoch. Anzeige und Tagesgrenzen in der Zeitzone `Europe/Berlin` (konfigurierbar).
- Spielgeschwindigkeit `gameSpeed` (Standard 1,0, zum Testen z. B. 20): Alle Dauern werden durch `gameSpeed` geteilt, Produktions- und Sammelraten damit multipliziert. Ausgenommen sind Schutz- und Schilddauern, Tagesreset, die Stunde des Bosses und Wartungsjobs.
- Boni gleicher Art werden addiert, nie multipliziert. Beispiel: Forschung +20 % und Held +10 % ergeben +30 %.
- Rundung: Kosten, Mengen, Beute und Kapazitäten werden abgerundet. Dauern werden auf ganze Sekunden aufgerundet, mindestens 1 s.
- L ist immer die Zielstufe. Stufe 1 bauen heißt Neubau.

Stufenwerte (Kosten, Dauer, Produktion, Kapazität) folgen immer derselben Form, mit Basiswert X₀ und Wachstum w:

```latex
X(L) = X_0 \cdot w^{L-1}
```

Jede Dauer wird mit der Summe aller passenden Tempo-Boni B und der Spielgeschwindigkeit g berechnet:

```latex
T = \left\lceil \frac{T_0}{(1 + B_{Tempo}) \cdot g} \right\rceil
```

Jeder andere Wert (Produktion, Kapazität, Traglast, Marschgröße, Angriff, Verteidigung) wird so erhöht. Kampfwerte (Angriff, Verteidigung, LP) werden dabei nicht abgerundet:

```latex
W = \left\lfloor W_0 \cdot (1 + B_{Wert}) \right\rfloor
```

## 3. Wirtschaft: Ressourcen und Gebäude

Es gibt genau drei Ressourcen: Nahrung (N), Holz (H) und Stahl (S), alle ab Spielstart. Weitere Währungen gibt es nicht.

**Produktion und Lager**

- Farm, Sägewerk und Stahlwerk produzieren kontinuierlich pro Stunde. Boni: Forschung (Abschnitt 4) und Allianz-Fortschritt (Abschnitt 9).
- Das Lagerhaus bestimmt die Kapazität K je Ressource. Die Produktion einer Ressource stoppt, sobald ihr Bestand K erreicht.
- Beute, Belohnungen und Ressourcenkisten dürfen K überschreiten.
- 25 % von K sind je Ressource vor Plünderung geschützt.

Der Server speichert je Ressource nur Bestand B₀ und Zeitpunkt t₀. Der aktuelle Bestand wird bei jedem Zugriff berechnet (Rate r pro Stunde, Δt in Stunden):

```latex
B(t) = \begin{cases} B_0 & \text{falls } B_0 \ge K \\ \min\left(K,\ B_0 + \lfloor r \cdot \Delta t \rfloor\right) & \text{sonst} \end{cases}
```

Vor jeder Änderung von Bestand, Rate oder Kapazität wird materialisiert: B₀ = B(jetzt), t₀ = jetzt. Bruchteile unter einer Einheit verfallen dabei.

**Bauplätze**

- 10 feste Plätze mit je genau einem Gebäudetyp: `HQ`, `MAUER`, `LAGER`, `KASERNE`, `FABRIK`, `SCHIESSSTAND`, `LAZARETT`, `LABOR`, `SAMMELPUNKT`, `ALLIANZ`.
- 10 Ressourcenplätze `R1` bis `R10`, frei mit Farm, Sägewerk oder Stahlwerk belegbar.
- Freischaltung der Ressourcenplätze: R1 bis R4 ab HQ 1, R5 ab HQ 3, R6 ab HQ 5, R7 ab HQ 7, R8 ab HQ 9, R9 ab HQ 11, R10 ab HQ 13.
- Ein Ressourcengebäude kann abgerissen werden, um den Typ zu wechseln. Abriss ist sofort, ohne Erstattung und nur ohne laufenden Timer auf dem Platz.

**Gebäude**

Für alle Gebäude gilt: Kostenwachstum 1,40, Zeitwachstum 1,30 bis Stufe 20, danach die späten Kurven, Maximalstufe 100. Kein Gebäude außer dem HQ darf eine höhere Stufe als das HQ haben. HQ-Stufe L erfordert Mauer mindestens L−1 und jedes andere feste, beim aktuellen HQ freigeschaltete Gebäude mindestens L−5. Ressourcengebäude zählen dafür nicht. Der Client nennt das fehlende Gebäude und die nötige Stufe.

**Späte Kurven**

Exponentielles Wachstum würde irgendwann alles stilllegen. Ab einer Startstufe F wächst deshalb jeder Wert linear weiter: X(L) = X(F) × (1 + p × (L − F)). F ist 20 bei Gebäuden, 10 bei Forschung und 30 bei Helden.

| Wert | p je Stufe |
| --- | --- |
| Kosten von Gebäuden und Forschung, Lagerkapazität | 2,0 |
| Bau- und Forschungsdauer | 0,5 |
| Produktion, Lazarettplatz, nötige Heldenerfahrung | 0,16 |

- Prozentboni (Forschung außer Logistik, Helden, Mauer) zählen für jede Stufe über F nur noch zu einem Fünftel. Ackerbau 50 gibt also +90 %, Mauer 100 gibt +72 %.
- Marschgröße, Auftragsgröße, Allianzhilfen und Verstärkungsplätze wachsen ohnehin linear und bleiben unverändert.
- Der Preis jeder nächsten Stufe passt immer in ein Lagerhaus der aktuellen Stufe, auch ohne Boni.
- Ziel: Ein normaler Spieler (4 Logins am Tag) erreicht HQ 50 nach knapp 2 und HQ 100 nach rund 5 Jahren. Begrenzt wird er durch Rohstoffe, also durch Sammeln, Jagen und Plündern, nicht durch Wartezeit. Der HQ-Ausbau dauert mit Bautechnik 10 bei Stufe 50 rund 2,5 Tage und bei Stufe 100 rund 6,5 Tage.

| Gebäude | Platz | Freischaltung | Basiskosten N / H / S | Basisdauer | Effekt bei Stufe L |
| --- | --- | --- | --- | --- | --- |
| Hauptquartier | HQ | Start | 500 / 500 / 250 | 120 s | Obergrenze aller Gebäudestufen, schaltet Plätze und Helden frei |
| Mauer | MAUER | Start | 300 / 400 / 200 | 90 s | +2 % × L Verteidigung für alle Verteidiger der eigenen Basis |
| Lagerhaus | LAGER | Start | 200 / 300 / 100 | 60 s | Kapazität K = 5.000 × 1,32^(L−1) je Ressource, davon 25 % geschützt |
| Farm | R1–R10 | Start | 120 / 150 / 50 | 45 s | 100 × 1,25^(L−1) Nahrung pro Stunde |
| Sägewerk | R1–R10 | Start | 150 / 120 / 50 | 45 s | 100 × 1,25^(L−1) Holz pro Stunde |
| Stahlwerk | R1–R10 | Start | 150 / 150 / 30 | 60 s | 50 × 1,25^(L−1) Stahl pro Stunde |
| Kaserne | KASERNE | Start | 250 / 250 / 150 | 75 s | bildet Infanterie aus; bis 100 + 50 × (L−1) Einheiten pro Auftrag |
| Fahrzeugfabrik | FABRIK | HQ 2 | 250 / 250 / 150 | 75 s | bildet Fahrzeuge aus; Auftragsgröße wie Kaserne |
| Schießstand | SCHIESSSTAND | HQ 3 | 250 / 250 / 150 | 75 s | bildet Schützen aus; Auftragsgröße wie Kaserne |
| Lazarett | LAZARETT | Start | 200 / 200 / 100 | 60 s | Platz für 300 × 1,25^(L−1) verwundete Einheiten |
| Forschungslabor | LABOR | HQ 3 | 300 / 300 / 200 | 90 s | Forschungsstufe n erfordert Labor mindestens 2n−1 |
| Sammelpunkt | SAMMELPUNKT | Start | 200 / 250 / 100 | 60 s | Marschgröße 500 + 400 × (L−1) Einheiten |
| Allianzzentrum | ALLIANZ | HQ 4 | 300 / 300 / 150 | 60 s | bis 5 + ⌊L/2⌋ Allianzhilfen je Timer; Verstärkungsplatz 2.000 + 1.000 × (L−1) |

Ausbildungsgebäude schalten Truppenstufen frei: T1 ab Stufe 1, T2 ab 5, T3 ab 9, T4 ab 13, T5 ab 17, T6 ab 35, T7 ab 60, T8 ab 90. Ohne Allianzzentrum sind 3 Hilfen je Timer möglich und es kann keine Verstärkung empfangen werden.

Zur Einordnung: HQ 10 kostet 10.330 N, 10.330 H und 5.165 S bei 21 min 13 s Bauzeit. HQ 20 kostet 298.815 N, 298.815 H und 149.407 S bei 4 h 52 min 24 s. Eine Farm auf Stufe 20 liefert 6.938 Nahrung pro Stunde, ein Lagerhaus auf Stufe 20 fasst rund 977.000 je Ressource. HQ 100 kostet rund 48,1 Millionen N, 48,1 Millionen H und 24,1 Millionen S.

**Warteschlangen und Timer**

| Warteschlange | Anzahl | Hilfe möglich |
| --- | --- | --- |
| Bau (Neubau, Ausbau) | 2, ab HQ 10 eine dritte, für alle kostenlos | ja |
| Forschung | 1 | ja |
| Ausbildung | 1 je Ausbildungsgebäude | nein |
| Heilung | 1 | ja |

- Kosten werden beim Start abgezogen. Ein Gebäude bleibt während seines Ausbaus voll nutzbar, Produktionsgebäude produzieren bis zum Abschluss mit der alten Stufe.
- Dasselbe Gebäude kann nicht gleichzeitig in zwei Bauwarteschlangen stehen. Alle Voraussetzungen (HQ-Stufe, Mauer-Stufe, freigeschalteter Platz) werden beim Start geprüft.
- Abbrechen ist jederzeit möglich und erstattet 50 % der Kosten. Das verhindert, dass Ressourcen durch Starten und Abbrechen vor Plünderung versteckt werden.
- Beschleuniger und Allianzhilfen verkürzen die Restzeit (Abschnitte 9 und 10).

## 4. Forschung

Es gibt 15 Technologien mit je 50 Stufen, erforscht in einer einzigen Warteschlange. Es gibt keinen Technologiebaum: Die einzige Voraussetzung ist die Labor-Stufe.

- Kosten für Stufe n: 1.000 N, 1.000 H und 500 S, jeweils × 1,6^(n−1) bis Stufe 10, danach die späten Kurven (Abschnitt 3).
- Dauer für Stufe n: 300 s × 1,4^(n−1) bis Stufe 10, danach die späten Kurven.
- Voraussetzung für Stufe n: Forschungslabor mindestens 2n−1. Stufe 10 braucht also Labor 19, Stufe 50 Labor 99.
- Beispiel Stufe 10: 68.719 N, 68.719 H, 34.359 S bei 1 h 43 min 19 s.

| Nr. | Technologie | Effekt je Stufe | Effekt bei Stufe 10 |
| --- | --- | --- | --- |
| 1 | Ackerbau | +5 % Nahrungsproduktion | +50 % |
| 2 | Holzverarbeitung | +5 % Holzproduktion | +50 % |
| 3 | Metallurgie | +5 % Stahlproduktion | +50 % |
| 4 | Lagertechnik | +5 % Lagerkapazität (damit auch geschützte Menge) | +50 % |
| 5 | Bautechnik | +3 % Bautempo | +30 % |
| 6 | Forschungsmethodik | +3 % Forschungstempo | +30 % |
| 7 | Sammeltechnik | +5 % Sammeltempo, +3 % Traglast | +50 %, +30 % |
| 8 | Logistik | +6 % Marschtempo | +60 % |
| 9 | Drill | +2 % Angriff und Verteidigung der Infanterie | +20 % |
| 10 | Panzerung | +2 % Angriff und Verteidigung der Fahrzeuge | +20 % |
| 11 | Ballistik | +2 % Angriff und Verteidigung der Schützen | +20 % |
| 12 | Feldmedizin | Heilen 5 % billiger, +5 % Heiltempo, +5 % Lazarettkapazität | −50 %, +50 %, +50 % |
| 13 | Ausbildungsmethodik | +3 % Ausbildungstempo | +30 % |
| 14 | Marschordnung | +3 % Marschgröße | +30 % |
| 15 | Zombiekunde | +3 % Angriff aller Einheiten gegen Zombies und Nester | +30 % |

Über Stufe 10 bringt jede weitere Stufe ein Fünftel des Effekts je Stufe. Einzige Ausnahme ist Logistik: Sie zählt bis Stufe 50 voll und macht Märsche dann viermal so schnell (+300 %).

Forschungseffekte gelten für alle eigenen Einheiten, auch in Märschen, als Verstärkung und in Sammelangriffen.

## 5. Militär: Truppen, Lazarett und Helden

Es gibt drei Truppentypen in einem Konter-Dreieck, jeweils in acht Stufen T1 bis T8. Wer seinen Gegentyp trifft, macht 50 % mehr Schaden.

**Konter:** Infanterie schlägt Schützen, Schützen schlagen Fahrzeuge, Fahrzeuge schlagen Infanterie. Das gilt bei gleicher Anzahl auf jeder Stufe: Der Konter gewinnt schon mit höchstens 96 % der gegnerischen Einheiten (E-111). Zombies und Nester haben keinen Typ, gegen sie gibt es keinen Konterbonus.

**Grundwerte T1**

| Typ | Angriff | Verteidigung | Lebenspunkte | Traglast | Tempo (s pro Feld) | Kosten N / H / S | Ausbildung pro Einheit |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Infanterie | 10 | 12 | 100 | 12 | 6 | 30 / 20 / 5 | 10 s |
| Fahrzeuge | 12 | 10 | 110 | 8 | 3 | 20 / 30 / 10 | 12 s |
| Schützen | 14 | 8 | 80 | 10 | 5 | 25 / 25 / 5 | 11 s |

**Stufen-Multiplikatoren** (gelten für alle drei Typen; das Tempo bleibt gleich)

| Stufe | Angriff, Verteidigung, LP, Kosten | Traglast | Ausbildungszeit | Freischaltung (Stufe des Ausbildungsgebäudes) |
| --- | --- | --- | --- | --- |
| T1 | × 1 | × 1 | × 1 | 1 |
| T2 | × 1,6 | × 1,3 | × 1,4 | 5 |
| T3 | × 2,56 | × 1,69 | × 1,96 | 9 |
| T4 | × 4,096 | × 2,197 | × 2,744 | 13 |
| T5 | × 6,5536 | × 2,8561 | × 3,8416 | 17 |
| T6 | × 10,486 | × 3,713 | × 5,378 | 35 |
| T7 | × 16,777 | × 4,827 | × 7,530 | 60 |
| T8 | × 26,844 | × 6,275 | × 10,541 | 90 |

Höhere Stufen kosten pro Kampfkraft gleich viel Ressourcen. Ihr Vorteil: weniger Ausbildungszeit, weniger Lazarettplatz und weniger Marschplatz pro Kampfkraft sowie höhere Verteidigung.

**Kampfkraft** einer Einheit = Angriff + Verteidigung + LP ÷ 10, mit Grundwerten ohne Boni. Beispiel: Infanterie T1 hat 32 Kampfkraft. Dieselbe Formel gilt für Zombies: Eine Gruppe hat Anzahl × (Angriff + Verteidigung + LP ÷ 10). Die Kampfkraft steht überall, wo Truppen oder Zombies vorkommen.

Fahrzeuge tragen bewusst am wenigsten: Sie sind die schnellste Truppe mit den meisten Lebenspunkten. Wer sammeln oder plündern will, nimmt Infanterie. So hat jeder Typ eine Aufgabe.

**Ausbildung**

- Ein Auftrag umfasst einen Typ, eine Stufe und eine Anzahl bis zur Auftragsgröße des Gebäudes.
- Dauer = Anzahl × Ausbildungszeit pro Einheit, mit Tempo-Boni nach der globalen Formel.
- Fertige Einheiten stehen sofort zu Hause bereit. Truppen können nicht entlassen werden.

**Aufwerten** (E-129)

- Im Ausbildungsgebäude lassen sich Einheiten, die zu Hause sind, von jeder niedrigeren auf jede freigeschaltete höhere Stufe bringen. Der Auftrag nutzt dieselbe Warteschlange wie die Ausbildung und ist höchstens so groß wie dort.
- Kosten und Zeit sind genau der Unterschied zwischen beiden Stufen. Es ist also egal, ob jemand gleich die hohe Stufe ausbildet oder erst die niedrige und sie später aufwertet.
- Solange der Auftrag läuft, sind die Einheiten nicht zu Hause: Sie verteidigen nicht und marschieren nicht. Für die Macht und die Stärke des Bosses zählen sie weiter, mit ihrer alten Stufe.
- Beim Abbrechen kommen sie in ihrer alten Stufe zurück, dazu die Hälfte der Kosten. Beschleuniger wirken wie bei der Ausbildung.
- Aufgewertete Einheiten zählen für die Tagesaufgabe „Drill“, aber nicht noch einmal als ausgebildet.

**Lazarett**

- Verwundete Einheiten belegen Lazarettplatz, kämpfen nicht und können nicht getötet oder geplündert werden.
- Heilen kostet vor allem Zeit (E-125). Der Spieler wählt eine beliebige Teilmenge.
  - **Kosten:** 35 % der Ausbildungskosten. Feldmedizin senkt sie um 5 % je Stufe, über Stufe 10 um ein Fünftel davon: Auf Stufe 10 kostet Heilen die Hälfte davon, auf Stufe 50 ein Zehntel.
  - **Zeit:** 10 Sekunden je Einheit, egal welche Truppenstufe. Jede Stufe des Lazaretts über der ersten gibt 10 % Heiltempo, Feldmedizin 5 %, nach der globalen Formel. Ein ganz verlorener Marsch ist mit HQ 12 in rund 7 Stunden wieder gesund, mit HQ 60 in 12, mit HQ 100 in 15.
- Wie Kampfverluste auf Lazarett und Tod verteilt werden, regelt Abschnitt 7.

**Helden**

Helden führen Märsche. Jeder Marsch außer der Aufklärung braucht genau einen Helden, und ein Held kann nur in einem Marsch sein. Die Zahl gleichzeitiger Märsche ist damit die Zahl der freien Helden, maximal 7. Jeder neue Held ist also zugleich ein weiterer Marsch.

| Held | Freischaltung | Bonus je Heldenstufe |
| --- | --- | --- |
| Athene (`RHEA`) | Start | +1 % Angriff und Verteidigung der Infanterie |
| Herakles (`VIKTOR`) | HQ 4 | +1,5 % Angriff gegen Zombies und Nester |
| Demeter (`KAYA`) | HQ 15 | +2 % Sammeltempo, +1 % Traglast |
| Hephaistos (`BROCK`) | HQ 35 | +1 % Angriff und Verteidigung der Fahrzeuge |
| Artemis (`NOVA`) | HQ 50 | +1 % Angriff und Verteidigung der Schützen |
| Hermes (`HERMES`) | HQ 75 | +4 % Marschtempo, +1 % Traglast |
| Zeus (`ZEUS`) | HQ 100 | +1 % Angriff und Verteidigung aller Truppen, +1 % Marschgröße |

Die IDs in Klammern bleiben wie in Version 0.1, nur die Namen haben sich geändert. Wer einen Helden schon früher freigeschaltet hat, behält ihn.

- Heldenstufe 1 bis 100. Erfahrung für den Aufstieg von Stufe L auf L+1: 100 × 1,25^(L−1) bis Stufe 30, danach die späten Kurven (Abschnitt 3). Über Stufe 30 bringt jede Stufe ein Fünftel des Bonus. Überschüssige Erfahrung wird übertragen.
- Erfahrung gibt es aus Zombiekämpfen (Abschnitt 6), aus PvP-Kämpfen (2 × Summe über getötete gegnerische Einheiten × deren Stufe) und aus Heldenhandbüchern.
- Erfahrung erhalten nur die Helden der siegreichen Seite, auch der Verteidigungsheld. In Sammelangriffen erhält jeder beteiligte Held die volle Erfahrung.
- Der Heldenbonus gilt nur für die Einheiten seines Marsches, auch bei Tempo und Marschgröße.
- Verteidigungsheld: Von den Helden zu Hause verteidigt der, dessen Bonus den Truppen zu Hause am meisten hilft, bei Gleichstand der mit der höheren Stufe, danach gilt die Freischalt-Reihenfolge der Tabelle. Er gibt seinen Bonus allen eigenen Verteidigern. So verdrängt Herakles, der nur gegen Zombies hilft, niemanden, der wirklich verteidigen kann (E-107).
- Helden sterben nicht, werden nicht verwundet und nicht gefangen.
- Helden werden fest freigeschaltet, es gibt kein Ziehen oder Sammeln von Helden.

**Weitere Regeln**

- Truppen haben keinen Unterhalt und keine Obergrenze. Begrenzt sind nur Auftragsgröße, Marschgröße und Lazarettplatz.
- Der Erfolgszähler für ausgebildete Einheiten zählt bei Fertigstellung, der Zähler der Tagesaufgabe „Drill“ beim Auftragsstart, auch beim Aufwerten.
- Jeder Held der siegreichen Seite erhält die volle Erfahrung des Kampfes.
- Auf Heldenstufe 100 gibt es keine Erfahrung mehr. Heldenhandbücher lassen sich dann nicht benutzen (Fehler `VALIDATION`).
- Im Heldenfenster gibt man einem Helden je Sorte ein einzelnes Handbuch oder alle auf einmal. „Alle“ nimmt höchstens so viele, wie bis Stufe 100 fehlen.
- Ein Held in einem Marsch, auch in einem wartenden, gilt nicht als zu Hause.

## 6. Weltkarte

Die Welt ist ein Raster aus 100 × 100 Feldern mit drei Zonen um das Zentrum: Außen lebt das Land noch, dann kommt totes Land, in der Mitte liegt eine Ruinenstadt. Je näher am Zentrum, desto stärker die Zombies und desto ergiebiger die Ressourcen.

**Grundregeln**

- Koordinaten von (0,0) bis (99,99), Zentrum (50,50). Jedes Feld trägt höchstens ein Objekt.
- Distanz ist euklidisch: d = √((x₁ − x₂)² + (y₁ − y₂)²), als Kommazahl.
- Die ganze Karte ist für alle sichtbar, es gibt keinen Nebel.
- Zone nach Distanz r zum Zentrum: Zone 3 (Kern) r ≤ 15, Zone 2 (Mitte) 15 < r ≤ 32, Zone 1 (Außen) r > 32.

**Was wo stehen darf** (E-131, E-133)

Straßen, Gebäude und besondere Orte sind mehr als Zierde: Was wie eine Straße aussieht, ist auch für den Server eine. Bild und Regeln kommen aus derselben Quelle, der Kachelplan (`shared/world/tiles.txt`) entsteht zusammen mit den Bildern.

| Feld | Basis | Zombies, Nester | Ressourcenfelder | Boss |
| --- | --- | --- | --- | --- |
| offenes Land, Wald, Parks und Parkplätze der Stadt | ja | ja | ja | ja, mit 3 × 3 offenen Feldern |
| Ruine in der Stadt oder hinter etwas Hohem versteckt | ja, die Ruine verschwindet, solange die Basis dort steht | nein | nein | nein |
| Straße, Platz, Landebahn, Schienen | nein | ja, wenn man sie dort gut sieht | nein | nein |
| besonderer Ort, Hof eines Außenpostens (3 × 3) | nein | nein | nein | nein |

- Zombies, Nester, Felder und der Boss halten in alle acht Richtungen mindestens ein Feld Abstand zu allem anderen. So steht alles frei, und Antippen ist eindeutig. Basen brauchen nur ihr eigenes Feld, Allianzen stehen gern dicht beieinander.
- Ein Umzug auf ein gesperrtes Feld wird mit dem Grund abgelehnt: „Auf einer Straße kann keine Basis stehen.“ oder „Hier steht das Flugzeugwrack.“ Die App weiß das vorher und sperrt den Knopf.
- Der Server sperrt zusätzlich die 3 × 3 Felder um jeden Außenposten, den er wirklich hat. Wer eigene Orte oder eine andere Kartengröße einstellt, kann also weiterspielen, nur der gemalte Hof bleibt, wo er ist.

**Kartenobjekte**

| Objekt | Zone 1 | Zone 2 | Zone 3 |
| --- | --- | --- | --- |
| Zombiegruppe (Stufe, Zielanzahl) | 1–7, 300 | 6–18, 200 | 13–30, 54 |
| Zombie-Nest (Stufe, Zielanzahl) | keine | 1–3, 3 | 3–10, 8 |
| Ressourcenfeld (Stufe, Zielanzahl) | 1–2, 150 | 2–3, 100 | 3–10, 30 |
| Außenposten (Stufe, fest) | 1, 4 Stück | 2, 4 Stück | 3, 1 Stück |
| Spielerbasis | Neuspawn nur hier | per Umzug ab HQ 8 | per Umzug ab HQ 14 |

- Zombiegruppen und Ressourcenfelder füllt der Server alle 5 Minuten auf. Neue Nester kommen nur alle 4 Stunden, um 0, 4, 8, 12, 16 und 20 Uhr (Zeitzone des Servers): Sie sind knapp, und Allianzen können sich darauf vorbereiten und darum streiten (E-108).
- Ein neues Objekt bekommt die Stufe, die in seiner Zone gerade am seltensten ist (bei Gleichstand Zufall). So bleiben immer auch schwache Zombies für Neue übrig. Der Typ eines Ressourcenfelds (Nahrung, Holz, Stahl) wird gleichverteilt gezogen.
- Spawn-Job alle 5 Minuten Echtzeit: Je Zone und Objektart wird bis zur Zielanzahl aufgefüllt, auf zufälligen passenden Feldern der Zone. Der Server geht dafür alle Felder der Zone in zufälliger Reihenfolge durch, von innen nach außen und erst Ressourcenfelder, dann Nester, dann Zombies. So wird jede Zone voll, solange es Platz gibt. Fehlt eine Stufe, wird sie auch in einer vollen Zone nachgeliefert.
- Beim Tagesreset ziehen 20 % der Zombies, Nester und Felder an eine andere freie Stelle ihrer Zone (`spawn.nightlyMoveShare`). Dazu zieht alles um, was inzwischen falsch steht, etwa neben einer neuen Basis. Ziele laufender Märsche und besammelte Felder bleiben stehen. Ohne diese Wanderung stünde nach etwa zwei Monaten alles außer Reichweite, wenn nur wenige Spieler auf dem Server sind.
- Objekte verschwinden, wenn sie besiegt oder leer gesammelt sind. Ein Kampf, den der Angreifer verliert, lässt Zombies und Nester vollständig geheilt zurück. Nur beim Boss bleibt der Schaden.
- Reste verschwinden von selbst: Ein Ressourcenfeld mit weniger als 30 % seines ursprünglichen Vorrats entfernt der Spawn-Job, wenn dort niemand sammelt und kein Marsch dorthin unterwegs ist. Im selben Lauf kommt ein neues Feld (`spawn.remnantShare`).
- Ein Spieler darf Zombiegruppen bis zur Stufe (höchste eigene besiegte Stufe + 1) angreifen. Zu Beginn ist das Stufe 1.

**Zombiegruppe Stufe Z** (1 bis 30)

- Anzahl Zombies: ⌊60 × 1,25^(Z−1)⌋.
- Werte je Zombie: Angriff 9 × 1,12^(Z−1), Verteidigung 8 × 1,12^(Z−1), LP 90 × 1,12^(Z−1).
- Ab Stufe 20 wachsen die Werte je Stufe um einen festen Faktor: Anzahl und Werte je Zombie × 1,198, Belohnung × 1,342, Erfahrung × 1,192. Jede Stufe braucht damit etwa 50 % mehr Truppen als die davor.
- Belohnung bei Sieg: Vorratskisten (Abschnitt 10) im Wert von je 320 × 1,30^(Z−1) Nahrung und Holz, Stahl 40 % davon, auf 10 abgerundet, dazu Heldenerfahrung 50 × 1,25^(Z−1). Direkt gutgeschriebene Rohstoffe gibt es nicht. Die Traglast begrenzt die Kisten nicht.
- Glücksfund: Mit 5 % Chance ist der Wert der Kisten fünfmal so hoch. Der Bericht nennt ihn.
- Beschleuniger je Sieg: 1 min (50 %), 5 min (10 %), 60 min (0,5 %), jeder einzeln gewürfelt und unabhängig von der Stufe. Beschleuniger sollen das Warten nie ersetzen.
- Umzugsgutschein: Ab HQ 20 mit 0,5 % Chance je Sieg.
- Erster Sieg: Wer eine Stufe zum ersten Mal besiegt, bekommt zusätzlich einen Beschleuniger und ein Heldenhandbuch: 15 min und klein für Stufe 1 bis 9, 60 min und klein für 10 bis 19, 3 h und groß für 20 bis 26, 8 h und groß für 27 bis 30. Früher besiegte Stufen zählen nicht nachträglich.
- Einschätzung: Vor einem Angriff auf Zombies zeigt der Client die Kampfkraft beider Seiten, die Spanne der eigenen Verluste und eine grobe Einschätzung in fünf Stufen (aussichtslos, im Nachteil, knapp, im Vorteil, überlegen). „Überlegen“ heißt: höchstens 5 % der Armee müssen ins Lazarett. Er rechnet dafür mit denselben Formeln und dem ganzen Bereich des Kampfglücks. Das gilt auch für den direkten Angriff auf einen Außenposten der Zombies. Gegen Spieler gibt es bewusst keine Vorhersage, dort zählt der Aufklärungsbericht.
- Lazarett: Vor jedem Angriff vergleicht der Client die möglichen Verluste mit den freien Plätzen im Lazarett, immer mit dem schlechtesten Fall. Reicht der Platz nicht, warnt er mit der Zahl der freien Plätze und der Einheiten, die sterben könnten. Ohne Vorhersage (Angriff auf Spieler, Beitritt zu einem Sammelangriff) zählt der ganze Marsch. Losschicken geht trotzdem.
- Beispiel: Stufe 1 hat 60 Zombies, Stufe 20 hat 4.163 Zombies mit je Angriff 77, Verteidigung 69 und LP 775.

**Zombie-Nest Stufe N** (1 bis 10)

- Nur per Sammelangriff einer Allianz angreifbar (Abschnitt 9).
- Anzahl Zombies: 3.000 × 2^(N−1). Werte je Zombie: Angriff 20 × 1,4^(N−1), Verteidigung 18 × 1,4^(N−1), LP 200 × 1,4^(N−1).
- Ab Stufe 5 wachsen die Werte linear je Stufe: Anzahl und Werte je Zombie um 60 %, Belohnung um 100 %, Erfahrung um 60 % des Werts von Stufe 5.
- Beute: ein gemeinsamer Topf aus Vorratskisten. Ein voller Anteil ist je 20.000 × 2^(N−1) Nahrung und Holz und 8.000 × 2^(N−1) Stahl wert. Ihn bekommt, wer die meiste Kampfkraft geschickt hat, alle anderen im Verhältnis dazu. Zusammen gibt es höchstens 3 volle Anteile, darüber wird gekürzt. Ein Helfer mit einem Soldaten bekommt also fast nichts und bringt dem Anführer auch nichts.
- Jeder Teilnehmer erhält zusätzlich 5 × N Beschleuniger à 1 min, mit 50 % Chance einen à 5 min, mit 1 % einen à 60 min und Heldenerfahrung 1.000 × 2^(N−1).
- Zusätzlich erhält jedes Mitglied der siegreichen Allianz ein Allianzgeschenk (Abschnitt 9).

**Ressourcenfeld Stufe F** (1 bis 10)

- Vorrat: 30.000 × 2^(F−1) bei Nahrung und Holz, die Hälfte bei Stahl.
- Sammelrate pro Marsch: 4.000 + 1.000 × (F−1) pro Stunde bei Nahrung und Holz, die Hälfte bei Stahl. Ab Stufe 4 wächst die Rate je Stufe um 200 % der Rate von Stufe 4. Die Rate hängt nicht von der Truppenzahl ab.
- Größere Felder brauchen bessere Maschinen: Für ein Feld ab Stufe 5 muss das eigene höchste Produktionsgebäude derselben Ressource (Farm, Sägewerk, Stahlwerk) eine Mindeststufe haben: 30 für Stufe 5, dann je Feldstufe 10 mehr bis 80 für Stufe 10. Geprüft beim Start und bei der Ankunft; fehlt die Stufe bei der Ankunft, kehrt der Marsch um.
- Ein Feld wird immer nur von einem Marsch gleichzeitig besammelt. Kommt ein zweiter an, wird um das Feld gekämpft (Abschnitt 7).

**Boss**

- An drei zufälligen Tagen jeder Woche (Montag bis Sonntag) erscheint ein Boss, zu einer zufälligen Uhrzeit zwischen 15:00 und 20:00, für eine Stunde (Zeitzone des Servers, Echtzeit).
- Der Tagesreset entscheidet, ob heute ein Boss kommt. Ab dann sehen alle Uhrzeit und Ort auf dem Hauptbildschirm und auf der Karte. Vorher ist beides nirgends zu erfahren, auch nicht die Wochentage.
- Ort ist ein freies Feld in Zone 2 mit 3 × 3 offenen Feldern. Auf dem angekündigten Platz erscheint bis dahin nichts Neues. Zieht dort doch jemand hin, nimmt der Boss das nächste passende Feld.
- **Stärke:** Er ist ein Spiegelbild des stärksten Marsches auf dem Server: die besten Truppen, die ein Spieler besitzt, so viele wie in einen Marsch passen, mit Forschung und dem besten Helden dafür. Truppen zu Hause, unterwegs und im Lazarett zählen. Seine Anzahl liegt zufällig zwischen 90 % und 110 % dieses Marsches. Es zählen nur Spieler, die in den letzten 7 Tagen aktiv waren. Gibt es keinen mit Truppen, fällt der Boss aus. Die Stärke steht fest, sobald er erscheint.
- **Kampf:** Angreifen darf, wer in einer Allianz ist (E-128), einzeln oder im Sammelangriff, so oft und mit so vielen Märschen er will. Gekämpft wird in der Reihenfolge der Ankunft. Der Boss heilt nicht, der nächste Marsch trifft auf das, was übrig ist. Ein Angriff beendet keinen Schutz. Er fällt, sobald er keine Einheiten mehr hat, auch wenn der letzte Angreifer mit ihm fällt.
- Alle sehen, wie viel vom Boss übrig ist und wie lange er noch bleibt. Das Fenster des Bosses sagt, wie stark der beste eigene Marsch ihn schwächt und mit welchem Helden, der Marsch-Dialog sagt es für den gewählten Marsch. Beides folgt dem Boss, auch wenn inzwischen andere angreifen. Ist das Ziel eines Marsches weg, sagt der Marsch-Dialog das und schickt nichts mehr los.
- Ein Marsch oder Sammelangriff, der zu spät ankäme, lässt sich nicht starten. Ist der Boss bei der Ankunft weg, kehrt der Marsch ohne Verluste um.
- **Beute für Schaden**, sofort nach jedem Kampf, auch wenn der Boss überlebt. Der Anteil ist die Zahl der besiegten Einheiten geteilt durch seine Anzahl am Anfang. Zusammen gibt es Vorratskisten und Heldenerfahrung wie von 10 Zombiegruppen der höchsten Stufe, die ein aktiver Spieler besiegt hat, dazu Beschleuniger für zusammen 10 Stunden in möglichst großen Stücken (60, 15, 5 und 1 min).
- **Siegbonus** nur für den Marsch oder Sammelangriff mit dem letzten Schlag, egal wer vorher den Schaden gemacht hat: Beschleuniger 8 h, Umzugsgutschein, 3 × Heldenhandbuch groß und die **Boss-Trophäe**: Ein Schädel steht für alle sichtbar neben der Basis und gibt +10 % Bau- und Sammeltempo, bis der nächste Boss besiegt ist. Bleibt ein Boss unbesiegt, behalten die Besitzer sie.
- Schilde gibt es vom Boss nicht. Bei drei Bossen pro Woche wäre der Sieger sonst fast immer geschützt.
- War der Server zur Zeit des Bosses aus und ist innerhalb einer Stunde zurück, erscheint der Boss dann und bleibt eine volle Stunde. Sonst fällt er aus.

**Außenposten und Gebiete**

Neun feste Außenposten geben einer Allianz ein eigenes Gebiet. Regeln zum Einnehmen und Halten stehen in Abschnitt 9.

| Nr. | Name | Ort | Stufe | Bonus für alle Mitglieder |
| --- | --- | --- | --- | --- |
| 1 | Großfarm | (20, 20) | 1 | +5 % Nahrungsproduktion |
| 2 | Holzhafen | (80, 20) | 1 | +5 % Holzproduktion |
| 3 | Stahlhütte | (80, 80) | 1 | +5 % Stahlproduktion |
| 4 | Feldlazarett | (20, 80) | 1 | +10 % Heiltempo |
| 5 | Bauhof | (50, 26) | 2 | +5 % Bautempo |
| 6 | Universität | (74, 50) | 2 | +5 % Forschungstempo |
| 7 | Kaserne | (50, 74) | 2 | +10 % Ausbildungstempo |
| 8 | Flugplatz | (26, 50) | 2 | +10 % Marschtempo |
| 9 | Regierungsviertel | (50, 50) | 3 | +5 % Produktion aller Ressourcen |

| Stufe | Gebiet | Sammeltempo im Gebiet | Verteidigung der Besatzung | Grundbedrohung | Höchste Bedrohung |
| --- | --- | --- | --- | --- | --- |
| 1 | 9 Felder rundherum | +10 % | +15 % | 1 | 3 |
| 2 | 8 Felder rundherum | +15 % | +15 % | 3 | 5 |
| 3 | 10 Felder rundherum | +20 % | +15 % | 5 | 8 |

- Jeder Außenposten hat einen Hof von 3 × 3 Feldern mit Zufahrt, auf dem sonst nichts stehen kann. Tippen auf irgendeines davon meint den Außenposten. Er steht immer an seinem Ort: Steht dort beim Anlegen schon eine Basis, zieht sie kostenlos auf das nächste passende Feld. Er wandert nachts nicht.
- Solange Zombies ihn halten, ist er eine Ruine. Nimmt ihn eine Allianz ein, ist derselbe Ort wieder in Betrieb, mit Autos auf dem Parkplatz und einer Fahne: blau für die eigene Allianz, rot für andere (E-134).
- Gebiet hat nur, wer den Außenposten hält. Mitglieder der Allianz sammeln auf Feldern darin schneller. Andere können dort weiter sammeln, kämpfen und wohnen bleiben, aber nicht hineinziehen.
- Zu Beginn, nach einer verlorenen Horde und nach dem Aufgeben halten Zombies den Außenposten. Sie sind so stark wie ein Nest der Bedrohungsstufe.
- Kein Bonus wirkt auf Angriff oder Verteidigung einzelner Spieler: Gebiete machen reicher und schneller, nicht unbesiegbar.

**Besondere Orte** (E-135)

Elf Orte erzählen, was hier geschah. Sie haben keine Wirkung, niemand kann sie besetzen, und keine Basis kann dort stehen. Sie helfen, einander zu sagen, wo etwas ist („beim Riesenrad“). Von Nahem steht ihr Name dabei, ein Tippen zeigt in wenigen Sätzen ihre Geschichte, mal düster, mal verrückt.

| Ort | Mitte | Ort | Mitte |
| --- | --- | --- | --- |
| Flugzeugwrack | (13, 62) | Windpark | (68, 88) |
| Rummelplatz | (88, 42) | Militärsperre | (48, 88) |
| Gestrandetes Schiff | (39, 13) | Tagebaubagger | (9, 80) |
| Entgleister Zug | (66, 10) | Radioteleskop | (91, 78) |
| Eingestürzte Brücke | (28, 32) | Campingplatz am See | (34, 92) |
| Verlassenes Dorf | (12, 9) | | |

**Umzug**

- Mit dem Item Umzugsgutschein zieht die Basis sofort auf ein frei gewähltes, leeres Feld, auf dem eine Basis stehen darf („Was wo stehen darf“).
- Erlaubte Zonen: Zone 1 immer, Zone 2 ab HQ 8, Zone 3 ab HQ 14.
- Ein Umzug ist nur möglich, wenn kein eigener Marsch unterwegs ist und kein fremder Marsch auf dem Weg zur Basis ist. Eine Besatzung in einem Außenposten darf dort bleiben. Stationierte Verstärkungen kehren dabei zu ihren Besitzern zurück.
- In das Gebiet einer anderen Allianz kann man nicht ziehen.
- Wer einen Spieler angreift, auch im Sammelangriff, kann 5 Minuten lang nicht umziehen. So kann niemand zuschlagen und sofort verschwinden. Aufklärung löst die Sperre nicht aus.
- Gutscheine: 2 zum Start, 2 beim ersten Tagesreset jedes Jahres, dazu aus Geschenken (HQ 10 und 15), Erfolgen, selten von Zombies und aus dem Shop. Der Knopf „Hierher umziehen“ ist immer zu sehen und nennt den Grund, wenn es gerade nicht geht.

## 7. Märsche und Kampfsystem

Jede Aktion auf der Karte ist ein Marsch mit fester Laufzeit. Kämpfe berechnet der Server bei Ankunft sofort, rundenbasiert und mit einem kleinen Kampfglück.

**Marscharten**

| Art | Ziel | Zusammensetzung | Ablauf |
| --- | --- | --- | --- |
| Angriff | Zombiegruppe, Boss, Außenposten der Zombies, fremde Spielerbasis, fremder Sammelmarsch auf einem Feld | 1 Held + Truppen | Kampf, danach Rückweg; nach einem Sieg an einem Außenposten bleibt der Marsch als Besatzung, nach einem Sieg über einen Sammelmarsch sammelt er weiter |
| Sammeln | Ressourcenfeld, auch wenn dort ein fremder Marsch sammelt | 1 Held + Truppen | kämpft wenn nötig um das Feld, sammelt bis Traglast voll oder Feld leer, danach Rückweg |
| Aufklärung | fremde Spielerbasis | kein Held, keine Truppen; kostet 500 Nahrung; doppelt so schnell wie Fahrzeuge | Bericht, danach Rückweg |
| Verstärkung | Basis eines Allianzmitglieds | 1 Held + Truppen | bleibt stationiert bis zum Rückruf |
| Sammelangriff | Zombie-Nest, Boss, Außenposten oder fremde Spielerbasis | 1 Held + Truppen je Teilnehmer | siehe Abschnitt 9 |
| Besatzung | Außenposten der eigenen Allianz | 1 Held + Truppen | bleibt stationiert bis zum Rückruf, siehe Abschnitt 9 |

- Ein Marsch enthält mindestens 1 und höchstens Marschgröße viele Einheiten. Beim Start werden sie vom Bestand zu Hause abgezogen, der Held ist belegt.
- Mitglieder der eigenen Allianz können weder angegriffen noch aufgeklärt werden.
- Aufklärungen zählen nicht gegen das Marschlimit. Pro Spieler läuft höchstens eine Aufklärung gleichzeitig. Logistik und g gelten auch für sie.
- Ein laufender Marsch reserviert sein Ziel nicht.
- Tempo ohne und mit voller Logistik: Infanterie 6 und 1,5 s pro Feld, Schützen 5 und 1,25 s, Fahrzeuge 3 und 0,75 s. Aufklärung ist immer doppelt so schnell wie Fahrzeuge, gemessen am Grundwert, also 1,5 und 0,375 s (E-164). Für die Reaktionszeit des Verteidigers zählt das Tempo der langsamsten Einheit.
- Laufzeit mit Distanz d, Tempo s der langsamsten Einheit (größter Wert in s pro Feld), Marschtempo-Boni B und Spielgeschwindigkeit g. Für den Rückweg wird d · s vorher halbiert (`marches.returnTime`, E-163):

```latex
T = \left\lceil \frac{d \cdot s}{(1 + B_{Marsch}) \cdot g} \right\rceil
```

- Bei Ankunft prüft der Server das Ziel: Objekt noch vorhanden, Basis noch am Ort, kein Schild, Ziel nicht (mehr) in der eigenen Allianz. Ein Sammelmarsch, der auf ein besetztes Feld trifft, kämpft darum oder kehrt um (siehe „Sammeln“).
- Ist das Ziel ungültig, gibt es den Bericht „Ziel nicht verfügbar“ und der Marsch kehrt um.
- Wer zuerst ankommt, handelt zuerst. Gleichzeitige Ankünfte werden in Reihenfolge der Marsch-ID verarbeitet.

**Zustände eines Marschs**

| Zustand | Bedeutung | Übergang |
| --- | --- | --- |
| UNTERWEGS | läuft zum Ziel | bei Ankunft: Kampf und RÜCKWEG, oder SAMMELT, STATIONIERT, WARTET |
| SAMMELT | sammelt auf einem Feld | bei Ende oder Rückruf: RÜCKWEG |
| STATIONIERT | Verstärkung in fremder Basis | bei Rückruf: RÜCKWEG |
| WARTET | Sammelangriff-Teilnehmer an der Basis des Starters | beim Start des Sammelangriffs: UNTERWEGS |
| RÜCKWEG | läuft heim | bei Ankunft: Truppen und Ladung nach Hause, Held frei, Marsch gelöscht |

**Rückruf:** Aus UNTERWEGS kehrt der Marsch sofort um und braucht zurück halb so lange, wie er schon gelaufen ist, mindestens 1 s. Aus SAMMELT, STATIONIERT und WARTET startet der Rückweg sofort vom aktuellen Ort. Im RÜCKWEG und nach dem Start eines Sammelangriffs ist kein Rückruf möglich.

**Notfall-Rückruf** (ab HQ 10, alle 4 h): Alle eigenen Angriffs- und Sammelmärsche sind innerhalb von 3 Sekunden zu Hause, egal ob UNTERWEGS, SAMMELT oder RÜCKWEG. Beute und bis dahin Gesammeltes kommen mit. Besatzungen, Verstärkungen, alles, was zu einem Sammelangriff gehört, und Späher bleiben. Wer schon auf dem RÜCKWEG ist, kommt immer mit, auch eine zurückgerufene Verstärkung. Ein Marsch, der ohnehin früher ankommt, wird nicht langsamer. Ist kein passender Marsch unterwegs, wird der Rückruf nicht verbraucht. Die Zeiten sind Echtzeit und hängen nicht von der Spielgeschwindigkeit ab. Laufende Kämpfe gibt es nicht, sie sind bei der Ankunft entschieden.

**Blitzangriff** (ab HQ 15, alle 72 h, E-165): Der Marsch ist nach 3 Sekunden am Ziel, egal wie weit es ist. Er geht gegen fremde Basen, fremde Sammelmärsche und den Boss, nicht gegen Zombies, Nester und Außenposten und nicht im Sammelangriff. Alle Regeln eines gewöhnlichen Angriffs gelten weiter: Schilde, Anfängerschutz, Angriffsgrenze, Vorwarnung, Erholungsschild und die Allianz für den Boss. Der Rückweg ist der übliche. Wer ohnehin früher da wäre, wird nicht langsamer. Verbraucht ist er mit dem Losschicken, auch wenn das Opfer rechtzeitig ein Schild aktiviert. Lehnt der Server den Marsch ab, ist er nicht verbraucht. Die Zeiten sind Echtzeit und hängen nicht von der Spielgeschwindigkeit ab. Kaufen kann man ihn nicht. Gerechnet wird ab der letzten Benutzung, damit ein Event die Pause später verkürzen kann.

**Sammeln**

- Traglast eines Marschs = Summe über alle Einheiten aus Anzahl × Traglast, mal (1 + Traglast-Boni).
- Bei Ankunft plant der Server das Ende: Dauer = min(Traglast, Restvorrat) ÷ Sammelrate.
- Gesammelte Menge zu einem Zeitpunkt = min(Traglast, Restvorrat, ⌊Sammelrate × vergangene Zeit⌋).
- Bei Ende, Rückruf oder verlorenem Kampf wird der Feldvorrat um die gesammelte Menge reduziert. Bei Vorrat 0 verschwindet das Feld. Die Ladung wird bei der Heimkehr gutgeschrieben.
- **Kampf um ein Feld:** Sammelt bei der Ankunft schon ein fremder Marsch, greift der neue ihn an, auch wenn das Feld beim Start noch frei war. Es gelten die Regeln für Kämpfe gegen Spieler, auch die Umzugssperre.
  - Siegt der neue Marsch, übernimmt er die Ladung bis zur Traglast seiner Überlebenden und sammelt weiter, bis er voll oder das Feld leer ist. Der Verlierer kehrt ohne Ladung heim.
  - Siegt der Sammler, sammelt er weiter. Verwundete und Tote tragen nichts mehr. Hat er schon so viel, wie die Überlebenden tragen, kehrt er heim.
  - Kein Kampf, sondern Umkehr mit Begründung im Bericht: eigener Marsch oder Marsch der eigenen Allianz, Angriffsgrenze (Abschnitt 8) oder der ankommende Spieler ist selbst geschützt. Sammeln beendet nie den eigenen Schutz. Ist beim Start schon klar, dass es keinen Kampf geben darf, lehnt der Server den Marsch ab.
  - Der Sammler wird gewarnt wie vor jedem Angriff.
- **Gezielter Angriff auf einen Sammelmarsch** (E-127): Der Sieger übernimmt die Ladung und sammelt weiter, genau wie nach einem Kampf um das Feld. Er kehrt heim, wenn er voll ist, wenn das Feld leer ist oder wenn er dort nicht sammeln darf, etwa weil ihm die Maschinen fehlen. Findet ein Angriff das Feld frei vor, sammelt er dort, statt leer umzukehren.
- Ein Sammelmarsch lässt sich auch angreifen, wenn sein Besitzer einen Schild hat. Der Schild schützt nur die Basis.
- Die App hat an einem besetzten Feld nur einen Knopf: „Angreifen und sammeln“ schickt einen Sammelmarsch. Nur wo der umkehren würde, steht stattdessen „Sammelmarsch angreifen“: unter eigenem Schutz, dann fragt sie vorher nach, oder ohne die nötigen Maschinen, dann bringt der Sieger nur die Beute heim.

**Kampfalgorithmus**

Jede Seite besteht aus Stapeln. Ein Stapel sind alle Einheiten eines Besitzers mit gleichem Typ und gleicher Stufe. Eine Zombiegruppe oder ein Nest ist ein einziger Stapel.

- Effektive Werte je Stapel: Angriff a = Grundangriff × (1 + Angriffsboni), Verteidigung v = Grundverteidigung × (1 + Verteidigungsboni), LP h = Grund-LP. Kampfwerte sind Kommazahlen ohne Rundung.
- Angriffsboni: Forschung des Besitzers, Held des Marsches oder Verteidigungsheld, gegen Zombies zusätzlich Zombiekunde und Herakles.
- Verteidigungsboni: Forschung, Held, in einer Basis zusätzlich die Mauer des Basisbesitzers. Der Mauerbonus gilt auch für stationierte Verstärkungen.
- Kampfglück: Vor der ersten Runde würfelt der Server je Seite einen Faktor f zwischen 0,95 und 1,05. Der Schaden der Seite wird im ganzen Kampf damit malgenommen, auch bei Zombies. Der Bericht nennt beide Werte.

Gekämpft wird, bis eine Seite keine Einheiten mehr hat. Jede Runde, höchstens 500, läuft so ab:

1. Mit den Anzahlen vom Rundenbeginn berechnet der Server für jedes Paar aus Stapel X und gegnerischem Stapel Y den Schaden S. Dabei ist k = 1,5, wenn X den Typ von Y kontert, sonst 1.
2. Jeder Stapel Y sammelt den Schaden aller Gegner in seinem Übertrag Ü (Startwert 0). Verluste = min(n, ⌊Ü ÷ h⌋), danach Ü = Ü − Verluste × h.
3. Die Verluste beider Seiten werden gleichzeitig abgezogen. Hat eine Seite keine Einheiten mehr, endet der Kampf.

```latex
S_{X \to Y} = n_X \cdot a_X \cdot \frac{n_Y h_Y}{\sum_{Z \in \text{Gegner}} n_Z h_Z} \cdot k_{XY} \cdot f_X \cdot \frac{100}{100 + v_Y}
```

- Der Angreifer siegt nur, wenn der Verteidiger keine Einheiten mehr hat und er selbst noch mindestens eine. Sonst siegt der Verteidiger, auch nach der letzten Runde und bei gegenseitiger Vernichtung. Die Rundengrenze soll nie einen echten Kampf entscheiden, deshalb liegt sie weit über dem, was selbst T8 gegen T8 braucht.
- Hat eine angegriffene Basis keine Verteidiger, siegt der Angreifer ohne Kampf.
- Als Verlust zählt jede Einheit, die den Kampf verlassen muss, egal ob sie danach verwundet oder tot ist.

**Was Masse und Glück bewirken:** Gleich starke Armeen gewinnen jeweils etwa jeden zweiten Kampf. Mit 3 % mehr Truppen gewinnt man rund 9 von 10 Kämpfen, ab gut 5 % mehr immer. Das gilt bei jeder Truppenstufe. Große Übermacht spart Verluste: Greifen 100 Infanteristen T3 eine Basis mit 10.000 an, verliert der Verteidiger 7 Einheiten und der Angreifer alle.

**Rechenbeispiel (Testfall, ohne Kampfglück):** 200 Infanterie T1 ohne Boni greifen Zombies Stufe 1 an (60 Zombies). Runde 1: 1.851,85 Schaden gegen die Zombies, also 20 Verluste; 482,14 Schaden gegen die Infanterie, also 4 Verluste. Nach 3 Runden sind alle Zombies besiegt, die Infanterie hat 9 Verluste.

**Verluste: verwundet oder tot**

- Für jeden Besitzer kommen die Verluste ins eigene Lazarett, beginnend mit der höchsten Stufe (bei gleicher Stufe erst Infanterie, dann Fahrzeuge, dann Schützen), bis dessen freier Platz verbraucht ist. Der Rest stirbt.
- Das gilt in jedem Kampf gleich: Zombies, Nester, PvP, für Angreifer, Verteidiger und Verstärkungen. Verwundete Angreifer liegen sofort im Lazarett.
- **Leicht verwundet, nur gegen Zombies** (E-126): Wer klar überlegen ist, füllt sein Lazarett nicht. Von den Verlusten einer Armee muss nur ein Teil ins Lazarett, nämlich Verlustanteil ÷ 30 %, höchstens alle. Bei 6 % Verlusten ist das ein Fünftel, ab 30 % sind es alle. Der Rest ist leicht verwundet und marschiert weiter. Gerechnet wird je Spieler und Kampf, gegen alle Arten von Zombies: Gruppen, Nester, Außenposten, Horden und den Boss. Der Bericht nennt die Leichtverwundeten.
- Kämpfe zwischen Spielern kosten unverändert viele Einheiten.
- Überlebende eines Angriffs laufen mit dem Rückweg heim.

**Beute**

Siegt ein Angreifer gegen eine Basis, ist je Ressource die Menge P plünderbar (Bestand zum Kampfzeitpunkt minus geschützte Menge, mindestens 0). C ist die Traglast aller überlebenden Angreifer. Die Beute je Ressource R ist:

```latex
B_R = \min\left(P_R,\ \left\lfloor C \cdot \frac{P_R}{\sum P} \right\rfloor\right)
```

- Ist die Summe aller P gleich 0, gibt es keine Beute. Die Beute wird beim Verteidiger sofort abgezogen und beim Angreifer bei der Heimkehr gutgeschrieben.
- Siegt ein Angreifer gegen einen Sammelmarsch, erhält er dessen Ladung bis zur eigenen Traglast, der Rest verfällt. Der Verlierer kehrt mit seinen Überlebenden ohne Ladung heim, der Sieger sammelt weiter (siehe „Sammeln“).

**Berichte**

- Kampfbericht für beide Seiten: Zeitpunkt, Ort, Teilnehmer, Helden, je Stapel Anzahl vorher sowie verwundet, tot und überlebt, dazu die Zahl der Leichtverwundeten, Rundenzahl, Kampfglück, Sieger, Beute, Heldenerfahrung, Drops, Belohnung für den ersten Sieg.
- Aufklärungsbericht: Bestand und plünderbare Menge je Ressource, Truppen zu Hause je Typ und Stufe, Mauerstufe, Gesamtzahl stationierter Verstärkungen, Verteidigungsheld mit Stufe. Das Ziel erhält den Bericht „Du wurdest von X aufgeklärt“.
- Startet ein Angriff, Sammelangriff oder eine Aufklärung gegen eine Basis oder einen Sammelmarsch, sieht der Betroffene sofort Angreifer, Marschart und Ankunftszeit, aber keine Truppendetails.
- Kämpfe sieht man: Der Server meldet jeden Kampf an alle. Die Karte zeigt rund 4 Sekunden lang kämpfende Figuren am Ziel, eine angegriffene Basis pulsiert rot, auch in der eigenen Basisansicht. Berechnet ist der Kampf da schon.

## 8. PvP-Regeln und Schutzmechanismen

Jeder darf jeden angreifen, außer Mitglieder der eigenen Allianz, geschützte Basen und deutlich Schwächere (Angriffsgrenze). Schutzmechanismen und die Angriffsgrenze verhindern, dass Spieler dauerhaft abgefarmt werden.

**Angriffsgrenze**

- Ist einer von beiden unter HQ 15, dürfen höchstens 5 Stufen zwischen ihnen liegen, nach oben wie nach unten. Sind beide ab HQ 15, ist alles offen. Wen man angreifen darf, der darf also auch zurückschlagen (E-104).
- Gilt für Angriff und Aufklärung einer Basis, den Angriff auf einen Sammelmarsch und den Kampf um ein Feld (gemessen am HQ des Marschbesitzers) und Sammelangriffe: beim Start der Starter, beim Beitritt der Beitretende, beim Losmarschieren der stärkste Teilnehmer. Ob das Ziel zu stark ist, wird bei Sammelangriffen nur beim Starter geprüft, damit auch kleine Mitglieder helfen können. Bei Ankunft wird erneut geprüft; schlägt die Prüfung fehl, kehrt der Marsch um wie bei einem geschützten Ziel. Fehlercode `LEVEL_GAP`.
- Ein HQ-Ausbau, der fertig wird, während der Spieler offline ist, zählt sofort. Die Karte zeigt die neue Stufe spätestens nach 5 Minuten (Spawn-Job). Endet mit ihr der Neulingsschutz, gilt dasselbe (E-92).
- Verstärkungen sind nicht begrenzt (bewusste Entscheidung, E-36).
- Für Außenposten gilt die Grenze nicht: Wer einen hält, stellt sich allen (E-55).

| Mechanismus | Auslöser | Dauer |
| --- | --- | --- |
| Neulingsschutz | Registrierung | 7 Tage; endet vorzeitig bei HQ 10 oder bei eigener PvP-Aktion |
| Friedensschild | Spieler benutzt Item | 1 h bis 7 Tage je nach Item |
| Erholungsschild | 3 verlorene Verteidigungen der Basis innerhalb von 12 h, die wehgetan haben: mindestens 5 % der plünderbaren Rohstoffe oder 5 % aller eigenen Einheiten verloren (E-102) | 4 h, startet von selbst; danach beginnt die Zählung neu, ohne Wartezeit |
| Offline-Schild | 7 Tage ohne Login, geprüft beim Tagesreset | bis zum nächsten Login, längstens 60 Tage nach dem letzten Login; auf der Karte mit „Zz“ erkennbar |
| Sperrschild | Admin sperrt einen Spieler | Dauer der Sperre |

**Wirkung jedes Schutzes**

- Die Basis kann nicht angegriffen, aufgeklärt oder Ziel eines Sammelangriffs werden. Bereits laufende fremde Märsche finden bei Ankunft ein ungültiges Ziel und kehren um.
- Schilde lassen sich jederzeit aktivieren, auch wenn schon ein Angriff auf die eigene Basis unterwegs ist. Ausnahme: Solange ein eigener Angriff auf eine Basis, einen Sammelmarsch oder den Außenposten einer anderen Allianz hinläuft oder als Sammelangriff wartet, geht kein Schild-Item. Auf dem Rückweg geht es wieder (E-103). Der Erholungsschild ist davon nicht betroffen. Das Schildende ist max(bisheriges Ende, jetzt + Dauer), Schilde addieren sich also nicht.
- Jeder Schutz ist gut zu sehen: mit Restzeit auf dem Hauptbildschirm und als blaue Kuppel über der Basis auf der Karte.
- Märsche auf der Karte sind nie geschützt. Das betrifft vor allem Sammelmärsche.
- Startet ein Spieler selbst einen Angriff, eine Aufklärung oder einen Sammelangriff gegen einen Spieler (Basis oder Sammelmarsch) oder gegen den Außenposten einer anderen Allianz oder tritt er einem solchen bei, enden sein Friedensschild und sein Neulingsschutz sofort. Aktionen gegen Zombies, Nester, den Boss und Außenposten der Zombies sowie Sammeln und eine Besatzung beenden keinen Schutz.

**Zombieangriff** (E-160 bis E-162)

Einmal in der Woche steht eine Horde vor dem eigenen Tor. Aufgehalten wird sie im Minispiel „Zombie-Säuberung“ (Abschnitt 10).

- **Wann:** Der Server würfelt jede Woche einen Tag aus, für alle denselben und nie einen Tag mit Boss. Er verrät ihn nicht. Für jeden beginnt der Zombieangriff, wenn er an diesem Tag (ab dem Tagesreset um 4 Uhr) oder danach zum ersten Mal in der App etwas antippt. Ab dann laufen 24 Stunden. Wer bis Montag 4 Uhr gar nicht da war, verpasst nichts und verliert nichts. Ein laufender Zombieangriff behält seine 24 Stunden auch über das Ende der Woche hinaus. Es geht ab HQ 5 los.
- **Ablauf:** zehn Wellen vor dem eigenen Tor, die letzte mit Boss, rund fünf Minuten Spielzeit. Vier Sorten gibt es: Nebel, hungriges Rudel, Panzerzug und Zwillinge (zwei Bosse). In einer Woche bekommen alle dieselbe Horde, jeder in der Stärke seines HQ. Man darf es beliebig oft versuchen, die Horde ist jedes Mal dieselbe. Wer vor dem Ablauf angefangen hat, darf noch 30 Minuten lang fertig spielen.
- **Mauer:** Ist sie so hoch wie das HQ, hat das Tor 20 Lebenspunkte. Für jede Stufe, die sie zurückliegt, fehlen 4, unter 4 fällt der Wert nie.
- **Geschafft:** ein Geschenk wie beim Ausbau des HQ auf die eigene Stufe, ohne die Extras runder Stufen.
- **Nicht geschafft oder ignoriert:** 20 % der eigenen Einheiten werden verwundet, niemand stirbt. Gezählt werden alle gesunden, auch die unterwegs und in Aufwertung, ohne die in Ausbildung. Ins Lazarett gehen sie aus der Basis, anteilig aus jeder Art und Stufe. Es sind nie mehr, als zu Hause stehen, als auf einen Marsch passen und als im Lazarett Betten frei sind. Einzelne gehaltene Wellen mindern den Verlust nicht.
- Beides kommt als Bericht. Schilde und Anfängerschutz ändern am Zombieangriff nichts, sie schützen vor Spielern. Auch `gameSpeed` ändert ihn nicht. War der Server aus, verschiebt sich das Ende um diese Zeit.

## 9. Allianzen

**Allein spielbar:** Mitspieler sind ein Vorteil, keine Pflicht. Eine Allianz darf aus einem einzigen Spieler bestehen, und ein Sammelangriff geht auch ohne weitere Teilnehmer. Nur Verstärkung, Allianzhilfe und die stärksten Nester brauchen andere.

Eine Allianz hat 5 Plätze, durch Allianz-Fortschritt bis zu 10, und bietet Timer-Hilfe, Verstärkung, Sammelangriffe, einen eigenen Chat und Geschenke. Jeder Spieler ist in höchstens einer Allianz.

**Allianz-Fortschritt**

Fünf Kategorien mit je Stufe 0 bis 5 werden durch Spenden der Mitglieder ausgebaut. Jede Kategorie verlangt andere Rohstoffe; eine Spende wird mit der Stufe der Kategorie teurer (Kosten × 1,5 je Stufe). Jedes Mitglied spendet höchstens 20 Mal am Tag, in welche Kategorie es will. Für Stufe 1 bis 5 braucht eine Kategorie 80, 140, 220, 300 und 380 Spenden; mit 5 aktiven Mitgliedern ist alles nach etwa 8 Wochen ausgebaut. Stufen bleiben beim Austritt von Mitgliedern erhalten und sinken nie. Auch eine voll ausgebaute Kategorie nimmt noch Spenden an, sie zählen dann nur für Abzeichen und „Kamerad“ (E-106).

| Kategorie | Wirkung je Stufe | Spende auf Stufe 0 |
| --- | --- | --- |
| Mitglieder | +1 Platz (5 bis 10) | 500 Nahrung + 500 Holz |
| Sammeln | +3 % Sammeltempo | 750 Nahrung |
| Produktion | +2 % Produktion aller Ressourcen | 750 Holz |
| Angriff | +1 % Angriff aller Truppen | 375 Stahl + 375 Nahrung |
| Verteidigung | +1 % Verteidigung aller Truppen | 375 Stahl + 375 Holz |

Die Boni gelten für alle Mitglieder wie Forschungsboni (addiert). Vor jeder Änderung, die die Produktion eines Spielers betrifft (Stufenaufstieg, Beitritt, Austritt, Auflösung), rechnet der Server die Ressourcen bis jetzt ab.

**Gründung und Mitgliedschaft**

- Gründen ab HQ 4, kostenlos. Name 3 bis 20 Zeichen aus Buchstaben, Ziffern und Leerzeichen, eindeutig ohne Beachtung der Groß- und Kleinschreibung.
- Kürzel genau 3 Zeichen aus A–Z und 0–9, eindeutig. Beschreibung höchstens 500 Zeichen.
- Beitrittsmodus „offen“ (sofortiger Beitritt) oder „auf Anfrage“ (Anführer oder Offizier nimmt an oder lehnt ab). Anfragen verfallen nach 7 Tagen.
- Beitreten ist ab HQ 1 möglich. Nach Austritt oder Rauswurf gilt 12 h Beitrittssperre gegen Allianz-Hopping.
- Beim Austritt kehren eigene Verstärkungen, eigene Besatzungen und fremde Verstärkungen in der eigenen Basis heim. Eigene wartende Sammelangriff-Märsche werden zurückgerufen.

**Ränge und Rechte**

| Recht | Anführer | Offizier | Mitglied |
| --- | --- | --- | --- |
| Beschreibung und Beitrittsmodus ändern | ja | ja | nein |
| Anfragen annehmen oder ablehnen | ja | ja | nein |
| Spieler entfernen | alle | nur Mitglieder | nein |
| Befördern und degradieren | ja | nein | nein |
| Anführung übergeben | ja | nein | nein |
| Sammelangriff starten | ja | ja | ja |
| Außenposten einer anderen Allianz angreifen | ja | ja | nur mitmachen |
| Außenposten aufgeben, Besatzungen heimschicken | ja | ja | nein |
| Allianz auflösen | nur als letztes Mitglied | nein | nein |

- Der Anführer kann erst austreten, wenn er die Anführung übergeben hat. Als letztes Mitglied löst sein Austritt die Allianz auf.
- Hat sich der Anführer 7 Tage nicht eingeloggt, geht die Anführung beim Tagesreset an den Offizier mit dem jüngsten Login, ohne Offiziere an das Mitglied mit dem jüngsten Login. Wer selbst 7 Tage weg war, zählt dabei nicht. Ist niemand übrig, bleibt alles, wie es ist (E-109).

**Allianzhilfe**

- Für Bau-, Forschungs- und Heiltimer kann der Besitzer einmal Hilfe anfordern.
- Jedes andere Mitglied kann pro Timer einmal helfen, auch gesammelt per Knopf „Allen helfen“.
- Jede Hilfe verkürzt die Restzeit um max(60 s ÷ g, 1 % der ursprünglichen Gesamtdauer).
- Die Höchstzahl der Hilfen wird beim Anfordern festgelegt: 3 ohne Allianzzentrum, sonst 5 + ⌊L/2⌋ mit L = Stufe des Allianzzentrums des Anfragenden.

**Verstärkung**

- Ein Mitglied schickt einen Marsch in die Basis eines anderen. Dort verteidigt er mit eigener Forschung, eigenem Helden und dem Mauerbonus des Gastgebers. Was beim Spender bis zum Kampf fertig geworden ist, zählt mit, auch wenn er offline ist (E-92).
- Platz beim Gastgeber: Verstärkungsplatz seines Allianzzentrums, gezählt über alle stationierten Einheiten. Ohne Allianzzentrum ist keine Verstärkung möglich.
- Pro Spender und Gastgeber gibt es höchstens einen Verstärkungsmarsch.
- Der Spender kann zurückrufen, der Gastgeber kann jede Verstärkung heimschicken. Verluste gehen ins Lazarett des Spenders.

**Sammelangriff**

1. Ein Mitglied (Starter) wählt ein Ziel (Zombie-Nest, Boss, Außenposten oder fremde Spielerbasis ohne Schild), eine Wartezeit von 5, 10 oder 30 min (geteilt durch g) und seinen Marsch. Dieser wartet sofort in seiner Basis.
2. Bis zu 4 weitere Mitglieder treten mit je einem Marsch bei. Der Marsch läuft zur Basis des Starters und muss vor Ablauf der Wartezeit ankommen, sonst lehnt der Server den Beitritt ab.
3. Wartende Märsche verteidigen die Basis des Starters nicht und können nicht angegriffen werden.
4. Nach Ablauf starten alle wartenden Märsche gemeinsam. Die Laufzeit richtet sich nach der langsamsten Einheit aller Märsche.
5. Im Kampf bilden alle Stapel aller Teilnehmer eine Seite. Jeder Stapel nutzt Forschung und Helden seines eigenen Besitzers.
6. Danach läuft jeder Marsch vom Ziel direkt zur eigenen Basis. Nach einem Sieg an einem Außenposten bleiben die Märsche dort als Besatzung.

- Ein angegriffener Spieler sieht den Sammelangriff ab seiner Erstellung, mit Startzeitpunkt und Starter.
- Der gemeinsame Marsch läuft so schnell wie die langsamste Truppenart. Dabei zählen Forschung und Held des Starters.
- Hat das Ziel bei Ankunft einen Schild, kehren alle um. Der Starter kann vor dem Start abbrechen, dann kehren alle heim.
- Beute gegen eine Basis wird nach dem Anteil der Traglast jedes Teilnehmers an der Gesamttraglast verteilt, abgerundet.
- Die Beute eines Nests ist ein gemeinsamer Topf und wird nach geschickter Kampfkraft geteilt (Abschnitt 6).
- Beim Boss werden Beute und Siegbonus ebenso geteilt, die 8 Stunden und die Handbücher dafür in kleinere Stücke zerlegt. Der Umzugsgutschein geht an den, der die meiste Kampfkraft geschickt hat. Trophäe und Rahmen bekommt jeder, der mindestens ein Viertel der stärksten Armee im Sammelangriff geschickt hat.
- Wer die Allianz verlässt, bevor sein Angriff auf den Boss ankommt, kehrt ohne Kampf um (E-128).
- Verschwindet der Boss, bevor der Sammelangriff startet, oder käme er zu spät an, wird er abgesagt, und alle bekommen ihre Truppen zurück.
- Ein Spieler kann an mehreren Sammelangriffen gleichzeitig teilnehmen, solange er freie Helden hat.

**Gebiet: Außenposten einnehmen und halten** (Orte und Boni in Abschnitt 6)

- Einnehmen kann nur, wer in einer Allianz ist. Eine Allianz hält höchstens 3 Außenposten; laufende Angriffe auf weitere zählen mit.
- **Zombies** darf jedes Mitglied zu jeder Zeit angreifen, per Sammelangriff oder direkt mit einem einzelnen Marsch ohne Wartezeit. Mehrere direkte Angriffe hintereinander sind erlaubt, nach jedem verlorenen Kampf sind die Zombies aber wieder vollständig geheilt. Ein direkter Angriff kehrt um, wenn der Außenposten bei der Ankunft nicht mehr den Zombies gehört. Beute, Heldenerfahrung und Geschenke gibt es dafür nicht, die Belohnung ist das Gebiet.
- **Eine andere Allianz** darf man nur per Sammelangriff und nur in der Kampfzeit angreifen, täglich 18:00 bis 21:00 Uhr (Zeitzone des Servers). Den Angriff starten Anführer oder Offiziere, mitmachen dürfen alle. Entscheidend ist der Start: Beitritt und Ankunft dürfen später sein. Je Außenposten und Kampfzeit hat jede Allianz einen Angriff; ein abgebrochener zählt nicht.
- Alle Mitglieder der haltenden Allianz sehen den Angriff ab seiner Erstellung.
- Bei einem Sieg kehrt die alte Besatzung heim, und die Märsche der Sieger bleiben als neue Besatzung. Die Bedrohung ändert sich dadurch nicht.
- Hält bei der Ankunft inzwischen eine andere Allianz den Außenposten, wird gegen sie gekämpft. Alle kehren um, wenn er inzwischen der eigenen Allianz gehört, wenn statt der Allianz jetzt Zombies dort sind oder umgekehrt, wenn die Höchstzahl erreicht ist oder wenn es die angreifende Allianz nicht mehr gibt.
- **Besatzung:** höchstens 5 Märsche je Außenposten, einer je Spieler; Märsche einer früheren Halterin, die noch unterwegs sind, zählen nicht. Sie verteidigt gemeinsam mit eigener Forschung, eigenen Helden und +15 % Verteidigung. Wie viele Märsche und Einheiten dort stehen, sehen alle; wem sie gehören, nur die eigene Allianz. Ein unbesetzter Außenposten fällt kampflos.
- Kämpfe um Außenposten bringen den Siegern Heldenerfahrung wie andere Kämpfe gegen Spieler, aber keine Beute. Verwundete kommen ins eigene Lazarett.
- **Horde:** Jeden Sonntag um 12:00 Uhr greifen Zombies jeden gehaltenen Außenposten an, so stark wie ein Nest der Bedrohungsstufe. Wehrt die Besatzung sie ab, teilt sie sich die Beute eines solchen Nests, alle Mitglieder erhalten das passende Allianzgeschenk, und die Bedrohung steigt um 1 bis zur höchsten Bedrohung des Außenpostens (3, 5 oder 8). Wer stark genug für diese Stufe ist, hält ihn auf Dauer. Sonst holen sich die Zombies den Außenposten, und die Bedrohung fällt auf den Grundwert. Haben Zombies einen Außenposten eine volle Woche gehalten, fällt seine Bedrohung sonntags ebenfalls auf den Grundwert.
- **Aufgeben:** Anführer und Offiziere können einen Außenposten jederzeit den Zombies überlassen. Die Besatzung kehrt heim, die Bedrohung bleibt.
- Wer einen Außenposten an die Zombies verliert oder aufgibt, kann ihn 24 h lang nicht angreifen, auch wenn ihn in der Zwischenzeit eine andere Allianz erobert hat.
- Löst sich die Allianz auf, fallen ihre Außenposten an die Zombies.
- Über Eroberung, Verlust, Aufgabe und jede Horde bekommen alle Mitglieder eine Nachricht.

**Allianzgeschenke**

- Besiegt ein Sammelangriff ein Nest der Stufe N oder wehrt eine Besatzung eine Horde der Stufe N ab, erhält jedes Mitglied der Allianz ein Geschenk, auch wer nicht beteiligt war: je 5.000 × N Nahrung und Holz sowie 1 Beschleuniger 15 min.
- Geschenke werden im Allianzmenü abgeholt und verfallen nach 7 Tagen. Wer die Allianz verlässt, verliert offene Geschenke.

## 10. Items, Tagesaufgaben, Erfolge und Kosmetik

Alle Items gibt es nur als Spielbelohnung: aus Zombies, Nestern, vom Boss, aus Allianzgeschenken, HQ-Geschenken, Tagesaufgaben und Erfolgen. Items verfallen nie.

**Items**

| Item | ID | Wirkung |
| --- | --- | --- |
| Beschleuniger 1 min, 5 min, 15 min, 60 min, 3 h, 8 h | `SPEED_1M`, `SPEED_5M`, `SPEED_15M`, `SPEED_60M`, `SPEED_3H`, `SPEED_8H` | verkürzt einen eigenen Bau-, Forschungs-, Ausbildungs- oder Heiltimer um die Dauer geteilt durch g; Überschuss verfällt |
| Vorratskiste Nahrung, Holz oder Stahl in 6 Größen | `RES_FOOD_10`, `RES_FOOD_100`, `RES_FOOD_1K`, `RES_FOOD_10K`, `RES_FOOD_100K`, `RES_FOOD_1M`, ebenso `RES_WOOD_…` und `RES_STEEL_…` | 10, 100, 1.000, 10.000, 100.000 oder 1 Million der Ressource |
| Friedensschild 1 h, 8 h, 1, 3, 7 Tage | `SHIELD_1H`, `SHIELD_8H`, `SHIELD_24H`, `SHIELD_3D`, `SHIELD_7D` | Schild nach Abschnitt 8 |
| Umzugsgutschein | `RELOCATE` | Umzug nach Abschnitt 6 |
| Heldenhandbuch klein, groß | `HERO_XP_S`, `HERO_XP_L` | 500 oder 2.000 Erfahrung für einen gewählten Helden |

Vorratskisten können nicht geplündert werden, verfallen nie und dürfen das Lager überfüllen. Beute wird immer in möglichst wenige Kisten gepackt. Im Inventar sind sie je Ressource zusammengefasst. Öffnen lässt sich eine einzelne Kiste jeder Größe, alle Kisten einer Größe, alle Kisten einer Ressource oder alle Kisten auf einmal.

Beschleuniger, Kisten und Handbücher lassen sich in beliebiger Anzahl auf einmal benutzen. Schild und Umzug werden einzeln benutzt.

**Tagesaufgaben**

- Reset täglich um 04:00 Uhr `Europe/Berlin`. Fortschritt zählt ab dem Reset.
- Belohnungen werden manuell abgeholt. Nicht abgeholte Belohnungen verfallen beim nächsten Reset.
- Die Vorratskisten richten sich nach dem HQ beim Abholen: 1 × 1.000 bis HQ 7, 1 × 10.000 bis HQ 14, 5 × 10.000 bis HQ 29, 3 × 100.000 bis HQ 69, darüber 1 × 1 Million.

| Aufgabe | Ziel am Tag | Belohnung |
| --- | --- | --- |
| Zombiejagd | 5 Zombiegruppen besiegen | 2 × Beschleuniger 15 min |
| Bauherr | 1 Bau- oder Ausbauauftrag starten | 1 Vorratskiste Nahrung |
| Drill | 200 Einheiten ausbilden oder aufwerten | 1 × Beschleuniger 60 min |
| Sammler | 20.000 Ressourcen von Feldern heimbringen | 1 Vorratskiste Holz |
| Kamerad | 5 Allianzhilfen oder Spenden leisten, auch gemischt | 1 Heldenhandbuch klein |
| Tagesbonus | 4 der 5 Aufgaben abgeholt | 1 × Beschleuniger 3 h und 1 Vorratskiste Stahl |

**HQ-Geschenke**

Jede neue HQ-Stufe bringt Geschenke. Sie liegen sofort im Inventar. Beim nächsten Blick ins Spiel erscheint ein Fenster: „Glückwunsch zum Erreichen der Stufe X! Folgende Geschenke wurden dir ins Inventar gelegt!“ Es nennt auch, was neu freigeschaltet ist (Held, Marsch, Bauwarteschlange, Zone, Aussehen der Basis).

| HQ | Vorratskisten je Ressource | Beschleuniger |
| --- | --- | --- |
| 2 bis 4 | 1.000 | 1 × 15 min |
| 5 bis 9 | 5.000 | 2 × 15 min |
| 10 bis 14 | 10.000 | 1 × 60 min |
| 15 bis 19 | 30.000 | 2 × 60 min |
| 20 bis 34 | 100.000 | 1 × 3 h |
| 35 bis 49 | 300.000 | 2 × 3 h |
| 50 bis 74 | 1 Million | 1 × 8 h |
| 75 bis 100 | 2 Millionen | 2 × 8 h |

Dazu kommen an diesen Stufen:

| HQ | Zusätzlich |
| --- | --- |
| 2 | 2 × Beschleuniger 5 min |
| 3 | 2 × Beschleuniger 15 min |
| 5 | Friedensschild 8 h |
| 10 | Basis-Skin „Wellblech“, Beschleuniger 8 h, Umzugsgutschein |
| 15 | Basis-Skin „Alte Burg“, Friedensschild 7 Tage, Umzugsgutschein |
| 20 | Basis-Skin „Zitadelle“, Friedensschild 7 Tage |
| 30 | Basis-Skin „Zeche“, 2 × Beschleuniger 8 h |
| 40 | Profilrahmen „Stahlkranz“, 2 × Beschleuniger 8 h |
| **50** | Held Artemis, Basis-Skin „Kraftwerk“, Friedensschild 7 Tage, 4 × Beschleuniger 8 h, 10 × Heldenhandbuch groß |
| 60 | Profilrahmen „Glut“, 3 × Beschleuniger 8 h |
| 70 | Basis-Skin „Raketenbasis“, 4 × Beschleuniger 8 h |
| **75** | Held Hermes, Friedensschild 7 Tage, 6 × Beschleuniger 8 h, 15 × Heldenhandbuch groß |
| 80 | Profilrahmen „Sturm“, 4 × Beschleuniger 8 h |
| 90 | Basis-Skin „Forschungszentrum“, 5 × Beschleuniger 8 h |
| **100** | Held Zeus, Basis-Skin „Fusionsfestung“, 2 × Friedensschild 7 Tage, 10 × Beschleuniger 8 h, 20 × Heldenhandbuch groß |

**Erfolge**

Erfolge sind einmalig und dienen zugleich als Tutorial. Die Basisansicht zeigt als nächstes Ziel den ersten noch nicht erfüllten Erfolg dieser Liste. „Einen Spieler aufklären“ kommt dabei erst ganz zum Schluss, weil es ohne andere Spieler nicht geht. Erfüllt werden können alle in beliebiger Reihenfolge, die Belohnung wird manuell abgeholt und verfällt nicht. Bei HQ-Stufen entfällt das Abholen, dort liegt das Geschenk schon im Inventar.

| Nr. | Erfolg | Belohnung |
| --- | --- | --- |
| 1 | HQ Stufe 2 | Geschenk zur HQ-Stufe |
| 2 | Eine Zombiegruppe besiegen | Heldenhandbuch klein |
| 3 | Ressourcen von einem Feld holen (mit Ladung heimkehren) | Vorratskiste 1.000 Nahrung |
| 4 | HQ Stufe 3 | Geschenk zur HQ-Stufe |
| 5 | Eine Forschung abschließen | Vorratskiste 1.000 Stahl |
| 6 | Insgesamt 500 Einheiten ausbilden | Beschleuniger 60 min |
| 7 | Einer Allianz beitreten oder eine gründen | Umzugsgutschein |
| 8 | HQ Stufe 5 | Geschenk zur HQ-Stufe |
| 9 | Zombiegruppe Stufe 5 besiegen | Beschleuniger 3 h |
| 10 | Einen Spieler aufklären | Vorratskiste 10.000 Nahrung |
| 11 | Bei einem Sammelangriff mitkämpfen (bis zum Kampf dabei) | Beschleuniger 3 h |
| 12 | HQ Stufe 10 | Geschenk zur HQ-Stufe |
| 13 | Zombiegruppe Stufe 10 besiegen | Heldenhandbuch groß |
| 14 | Die eigene Basis erfolgreich verteidigen oder als Besatzung eine Horde abwehren | Profilrahmen „Bollwerk“ |
| 15 | Ein Zombie-Nest Stufe 3 besiegen | Profilrahmen „Nestjäger“ |
| 16 | HQ Stufe 15 | Geschenk zur HQ-Stufe |
| 17 | Zombiegruppe Stufe 15 besiegen | 2 × Beschleuniger 8 h |
| 18 | Insgesamt 200 Zombiegruppen besiegen | Profilrahmen „Seuchenbrecher“ |
| 19 | Zombiegruppe Stufe 20 besiegen | Profilrahmen „Legende“ |
| 20 | HQ Stufe 20 | Geschenk zur HQ-Stufe |
| 21 | HQ Stufe 30 | Geschenk zur HQ-Stufe |
| 22 | Zombiegruppe Stufe 25 besiegen | Profilrahmen „Schlächter“ |
| 23 | HQ Stufe 40 | Geschenk zur HQ-Stufe |
| 24 | HQ Stufe 50 | Geschenk zur HQ-Stufe |
| 25 | HQ Stufe 60 | Geschenk zur HQ-Stufe |
| 26 | Zombiegruppe Stufe 28 besiegen | Profilrahmen „Seuchenherr“ |
| 27 | HQ Stufe 70 | Geschenk zur HQ-Stufe |
| 28 | HQ Stufe 80 | Geschenk zur HQ-Stufe |
| 29 | HQ Stufe 90 | Geschenk zur HQ-Stufe |
| 30 | Zombiegruppe Stufe 30 besiegen | Profilrahmen „Endzeit“ |
| 31 | HQ Stufe 100 | Geschenk zur HQ-Stufe |
| 32 | An der Eroberung eines Außenpostens teilnehmen | Umzugsgutschein |
| 33 | Einen Boss mit dem letzten Schlag besiegen, auch im Sammelangriff | Profilrahmen „Kolosstöter“ |

**Schilde, Ehrenabzeichen und Shop**

- Schild-Items: 1 h, 8 h, 1 Tag, 3 Tage und 7 Tage (`SHIELD_1H`, `SHIELD_8H`, `SHIELD_24H`, `SHIELD_3D`, `SHIELD_7D`). 1 h und 8 h fallen selten bei Zombies (2 % bzw. 0,5 % je Sieg) und Nestern (8 h: 10 %). 7 Tage gibt es als HQ-Geschenk (15, 20, 50, 75, 100), für 200 besiegte Zombiegruppen sowie zwei Stück für jedes Konto beim ersten Tagesreset eines Jahres, zusammen mit zwei Umzugsgutscheinen. 1 Tag und 3 Tage gibt es nur im Shop.
- Ehrenabzeichen verdient man durch Unterstützung der Allianz: +1 je Allianzhilfe (höchstens 30 pro Tag, helfen darf man weiter, E-101), +10 je Teilnahme an einem Sammelangriff mit echtem Kampf (ein direkter Angriff zählt nicht, ein Sammelangriff auf den Boss schon), +10 wenn die eigene Verstärkung oder Besatzung bei einer Verteidigung mitkämpft (Kampf-Abzeichen zusammen höchstens 50 pro Tag), +1 je Spende. Ein Kampf ist echt, wenn die Angreifer gewinnen oder mindestens ein Viertel der Kampfkraft der Verteidiger hatten (E-105). Sie gehören dem Spieler und bleiben beim Austritt erhalten.
- Shop (unter „Mehr“): Schild 1 Tag (300) und 3 Tage (800) sowie Umzugsgutschein (200), je höchstens 1 pro Woche (Montag bis Sonntag, Zeitzone des Servers); ohne Limit Beschleuniger 60 min (30), 3 h (80), Heldenhandbuch klein (40) und groß (140) sowie Vorratskisten jeder Ressource zu 10.000 (25), 100.000 (150) und 1 Million (1.000).

**Kosmetik**

- Basis-Skins sind Festungen mit eigenem Entwurf (E-137). Je höher das HQ, desto moderner die Technik:

| HQ | ID | Festung | Aussehen |
| --- | --- | --- | --- |
| – | `SKIN_DEFAULT` | Standard | wächst mit dem HQ in acht Schritten (Abschnitt 12) |
| 10 | `SKIN_TIN` | Wellblech | Blech, Container, Bretter |
| 15 | `SKIN_FORT` | Alte Burg | Bruchstein, Zinnen, runde Türme mit Schieferdach |
| 20 | `SKIN_CITADEL` | Zitadelle | Wälle aus Ziegel mit Gras, Bastionen mit Kanonen |
| 30 | `SKIN_MINE` | Zeche | Backstein und Stahl, Förderturm |
| 50 | `SKIN_EMERALD` | Kraftwerk | Betonplatten, Kühltürme, Flutlicht |
| 70 | `SKIN_FROST` | Raketenbasis | helle Paneele, Radarkuppeln, Rakete auf dem Startplatz |
| 90 | `SKIN_OBSIDIAN` | Forschungszentrum | Glas, Solardach, Windräder, begrünte Mauer |
| 100 | `SKIN_CROWN` | Fusionsfestung | schräge Panzerung mit kaltem Licht, Reaktorring |

- Eine Festung ersetzt das Bild der Basis auf der Karte und in der eigenen Basis Mauer, Türme, Tor und Hauptquartier. Alle anderen Gebäude bleiben. Sie sieht auf jeder HQ-Stufe gleich aus, die Stufe steht am Schild. Farbtöne gibt es nicht mehr. Das Profil zeigt das Bild der Festung.
- Profilrahmen umrahmen das Spielerbild in Chat, Profil und Rangliste: Standard (`FRAME_DEFAULT`), Bollwerk (`FRAME_BULWARK`), Nestjäger (`FRAME_NEST`), Seuchenbrecher (`FRAME_PLAGUE`), Legende (`FRAME_LEGEND`), Stahlkranz (`FRAME_STEEL`), Glut (`FRAME_EMBER`), Sturm (`FRAME_STORM`), Schlächter (`FRAME_SLAYER`), Seuchenherr (`FRAME_WARLORD`), Endzeit (`FRAME_DOOM`), Kolosstöter (`FRAME_COLOSSUS`).
- Kosmetik hat keine Spielwerte und ist im Profil jederzeit wechselbar.

**Zombie-Säuberung** (E-151 bis E-158)

Ein kleines Tower Defense von oben, hochkant und mit einer Hand spielbar. Man kann es jederzeit anfangen, jederzeit weglegen und genau dort weiterspielen. Es gibt nichts außer dem eigenen Rekord: keine Rohstoffe, keine Abzeichen, kein Vorteil im Hauptspiel. Helden und Forschung wirken nicht mit.

- **Ablauf:** Zombies laufen eine Straße hinunter zum eigenen Tor. Türme kommen auf feste Bauplätze daneben. Besiegte Zombies bringen Schrott, davon baut und verbessert man Türme. Die Preise sind fest, auch der zweite Turm einer Art und jede weitere Stufe kosten dasselbe. Verkaufen bringt 70 % zurück.
- **Wellen:** Die nächste kommt neun Sekunden, nachdem der letzte Zombie der vorigen erschienen ist, oder kurz nachdem das Feld leer ist. Wer sie früher ruft, bekommt Schrott dafür. Vor der ersten Welle ist die Zeit unbegrenzt. Jede zehnte bringt einen Boss, die dritte, fünfte und siebte in jedem Zehnerblock sind besonders, z. B. Nebel oder ein Rudel. Die App kündigt jede Welle an und nennt, was dagegen hilft.
- **Lebenspunkte:** Kommt ein Zombie durchs Tor, kostet das Lebenspunkte, bei null ist der Lauf vorbei. Man beginnt mit 20, einer lässt sich für 60 Schrott flicken. Eine Welle zählt, wenn alle ihre Zombies weg sind und noch Lebenspunkte übrig sind.
- **Granaten:** drei zum Start, eine weitere je gehaltener Welle, höchstens fünf auf Vorrat.
- **Funde:** Nach jeder fünften Welle wählt man einen von drei Funden und bestätigt ihn. Er gilt für den ganzen Lauf und verändert, wie man spielt. 29 gibt es, acht davon entdeckt man erst durch Aufgaben. Einmal entdeckt, tauchen sie in jedem weiteren Lauf auf.
- **Türme:**

| Turm | ab HQ | stark gegen | schwach gegen |
| --- | --- | --- | --- |
| MG-Nest | 1 | Beißer, Albträume | Gepanzerte, Schläger |
| Stacheldraht | 1 | bremst alles auf den Straßenfeldern, auf denen er liegt | Albträume, die bremst er nicht |
| Scharfschütze | 3 | Gepanzerte, Schläger, Boss | Beißer, Mutanten |
| Mörser | 6 | Schlurfer, Gepanzerte | Beißer, Albträume, Boss |
| Flammenwerfer | 12 | Mutanten, Schlurfer | Gepanzerte, Albträume, Boss |
| Funkturm | 20 | schießt nicht, macht die Türme in seinem Kreis schneller | |
| Starkstrom | 35 | Albträume, Gepanzerte | Schläger, Mutanten |
| Raketenwerfer | 60 | Schläger, Boss | Beißer, Mutanten |

- **HQ:** Jede HQ-Stufe bringt genau eine Sache: einen neuen Turm, eine höhere Höchststufe oder einen Bauplatz (8 am Anfang, 17 mit HQ 100). Ein laufender Lauf behält den Stand vom Start. Ein mittlerer Lauf hält mit HQ 1 rund 23 Wellen, mit HQ 20 rund 38 und mit HQ 100 rund 56 und dauert 11 bis 20 Minuten.
- **Später anfangen:** Wer will, beginnt bei der Hälfte des eigenen Rekords. Die übersprungenen Wellen zählen mit, bringen aber nur 65 % ihres Schrotts.
- **Unterbrechen:** Es gibt höchstens einen offenen Lauf. Er liegt auf dem Gerät. Beginnt derselbe Spieler auf einem anderen Gerät einen neuen, ist der alte vorbei, was er gemeldet hat, zählt. Ändern sich die Regeln oder ihre Zahlen, endet er ebenfalls. Rekord und Funde bleiben.
- **Netz:** Alle paar Minuten braucht ein Lauf kurz Verbindung, denn der Server gibt den Zufall in Abschnitten von fünf Wellen heraus (E-158). Einer liegt immer auf Vorrat, ein Funkloch von einigen Minuten merkt man also nicht. Danach wartet das Spiel bei einem Fund auf Verbindung, verloren geht nichts.

## 11. Chat, Berichte, Ranglisten und Moderation

Es gibt einen Weltchat und einen Allianzchat, Berichte als Postfach, Ranglisten für Spieler und Allianzen und Admin-Befehle direkt im Chat. Privatnachrichten gibt es in v1 nicht.

**Chat**

- Kanäle `world` (alle) und `alliance` (eigene Allianz). Nachrichten haben höchstens 300 Zeichen, jeder Spieler darf höchstens 1 Nachricht pro 2 s senden.
- Der Client lädt beim Öffnen die letzten 50 Nachrichten und ältere seitenweise nach. Der Server hält den Verlauf 30 Tage.
- Langes Drücken auf eine Nachricht öffnet „Melden“. Meldungen landen in einer Admin-Liste. Admins sehen zusätzlich „Löschen“.
- Gelöschte Nachrichten erscheinen als „Nachricht entfernt“.

**Berichte**

- Arten: Kampf, Aufklärung, Sammeln (Ergebnis bei Heimkehr), System (Allianzereignisse, Admin-Durchsagen, Schildbeginn und -ende).
- Jeder Bericht hat den Status gelesen oder ungelesen und kann gelöscht werden. Der Server löscht Berichte nach 30 Tagen.
- Ein eingehender Angriff erscheint zusätzlich als rotes Banner bis zu seiner Ankunft.

**Ranglisten**

| Rangliste | Wert | Für |
| --- | --- | --- |
| Macht | Summe der Kampfkraft aller eigenen Einheiten außer Verwundeten, + 50 je Gebäudestufe, + 100 je Forschungsstufe, + 200 je Heldenstufe; bei Allianzen die Summe aller Mitglieder | Spieler, Allianzen |
| Kills | Einheiten anderer Spieler, die in einem Kampf ausfallen, verwundet oder tot, als Angreifer wie als Verteidiger | Spieler, Allianzen |
| Beute | Rohstoffe, die anderen Spielern abgenommen wurden, aus Basen und von Sammelmärschen | Spieler |
| Zombies | besiegte Zombiegruppen | Spieler |
| Bosse | letzter Schlag: jeder, der die Trophäe bekommt, für die Allianz einmal | Spieler, Allianzen |
| Zombie-Säuberung | die meisten geschafften Wellen in einem Lauf des Minispiels (Abschnitt 10), daneben das HQ, mit dem es gelang. Bei Gleichstand steht vorn, wer sie zuerst hatte. Gesperrte Spieler fehlen, solange die Sperre läuft | Spieler |
| Meine Allianz (Retter) | Ehrenabzeichen für Hilfe und Spenden | nur Mitglieder der eigenen Allianz untereinander |

- Jede Rangliste außer Macht und Zombie-Säuberung gibt es für diese Woche (Montag bis Sonntag, Zeitzone des Servers) und insgesamt. Belohnungen gibt es nicht.
- Kämpfen mehrere zusammen, werden besiegte Einheiten nach geschickter Kampfkraft geteilt. Eine Allianz bekommt, was ihre Mitglieder schaffen, solange sie dazugehören. Wer die Allianz verlässt, beginnt bei „Meine Allianz“ wieder bei null.
- Dieselben Zahlen stehen im Profil, ohne „Retter“. In den neuen Listen steht nur, wer mehr als null hat.
- Beim Update auf 0.4.0 zählt der Server Kills und Beute einmal aus den Kampfberichten der letzten 30 Tage nach. Allianzen beginnen bei null (E-130).

Ranglisten zeigen die Top 100 und die eigene Position. Der Server berechnet sie bei jedem Abruf, bei 50 Spielern ist das trivial.

**Moderation**

- Serverregeln: Jeder Server hat Regeln (Datei `rulesPath`, sonst ein eingebauter deutscher Standardtext). Bei der Registrierung muss man sie bestätigen, in der App sind sie unter „Mehr“ lesbar.
- `/gift <item-id> <anzahl> [text]` gibt allen Konten gleichzeitig dieselben Items (1 bis 100) mit einem Bericht, steht im Audit-Log und braucht kein `devMode`.
- Konten ohne Login seit 120 Tagen werden beim täglichen Aufräumen gelöscht, außer Admins. Bei gesperrten Konten zählen die 120 Tage ab Ende einer befristeten Sperre bzw. ab Beginn einer Dauersperre. Nach einer neuen Welt beginnen sie für alle von vorn; wer sich bis dahin nicht anmeldet, wird ebenfalls gelöscht (E-91). Der Name wird danach frei.

- Rollen: `PLAYER` und `ADMIN`. Admins werden in der Serverkonfiguration per Benutzername festgelegt. Steht dort der Name eines Kontos, das es schon gibt, wird es beim nächsten Serverstart Admin. Fehlt der Name eines Admins dort, verliert das Konto die Rolle beim nächsten Serverstart.
- Verwaltung in der App: Admins haben unter „Mehr“ eine zusätzliche Kachel mit vier Reitern, damit der Alltag ohne Zugriff auf den Server geht. **Einladen:** den Code des Servers und selbst erstellte Codes kopieren oder teilen, neue Codes mit Notiz, Anzahl und Ablaufdatum erstellen und sperren. **Spieler:** Liste aller Konten mit HQ, letztem Login und Status; sperren, stummschalten, umbenennen, neues Passwort; offene Meldungen aus dem Chat. **Geschenk:** ein Item an alle Spieler. **Durchsage:** Text an alle. Alles läuft über dieselben Befehle wie im Chat und steht im Audit-Log.
- Einladungscodes: Der Code aus der Serverkonfiguration gilt ohne Grenze weiter, bis ein Admin ihn in der App abschaltet. Selbst erstellte Codes gelten für 1 bis 100 Personen oder ohne Grenze und auf Wunsch nur bis zu einem Datum.
- Konto selbst löschen: Unter Einstellungen. Erst das Passwort eingeben, dann den eigenen Spielernamen abtippen. Danach ist alles sofort und endgültig weg, der Name wird frei. Die Anführung einer Allianz geht vorher automatisch weiter. Admin-Konten lassen sich so nicht löschen, weil sonst der nächste Spieler mit diesem Namen Admin wäre.
- Admin-Befehle werden im Chat eingegeben, beginnen mit `/` und werden nicht als Nachricht gesendet. Das Ergebnis erscheint als Systemmeldung nur für den Admin.
- Dauern im Format `30m`, `12h`, `7d` oder `perm`. Alles, was über das Jahr 9999 hinausgeht, ist ungültig.
- Jede Admin-Aktion wird im Audit-Log gespeichert.

| Befehl | Wirkung |
| --- | --- |
| `/ban <name> <dauer> [grund]` | sperrt den Login, beendet alle Sitzungen, Basis (falls vorhanden) erhält für die Dauer einen Schild |
| `/unban <name>` | hebt die Sperre auf |
| `/mute <name> <dauer>` | verbietet das Schreiben im Chat |
| `/unmute <name>` | hebt das Schreibverbot auf |
| `/del <nachricht-id>` | löscht eine Chatnachricht (alternativ per langem Drücken) |
| `/rename <alt> <neu>` | benennt einen Spieler um |
| `/password <name> <neues-passwort>` | setzt ein neues Passwort, z. B. wenn ein Spieler seins vergessen hat; alle Sitzungen des Spielers enden; das Audit-Log speichert das Passwort nicht |
| `/announce <text>` | Systemdurchsage an alle als Bericht und Chat-Banner |
| `/reports` | listet offene Chat-Meldungen; `/resolve <id>` markiert eine als erledigt |

Nur bei `devMode=true` gibt es zusätzlich `/give <name> <item-id> <anzahl>`, `/res <name> <n> <h> <s>`, `/finish <name>` (alle Timer sofort fertig) und `/alarm <name> [fog|pack|tank|twins]` (sofort ein Zombieangriff).

## 12. Client (Android mit LibGDX)

Der Client ist eine LibGDX-App im Hochformat mit drei Screens und scene2d-Dialogen. Er entscheidet nichts, sondern zeigt den Serverzustand an und zählt Timer lokal herunter.

**Rahmendaten**

- Paket `bayern.kickner.ruinborn`, minSdk 26 (Android 8.0), compileSdk 37 (verlangt OkHttp), targetSdk 36; Berechtigungen: INTERNET und, nur für die Benachrichtigung bei Heimkehr, POST_NOTIFICATIONS und SCHEDULE_EXACT_ALARM. Nach beiden fragt die App erst, wenn der Spieler sie einschaltet. Mit targetSdk 37 sperrt Android 17 Server im eigenen Netz, bis der Spieler eine Berechtigung erteilt.
- Öffnet sich die Bildschirmtastatur, rücken Dialoge und das Anmeldeformular über sie, damit Eingabefeld und Knopf sichtbar bleiben.
- Hochformat, virtuelle Auflösung 720 × 1280 mit `ExtendViewport`.
- Kopf- und Fußleiste, Banner, Dialoge und Anmeldeformular halten Abstand zu Kameraaussparung und abgerundeten Displayecken. Basis und Karte füllen weiter das ganze Display.
- Desktop-Start (LWJGL3) mit Fenster 540 × 960 zum Testen unter Linux.
- Die Server-Adresse gibt der Spieler bei der Anmeldung ein (`https://…`; `http://` nur für `localhost`, `127.0.0.1` und `10.0.2.2` zum Testen). Die App merkt sich die zuletzt genutzte Adresse. Der Sitzungstoken gehört zu genau diesem Server: Wechselt der Spieler den Server, wird der Token vor der ersten Anfrage verworfen. So funktioniert eine App mit jedem Server.
- Alle Texte stehen deutsch in `assets/i18n/strings.properties` und werden über `I18NBundle` geladen.

**Screens und Dialoge**

| Screen | Inhalt |
| --- | --- |
| Intro (nur Android) | Film von einer halben Minute beim allerersten Start, vor der Anmeldung: Eine Familie flieht vor einer Horde, verunglückt, wird von Soldaten gerettet und in die Festung gebracht. Ohne Ton, jederzeit über einen Knopf oben rechts überspringbar. Er kommt nur einmal nach der Installation, nach einem Update erscheint er nicht (E-147) |
| LoginScreen | Server-Adresse, Anmelden oder Registrieren (Benutzername, Passwort, bei Registrierung Einladungscode); Versionsprüfung, sobald eine Server-Adresse bekannt ist |
| BaseScreen | die eigene Basis mit 20 Bauplätzen, von der Zeltsiedlung bis zur Festung |
| MapScreen | Weltkarte |

Dialoge sind scene2d-Fenster über dem aktuellen Screen: Gebäude (Info, Ausbau, Abriss), Ausbildung, Forschung, Lazarett, Helden, Inventar, Marsch, Allianz (Übersicht, Mitglieder, Anfragen, Hilfe, Sammelangriffe, Geschenke), Chat, Berichte, Aufgaben und Erfolge, Ranglisten, Profil und Kosmetik, Spielhilfe, Verwaltung (nur Admins), Einstellungen (Anzeige, Passwort, Konto löschen, Abmelden, Version).

- Dialoge kommen von unten, damit der Daumen alles erreicht. Tippen auf den abgedunkelten Bereich, das ✕ und die Zurück-Taste schließen sie. Nur der Update-Dialog lässt sich nicht schließen.
- Tippflächen sind mindestens 80 Einheiten hoch (rund 46 dp).
- Der Inhalt eines Dialogs ist nie breiter als der Dialog, auch nicht mit den größten Zahlen und längsten Namen. Lange Texte brechen um.
- Zahlen ab 10.000 stehen gekürzt mit höchstens einer Stelle nach dem Komma: 12,3k für Tausend, 10,7M für Millionen, 1,2 Mrd für Milliarden.
- Ausbildungsgebäude haben zwei Reiter, Ausbilden und Aufwerten. Ranglisten haben die Gruppen Spieler, Allianzen und Meine Allianz und einen Schalter für die Woche.
- Truppenwerte erscheinen als Balken mit Marken der anderen beiden Truppentypen, dazu „Stark gegen“ und „Anfällig für“.
- Fenster erklären nur, was man genau dort braucht: Zahlen, Warnungen und warum etwas nicht geht. Regeln und Hintergründe stehen in der Spielhilfe. Ein „?“ neben der Überschrift öffnet den passenden Artikel (E-170).
- Die Spielhilfe hat drei Reiter: Nachschlagen (Artikel mit Kategorien und Suche in Titel, Text und Stichwörtern), Was wann (aus den echten Spielwerten erzeugt, mit der eigenen Position) und Kampf (Konter, Kampfglück, Masse, Traglast). Zahlen in den Artikeln kommen aus den Spielwerten.

**Layout**

- Obere Leiste, auf Karte und Basis gleich: die drei Ressourcen mit dem, was in einer Stunde dazukommt („voll“, wenn nichts mehr hineinpasst), daneben die Macht (Spielermacht, Abschnitt 11). Ist der Spielstand älter als eine Minute, lädt die App ihn neu, damit der Bestand nicht stehen bleibt.
- Nur in der Basis steht darunter eine schmale Zeile mit dem nächsten Ziel und dem Schutz samt Restzeit. Tippen öffnet die Aufgaben und die Schilde. Die Karte bleibt frei (E-169).
- Wartet eine Belohnung, erscheint rechts unten ein Geschenk mit ihrer Anzahl, sonst nicht. Tippen öffnet Aufgaben und Erfolge.
- Rote Banner melden eingehende Angriffe. Tippen auf einen Angriff auf die eigene Basis öffnet die Schilde. Ist der Notfall-Rückruf bereit und kann er Märsche heimholen, trägt das erste Angriffsbanner den Knopf „Alle zurückbeordern“. Aufklärungen und Angriffe auf Außenposten zählen dabei nicht, dort helfen Truppen zu Hause nicht. Ein Angriff auf einen Sammelmarsch steht mit dessen Ort im Banner und löst keinen Alarm der Basis aus (E-112).
- Untere Leiste: Basis/Karte-Umschalter, Allianz (mit Zähler für wartende Sammelangriffe ohne einen selbst, Beitrittsanfragen für Anführer und Offiziere, offene Geschenke und Hilfen), Säuberung (die Zombie-Säuberung, Abschnitt 10), Post (Chat und Berichte in einem Fenster, mit Zähler ungelesener Berichte; es öffnet sich, was zuletzt offen war), Mehr (mit der Zahl der Neuigkeiten; ein freies Labor zählt nicht dazu, das zeigt die Basis schon).
- „Mehr“ besteht aus Kacheln: Aufgaben und Erfolge, Inventar, Forschung, Helden, Ranglisten, Shop, Spielhilfe, Profil und Kosmetik, Serverregeln, Einstellungen, für Admins Verwaltung. Jede Kachel sagt selbst, was es dort Neues gibt.
- Jeder Hinweis öffnet genau das, was er ankündigt: Aufgaben und Erfolge den Tab mit der abholbaren Belohnung, die Zahl an „Allianz“ den Tab mit dem, was am wenigsten warten kann: Sammelangriffe, Beitrittsanfragen, Geschenke, Hilfe (E-113).
- Warteschlangen stehen über der unteren Leiste: in der Basis Bau, Ausbildung und Forschung, auf der Karte Märsche und Späher, jeweils mit belegten Plätzen und der nächsten Restzeit. Tippen öffnet die Liste mit Beschleunigen, Hilfe anfordern, Abbrechen oder Rückruf. Bei Sammelmärschen steht dort die Ressource, auf dem Hinweg („Holz sammeln“) wie auf dem Feld („Sammelt Holz“). Ab HQ 10 steht über den Märschen der Notfall-Rückruf: mit dem Knopf „Rückruf“, wenn er etwas bewirkt, sonst „Bereit“ oder die Restzeit. Beide Knöpfe fragen nach und nennen, wer heimkommt und wer bleibt.
- Aufträge, die länger als 1 h dauern, Aktionen, die den eigenen Schutz beenden, und der Blitzangriff fordern eine Bestätigung. Angriffe auf Spieler sonst nicht (E-168).

**BaseScreen**

- Isometrische Ansicht, per Wischen verschiebbar, mit zwei Fingern von 0,5 bis 1,6 zoombar.
- Die 20 Bauplätze liegen in Vierteln statt in einem Raster: Felder im Norden, Holz und Stahl im Osten, Hauptquartier und Lager in der Mitte, Labor und Lazarett im Westen, Kaserne, Schießstand und Fabrik im Südwesten, Sammelpunkt und Allianzzentrum am Tor im Süden. Welcher Ressourcenplatz was trägt, bestimmt weiter der Spieler. Die App stellt gleiche Ressourcengebäude nebeneinander in ihr Viertel, für den Server ist ein Platz nur eine Nummer. Die Positionen stehen in `assets/base_layout.json` (Platz-ID, Kachel, Größe). Die Mauer ist kein Gebäude mehr, sondern umgibt die ganze Basis; Tippen auf Mauer oder Tor öffnet sie.
- Leere Plätze zeigen ein Baustellen-Symbol, gesperrte Plätze ein Schloss mit der nötigen HQ-Stufe. Gebäude im Ausbau zeigen ein Gerüst mit Restzeit.
- Die Stufe steht am Gebäude: nur als Zahl (Standard), mit Name oder gar nicht, einstellbar. Ein grüner Pfeil zeigt, was sich gerade ausbauen lässt.
- Liegen Verwundete im Lazarett, steht unter seiner Stufe ein Schild mit ihrer Anzahl und einem Balken für den belegten Platz, auch wenn die Stufen ausgeschaltet sind. Sind weniger als 20 % der Plätze frei, blinken zwei Lampen auf dem Dach und das Schild ruhig orange. Ist es voll, blitzen sie rot und das Schild sagt „voll“. Mit „Akku sparen“ leuchten sie, ohne zu blinken.
- Die Basis verwandelt sich mit der HQ-Stufe in acht Schritten:

| HQ | Name | Aussehen |
| --- | --- | --- |
| 1 | Lager | Zelte, Lagerfeuer, Palisade mit Lücken, Wald im Inneren, ausgetretene Wege |
| 5 | Siedlung | Bretterhütten, Wall aus Schrott und Holz, Schotterweg, Tor |
| 10 | Wehrdorf | Wohnhütten statt Zelte, Wachtürme an den Ecken, Jeeps, Stege aus Brettern, Wendeplatz vor dem Hauptquartier |
| 20 | Stützpunkt | erste Betonmauern, alte Straße, Laternen |
| 35 | Bollwerk | geschlossene Betonmauer mit Stacheldraht, Asphalt mit Bordsteinen, Plattenwege, Landeplatz |
| 50 | Festung | Zinnen, hohe Türme mit Fahnen, das Hauptquartier wird zur Burg |
| 75 | Zitadelle | Stahlmauer mit rotem Streifen, Radar, Wohnblocks |
| 100 | Letzte Bastion | dunkler Stein mit Gold, Kuppel und Leuchtfeuer |

- Auch Gebäude verändern sich beim Ausbau: Das Hauptquartier hat 8 Formen im selben Takt, die Farm 7 (1, 4, 10, 20, 35, 60, 90: erst ein Beet, dann mehr Anbaufläche, Gewächshäuser, zuletzt eine Turmfarm). Kaserne, Fabrik und Schießstand haben 8 Formen, jede genau dann neu, wenn es die nächste Truppenstufe gibt. Sägewerk, Stahlwerk, Lager, Lazarett und Labor haben 3 (1, 10, 40).
- In der Basis laufen Bewohner, Arbeiter und Soldaten auf den Wegen, Feuer flackern, Schornsteine rauchen und Fahnen wehen. An Baustellen hämmern Arbeiter. Am Schießstand üben Schützen, solange welche ausgebildet werden: Jeder schießt auf seine eigene Scheibe. Während der Schießstand gebaut wird, ist niemand dort (E-149).
- Das Tor ist geschlossen. Es öffnet sich, wenn eine Streife, der Jeep oder ein eigener Marsch hindurch will, und geht danach wieder zu (E-141).
- Außerhalb der Mauer ist es düster, dort streifen Zombies. Auf den Türmen stehen Wachen und erschießen ab und zu einen davon. Er bleibt eine Weile liegen. Nachts suchen Scheinwerfer das Gelände ab. Fahrende Jeeps haben Scheinwerfer und rote Rücklichter, auf der Karte wie in der Basis. Der Erste eines Marschs trägt eine Lampe, und wer sammelt, hat eine am Feld. Was vor einem Lichtkegel steht, verdeckt ihn. Verlassene Orte bleiben dunkel. Karte und Basis sind nachts gleich hell (E-171). All das ist nur Kulisse und ändert nichts am Spiel.
- Licht: automatisch nach der Uhr des Geräts, von 20:00 bis 8:00 volle Nacht, davor und danach je eine halbe Stunde Dämmerung (19:30 bis 20:00 und 8:00 bis 8:30). Einstellbar: Automatisch, Tag, Nacht.
- Die App zeichnet höchstens 60 Bilder pro Sekunde, auch wenn das Display mehr könnte. Akku sparen (Einstellung, normal aus): höchstens 30 und keine Bewegung in der Landschaft (E-144).

**MapScreen**

- Isometrische Ansicht mit Zoom 0,5 bis 3,0; Wischen verschiebt, zwei Finger zoomen (`GestureDetector`). Gezeichnet wird nur, was sichtbar ist.
- Durchgehende Landschaft statt sichtbarem Raster: außen Wiesen, Äcker und Wald, dann totes Land mit Kratern, dazu Straßen und zwei fast trockene Flüsse, in deren Bett sich nur noch ein Rinnsal schlängelt. In der Mitte liegt eine Großstadt, die sich die Natur zurückholt: zwei Boulevards, ein Ring aus Hauptstraßen mit Markierungen, schmale Wohnstraßen mit Bäumen, gepflasterte Gassen (E-142), 15 Arten von Ruinen, Parks mit Teichen und Parkplätze (E-132). Auf dem Wasser glitzert es, manche Wracks brennen oder qualmen, an Trümmern sitzen Krähen, und im Windpark dreht sich noch ein Rad. Was wo stehen darf, sagt Abschnitt 6. Bäume und Ruinen weichen einer Basis. Das angetippte Ziel bekommt einen weißen Ring.
- Farben für Basen und Märsche: eigene grün, Allianz blau, fremd rot. Gehaltene Gebiete haben eine gestrichelte Grenze in dieser Farbe. Außenposten zeigen ein Gelände passend zum Bonus, als Ruine oder in Betrieb.
- Jede Basis zeigt ihre Festung oder als „Standard“ ihre Ausbaustufe, dazu HQ-Stufe, Kürzel und Name. Ein Schild ist als blaue Kuppel zu sehen, Offline-Schilde zusätzlich mit „Zz“.
- Zombies, Nester und Felder haben ein Schild mit ihrer Stufe, das flach vor ihnen auf dem Boden liegt, und einen Ring in derselben Farbe um die Füße (E-136). Bei Zombies sagt die Farbe, wie schwer sie für die eigenen Truppen sind: grün leicht, gelb knapp, orange und rot zu stark. Alle fünf Stufen sehen die Gruppen anders aus, immer größer und böser: Schlurfer, Beißer, Gepanzerte, Schläger, Mutanten, Albträume. Der Boss ist fast so groß wie eine Basis und zeigt Reststärke und Restzeit. Nester sind rot, freie Felder grau, besetzte in der Farbe des Sammlers. Antippen lässt sich alles an der ganzen sichtbaren Figur und am Schild davor, vorn stehende Figuren gehen vor.
- Märsche sind eine Linie mit laufenden Pfeilen in Laufrichtung, eigene zusätzlich mit Restzeit. Die Position wird linear aus Start- und Ankunftszeit berechnet. Aus der Nähe laufen eine bis vier Figuren je nach Größe des Marsches, bei Sammelangriffen eine je Teilnehmer. Sie machen einen Bogen um alles, was neben der Linie steht (E-145), und verschwinden, solange sie hinter einem Haus sind.
- Auf besetzten Feldern arbeitet jemand mit dem passenden Werkzeug: Hacke auf dem Acker, Axt am Hackklotz, Hammer am Schrott (E-149).
- Ein entschiedener Kampf läuft als kleine Szene von vier Sekunden ab: Beide Seiten kämpfen, die Verlierer fallen. Gefallene und Flecken liegen danach noch rund zehn Sekunden da, etwas Rauch bleibt eine Minute (E-140). Die Einstellung „Blut und Tote“ (normal an) schaltet beides aus.
- Tippen auf ein Feld öffnet ein Info-Panel mit den möglichen Aktionen: Angreifen, Sammeln, Angreifen und sammeln, Aufklären, Verstärken, Sammelangriff starten, Besatzung schicken, Außenposten aufgeben, Hierher umziehen. Bei Außenposten nennt es Halter, Bonus, Besatzung, Kampfzeit und nächste Horde. Der Reiter „Gebiet“ im Allianzmenü listet alle Außenposten, Tippen springt auf die Karte. Ein Knopf zentriert die eigene Basis.

**Marsch-Dialog:** Auswahl eines freien Helden mit Stichwort, wofür er gut ist, darunter die genauen Boni des gewählten. Direkt unter den Helden stehen fest, ohne Scrollen, die Knöpfe „Empfehlung“ (auf freien Feldern: so wenige Einheiten, wie alles tragen, was dort liegt, die schwächsten zuerst (E-166); gegen Zombies, Nester und Außenposten der Zombies: die kleinste Armee, mit der man „Überlegen“ ist, sonst die stärkste mit einem Hinweis), „Maximum“ (füllt mit höchster Stufe zuerst) und „Leeren“ (E-115). Dann ein Schieberegler je Typ und Stufe, Anzeige von Einheiten und Marschgröße, Kampfkraft beider Seiten, Traglast und Laufzeit. Bei Zombies kommen Einschätzung, Verluste und die Belohnung für den ersten Sieg dazu. Bei Spielern steht dort die Kampfkraft aus dem letzten eigenen Aufklärungsbericht mit seinem Alter oder ein Fragezeichen.

**Zombie-Säuberung**

- Ein eigener Screen, auch auf dem Desktop: 9 × 13 Felder, darunter ein Streifen Mauer mit dem Tor. Oben Welle, Lebenspunkte und Schrott, unten nächste Welle, Granate, Tempo (1- bis 3-fach) und Pause. Fenster kommen von unten und schieben das Feld hoch, wenn sie den gewählten Bauplatz verdecken.
- In der Pause kann man weiterbauen. Zurück schließt erst das offene Fenster, dann pausiert es, dann führt es zur Basis. Der Lauf bleibt gespeichert.
- Kommt währenddessen ein Angriff auf die eigene Basis, zeigt das Feld das rote Banner. Tippen pausiert und führt zur Basis.
- Die Kamera steht senkrecht über dem Feld, die Bilder kommen aus denselben Modellen wie das Hauptspiel. Sie liegen auf einer eigenen Seite, die nur geladen ist, solange gespielt wird (E-153). Die Mauer wächst mit dem HQ: Holz, ab 5 Schrott, ab 20 Beton, ab 75 Stahl.
- Beim ersten Mal öffnet sich eine kurze Hilfe, danach nur auf Wunsch.
- **Zombieangriff:** Das erste Antippen meldet dem Server, dass der Spieler da ist. Eine App, die nur offen liegt, startet also nichts. Solange ein Zombieangriff läuft, zeigen Basis und Karte ein rotes Banner mit der Restzeit, und in der Basis steht die Horde vor dem Tor, darüber ein rotes Ausrufezeichen. Tippen auf das Banner führt zur Horde, Tippen auf die Horde öffnet das Fenster dazu: wer da steht, wie viele Lebenspunkte das Tor hat, was man gewinnt und was man verliert. Die Zombies stehen dicht und unregelmäßig in Klumpen, alle schauen ungefähr zum Tor, die vordersten hämmern dagegen. Jeder Zombieangriff hat seine eigene Anordnung, die bis zum Ende gleich bleibt. Die eigenen Wachen vor dem Tor sind solange nicht draußen. Das Fenster der Mauer nennt die Lebenspunkte beim Zombieangriff.
- Gespeichert wird nach jedem Zug, nach jeder Welle und beim Verlassen. Gemeldet wird nach jeder fünften gehaltenen Welle und am Ende. Ohne Netz merkt sich die App die Meldung und schickt sie später, auf jeden Fall vor dem nächsten Lauf. Fehlt der nächste Abschnitt, steht am Fund „Warte auf Verbindung“, und es geht von selbst weiter.

**Grafik**

- Alle Grafiken entstehen aus Code: Gebäude, Einheiten und Symbole rendert der Python-Generator `tools/sprites/` aus 3D-Modellen, mit einem eigenen kleinen Raytracer für echtes Licht und echte Schatten (E-138). Den Boden von Basis und Karte sowie Mauern, Türme und Kleinkram malt `./gradlew :tools:paintScenery`.
- `./gradlew :tools:packTextures` packt die Einzelbilder mit dem TexturePacker aus gdx-tools in vier Seiten unter `assets/atlas/`: `world` für alles, was auf der Karte still steht, samt einfachen Figuren für die Ansicht von weit weg, `people` für Menschen und Jeep in allen Bewegungen, `horde` für die Zombies und `ui` für die Oberfläche samt den kleinen Schriften. `game.atlas` ist nur die Liste über die ersten drei. So zeichnet die Karte fast alles aus einem einzigen Bild. Gebäude liegen je Form einzeln unter `assets/building/`, Boden und Kleinkram unter `assets/base/` und `assets/world/`. Die App lädt davon nur, was sie braucht.
- Schrift: Noto Sans (SIL Open Font License) als fertige Bitmap-Schriften in 16, 20 und 28 px, erzeugt in doppelter Anzeigegröße. `./gradlew :tools:generateFonts` erzeugt sie einmalig lokal mit FreeType und `BitmapFontWriter` aus gdx-tools, inklusive Umlauten, ß und €. Danach packt `packTextures` die kleinen Schriften in den Atlas der Oberfläche. Das Ergebnis liegt im Repository unter `assets/fonts/` und `assets/atlas/`, die App selbst enthält kein FreeType.
- Der UI-Skin wird im Code definiert (ktx-style), ohne Skin-JSON.

**Zustand und Netzwerk**

- Der Spielzustand liegt in einem `GameState` aus unveränderlichen Datenklassen des shared-Moduls und wird nur auf dem Render-Thread ersetzt.
- Netzwerkaufrufe laufen über den Ktor-Client als Coroutines auf `Dispatchers.IO`, Ergebnisse kommen per `onRenderingThread` (ktx-async) zurück. Die HTTP-Engine übergibt der Launcher: OkHttp auf Android, CIO auf dem Desktop.
- Jede Befehlsantwort enthält den neuen `PlayerState`. Das WebSocket-Ereignis `state_changed` löst `GET /api/state` aus.
- Countdowns nutzen den Versatz zwischen Serverzeit (Header `X-Server-Time`, bei jeder Antwort) und lokaler Uhr. Erreicht ein Timer 0, lädt der Client den Zustand neu.
- Die Balance-Daten lädt der Client nach dem Login (`GET /api/balance` mit ETag). Für Kosten- und Zeitanzeigen nutzt er dieselben Formeln wie der Server.
- **Benachrichtigung bei Heimkehr** (nur Android, E-172): In den Einstellungen einschaltbar, am Anfang aus. Beim Verlassen der App stellt sie für jeden eigenen Marsch und Späher einen genauen Wecker des Systems auf die Zeit, zu der er zu Hause ist, beim Öffnen löscht sie alle, sobald der Server geantwortet hat. Wer nur kurz hineinschaut oder kein Netz hat, behält so seine Wecker. So stimmt die Meldung auch nach jedem Rückruf, und solange die App offen ist, kommt keine. Die Zeit rechnet sie mit denselben Formeln wie der Server aus: Hinweg, Sammeln, Rückweg. Wer im Abstand von höchstens 60 Sekunden heimkommt, teilt sich eine Meldung. Besatzungen, Verstärkungen und Sammelangriffe zählen erst auf dem Rückweg. Was bei geschlossener App passiert, weiß das Handy nicht, zum Beispiel einen verlorenen Kampf um ein Feld. Nach einem Neustart des Handys gibt es bis zum nächsten Öffnen keine Meldung. Fehlt eine der Berechtigungen, ist der Schalter aus.
- Das Sitzungs-Token liegt in den LibGDX-Preferences `ruinborn`, ebenso die Anzeige-Einstellungen (Licht, Stufen am Gebäude, Akku sparen, Blut und Tote, Benachrichtigung bei Heimkehr).
- Logging über Klogger mit `logToCustom { level, tag, msg -> Gdx.app.log(tag, msg) }`. So landet alles in Logcat bzw. auf der Konsole.

**Fehlerbehandlung**

- Verbindungsabbruch: Nach 1,5 s ohne Verbindung erscheint das Banner „Verbindung verloren – verbinde neu …“. Neuversuch nach 1, 2, 5 und 10 s, danach alle 30 s, sofort beim Zurückkehren in die App oder sobald der Server auf irgendetwas antwortet.
- Nach jeder neuen Verbindung lädt der Client Zustand, Karte und Balance-Daten (per ETag) neu und wiederholt das, bis alles vollständig da ist. Eine ältere Antwort ersetzt nie einen neueren Zustand.
- Zeitlimit je HTTP-Anfrage 10 s. Bleibt die Antwort aus oder ist sie unvollständig, wiederholt der Client den Befehl einmal mit derselben `X-Request-Id`. Auch wenn der Spieler danach selbst noch einmal tippt, gilt dieselbe ID, bis er einen frischen Zustand gesehen hat. Der Server führt den Befehl so nie doppelt aus. Eine nicht gesendete Chatnachricht steht wieder im Eingabefeld.
- Ein offenes Fenster, dessen Inhalt noch fehlt, fragt mit wachsenden Pausen (höchstens 5 s) weiter, bis die Antwort da ist oder es geschlossen wird. Lehnt der Server ab, steht dort der Grund.
- Start ohne Netz: Die App sagt, dass sie keine Verbindung hat, versucht es weiter und bietet den Weg zur Anmeldung an.
- Lässt ein Netz keine WebSockets durch, lädt der Client den Zustand stattdessen bei jedem Neuversuch.
- Im Hintergrund ruht die Verbindung nach 30 s, das spart Akku. Beim Zurückkehren ist alles sofort wieder aktuell.
- Kommt ein Client mit den WebSocket-Nachrichten nicht hinterher, trennt der Server ihn, statt Nachrichten wegzulassen. Er verbindet sich neu und lädt alles.
- Serverfehler: kurze Einblendung mit deutschem Text zum Fehlercode (Abschnitt 15). Status 401 führt zum Login, 426 zum blockierenden Update-Dialog mit Download-Link.
- Unter Einstellungen kann der Spieler sein Passwort ändern (`POST /api/auth/password`).

## 13. Technische Architektur

Ein Gradle-Projekt mit sechs Modulen, komplett in Kotlin. Der Server verarbeitet alle Schreibvorgänge nacheinander in einem einzigen Thread, die SQLite-Datenbank ist die einzige Wahrheit.

**Module**

| Modul | Art | Inhalt | Abhängigkeiten |
| --- | --- | --- | --- |
| `shared` | Kotlin/JVM-Bibliothek | DTOs, IDs und Enums, Balance-Datenklassen, Formeln, Ressourcenberechnung, Kampfsimulation, Validierungsregeln | kotlinx.serialization |
| `server` | Ktor-Anwendung als Fat-JAR | HTTP-API, WebSocket, Spiel-Engine, Datenbankzugriff, Migrationen, Jobs, Admin-Befehle, Balancing-Simulation | shared, Ktor Server, Exposed, sqlite-jdbc, Klogger, KotNexLib |
| `core` | Kotlin/JVM-Bibliothek | gesamter Client-Spielcode: Screens, Dialoge, Rendering, Netzwerk | shared, libGDX, KTX, Ktor Client, Klogger |
| `android` | Android-App | Launcher, Manifest, Signierung | core, gdx-backend-android, Ktor-Engine OkHttp |
| `lwjgl3` | Desktop-App | Launcher zum Testen unter Linux | core, gdx-backend-lwjgl3, Ktor-Engine CIO |
| `tools` | Build-Werkzeug | Texture-Packing, Schrift-Erzeugung | gdx-tools, gdx-freetype |

**Projektstruktur und Konventionen**

- Ein privates GitHub-Repository `ruinborn` enthält alle sechs Module. Im Wurzelverzeichnis liegt eine `CLAUDE.md` mit den Konventionen dieses Abschnitts.
- Pakete: `bayern.kickner.ruinborn.shared` (DTOs, Regeln, Formeln, Kampf), `bayern.kickner.ruinborn.server` mit den Unterpaketen `api`, `engine`, `db`, `jobs`, `admin`, `sim`, `bayern.kickner.ruinborn.client` mit `screen`, `ui`, `net`, `state`, `render` sowie `bayern.kickner.ruinborn.tools`.
- Code-Stil wie im Referenzprojekt DemoAiProject: `runCatching` statt `try/catch`, `.not()` statt `!`, sealed Klassen gegen ungültige Zustände. Im Server sind erwartbare Fehler `ResultOf2`-Werte aus KotNexLib, keine Exceptions.
- Die App-Version steht einmal in `gradle.properties` (`ruinborn.versionName`). Daraus berechnet der Build den `versionCode` (MAJOR × 10000 + MINOR × 100 + PATCH). Android übernimmt ihn als `versionCode`, Gradle-Tasks erzeugen daraus `BuildInfo.kt` im `core`-Modul für den Header `X-Client-Version` und `ServerBuildInfo.kt` im Server.
- Die Desktop-App wird je Betriebssystem mit eingebautem Java als `.deb`/`.tar.gz`, `.msi` und `.dmg` paketiert (Compose-Multiplatform-Gradle-Plugin, das intern `jpackage` und `jlink` nutzt).
- Zufall (Spawns, Drops) kommt aus einem injizierbaren `Random`, Zeit aus der injizierbaren `Clock`. Tests setzen beide fest.
- Datenbankverbindungen: Exposed öffnet je Transaktion eine eigene Verbindung (`Database.connect(getNewConnection = { … })`), die Pragmas setzt dieses Lambda. `journal_mode=WAL` setzt der Server einmal beim Start.
- Die Schreib-Datenbank nutzt nur die Engine. Die Lese-Datenbank (`SQLiteConfig.setReadOnly(true)`) nutzen die HTTP-Handler auf `Dispatchers.IO`.
- Das Backup läuft auf einer eigenen, normalen Verbindung auf `Dispatchers.IO`. Die Engine stößt es nur an und wartet nicht darauf.
- Beim Beenden (SIGTERM) nimmt der Server keine Anfragen mehr an, die Engine beendet die aktuelle Nachricht, danach schließt er alle Verbindungen.

**Bibliotheken (abschließende Liste)**

- kotlinx.serialization-json und kotlinx.coroutines.
- Ktor Server: `ktor-server-core`, `ktor-server-cio`, `ktor-server-websockets`, `ktor-server-content-negotiation`, `ktor-serialization-kotlinx-json`, `ktor-server-status-pages`, `ktor-server-body-limit`.
- Ktor Client: `ktor-client-core`, `ktor-client-websockets`, `ktor-client-content-negotiation`; als Engine `ktor-client-okhttp` auf Android und `ktor-client-cio` auf dem Desktop.
- Datenbank: `org.xerial:sqlite-jdbc` ab Version 3.51.3.0 (enthält den Fix für den WAL-Reset-Fehler von SQLite) und Exposed nur als DSL (`exposed-core`, `exposed-jdbc`).
- Eigene Bibliotheken aus `https://maven.kickner.bayern/releases`: `bayern.kickner:Klogger:0.1.0` für das Logging in Server und Client, `bayern.kickner:KotNexLib:4.3.0` für Hashing, nur im Server.
- Die internen SLF4J-Meldungen von Ktor leitet eine eigene Brücke (ein `SLF4JServiceProvider`, rund 40 Zeilen) an Klogger weiter. `slf4j-api` bringt Ktor ohnehin mit.
- libGDX: `gdx`, `gdx-backend-android`, `gdx-backend-lwjgl3`; `gdx-tools` und `gdx-freetype` nur im `tools`-Modul.
- KTX: `ktx-app`, `ktx-scene2d`, `ktx-actors`, `ktx-style`, `ktx-async`.
- Tests: `kotlin-test` (JUnit 5) und `ktor-server-test-host`.
- Bewusst nicht verwendet: Migrations-Framework, DI-Framework, Logback, slf4j-simple, Firebase, Argon2, FreeType zur Laufzeit.

Alle Versionen stehen in `gradle/libs.versions.toml` und werden nur bewusst angehoben. Stand 25.09.2026: Kotlin 2.4.20, Ktor 3.6.0 (seit 27.12.2026 3.6.3 wegen CVE-2026-123318), libGDX 1.14.2 mit der KTX-Version, die gdx-liftoff 1.14.2.2 einträgt, Gradle 9.7.1, sqlite-jdbc 3.53.4.0 und Exposed 1.x (stabile API innerhalb von 1.x; gepinnt wird die beim Projektstart aktuelle 1.x-Version). Gebaut wird mit Amazon Corretto 25 als Gradle-Toolchain (`languageVersion = 25`, `vendor = AMAZON`). `shared`, `core` und `android` erzeugen Bytecode für JVM 17 wegen Android, `server` für JVM 25.

**Spiel-Engine (Single-Writer)**

- Genau eine Coroutine auf einem Single-Thread-Dispatcher arbeitet einen `Channel<EngineMessage>` ab. HTTP-Handler legen einen Befehl mit `CompletableDeferred` hinein und warten auf die Antwort, ein `ResultOf2<PlayerState, GameError>`.
- Alles, was schreibt oder den Spielerzustand aktualisieren muss, läuft durch die Engine, auch `GET /api/state` und Chatnachrichten. Reine Lesezugriffe (Karte, Chatverlauf, Berichte, Ranglisten, Allianzlisten) nutzen eine zweite, nur lesende Verbindung.
- Ablauf jedes Befehls: Exposed-Transaktion öffnen, `settle` für alle betroffenen Spieler, prüfen, ändern, Folgeereignisse eintragen, Commit, danach WebSocket-Nachrichten senden.
- Bei einem Fehler: Rollback und Fehlercode an den Client. Neue Ereignisse kommen erst nach dem Commit in die Warteschlange im Speicher.
- Nichts Langsames läuft in der Engine: Passwort-Hashing, Backups und große Lesezugriffe laufen außerhalb.
- Es gibt keinen Daten-Cache. Einzige Struktur im Speicher ist die Ereigniswarteschlange, und die lässt sich jederzeit aus der Datenbank neu aufbauen.

**Spielereigene Timer (lazy)**

Bau, Forschung, Ausbildung und Heilung brauchen keine geplanten Ereignisse. Vor jedem Zugriff läuft `settle(spieler, t)`:

1. Alle Timer mit Ende ≤ t werden aufsteigend nach Ende sortiert, bei Gleichstand nach ID.
2. Für jeden Timer: Ressourcen bis zu seinem Ende materialisieren, Effekt anwenden (Stufe +1, Einheiten gutschreiben, Forschung +1, Geheilte zurück), Timer löschen, Erfolge und Tagesaufgaben prüfen.
3. Zum Schluss Ressourcen bis t materialisieren.

So stimmen Produktionsraten exakt, auch nach Tagen offline.

**Geplante Ereignisse**

Alles, was mehrere Spieler oder die Welt betrifft, ist eine Zeile in `scheduled_event`, gespiegelt in einer `PriorityQueue` (nach Fälligkeit, dann ID). Ein Wecker-Job wartet per `delay` bis zur nächsten Fälligkeit und legt dann ein `Wakeup` in denselben Kanal. Nach jeder Nachricht verarbeitet die Engine alle fälligen Ereignisse und stellt den Wecker neu: alten Job abbrechen, neuen starten. Das nutzt nur stabile Coroutine-APIs, und kein Befehl kann durch einen Timeout verloren gehen. Ein Ereignis wird mit seiner Fälligkeit als „jetzt“ verarbeitet, nicht mit der Wanduhr.

```kotlin
for (msg in inbox) {                 // Befehle und Wakeups aus einem Kanal
    if (msg is Command) msg.reply.complete(handle(msg))
    processDueEvents(clock.now())    // alle fälligen Ereignisse der Reihe nach
    rescheduleWakeup()               // wakeJob?.cancel(); wakeJob = launch { delay(bis nächste Fälligkeit); inbox.send(Wakeup) }
}
```

| Ereignis | Zeitpunkt | Wirkung |
| --- | --- | --- |
| `MARCH_ARRIVE` | Ankunft eines Marschs | Zielprüfung, Kampf, Sammelbeginn, Stationierung oder Aufklärung |
| `MARCH_HOME` | Heimkehr | Truppen und Ladung gutschreiben, Held frei |
| `GATHER_END` | Sammelende | Feldvorrat reduzieren, Rückweg starten |
| `RALLY_LAUNCH` | Ende der Wartezeit | gemeinsamen Marsch starten |
| `SPAWN` | alle 5 min | Kartenobjekte auffüllen (Nester nur alle 4 h), fertige HQ-Ausbauten von Spielern abrechnen, die offline sind, abgelaufenen Schutz auf der Karte melden |
| `DAILY_RESET` | täglich 04:00 | Tagesaufgaben, Offline-Schilde, Anführerwechsel, ein Fünftel der Kartenobjekte zieht um |
| `HORDE` | sonntags 12:00 | Horden gegen die Außenposten (Abschnitt 9). Nach einem Ausfall einmal, nicht mehrfach |
| `BOSS_START` | Uhrzeit, die der Tagesreset auslost | Boss erscheint (Abschnitt 6) |
| `ALARM_END` | 24 h nach dem ersten Tippen, 30 min später, wenn noch ein Versuch läuft | der Zombieangriff eines Spielers ist vorbei (Abschnitt 8) |
| `BOSS_END` | eine Stunde später | Boss verschwindet, falls er noch lebt |
| `BACKUP` | täglich 03:30 | Datenbanksicherung (Abschnitt 16). Nach einem Ausfall einmal, nicht mehrfach |
| `CLEANUP` | täglich 03:45 | löscht Berichte und Chat älter als 30 Tage, abgelaufene Sitzungen, Anfragen und Geschenke, Request-IDs und beendete Sammelangriffe älter als 24 h |

- Wiederkehrende Ereignisse planen sich bei der Verarbeitung selbst neu.
- Beim Start lädt der Server alle Ereignisse und holt überfällige sofort in Reihenfolge nach. Ein Absturz verliert deshalb nichts.
- War der Server länger als eine Stunde aus, zählt diese Zeit nicht als Abwesenheit: weder für die Löschung nach 120 Tagen noch für Offline-Schilde und den Anführerwechsel (E-118).
- Die Zeitquelle ist ein Interface `Clock`. Tests ersetzen es durch eine steuerbare Uhr.

**Nachrechnen der Zombie-Säuberung** (E-151, E-152)

- Das Handy spielt, der Server rechnet nach. Er legt Startwerte, HQ, Startwelle und verfügbare Funde fest, die App schickt nur die Züge. Aus beidem kommt überall derselbe Lauf heraus, einen Rekord kann also niemand erfinden.
- Die Regeln liegen in `shared/…/siege` und rechnen nur mit + − × ÷ und Wurzel, in Schritten von 1/30 Sekunde und mit einem eigenen Zufallsgenerator. Aufgezeichnete Läufe prüfen das bei jedem Bauen (`SiegeGoldenTest`).
- Nachgerechnet wird außerhalb der Engine (`SiegeReferee`), ein Lauf nach dem anderen und je Spieler höchstens einer. Erst das Ergebnis geht als Befehl in die Engine. Dort zählt nur, was besser ist, doppelte Meldungen schaden also nicht.
- **Gegen Vorausberechnen** (E-158): Jeder Abschnitt von fünf Wellen hat einen eigenen Startwert. Die App kennt den laufenden und den nächsten, mit jedem gemeldeten Abschnitt kommt einer dazu. Die Startwerte stammen aus `SecureRandom` und lassen sich nicht aus früheren berechnen.
- Was gemeldet ist, steht fest: Jede Meldung muss die vorige Zug für Zug fortsetzen, sonst wird sie abgelehnt. Eine kürzere, die später ankommt, schadet nicht.
- Zeit: Seit ein Startwert herausging, kann höchstens so viel gespielt worden sein, wie mit dreifachem Tempo möglich ist (`siege.maxSpeed`). Kommt eine Meldung früher, antwortet der Server mit `RATE_LIMITED`, und die App versucht es später noch einmal. Bestraft wird niemand, eine verstellte Uhr schadet also nicht.
- Ein Bot, der in Echtzeit mitspielt, lässt sich bei offenem Quellcode nicht sicher erkennen. Er gewinnt nur einen Platz in der Rangliste.
- Grenzen: höchstens 2.000 Züge und 3 Stunden Spielzeit je Lauf. Gehen die Züge nicht auf, zählt der Lauf bis dahin und ist vorbei. Das und jede Abweichung von dem, was die App gezählt hat, steht im Log.
- **Zombieangriffe** haben einen einzigen Startwert, denn ihre Horde ist absichtlich jedes Mal dieselbe. Tag und Horde der Woche liegen wie die Bosstage in `server_meta`. Der Spielstand sagt nur, dass ein Zombieangriff wartet, und nie vorher, wann. Wie er ausgeht, entscheidet allein der Server.
- Jeder Lauf merkt sich die Regelnummer und eine Prüfsumme über den Teil `siege` der Balance-Datei. Passt sie nicht mehr, ist er vorbei. Ändert sich der Regelcode, steigt die Regelnummer und mit ihr die Mindestversion der App.

**Balance-Datei**

`balance.json` enthält jede Zahl aus den Abschnitten 3 bis 10. Der Server prüft sie beim Start vollständig (alle Schlüssel vorhanden, Werte positiv) und startet bei einem Fehler nicht. Änderungen erfordern einen Neustart. Auszug:

```json
{
  "version": 1,
  "buildings": {
    "HQ":   { "baseCost": [500, 500, 250], "baseTimeSec": 120, "costGrowth": 1.40, "timeGrowth": 1.30, "maxLevel": 20, "unlockHq": 1 },
    "FARM": { "baseCost": [120, 150, 50], "baseTimeSec": 45, "costGrowth": 1.40, "timeGrowth": 1.30, "maxLevel": 20, "unlockHq": 1, "prodPerHour": 100, "prodGrowth": 1.25 }
  },
  "units": {
    "INFANTRY": { "atk": 10, "def": 12, "hp": 100, "load": 12, "secPerTile": 12, "cost": [30, 20, 5], "trainSec": 10 }
  },
  "tiers": { "statGrowth": 1.6, "loadGrowth": 1.3, "trainGrowth": 1.4, "unlockLevels": [1, 5, 9, 13, 17] },
  "combat": { "maxRounds": 500, "counterMultiplier": 1.5, "defenseConstant": 100 }
}
```

Oberste Schlüssel der vollständigen Datei, jeweils mit allen Werten des genannten Abschnitts: `start` (2), `buildings`, `resourcePlots`, `hqMaxGap` und `late` (3), `research` (4), `units`, `tiers`, `hospital` und `heroes` (5), `map`, `zombies`, `nests`, `fields`, `spawn` und `relocation` (6), `marches`, `combat` und `scouting` (7), `protection` (8), `alliance`, `rally` und `gifts` (9), `items`, `daily`, `hqGifts`, `achievements` und `cosmetics` (10), `chat` und `rankings` (11). Jeder Schlüssel entspricht genau einer Datenklasse in `shared`.

Die Standardwerte stecken im Programm (`shared/balance/balance.json`). Die Datei unter `balancePath` enthält nur, was der Betreiber davon abweichend haben will, z. B. `{ "hqMaxGap": 8 }`. Beim Start legt der Server diese Werte über den Standard (JSON Merge Patch, RFC 7386): Objekte werden zusammengeführt, Listen und Einzelwerte ersetzt, `null` entfernt einen Eintrag. So kommen neue und verbesserte Standardwerte mit jedem Update an, und eigene Werte bleiben. Unbekannte Schlüssel sind ein Fehler, damit ein Tippfehler auffällt. Fehlt die Datei, legt der Server sie leer an (`{}`). Daneben schreibt er bei jedem Start `balance.default.json` mit allen Standardwerten zum Nachschlagen.

**Sicherheit**

- Passwörter: gesalzener, iterierter SHA-256 über KotNexLib, `"$salt:$passwort".hashIter(HashAlgorithm.SHA_256, iterations = 100_000)`, mit 16 Byte Salt aus `SecureRandom`. Gespeichert als `v1$<salt>$<hash>`; das Präfix erlaubt später einen Wechsel des Verfahrens beim nächsten Login.
- Der Vergleich ist zeitkonstant (`MessageDigest.isEqual`). Hashing läuft im HTTP-Handler auf `Dispatchers.Default`, nie in der Engine. Passwortlänge 8 bis 128 Zeichen.
- Benutzername 3 bis 16 Zeichen aus `A–Z`, `a–z`, `0–9` und `_`, eindeutig ohne Beachtung der Groß- und Kleinschreibung. Er ist zugleich der Spielername.
- Sitzungs-Token: 32 Byte aus `SecureRandom`, Base64url. Die Datenbank speichert nur den SHA-256-Hash (`hash(HashAlgorithm.SHA_256)` aus KotNexLib). Gültig 30 Tage ab letzter Nutzung.
- Registrierung nur mit einem gültigen Einladungscode (aus der Serverkonfiguration oder von einem Admin in der App erstellt, Abschnitt 11) und nur, solange weniger als maxPlayers Konten existieren (sonst Fehler SERVER\_FULL).
- HTTPS terminiert Caddy. Der Server lauscht nur im internen Netz auf Port 8080.
- Rate-Limits über einen eigenen Token-Bucket im Speicher: 20 Anfragen pro Sekunde je Token, 5 Login-Versuche pro Minute je IP (aus `X-Forwarded-For` von Caddy), Chat wie in Abschnitt 11. IPv6-Adressen zählen je /64-Netz, weil ein Anschluss beliebig viele davon hat.
- Passwörter raten: höchstens 20 falsche Anmeldungen pro Minute je Name, egal von wo. Danach wird bis zum Nachfüllen auch das richtige Passwort abgelehnt. Eine einzelne IP erreicht diese Grenze nicht und kann so niemanden aussperren. Passwort ändern und Konto löschen teilen sich 5 Versuche pro Minute je Konto. Die Anmeldung dauert bei unbekannten Namen genauso lange wie bei bekannten.
- Größen: Eine Anfrage darf höchstens 64 KB groß sein, eine WebSocket-Nachricht des Clients höchstens 4 KB. Größere lehnt der Server ab (413 bzw. Close-Code 1009), statt sie in den Speicher zu laden.
- Jede Eingabe wird serverseitig geprüft: Längen, Zeichensätze, Mengen größer 0, Bestände, Besitz, erlaubte Ziele.
- Cheat-Schutz: Da der Server alles entscheidet, kann ein manipulierter Client nur erlaubte Befehle senden. Später möglich ist eine Auswertung auffälliger Befehlsraten im Log.

## 14. Datenmodell

Die Datenbank ist eine einzelne SQLite-Datei mit 41 Tabellen. Verschachtelte Werte wie Truppenlisten liegen als JSON im Format der DTOs aus `shared`.

**Konventionen**

- Zeitstempel: INTEGER, Millisekunden UTC. IDs: `INTEGER PRIMARY KEY`. Wahrheitswerte: INTEGER 0 oder 1. JSON: TEXT.
- Bei jeder Verbindung: `PRAGMA journal_mode=WAL`, `synchronous=NORMAL`, `foreign_keys=ON`, `busy_timeout=5000`.
- Zugriff über die Exposed-DSL. Die Tabellenobjekte spiegeln die SQL-Migrationen, `SchemaUtils.create` wird nicht verwendet.
- SQLite kennt nur zwei Isolationsstufen, deshalb gilt `TransactionManager.manager.defaultIsolationLevel = Connection.TRANSACTION_SERIALIZABLE`.
- Fremdschlüssel auf Konto und Spieler mit `ON DELETE CASCADE`.
- Truppenlisten als JSON, z. B. `[{"type":"INFANTRY","tier":1,"count":150}]`. Kosten als `{"food":0,"wood":0,"steel":0}`.
- Migrationen: `server/src/main/resources/db/V001__init.sql`, `V002__….sql` usw. Beim Start führt der Server in einer Transaktion alle Dateien mit Nummer größer `schema_version` aus. Das sind rund 40 Zeilen eigener Code. `V002__invites_and_gifts.sql` gehört zu Version 0.2.0.

**Tabellen**

| Tabelle | Spalten | Zweck |
| --- | --- | --- |
| `schema_version` | version | Migrationsstand |
| `server_meta` | key (PK), value | Weltstart, Stand des Kachelplans (`world_plan`) u. Ä. |
| `account` | id, username (unique, nocase), pw\_hash (Format v1$salt$hash), role, created\_at, last\_login\_at, banned\_until, ban\_reason, muted\_until, invite\_code | Konten; `invite_code` ist der Code, mit dem das Konto entstanden ist |
| `invite_code` | code (PK), note, max\_uses, uses, expires\_at, revoked, created\_at, created\_by | in der App erstellte Einladungscodes; ohne `max_uses` oder `expires_at` ohne Grenze |
| `session` | token\_hash (PK), account\_id, created\_at, expires\_at | Sitzungen |
| `player` | id (= account.id), food, wood, steel, res\_at, protection\_until, shield\_until, last\_active\_at, max\_zombie\_level, zombies\_defeated, troops\_trained, skin, frame, alliance\_block\_until, last\_attack\_at, hq\_gift\_seen, emergency\_recall\_at, blitz\_at, help\_badges | Spielstand je Spieler; `last_attack_at` für die Umzugssperre, `hq_gift_seen` für das Geschenkfenster, `emergency_recall_at` für den Notfall-Rückruf |
| `building` | player\_id, plot, type, level; PK (player\_id, plot) | Gebäude |
| `timer` | id, player\_id, kind (BUILD, RESEARCH, TRAIN, HEAL), target, payload, cost, started\_at, ends\_at, total\_ms, help\_max, help\_count | laufende Aufträge |
| `timer_help` | timer\_id, helper\_id; PK beide | geleistete Hilfen |
| `research` | player\_id, tech, level; PK (player\_id, tech) | Forschungsstand |
| `troop` | player\_id, type, tier, home, wounded; PK (player\_id, type, tier) | Truppen zu Hause und verwundet |
| `hero` | player\_id, hero, level, xp, march\_id; PK (player\_id, hero) | Helden |
| `item` | player\_id, item, count; PK (player\_id, item) | Inventar |
| `map_object` | id, kind (BASE, ZOMBIE, NEST, FIELD, OUTPOST), x, y, zone, level, res\_type, amount, player\_id, occupied\_by; unique (x, y) | alle Objekte auf der Karte |
| `march` | id, player\_id, kind, hero, troops, from\_x, from\_y, to\_x, to\_y, target\_id, state, depart\_at, arrive\_at, gather\_start, gather\_rate, cargo, rally\_id, host\_id | Märsche; from/to beschreiben immer den aktuellen Abschnitt |
| `rally` | id, alliance\_id, leader\_id, target\_id, launch\_at, state, versus\_alliance | Sammelangriffe; `versus_alliance`: Außenposten einer anderen Allianz |
| `alliance` | id, name (unique, nocase), tag (unique), leader\_id, join\_mode, description, created\_at | Allianzen |
| `alliance_member` | player\_id (PK), alliance\_id, rank, joined\_at | Mitgliedschaften |
| `alliance_request` | alliance\_id, player\_id, created\_at; PK beide | Beitrittsanfragen |
| `alliance_tech` | alliance\_id, category, level, progress; PK (alliance\_id, category) | Allianz-Fortschritt |
| `outpost` | site (PK), object\_id, alliance\_id, held\_since, hordes | Außenposten; ohne `alliance_id` halten ihn Zombies |
| `outpost_lock` | site, alliance\_id, until; PK (site, alliance\_id) | Sperre nach dem Verlust an Zombies |
| `boss` | id, starts\_at, ends\_at, x, y, object\_id, units, atk, def, hp, reward\_level | der angekündigte oder anwesende Boss, höchstens eine Zeile |
| `boss_trophy` | player\_id (PK) | wer die Boss-Trophäe hat |
| `player_stat` | player\_id, stat, total, week, in\_week; PK (player\_id, stat) | Zahlen für Ranglisten und Profil; `in_week` gilt nur in der Woche daneben. Die Summe der Zombiegruppen bleibt in `player.zombies_defeated` |
| `alliance_stat` | alliance\_id, stat, total, week, in\_week; PK (alliance\_id, stat) | dasselbe für Allianzen |
| `siege_player` | player\_id (PK), record, record\_hq, record\_at, kills, found | Zombie-Säuberung: Rekord mit HQ und Zeitpunkt, besiegte Zombies, entdeckte Funde |
| `siege_run` | id, player\_id, mode, rules, config, given, moves, until, held, kills, result; unique (player\_id, mode) | der letzte Lauf der Zombie-Säuberung je Art; `result` steht darin, sobald er vorbei ist, für Apps, die die Antwort nicht bekommen haben; `config` ist alles, was den Lauf bestimmt, `given` wann die Startwerte herausgingen, `moves` bis `until` ist gemeldet und fest |
| `siege_alarm` | player\_id (PK), week, plan, started\_at, ends\_at, attempts, outcome, wounded | der letzte Zombieangriff je Spieler |
| `shop_purchase` | player\_id, item, week, count; PK (player\_id, item, week) | Wochenlimits im Shop |
| `alliance_gift` | id, player\_id, level, created\_at, expires\_at, claimed | Allianzgeschenke |
| `chat_message` | id, channel, sender\_id, text, created\_at, deleted | Chat |
| `chat_report` | id, message\_id, reporter\_id, created\_at, resolved | Meldungen |
| `report` | id, player\_id, kind, created\_at, read, payload | Berichte |
| `daily_progress` | player\_id, day (YYYY-MM-DD), task, progress, claimed; PK (player\_id, day, task) | Tagesaufgaben |
| `achievement` | player\_id, achievement, completed\_at, claimed\_at; PK beide | Erfolge |
| `cosmetic` | player\_id, cosmetic; PK beide | freigeschaltete Kosmetik |
| `defense_loss` | player\_id, at | verlorene Verteidigungen für den Erholungsschild |
| `scheduled_event` | id, due\_at, type, payload | geplante Ereignisse |
| `processed_request` | player\_id, request\_id, created\_at, status, response; PK (player\_id, request\_id) | Schutz vor doppelter Ausführung |
| `audit_log` | id, admin\_id, action, target, details, created\_at | Admin-Aktionen |

**Indizes:** `timer(player_id)`, `march(player_id)`, `march(target_id)`, `map_object(kind)`, `chat_message(channel, id)`, `report(player_id, id)`, `scheduled_event(due_at)`.

**Wertebereiche und Regeln**

- Die Position einer Basis steht nur in `map_object` (`kind = BASE`, `player_id`).
- `account.role`: `PLAYER`, `ADMIN`. `alliance_member.rank`: `LEADER`, `OFFICER`, `MEMBER`. `alliance.join_mode`: `OPEN`, `REQUEST`.
- `timer.kind`: `BUILD`, `RESEARCH`, `TRAIN`, `HEAL`. Ein Auftrag zum Aufwerten ist ein `TRAIN` mit `fromTier` im `payload`.
- `player_stat.stat`: `KILLS`, `PLUNDER`, `BOSSES`, `ZOMBIES`, `SUPPORT`; bei Allianzen nur `KILLS` und `BOSSES`.
- `march.kind`: `ATTACK`, `GATHER`, `SCOUT`, `REINFORCE`, `RALLY`, `GARRISON`.
- `march.state`: `OUTBOUND`, `GATHERING`, `STATIONED`, `WAITING`, `RETURNING`, entsprechend UNTERWEGS, SAMMELT, STATIONIERT, WARTET, RÜCKWEG.
- `rally.state`: `WAITING`, `MARCHING`, `DONE`, `CANCELLED`. `report.kind`: `BATTLE`, `SCOUT`, `GATHER`, `SYSTEM`. `map_object.res_type`: `FOOD`, `WOOD`, `STEEL`.
- `chat_message.channel`: `world` oder `alliance:<id>`. Der API-Pfad `alliance` meint immer die eigene Allianz.
- `daily_progress.day` ist das Datum des letzten 04:00-Resets in `Europe/Berlin`. Der Tagesbonus hat `task = BONUS`.
- `account.pw_hash` hat das Format `v1$<Salt Base64>$<Hash Hex>`. `session.token_hash` ist der SHA-256 des Tokens als Hex-Text.

## 15. API und Protokoll

Befehle und Abfragen laufen über HTTP mit JSON. Ein WebSocket dient nur dazu, dass der Server den Client über Änderungen informiert. So bleibt jeder Befehl einzeln mit `curl` testbar.

**Grundregeln**

- JSON in UTF-8, Serialisierung mit den DTOs aus `shared`.
- Header bei authentifizierten Aufrufen: `Authorization: Bearer <token>` und `X-Client-Version: <versionCode>`. Jeder POST und DELETE trägt zusätzlich `X-Request-Id: <UUID>`.
- Jede Antwort trägt `X-Server-Time` (ms UTC). Schreibende Befehle antworten mit dem neuen `PlayerState`.
- Fehler antworten mit HTTP-Status und `{"code":"…","message":"…"}`.

**Endpunkte ohne Anmeldung**

| Methode und Pfad | Zweck |
| --- | --- |
| `GET /api/health` | liefert `ok`, für Monitoring |
| `GET /api/version` | `minClientVersion`, `latestClientVersion`, `apkUrl` |
| `POST /api/auth/register` | `{username, password, inviteCode}` → `{token}` |
| `POST /api/auth/login` | `{username, password}` → `{token}` |
| `GET /download/ruinborn.apk` | aktuelle App |

**Endpunkte mit Anmeldung**

| Methode und Pfad | Zweck |
| --- | --- |
| `POST /api/auth/logout` | Sitzung beenden |
| `GET /api/balance` | Balance-Daten, mit ETag |
| `GET /api/state` | eigener Spielstand (`PlayerState`) |
| `POST /api/build` | `{plot, type?}`: Neubau mit `type`, Ausbau ohne |
| `POST /api/demolish` | `{plot}`: Ressourcengebäude abreißen |
| `POST /api/research` | `{tech}` |
| `POST /api/train` | `{building, tier, count}` |
| `POST /api/upgrade` | `{building, fromTier, tier, count}`: Truppen aufwerten |
| `POST /api/heal` | `{units: [{type, tier, count}]}` |
| `POST /api/timers/{id}/speedup` | `{item, count}` |
| `POST /api/timers/{id}/cancel` | abbrechen, 50 % Erstattung |
| `POST /api/timers/{id}/help` | Allianzhilfe anfordern |
| `POST /api/items/use` | `{item, count, heroId?, x?, y?}` |
| `POST /api/items/open-chests` | `{resource?}`, öffnet alle Vorratskisten dieser Ressource, ohne Angabe die aller Ressourcen |
| `GET /api/map` | alle Kartenobjekte und sichtbaren Märsche |
| `POST /api/marches` | `{kind, heroId?, troops, x, y, blitz?}` |
| `POST /api/marches/{id}/recall` | Rückruf |
| `POST /api/marches/emergency-recall` | Notfall-Rückruf aller Angriffs- und Sammelmärsche |
| `POST /api/marches/{id}/send-home` | Gastgeber schickt Verstärkung heim |
| `GET /api/outposts` | alle Außenposten, Kampfzeit und nächste Horde |
| `POST /api/outposts/{site}/give-up` | Außenposten aufgeben |
| `POST /api/outposts/garrison/{marchId}/send-home` | Besatzung heimschicken |
| `POST /api/rallies` | `{x, y, waitMinutes, heroId, troops}` |
| `POST /api/rallies/{id}/join` | `{heroId, troops}` |
| `POST /api/rallies/{id}/cancel` | nur Starter |
| `GET /api/alliances?query=` | Allianzen suchen |
| `GET /api/alliances/{id}` | Allianzdetails und Mitglieder |
| `POST /api/alliances` | `{name, tag, joinMode, description}` gründen |
| `POST /api/alliances/{id}/join` | beitreten oder anfragen |
| `POST /api/alliance/leave` | austreten |
| `POST /api/alliance/settings` | `{joinMode, description}` |
| `GET /api/alliance/requests` | offene Anfragen |
| `POST /api/alliance/requests/{playerId}/{accept or reject}` | Anfrage bearbeiten |
| `POST /api/alliance/members/{playerId}/{kick, promote, demote, make-leader}` | Mitglied verwalten |
| `POST /api/alliance/disband` | auflösen |
| `GET /api/alliance/help` | offene Hilfeanfragen |
| `POST /api/alliance/help-all` | allen helfen |
| `GET /api/alliance/rallies` | laufende Sammelangriffe |
| `GET /api/alliance/gifts` | offene Geschenke |
| `POST /api/alliance/gifts/{id}/claim` | Geschenk abholen |
| `GET /api/chat/{channel}?before=&limit=50` | Verlauf, `channel` = `world` oder `alliance` |
| `POST /api/chat/{channel}` | `{text}`; Admin-Befehle beginnen mit `/` |
| `POST /api/chat/messages/{id}/report` | Nachricht melden |
| `DELETE /api/chat/messages/{id}` | nur Admin |
| `GET /api/reports?before=&limit=50` | Berichtsliste |
| `GET /api/reports/{id}` | Bericht, markiert ihn als gelesen |
| `DELETE /api/reports/{id}` | Bericht löschen |
| `POST /api/daily/{task}/claim` | Tagesaufgabe abholen |
| `POST /api/achievements/{id}/claim` | Erfolg abholen |
| `POST /api/siege/runs` | `{mode, later}` beginnt einen Lauf der Zombie-Säuberung → `{id, rules, config}`; ein offener Lauf derselben Art endet damit |
| `POST /api/siege/runs/{id}/report` | `{moves, until, held, over}`: alle Züge bis zu einem Schritt → `{held, over, record, newRecord, discovered, seeds, alarm}`, `seeds` sind die Startwerte der nächsten Abschnitte, `alarm` ist der Ausgang des Zombieangriffs, sobald er feststeht |
| `POST /api/siege/alarm` | der Spieler ist da: Wartet ein Zombieangriff, beginnen seine 24 Stunden. Sonst passiert nichts → `PlayerState` |
| `GET /api/rankings/{kind}` | `player-power`, `alliance-power`, `siege`, `kills`, `plunder`, `bosses`, `zombies`, `support` (nur eigene Allianz), `alliance-kills`, `alliance-bosses`; alle außer Macht und `siege` auch mit `-week` für die laufende Woche |
| `GET /api/players/{id}` | öffentliches Profil mit Festung und Statistik |
| `POST /api/cosmetics/equip` | `{skin?, frame?}` |
| `POST /api/hq-gift/seen` | Geschenkfenster gesehen |
| `GET /api/admin` | nur Admin: Einladungscodes, Spielerliste, offene Meldungen |
| `POST /api/admin/invites` | nur Admin: `{note, maxUses?, days?}` erstellt einen Code |
| `POST /api/admin/invites/{code}/revoke` | nur Admin: Code sperren |
| `POST /api/admin/server-code` | nur Admin: `{active}` schaltet den Code aus der Serverkonfiguration ab oder an |
| `POST /api/admin/command` | nur Admin: `{text}` führt einen Admin-Befehl aus |
| `GET /ws` | WebSocket, Anmeldung per `Authorization`-Header |

Zusätzlich ändert `POST /api/auth/password` mit `{oldPassword, newPassword}` das eigene Passwort und beendet alle anderen Sitzungen. `POST /api/auth/delete` mit `{password, name}` löscht das eigene Konto sofort und endgültig (Abschnitt 11). Mit einer Sitzung endet auch ihr WebSocket: bei der Passwortänderung die der anderen Sitzungen mit `session_ended`, bei der Abmeldung nur der eigene und ohne Ereignis.

**WebSocket-Ereignisse** (Server an Client, JSON mit Feld `type`; Ping alle 30 s)

| type | Inhalt | Reaktion des Clients |
| --- | --- | --- |
| `state_changed` | keiner | `GET /api/state` |
| `map_changed` | geänderte Objekte und Märsche, entfernte IDs | Karte aktualisieren |
| `chat` | neue Nachricht oder Löschung | Chat aktualisieren |
| `report` | ID und Art eines neuen Berichts | Zähler erhöhen |
| `incoming` | Marsch-ID, Angreifer, Art, Ankunft | Banner anzeigen |
| `battle` | Ort, Ziel mit Stufe, Angreifer, Marsch-IDs, Ausgang | Kampf rund 4 s zeigen |
| `alliance_changed` | keiner | Allianzdaten neu laden |
| `notice` | Text einer Durchsage | Banner anzeigen |
| `session_ended` | Grund (Sperre, Passwort geändert, Konto gelöscht) | zum Login |

Jede WebSocket-Nachricht ist ein JSON-Objekt mit `type` und den Feldern der Tabelle, z. B. `{"type":"incoming","marchId":12,"attacker":"Max","kind":"ATTACK","arriveAt":1790000000000}`.

**Wichtigste DTOs** (in `shared`, alle `@Serializable`, neue Felder immer mit Standardwert)

- `PlayerState`: serverTime, resources (je Ressource Bestand, Kapazität, geschützte Menge, Rate pro Stunde), buildings (plot, type, level), timers (id, kind, target, startedAt, endsAt, helpRequested, helpCount, helpMax), research (tech, level), troops (type, tier, home, wounded), heroes (hero, level, xp, marchId), items (item, count), marches, base (x, y), protectionUntil, shieldUntil, alliance (id, name, tag, rank oder null), daily (task, progress, target, claimed), achievements (id, completed, claimed), cosmetics (unlocked, skin, frame), maxZombieLevel, unreadReports, power, boss (startsAt, endsAt, x, y, ab dem Erscheinen auch Stärke und Rest), trophyBonuses.
- `MapSnapshot`: width, height, objects, marches. Ein `MapObjectDto` hat id, kind, x, y, level, resType, amount, playerId, playerName, allianceTag, skin, shielded, occupiedByMarchId, trophy.
- `MarchDto`: id, playerId, kind, state, fromX, fromY, toX, toY, departAt, arriveAt, troopCount, heroId. Bei fremden Märschen fehlt heroId, und troopCount ist nur die Gesamtzahl.
- `ReportDto`: id, kind, createdAt, read, payload. Die Payload ist eine sealed Klasse: `BattleReport`, `ScoutReport`, `GatherReport` oder `SystemReport` mit den Inhalten aus Abschnitt 7 und 11.
- `ChatMessageDto`: id, channel, senderId, senderName, frame, text, createdAt, deleted. `ErrorDto`: code, message.

**Fehlercodes**

| Code | HTTP |
| --- | --- |
| `VALIDATION`, auch bei falschem alten Passwort, `INVALID_INVITE` | 400 |
| `NOT_ENOUGH_RESOURCES`, `NOT_ENOUGH_ITEMS`, `NOT_ENOUGH_TROOPS`, `QUEUE_FULL`, `REQUIREMENT_NOT_MET`, `MAX_LEVEL`, `HERO_BUSY`, `MARCH_LIMIT`, `MARCH_SIZE`, `TARGET_INVALID`, `TARGET_SHIELDED`, `ZOMBIE_LEVEL_LOCKED`, `ALLIANCE_FULL`, `ALREADY_IN_ALLIANCE`, `NOT_IN_ALLIANCE`, `ALLIANCE_BLOCKED`, `NAME_TAKEN`, `SERVER_FULL` | 409 |
| `UNAUTHORIZED`, auch bei falschem Login, ohne Hinweis, ob Name oder Passwort falsch war | 401 |
| `FORBIDDEN`, `BANNED`, `MUTED` | 403 |
| `NOT_FOUND` | 404 |
| `CLIENT_OUTDATED` | 426 |
| `RATE_LIMITED` | 429 |
| `INTERNAL` | 500 |

**Versionierung**

- Der Client sendet seinen `versionCode`. Liegt er unter `minClientVersion`, antwortet der Server mit 426 und der Client zeigt den Update-Dialog.
- Liegt er unter `latestClientVersion`, zeigt der Client nach dem Login einen Hinweis mit Download-Link (Android: APK vom Server, Desktop: Release-Seite). Ohne Eintrag in `config.json` ist `latestClientVersion` der `versionCode` des laufenden Servers.
- Der Server kennt zusätzlich eine eingebaute Mindestversion, es gilt der höhere Wert. Version 0.2.0 verlangt Apps ab 0.2.0, weil alte Apps die neuen Helden nicht lesen können, Version 0.4.0 aus demselben Grund wegen des Bosses Apps ab 0.4.0. Apps vor 0.2.0 zeigen den Update-Dialog nur am Anmeldebildschirm, deshalb bekommen sie auf `/api/state` 401 statt 426 und landen dort. Ist umgekehrt der Server älter als die App, sagt die App das und bietet „Erneut versuchen“ an.
- `minClientVersion` wird nur angehoben, wenn sich DTOs inkompatibel ändern. Neue Felder in DTOs sind immer optional mit Standardwert, der Client ignoriert unbekannte Felder.

## 16. Betrieb

Der Server läuft als Fat-JAR mit systemd auf einem Debian-13-Rechner hinter einem Reverse Proxy, ohne Docker. Ob das ein LXC-Container oder ein VPS ist, spielt keine Rolle. Ein Installationsskript richtet ihn mit einem Befehl ein und aktualisiert ihn beim erneuten Aufruf. Alle Programme kommen fertig aus dem GitHub-Release.

**Build unter Linux**

```bash
./gradlew build                                        # alle Module bauen und testen
./gradlew :lwjgl3:run                                  # Desktop-Client starten
./gradlew :server:run --args="--config dev/config.json"  # Server lokal starten
./gradlew :server:buildFatJar                          # ergibt server/build/libs/ruinborn-server.jar
./gradlew :android:assembleRelease                     # ergibt android/build/outputs/apk/release/android-release.apk
./gradlew :lwjgl3:packageDistributionForCurrentOS      # Desktop-Paket mit eingebautem Java für das laufende Betriebssystem
./gradlew :tools:packTextures                          # Texturatlas neu erzeugen
```

`buildFatJar` kommt vom Ktor-Gradle-Plugin, der Dateiname wird dort mit `ktor { fatJar { archiveFileName.set("ruinborn-server.jar") } }` festgelegt.

**Version**

Die Version steht einmal in `gradle.properties` (`ruinborn.versionName`, Format `MAJOR.MINOR.PATCH`, MINOR und PATCH höchstens 99). Der `versionCode` wird daraus berechnet: MAJOR × 10000 + MINOR × 100 + PATCH, also 0.1.0 → 100. Android, Desktop-Client und Server nutzen denselben Wert. Das macOS-Paket trägt den `versionCode` als Version, weil macOS keine Version zulässt, die mit 0 beginnt. Das erste Release ist 0.1.0.

**Release**

Ein auf GitHub veröffentlichtes Release mit dem Tag `v` + `ruinborn.versionName` startet den Workflow `.github/workflows/release.yml`. Er baut und testet alles und hängt diese Dateien an, jeweils mit einer `.sha256`-Datei:

| Datei | Inhalt |
| --- | --- |
| `ruinborn-server.jar` | Server |
| `ruinborn.apk` | signierte Android-App |
| `ruinborn-linux.deb`, `ruinborn-linux.tar.gz` | Desktop-App Linux mit eingebautem Java |
| `ruinborn-windows.msi` | Desktop-App Windows mit eingebautem Java |
| `ruinborn-macos.dmg` | Desktop-App macOS (Apple Silicon) mit eingebautem Java |
| `install.sh` | Installationsskript |

Die Dateinamen enthalten keine Version, deshalb zeigt `https://github.com/nexus421/Ruinborn/releases/latest/download/<datei>` immer auf das neueste Release. Die Desktop-Apps werden je Betriebssystem auf einem eigenen GitHub-Runner gebaut. Sie sind nicht kostenpflichtig signiert: Windows zeigt beim ersten Start eine SmartScreen-Warnung, macOS meldet die App als beschädigt, bis man einmal `xattr -dr com.apple.quarantine /Applications/Ruinborn.app` ausführt.

**App-Signierung (einmalig)**

```bash
keytool -genkeypair -v -keystore ruinborn.jks -alias ruinborn -keyalg RSA -keysize 4096 -validity 10000
```

Der Keystore (Base64) und seine Passwörter liegen als GitHub-Secrets `RUINBORN_KEYSTORE_BASE64`, `RUINBORN_STORE_PASSWORD`, `RUINBORN_KEY_ALIAS` und `RUINBORN_KEY_PASSWORD`. Fehlt eines, bricht der Release ab, statt eine unsignierte App zu veröffentlichen. Der Keystore muss zusätzlich sicher aufbewahrt werden: Ohne ihn lassen sich installierte Apps nicht mehr aktualisieren.

**Einrichtung**

Voraussetzung ist ein Debian-13-Rechner mit systemd und einem installierten Java ab Version 25 (empfohlen: das neueste Amazon Corretto LTS). Das Skript installiert kein Java und legt keine Container an. Als root:

```bash
curl -fsSLO https://github.com/nexus421/Ruinborn/releases/latest/download/install.sh && bash install.sh
```

Beim ersten Aufruf fragt das Skript nach der öffentlichen Adresse (`https://…`), dem Admin-Benutzernamen, der IP des Reverse Proxys (Standard `127.0.0.1`) und dem Port (Standard `8080`). Für Aufrufe ohne Rückfragen gibt es `--public-url`, `--admin`, `--proxy`, `--port` und `--version vX.Y.Z`. Dann legt es den Benutzer `ruinborn` und die Verzeichnisse an, lädt JAR und APK aus dem Release, prüft beide gegen ihre Prüfsumme, schreibt `config.json` mit einem zufälligen Einladungscode, richtet den systemd-Dienst ein, startet ihn und prüft `/api/health`. Am Ende zeigt es das Ziel für den Reverse Proxy, den Einladungscode und den Link zur App.

| Pfad | Inhalt |
| --- | --- |
| `/opt/ruinborn/ruinborn-server.jar` | Programm |
| `/opt/ruinborn/VERSION` | installierte Version |
| `/etc/ruinborn/config.json` | Konfiguration (0640, root:ruinborn) |
| `/var/lib/ruinborn/ruinborn.db` | Datenbank |
| `/var/lib/ruinborn/balance.json` | Balance-Werte, beim ersten Start vom Server geschrieben |
| `/var/lib/ruinborn/backups/` | tägliche Sicherungen und Sicherungen vor Updates |
| `/var/lib/ruinborn/apk/ruinborn.apk` | aktuelle App |

**systemd-Unit** (schreibt das Skript mit dem Pfad, den `command -v java` liefert, meist `/usr/bin/java` über die Alternativen; ein späterer Wechsel auf das nächste Java-LTS bricht die Unit so nicht)

```ini
[Unit]
Description=Ruinborn Game Server
After=network-online.target
Wants=network-online.target

[Service]
User=ruinborn
WorkingDirectory=/var/lib/ruinborn
ExecStart=/usr/bin/java --enable-native-access=ALL-UNNAMED -Xmx512m -XX:+ExitOnOutOfMemoryError -jar /opt/ruinborn/ruinborn-server.jar --config /etc/ruinborn/config.json
Restart=on-failure
RestartSec=5
RestartPreventExitStatus=78
UMask=0077
LimitCORE=0
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ReadWritePaths=/var/lib/ruinborn

[Install]
WantedBy=multi-user.target
```

Exit-Code 78 bedeutet eine fehlerhafte Konfiguration oder `balance.json`; ein Neustart hilft dann nicht. Die Unit gehört dem Skript und wird bei jedem Lauf neu geschrieben. Eigene Anpassungen (z. B. Sandbox-Optionen in unprivilegierten LXC-Containern) gehören in einen Drop-in (`systemctl edit ruinborn`), den das Skript nie anfasst.

**Reverse Proxy**

Der Proxy (Caddy, Zoraxy, Kovexy oder ein anderer) leitet die öffentliche Adresse mit WebSockets an `http://<rechner>:<port>` weiter und hängt die IP des Besuchers an `X-Forwarded-For` an. Der Server beantwortet nur Anfragen von der in `proxy` eingetragenen Adresse und liest die Besucher-IP aus dem letzten Eintrag von `X-Forwarded-For`. Ist `proxy` eine Loopback-Adresse, lauscht der Server nur auf `127.0.0.1`. Sonst lauscht er auf allen Adressen, lässt aber nur den Proxy herein; von Loopback beantwortet er dann nur `/api/health`. Eine Weiterleitung, die die echte Absenderadresse versteckt (Incus-Proxy-Device ohne `nat=true`, `ssh -L`), lässt jede Verbindung wie Loopback aussehen und darf nicht vor dem Server stehen.

Caddy-Beispiel:

```
ruinborn.deine-domain.de {
    encode gzip
    reverse_proxy <rechner>:8080
}
```

`encode gzip` komprimiert vor allem den Kartenabruf (rund 150 KB JSON).

**config.json** (vom Skript erzeugt)

```json
{
  "bindHost": "127.0.0.1",
  "port": 8080,
  "publicUrl": "https://ruinborn.deine-domain.de",
  "proxy": "127.0.0.1",
  "dbPath": "/var/lib/ruinborn/ruinborn.db",
  "balancePath": "/var/lib/ruinborn/balance.json",
  "backupDir": "/var/lib/ruinborn/backups",
  "backupKeep": 14,
  "apkPath": "/var/lib/ruinborn/apk/ruinborn.apk",
  "inviteCode": "zufällige 32 Hex-Zeichen",
  "admins": ["deinBenutzername"],
  "maxPlayers": 50,
  "gameSpeed": 1.0,
  "timezone": "Europe/Berlin",
  "dailyResetTime": "04:00",
  "minClientVersion": 1,
  "logLevel": "INFO",
  "devMode": false
}
```

`apkUrl` in `/api/version` ist `publicUrl` + `/download/ruinborn.apk`. `latestClientVersion` fehlt absichtlich: Ohne den Schlüssel gilt der `versionCode` des laufenden Servers, weil Server und Apps immer gemeinsam veröffentlicht werden. `minClientVersion` wird nur für erzwungene Updates angehoben.

**Lokale Entwicklung**

- `dev/config.json` liegt im Repository. Sie entspricht der Produktivkonfiguration mit diesen Abweichungen: `bindHost` `0.0.0.0`, `proxy` `null` (direkter Zugriff, z. B. vom Emulator oder Handy im LAN), `publicUrl` `http://localhost:8080`, Pfade unter `dev/data/`, `balancePath` `dev/balance.json`, `inviteCode` `dev`, `admins` `["admin"]`, `gameSpeed` 20, `logLevel` `DEBUG`, `devMode` true.
- In Entwicklungs-Builds ist das Server-Feld der Anmeldung mit `ruinborn.serverUrl` (Desktop, `http://localhost:8080`) bzw. `ruinborn.androidServerUrl` (Emulator, `http://10.0.2.2:8080`) vorausgefüllt. Release-Builds lassen es leer.
- Nur der Debug-Build erlaubt unverschlüsseltes HTTP über `android/src/debug/AndroidManifest.xml` mit `android:usesCleartextTraffic="true"`. Release-Builds sprechen ausschließlich HTTPS.

**Backups**

- Der Server sichert sich täglich um 03:30 selbst mit `VACUUM INTO '/var/lib/ruinborn/backups/ruinborn-JJJJ-MM-TT.db'`. Das ist im laufenden Betrieb konsistent. Die 14 neuesten Sicherungen bleiben erhalten.
- Eine vorhandene Sicherung wird nie überschrieben. Nach einem Ausfall oder dem Einspielen einer alten Sicherung legt der Server höchstens eine neue mit dem Datum von heute an, nicht eine je verpasstem Tag (E-90).
- Vor jedem Update kopiert das Skript die Datenbank bei gestopptem Dienst nach `backups/before-update-<alte Version>.db`; die drei neuesten bleiben erhalten.
- Zusätzlich sichert der Hoster den Server bzw. Incus den Container per Snapshot.
- Wiederherstellen: `systemctl stop ruinborn`, die Sicherung nach `ruinborn.db` kopieren, `ruinborn.db-wal` und `ruinborn.db-shm` löschen, `systemctl start ruinborn`. Überfällige Ereignisse holt der Server beim Start nach.

**Updates**

- Server und App: Derselbe Befehl wie bei der Einrichtung lädt das neueste `install.sh` und führt es aus. Das Skript lädt und prüft das neueste Release, während der Dienst noch läuft, stoppt ihn dann, sichert die Datenbank, tauscht JAR und APK aus, startet und prüft `/api/health`. Schlägt das fehl, spielt es die alte JAR und die gesicherte Datenbank zurück, weil Migrationen nur vorwärts laufen. Bricht die SSH-Verbindung ab, während der Dienst steht, läuft das Update trotzdem zu Ende (E-96). Konfiguration und Datenbank fasst ein erfolgreiches Update nicht an. Dieselbe Version erneut aufzurufen prüft nur den Dienst. Eine ältere Version lehnt das Skript ab; ein Downgrade geht nur über eine Sicherung von Hand.
- Spieler: Android zeigt nach einem Update einen Hinweis mit Link auf `/download/ruinborn.apk`, die Desktop-Apps einen Hinweis mit Link auf die Release-Seite. Freunde erlauben einmalig die Installation aus unbekannten Quellen.
- Neue Welt: bei gestopptem Dienst `sudo -u ruinborn java --enable-native-access=ALL-UNNAMED -jar /opt/ruinborn/ruinborn-server.jar --config /etc/ruinborn/config.json --new-world`. Der Befehl legt erst eine Sicherung an, verlangt die Eingabe `NEUE WELT`, löscht alle Spielstände und behält die Konten. Beim nächsten Login erhält jeder Spieler den Startzustand aus Abschnitt 2.
- Monitoring: `GET /api/health` lässt sich in jedes Uptime-Monitoring einhängen.

## 17. Tests und Balancing-Simulation

Alle Spielregeln liegen im `shared`-Modul und sind ohne Server testbar. Eine Simulation prüft vor der Beta, ob das Spieltempo die Zielwerte trifft.

**Automatische Tests** (`./gradlew test`)

| Modul | Prüfgegenstand | Mittel |
| --- | --- | --- |
| shared | Formeln mit Stichproben aus diesem Dokument, z. B. HQ 10 kostet 10.330 Nahrung und dauert 1.273 s | kotlin-test |
| shared | Ressourcen: Kapazitätsgrenze, Materialisierung, Beute und Kisten über der Kapazität | kotlin-test |
| shared | Kampf: Rechenbeispiel aus Abschnitt 7, gleiche Armeen ergeben gleiche Verluste, Konterbonus, Rundengrenze, leere Basis | kotlin-test |
| server | Abläufe: Registrierung, Bau, Uhr vorspulen, `settle`; Marsch, Kampf, Bericht, Heimkehr; Sammelangriff mit 3 Teilnehmern; Schutzregeln; Allianzhilfe; doppelte `X-Request-Id` | ktor-server-test-host, temporäre SQLite-Datei, steuerbare Uhr |
| server | Neustart: überfällige Ereignisse werden in richtiger Reihenfolge nachgeholt | Engine zweimal starten |
| shared | Kampfglück: gleich starke Armeen etwa ausgeglichen, sicherer Sieg ab gut 5 % mehr Truppen, Einschätzung und Verlustspanne | kotlin-test |
| server | Ablehnungen: Jede Regel meldet den richtigen Grund, und der Spielstand bleibt unverändert | steuerbare Uhr, temporäre SQLite-Datei |
| server | Alle Spielwerte aus `balance.json` und die daraus berechneten Kosten, Zeiten und Stärken sind in einer Datei festgehalten. Jede Abweichung lässt den Test scheitern, bis sie bewusst bestätigt ist | `numbers.txt` |
| server | Verträglichkeit: Pfade, Datenformate und gespeicherte Antworten früherer Versionen. Alte Apps und gespeicherte Spielstände bleiben lesbar | eine Datei je Version |
| core | Jede Aktion des Spielers: Der Knopf im Dialog ist da und schickt die richtige Anfrage. Ein neuer Befehl oder Dialog ohne Eintrag lässt den Test scheitern | die echte App ohne Fenster, nachgestellter Server |
| core | Kein Dialog wird breiter als das Display, geprüft mit einem neuen und einem sehr weit ausgebauten Konto | die echte App ohne Fenster |
| server | Migrationen: leere Datenbank und eine Datenbank aus 0.1.1 bis zur aktuellen Version, ohne Verlust von Spielständen | neue Datei je Test |

GitHub Actions führt bei jedem Push `./gradlew build` auf `ubuntu-latest` mit Amazon Corretto 25 aus (actions/setup-java mit distribution corretto und java-version 25).

**Balancing-Simulation**

- `./gradlew :server:runSim` startet die echte Engine mit steuerbarer Uhr und simuliert 60 Tage.
- Drei Spielertypen: Gelegenheit (2 Logins pro Tag), Normal (4) und Aktiv (8).
- Bei jedem Login: Belohnungen abholen, Bauwarteschlangen füllen (erst HQ-Voraussetzungen, dann Produktion, dann Militär), Forschung und Ausbildung starten, die höchsten erlaubten Zombies angreifen, freie Märsche sammeln lassen. Ein Login dauert 10 Minuten: Kurze Bauten werden währenddessen fertig oder beschleunigt, danach wird die Warteschlange neu gefüllt.
- Ausgabe: `sim-result.csv` mit Tag, Spielertyp, HQ-Stufe, Macht und Ressourcenbeständen.
- Zielwerte für den Normal-Spieler: HQ 10 nach 7 bis 11 Tagen, HQ 15 nach 14 bis 21 Tagen, HQ 20 nach 25 bis 36 Tagen. Der Gelegenheitsspieler darf bis HQ 20 höchstens 50 % langsamer sein.
- Das Tempo bis HQ 100 (rund 5 Jahre) schätzt `python3 tools/balance/longrun.py` in Sekunden. Alle Spielwerte kommen aus `balance.json`. Die echte Engine ist bis HQ 26 langsamer als dieses Modell (Normal-Spieler rund 20 %), die Schätzung ist also eher die Untergrenze. Das wöchentliche Geschenk für den Zombieangriff bringt HQ 100 darin rund zwei Prozent früher, wenn man jeden Zombieangriff schafft.
- Bei Abweichungen werden nur Werte in `balance.json` geändert und die Simulation erneut ausgeführt, bis alle Zielwerte passen.

**Testspieler der Zombie-Säuberung**

- `./gradlew :server:siegeSim` lässt Testspieler je HQ-Stufe viele Läufe spielen und zeigt Wellen, Dauer und den Anteil jedes Turms am Schaden. Wer mehr HQ hat, muss im Mittel weiter kommen, das prüft auch ein Test.
- `./gradlew :server:rehearseAlarms` spielt die 24 Zombieangriffe für jede HQ-Stufe durch und stellt sie so ein, dass ein mittelmäßiger Spieler sie fast immer und ein unsicherer meistens schafft, auch wenn die Mauer eine Stufe zurückliegt. Nach jeder Änderung an den Zahlen der Zombie-Säuberung muss das neu laufen, `SiegeAlarmTest` prüft es.
- Geänderte Zahlen beenden alle offenen Läufe. Geänderte Regeln brauchen eine neue Regelnummer und neu aufgezeichnete Läufe.

`runSim` ist ein Gradle-Task vom Typ `JavaExec` im `server`-Modul mit der Hauptklasse `bayern.kickner.ruinborn.server.sim.SimMainKt`. Er nutzt eine temporäre Datenbank und die `balance.json` aus `dev/`.

**Manuelle Tests**

- Lokal: Server mit `gameSpeed` 20 und `devMode` an, dazu mehrere Desktop-Clients mit Testkonten.
- Danach Test auf echten Android-Geräten und zwei Wochen Beta mit Freunden (Meilenstein M6).

**Grenzfälle mit Pflicht-Test**

| Fall | Erwartetes Verhalten | Test |
| --- | --- | --- |
| Server stürzt ab oder startet neu, während Märsche laufen | überfällige Ereignisse werden nach dem Start in Reihenfolge ihrer Fälligkeit verarbeitet, als wäre nichts passiert | Engine zweimal starten |
| Zwei Märsche erreichen dasselbe Ziel in derselben Millisekunde | Verarbeitung nach Marsch-ID; der zweite findet ein verändertes oder ungültiges Ziel | Servertest |
| Client sendet denselben Befehl doppelt (Doppeltipp, Timeout) | genau eine Ausführung, beide Antworten gleich | Idempotenztest |
| Verbindung bricht ab: vor dem Befehl, vor der Antwort, mitten im Laden, stumm oder im Hintergrund | nichts geht verloren, nichts passiert doppelt, danach ist alles aktuell | `ConnectionTest` mit echtem Client und störbarer Leitung |
| Spieler war tagelang offline, mehrere Timer sind fertig, das Lager ist voll | `settle` arbeitet die Timer der Reihe nach ab, Produktion stoppt exakt an der Kapazität | shared-Test |
| Tagesreset am Tag der Zeitumstellung in `Europe/Berlin` | Reset genau einmal um 04:00 Ortszeit, berechnet mit `ZonedDateTime` | steuerbare Uhr an beiden Umstellungstagen |
| Angriff auf eine Basis ohne Truppen und ohne plünderbare Ressourcen | Sieg ohne Kampf, Beute 0, keine Division durch 0 | shared-Test |
| Spieler verlässt die Allianz mit wartendem Sammelangriff-Marsch und stationierter Verstärkung | beide Märsche kehren heim, offene Geschenke verfallen | Servertest |
| Boss verschwindet, während Märsche unterwegs sind oder ein Sammelangriff wartet | Märsche kehren ohne Verluste um, der Sammelangriff wird abgesagt | Servertest |
| Eine alte Welt bekommt den Kachelplan, Basen stehen auf Straßen, Märsche sind unterwegs | alles Falsche zieht einmal um, Märsche folgen ihrem Ziel und behalten ihre Zeit | `ArrangeWorldTest` |
| Aufwerten wird abgebrochen, während weitere Einheiten derselben Stufe ausgebildet wurden | die Einheiten kommen in der alten Stufe zurück, keine geht verloren, keine entsteht | `UpgradeTest` mit zufälliger Folge |
| Etwas wird falsch übereinander gezeichnet, oder eine Mauer hat ein Loch | fällt beim Bauen auf, für alle Ausbaustufen, Festungen und die ganze Karte | `BasePictureTest`, `WorldPictureTest` |
| Zombie-Säuberung: zweites Gerät, geänderte Zahlen, doppelte oder verspätete Meldung, unsinnige Züge | der Lauf endet mit einer klaren Meldung, Rekord und besiegte Zombies zählen genau einmal, die Engine wartet nie | `SiegeRunTest`, `SiegeRefereeTest` |
| Zombie-Säuberung: veränderte App rechnet voraus, ändert Gemeldetes oder meldet zu früh | sie kennt höchstens den nächsten Abschnitt, Gemeldetes bleibt, zu frühe Meldungen warten; ehrliche Spieler merken nichts | `SiegeCheatTest` |
| Zombieangriff: Server aus, während er läuft, oder rund um sein Ende | das Ende verschiebt sich um die Zeit, niemand wird deshalb verwundet | `AlarmPlanTest` |
| Zombieangriff: Sieg doppelt gemeldet, kurz nach dem Ende oder viel zu spät | genau ein Ausgang, genau ein Geschenk; bis 30 Minuten nach dem Ende zählt ein Versuch, der vorher begann | `AlarmOutcomeTest` |
| Zombieangriff: kein Lazarett, volles Lazarett oder alle unterwegs | weniger oder keine Verwundeten, ein Bericht, der dazu passt | `AlarmOutcomeTest` |
| Klogger auf Android | nur `logToCustom` wird konfiguriert, keine anderen Ziele wie Loki | manuell auf dem Gerät |

## 18. Meilensteine

v1.0 entsteht in sieben Meilensteinen. Jeder endet mit einem spielbaren, getesteten Stand, und der nächste beginnt erst nach erfülltem Abnahmekriterium.

| Meilenstein | Inhalt | Abnahmekriterium |
| --- | --- | --- |
| M0 Grundgerüst | Projekt per gdx-liftoff (Kotlin, Android, LWJGL3, KTX), Module `shared`, `server`, `tools` ergänzt, `libs.versions.toml`, GitHub Actions, Laden und Prüfen von Konfiguration und `balance.json`, Migrationen, `/api/health`, `/api/version` | `./gradlew build` grün; Server startet mit leerer Datenbank; Desktop-Client zeigt den LoginScreen |
| M1 Konto und Basis | Registrierung, Login, Sitzungen, Engine mit `settle`, Ressourcen, alle Gebäude und Bauplätze, 2 Bauwarteschlangen, Abbrechen, Beschleuniger, BaseScreen mit Platzhaltergrafik, obere Leiste, Timer-Leiste | Bei `gameSpeed` 20 ist HQ 1 bis 5 spielbar; ein Serverneustart verliert nichts; Formeltests grün |
| M2 Militär und Fortschritt | Ausbildung, Lazarett, Heilen, Forschung, Helden, Items, Inventar, Tagesaufgaben, Erfolge | Alle zugehörigen Dialoge bedienbar; Tagesreset mit steuerbarer Uhr getestet |
| M3 Karte und PvE | Kartenerzeugung, Spawn, MapScreen, Märsche, Kampf, Zombies, Sammeln, Berichte, Umzug, WebSocket-Ereignisse | Zombies Stufe 1 bis 5 besiegbar; Sammeln mit Heimkehr; Rechenbeispiel aus Abschnitt 7 als Test grün |
| M4 PvP und Allianzen | Angriffe auf Basen und Sammelmärsche, Beute, Aufklärung, alle Schutzmechanismen, Allianzen mit Rängen, Hilfe, Verstärkung, Welt- und Allianzchat | Zwei Testkonten greifen sich gegenseitig an; alle Schildregeln durch Servertests abgedeckt |
| M5 Sammelangriffe und Abschluss | Sammelangriffe, Nester, Allianzgeschenke, Ranglisten, Kosmetik, Admin-Befehle, Audit-Log, Backups, APK-Verteilung, Update-Hinweis, Deployment | Nest Stufe 1 mit 3 Konten besiegt; Sicherung und Wiederherstellung einmal durchgespielt; Server läuft im Incus-Container hinter Caddy |
| M6 Beta und Balancing | Simulation bis zu den Zielwerten, Beta mit 3 bis 5 Freunden über 2 Wochen, Fehlerbehebung | Keine offenen Fehler, die das Spielen blockieren; Simulationsziele erreicht; Ergebnis ist Version 1.0 |

Für jeden Meilenstein entsteht vor Beginn ein eigener Umsetzungsplan mit dem Skill superpowers:writing-plans: Aufgaben, betroffene Dateien, Tests. Dieses Konzept ist dafür die verbindliche Vorlage. Weicht die Umsetzung davon ab, wird das Konzept zuerst angepasst.

Nach v1.0 folgt v1.1 mit Push-Benachrichtigungen über ntfy und UnifiedPush (ohne Firebase), Sound und weiteren Events.

## 19. Entscheidungsprotokoll

Jede Frage, die beim Konzept offen war, ist hier entschieden und begründet.

| Frage | Entscheidung | Begründung |
| --- | --- | --- |
| Engine | LibGDX mit KTX | stabil, große Community, Android im Fokus, iOS später über MobiVM möglich |
| Kaufbare kleine Boni | nein, nur Kosmetik | kleine Boni sind der Einstieg in Pay-to-win |
| Premium-Währung | keine | jede Premium-Währung wird zum Wechselkurs für Vorteile |
| Zweite Bauwarteschlange | für alle kostenlos, ab HQ 10 eine dritte (E-66) | beim Vorbild ein Bezahlvorteil |
| Ausdauer oder Energie | keine | Marschlimit, Verluste und Heilkosten begrenzen; ob das bei den kurzen Marschzeiten reicht, zeigt die Beta (E-61) |
| Truppenunterhalt | keiner | KISS; Ressourcen begrenzen die Armee bereits über die Kosten |
| Zufall im Kampf | ±5 % Schaden je Seite (E-63) | nur bei fast gleich starken Armeen offen, sonst entscheidet die Kampfkraft |
| Heldenerwerb | feste Freischaltung über HQ | kein Glücksspiel |
| Truppen entlassen | nicht möglich | weniger Sonderfälle |
| Truppen aufwerten | ja, für den Unterschied in Kosten und Zeit (E-129) | sonst stehen alte Truppen für immer nutzlos herum |
| Gebäude während des Ausbaus | voll nutzbar, mit alter Stufe | weniger Sonderfälle |
| Abbrechen von Timern | 50 % Erstattung | verhindert das Verstecken von Ressourcen vor Plünderung |
| Kampfverluste | Lazarett bis voll, Rest tot, überall gleich | eine einzige Regel |
| Zombie-Belohnungen | sofort, ohne Traglast-Grenze | einfacher, PvE fühlt sich lohnend an |
| Kartengröße | 100 × 100, Basis belegt 1 Feld | reicht für 50 Spieler, ganze Karte in einem Abruf |
| Maximale Spielerzahl | 50, in der Konfiguration änderbar | passt zu Kartengröße und Zielgruppe |
| Nebel des Krieges | keiner | einfacher und für Freunde transparent |
| Basislayout | feste Plätze in Vierteln hinter einer Mauer (E-72) | eine Basis soll wie ein Ort aussehen, nicht wie eine Tabelle |
| Kommunikation | HTTP für Befehle, WebSocket nur für Hinweise | mit `curl` testbar, robust bei Verbindungsabbrüchen |
| Nebenläufigkeit | ein einziger Schreib-Thread | Spiellogik muss ohnehin der Reihe nach laufen; keine Sperren, keine Race Conditions |
| Datenbank | SQLite im WAL-Modus, kein Cache | Leser blockieren den Schreiber nicht; Last liegt weit unter der Kapazität; eine Datei, einfache Backups |
| Datenbankzugriff | Exposed (nur DSL), eigene SQL-Migrationen | typsicher bei 36 Tabellen; späterer Wechsel zu PostgreSQL wäre nur eine Treiberfrage |
| Datenbankverbindungen | je Transaktion eine neue Verbindung, getrennt nach Schreiben und Lesen | kein Verbindungspool nötig, SQLite öffnet Verbindungen schnell |
| Timer | lazy per `settle`, nur Weltereignisse geplant | wenig Ereignisse, exakte Produktion |
| Engine-Schleife | Wecker-Job sendet `Wakeup` in den Befehlskanal | `select` mit `onTimeout` ist experimentelle API; so gehen keine Befehle verloren |
| Logging | Klogger, SLF4J-Brücke für Ktor | eigene Bibliothek, keine weitere Logging-Bibliothek |
| Passwort-Hashing | gesalzener, iterierter SHA-256 aus KotNexLib, Format mit Versionspräfix | reicht für einen privaten Server; späterer Wechsel beim Login möglich |
| Vergessenes Passwort | Admin-Befehl `/password`, eigene Änderung in den Einstellungen | kein E-Mail-Versand nötig |
| Konten löschen | selbst in der App mit Passwort und Name, sonst nach 120 Tagen ohne Login (E-70) | jeder entscheidet selbst über sein Konto |
| HTTP-Client-Engine | OkHttp auf Android, CIO auf dem Desktop | OkHttp ist auf Android der robuste Standard; die Client-API bleibt gleich |
| Ktor-Server-Engine | CIO statt Netty | weniger Abhängigkeiten, HTTP/2 und HTTP/3 werden nicht gebraucht |
| Schriften | beim Build erzeugte Bitmap-Schriften | kein FreeType in der App, gleiche Qualität |
| Push-Benachrichtigungen | erst v1.1 über ntfy | kein Google-Zwang, selbst hostbar |
| Echtgeld | nicht in v1 | privates Projekt |
| Plattform | Android im Hochformat | wie beim Vorbild; iOS erst bei großem Erfolg |
| Sprache | Deutsch, Texte übersetzbar abgelegt | Zielgruppe; weitere Sprachen ohne Umbau |
| Registrierung | nur mit Einladungscode, Admins erstellen eigene in der App (E-71) | privater Server, ohne Zugriff auf den Server verwaltbar |
| Schilde | jederzeit aktivierbar, auch bei laufendem Angriff | Freunde sollen sich nicht gegenseitig vergraulen |
| Beschleuniger bei `gameSpeed` | Wirkung durch `gameSpeed` geteilt | Testserver behält die Proportionen |
| Java | Amazon Corretto 25 als Toolchain und auf dem Server, Bytecode JVM 17 für Android-Module | aktuelles LTS, Standard in deinen Projekten |
| Name und Paket | Ruinborn (Arbeitstitel), `bayern.kickner.ruinborn` | eigener Name ohne Bezug zum Vorbild |
| Grafik | SVG-Platzhalter von Claude, gepackt mit TexturePacker | sofort spielbar, später austauschbar |
| Umsetzungsweg | je Meilenstein ein eigener Plan mit superpowers:writing-plans | kleine, prüfbare Schritte; das Konzept bleibt die Vorlage |

## 20. Änderungen bei der Umsetzung (30.09.2026)

Die Umsetzung folgt diesem Konzept. Wo sie bewusst abweicht oder eine offene Frage entscheiden musste, ist das hier
festgehalten; Begründungen stehen in `docs/DECISIONS.md` (Nummern ab E-01).

| Abschnitt | Änderung |
| --- | --- |
| 12, 13 | Kotlin-Multiplatform-Projekt: `shared` und neues Modul `client` (HTTP, WebSocket, Zustand) liegen in `commonMain`, vorerst nur mit JVM-Ziel; das Modul `android` ist wie in Abschnitt 13 vorhanden (E-01, E-02). |
| 12, 13 | Android: compileSdk 37 statt des gdx-liftoff-Werts, weil OkHttp 5.5 aus Ktor 3.6 das verlangt; targetSdk 36, damit Server im Heimnetz unter Android 17 erreichbar bleiben (E-54); kein Shrinking; `:android` wird nur mit vorhandenem Android SDK eingebunden; Zurück-Taste schließt Dialoge bzw. führt von der Karte zur Basis (E-25 bis E-27). |
| 12 | Grafik: isometrische Assets (Rauten 128 × 64) statt flacher SVG-Platzhalter; Basis und Karte werden isometrisch gezeichnet, `base_layout.json` enthält Kacheln; fehlende Sprites mit dem Python-Generator unter `tools/sprites/` ergänzt, `svg2png.sh` entfällt; Kartenzoom 0,5–3,0 (E-05). |
| 12 | Nachrichten werden per Tippen (statt langem Drücken) gemeldet bzw. gelöscht; Desktop-Startoptionen für Profile, automatischen Login und Bildschirmfotos. |
| 13 | Versionen: Gradle 9.8.0, Klogger 0.2.0, KotNexLib 4.4.1, Exposed 1.5.0, KTX 1.14.2-rc2 (neue Gruppe `io.github.quillraven.libktx`) (E-04). Logging in `commonMain` über eine kleine Fassade, verbunden mit Klogger (E-03). |
| 13 | Standard-Balance liegt in `shared/balance/balance.json` und wird eingebettet (E-06); zusätzliche Schlüssel `timers` und `reports`, Konter-Tabelle und Lazarett-Reihenfolge in `combat` (E-08). |
| 3, 14 | **Korrektur:** Ressourcenbestände sind Kommazahlen; Bruchteile verfallen nicht mehr bei jeder Materialisierung, weil sonst bei häufigen Aktionen keine Produktion ankäme (E-07). |
| 13, 14 | Zusätzliches Ereignis `SHIELD_END` (E-09); alle ID-Spalten mit `AUTOINCREMENT` (E-14). |
| 5, 7, 8 | PvP-Erfahrung zählt alle Verluste der Gegenseite (E-10); eine eigene PvP-Aktion beendet jeden laufenden Schild außer dem Inaktivitätsschild (E-11); Aktivität bemisst sich am letzten Abruf des Spielstands (E-17). |
| 9 | Laufzeit eines Sammelangriffs mit dem Logistik-Bonus des Starters; Teilnehmer müssen strikt vor dem Start ankommen (E-18). |
| 13, 15 | Registrierung eigenes Rate-Limit 10/min je IP (E-15); `X-Forwarded-For` zählt nur von Proxys im eigenen Netz (E-28); `X-Request-Id` und `X-Client-Version` optional (E-16); Kartenmärsche in öffentlicher Sicht (E-12); `passwordIterations` konfigurierbar (E-13); `PlayerState` enthält zusätzlich `incoming`, `limits`, `gameSpeed` u. a. |
| 16 | systemd startet Java mit `--enable-native-access=ALL-UNNAMED`; `--new-world` beendet auch alle Sitzungen (E-19). |
| 17 | Simulation vorhanden; mit den Startwerten erreicht der Normal-Spieler HQ 10/15/20 an Tag 9/17/30. Das Feintuning erfolgt in M6 mit Beta-Daten (E-20). |

**Änderungen vom 21.12.2026: Release und Installation** (E-29 bis E-35)

| Abschnitt | Änderung |
| --- | --- |
| 12 | Die Server-Adresse gibt der Spieler bei der Anmeldung ein; der Sitzungstoken gehört zu genau einem Server und wird beim Serverwechsel verworfen. Eine App funktioniert damit mit jedem Server (E-29). |
| 13, 15, 16 | Neuer Schlüssel `proxy` (Standard `127.0.0.1`): Der Server antwortet nur dem Proxy, liest die Besucher-IP aus dem letzten Eintrag von `X-Forwarded-For` und beantwortet von Loopback bei entferntem Proxy nur `/api/health`. Ersetzt die Regel „Proxys im eigenen Netz“ aus E-28 (E-30). |
| 13, 15 | `versionCode` wird aus `ruinborn.versionName` berechnet; `latestClientVersion` ist optional und entspricht ohne Eintrag dem `versionCode` des Servers (E-31). |
| 13, 16 | Ein GitHub-Release baut und hängt Server-JAR, signierte APK, Desktop-Apps für Linux, Windows und macOS mit eingebautem Java und das Installationsskript an. Keine kostenpflichtige Signatur, macOS nur Apple Silicon (E-32). |
| 16 | Einrichtung und Update über `install.sh` auf Debian 13 (LXC oder VPS); Java ab 25 muss vorhanden sein; kein Container wird angelegt; fehlgeschlagene Updates spielen JAR und Datenbank zurück; kein Downgrade (E-33). |
| 16 | `balance.json` liegt unter `/var/lib/ruinborn`, weil `/etc` für den abgesicherten Dienst schreibgeschützt ist (E-34). |
| 16 | Fehlerhafte Konfiguration oder `balance.json` beenden den Server mit Exit-Code 78; systemd startet dann nicht endlos neu (E-35). |

**Änderungen vom 21.12.2026: Fairness-Paket** (E-36 bis E-44)

| Abschnitt | Änderung |
| --- | --- |
| 8 | Angriffsgrenze: unter HQ 15 höchstens 5 Stufen Abstand für Angriff, Aufklärung, Angriffe auf Sammelmärsche und Sammelangriffe (stärkster Teilnehmer), erneut geprüft bei Ankunft. Verstärkungen sind nicht begrenzt (E-36). |
| 8, 11 | Offline-Schild nach 7 Tagen ohne Login statt Inaktivitätsschild ohne Ende; er fällt 60 Tage nach dem letzten Login. Konten ohne Login seit 120 Tagen werden gelöscht, außer Admins; bei Sperren zählt das Ende der Sperre bzw. der Beginn einer Dauersperre (E-37). |
| 10 | Schilde 1 h, 8 h, 1 Tag, 3 Tage, 7 Tage; seltene Drops, Erfolge, zwei 7-Tage-Schilde zum Jahresanfang, 1 und 3 Tage nur im Shop (E-38). |
| 9 | Allianz-Fortschritt in fünf Kategorien durch Spenden; 5 bis 10 Plätze (E-39). |
| 10 | Ehrenabzeichen und Shop mit Wochenlimit für Schilde (E-40). |
| 1, 8, 11 | `/gift` an alle Spieler; `/shield` entfällt, Admins geben Einzelnen nichts mehr (E-41). |
| 2, 8, 9 | Neulingsschutz 7 Tage oder bis HQ 10, Allianzen starten mit 5 Plätzen (E-42). |
| 11, 12, 15, 16 | Serverregeln: Datei `rulesPath`, Bestätigung bei der Registrierung, lesbar in der App (E-43). |
| 14 | Neue Spalten und Tabellen direkt in `V001__init.sql`, keine Migration vor dem ersten Release 0.1.0; Datenbanken aus Vorabversionen sind nicht kompatibel (E-44). |
| 5, 8, 10 | Nach der Abschlussprüfung: Jeder Befehl zählt als Aktivität, eine eigene PvP-Aktion beendet auch den Offline-Schild (E-11, E-17); `/unban` startet die 120 Tage neu (E-37); Abzeichen aus Sammelangriffen nur nach echtem Kampf, Kampf-Abzeichen höchstens 50 pro Tag (E-40). |

**Änderungen vom 22.12.2026: Langes Spiel** (E-45 bis E-53)

| Abschnitt | Änderung |
| --- | --- |
| 3, 4, 5 | Gebäude bis Stufe 100, Forschung bis 50, Helden bis 100. Ab der alten Maximalstufe wachsen Kosten, Dauer und Ertrag linear, Prozentboni nur noch zu einem Fünftel (E-45). |
| 3 | HQ-Ausbau verlangt alle festen Gebäude höchstens 5 Stufen darunter (E-46). |
| 6, 9, 10 | Zombies und Nester geben Vorratskisten statt direkter Rohstoffe, Glücksfund, gemeinsamer Nest-Topf: voller Anteil für die größte Kampfkraft, alle anderen im Verhältnis dazu, zusammen höchstens 3 Anteile (E-47). |
| 6 | Monster geben fast nur kleine Beschleuniger (E-48). |
| 6 | Felder bis Stufe 10, ab Stufe 5 nur mit eigener Produktion derselben Ressource (E-49). |
| 6 | Zombies bis Stufe 50, Nester bis 10; der Spawn füllt die seltenste Stufe auf, nachts wandert ein Fünftel der Kartenobjekte (E-50). |
| 5, 10 | Truppen T6 bis T8, Meilensteine alle 10 HQ-Stufen mit neuen Skins und Rahmen (E-51). |
| 2, 8 | Aufholbonus ersatzlos entfernt (E-52, ändert E-42). |
| 17 | Die Simulation hält alle Gebäude auf Stand; das Langzeitmodell `tools/balance/longrun.py` schätzt das Tempo bis HQ 100. Neue Zielwerte für HQ 10, 15 und 20, Gelegenheitsspieler höchstens 50 % langsamer statt 30 % (E-53). |

**Änderungen vom 22.12.2026: Allianz-Gebiete** (E-55 bis E-58)

| Abschnitt | Änderung |
| --- | --- |
| 1, 6, 9 | Neun feste Außenposten mit Gebiet und Bonus für die ganze Allianz, höchstens 3 je Allianz (E-55). |
| 8, 9 | Kampfzeit täglich 18 bis 21 Uhr, ein Angriff je Allianz, Außenposten und Abend, gestartet von Anführer oder Offizieren (E-56). |
| 7, 9 | Neue Marschart Besatzung, wöchentliche Horde mit steigender Bedrohung (E-57). |
| 10 | Umzugsgutscheine auch für HQ 10, HQ 15 und die erste Eroberung sowie im Shop (E-58). |

**Änderungen vom 22.12.2026: Balance-Datei** (E-59)

| Abschnitt | Änderung |
| --- | --- |
| 13 | `balance.json` auf dem Server enthält nur noch die eigenen Änderungen des Betreibers, der Rest kommt aus dem Programm (E-59, ändert E-06). |

**Änderungen vom 24.12.2026: Displayränder** (E-60)

| Abschnitt | Änderung |
| --- | --- |
| 12 | Bedienelemente halten Abstand zu Kameraaussparung und abgerundeten Displayecken (E-60). |

**Änderungen vom 24.12.2026: Marschzeit** (E-61)

| Abschnitt | Änderung |
| --- | --- |
| 5, 7 | Märsche brauchen 3 bis 5 statt 20 bis 30 Sekunden pro Feld, Aufklärung 2 statt 10 (E-61). |
| 19 | Begründung für „keine Ausdauer“ angepasst (E-61). |

**Änderungen vom 25.12.2026: Version 0.2.0 nach dem ersten Spieltest** (E-62 bis E-76)

| Abschnitt | Änderung |
| --- | --- |
| 4, 5, 7 | Märsche brauchen ohne Forschung 6 bis 12 Sekunden pro Feld, mit voller Logistik ein Viertel davon. Logistik zählt bis Stufe 50 voll (E-62, ändert E-61). |
| 1, 7 | Kampfglück ±5 % je Seite, im Bericht sichtbar (E-63). |
| 5, 6, 12 | Kampfkraft überall sichtbar, bei Zombies mit Einschätzung und Verlustspanne (E-64). |
| 6 | Belohnung für den ersten Sieg über jede Zombiestufe (E-65). |
| 2, 6, 10 | Mehr Umzugsgutscheine, dafür 5 Minuten Sperre nach einem Angriff auf Spieler (E-65). |
| 5 | Sieben Helden mit neuen Namen, weiter über das ganze Spiel verteilt (E-66). |
| 3 | Dritte Bauwarteschlange ab HQ 10 (E-66). |
| 10 | Geschenke bei jeder HQ-Stufe direkt ins Inventar, besonders groß bei 50, 75 und 100; sie ersetzen die Belohnungen der HQ-Erfolge (E-67). |
| 9, 10 | Spenden kosten ein Viertel, dafür 20 am Tag, doppelt so viele nötig und 1 Abzeichen (E-68). |
| 12 | Dialoge von unten, Tippen daneben schließt; Kacheln mit Neuigkeiten; Schutz und Warteschlangen besser sichtbar; Spielhilfe (E-69). |
| 11, 15, 19 | Konto selbst löschen (E-70). |
| 11, 13, 14, 15 | Verwaltung in der App und eigene Einladungscodes (E-71). |
| 12 | Basis in acht Stufen, Gebäude verändern sich, Zoom, Tag und Nacht, Akku sparen (E-72). |
| 7, 12, 15 | Weltkarte als Landschaft, sichtbare Kämpfe (E-73). |
| 13, 14, 15 | Erste Migration V002, eingebaute Mindestversion der App (E-74). |
| 7 | Rundengrenze 500 statt 20, damit bei hohen Truppenstufen nicht immer der Verteidiger gewinnt (E-75). |
| 12, 15, 17 | Verhalten bei Verbindungsabbrüchen genauer festgelegt (E-76). |

**Änderungen vom 26.12.2026: Rückmeldungen zu 0.2.0** (E-77 bis E-86)

| Abschnitt | Änderung |
| --- | --- |
| 10, 15 | Vorratskisten wieder einzeln öffnen, dazu alle Kisten auf einmal (E-77). |
| 12 | Fabrik und Sammelpunkt haben die Plätze getauscht (E-78). |
| 12, 17 | Dialoge werden nie breiter als das Display. Tests bedienen die echte App (E-79). |
| 12 | Große Zahlen werden mit k und M gekürzt (E-80). |
| 12 | Ein freies Labor zählt nicht mehr zu den Neuigkeiten bei „Mehr“ (E-81). |
| 17 | Tests halten Spielwerte und Datenformate fest und prüfen jede Ablehnung (E-82). |
| 12 | Die Nacht dauert volle zwölf Stunden, es wird erst ab 8:00 hell (E-83). |
| 12 | Hinweise öffnen den Tab, um den es geht (E-84). |
| 5, 12 | Handbücher einzeln oder alle auf einmal geben (E-85). |
| 12 | Sammelmärsche zeigen, was sie sammeln (E-86). |

**Änderungen vom 27.12.2026: Sicherheit** (E-87 bis E-89)

| Abschnitt | Änderung |
| --- | --- |
| 13 | Höchstgrößen für Anfragen und WebSocket-Nachrichten, Ktor 3.6.3, neue Bibliothek `ktor-server-body-limit` (E-87). |
| 13 | IPv6 zählt je /64-Netz, Grenze für falsche Anmeldungen je Name, Grenze beim Ändern des Passworts, gleiche Dauer bei unbekannten Namen (E-88). |
| 11, 15 | Wer nicht mehr in `admins` steht, verliert die Rolle. Passwortänderung und Abmeldung trennen auch den WebSocket (E-89). |

**Änderungen vom 27.12.2026: Zweite Durchsicht** (E-90 bis E-92)

| Abschnitt | Änderung |
| --- | --- |
| 13, 16 | Sicherungen überschreiben sich nie, verpasste werden nur einmal nachgeholt (E-90). |
| 11 | Konten ohne Anmeldung nach einer neuen Welt werden nach 120 Tagen gelöscht. Sperren geht auch vor der ersten Anmeldung (E-91). |
| 8, 9, 13 | Was fertig wird, während ein Spieler offline ist, zählt sofort: für seine Verstärkungen, die Angriffsgrenze und die Karte (E-92). |

**Änderungen vom 27.12.2026: Allein spielbar** (E-93 bis E-95)

| Abschnitt | Änderung |
| --- | --- |
| 6, 7, 9 | Außenposten der Zombies lassen sich auch direkt mit einem einzelnen Marsch angreifen (E-93). |
| 6, 9 | Die Bedrohung endet je nach Außenposten bei 3, 5 oder 8 statt bei 15. Ein Außenposten lässt sich dadurch auf Dauer halten (E-94, ändert E-57). |
| 9, 10 | „Kamerad“ zählt auch Spenden, eine abgewehrte Horde zählt als Verteidigung, „Nächstes Ziel“ bleibt nicht mehr an der Aufklärung hängen (E-95). |

**Änderungen vom 27.12.2026: Updates** (E-96)

| Abschnitt | Änderung |
| --- | --- |
| 16 | Einrichtung und Update sind derselbe eine Befehl. Ein Verbindungsabbruch lässt den Server nicht mehr stehen (E-96). |

**Änderungen vom 27.12.2026: Rückmeldungen zu 0.3.0** (E-97 bis E-100)

| Abschnitt | Änderung |
| --- | --- |
| 10 | Alle Vorratskisten einer Größe auf einmal öffnen (E-97). |
| 7, 12, 14, 15 | Notfall-Rückruf ab HQ 10: Angriffs- und Sammelmärsche sind in 3 Sekunden zu Hause (E-98). |
| 12 | Das Lazarett in der Basis zeigt Verwundete und warnt, wenn der Platz knapp wird (E-99). |
| 12 | Der Wert in der oberen Leiste heißt „Macht“ statt „Kampfkraft“ (E-100). |

**Änderungen vom 28.12.2026: Prüfung von Code und Spiel** (E-101 bis E-118)

| Abschnitt | Änderung |
| --- | --- |
| 9, 11, 13 | Zeit, in der der Server aus ist, zählt nicht als Abwesenheit (E-118). |
| 10 | Höchstens 30 Abzeichen am Tag für Allianzhilfe (E-101), Kampf-Abzeichen nur für echte Kämpfe (E-105). |
| 8 | Erholungsschild nur nach Niederlagen, die wehgetan haben (E-102). Kein Schild-Item, solange ein eigener Angriff auf Spieler hinläuft (E-103). |
| 8 | Die Angriffsgrenze unter HQ 15 gilt in beide Richtungen (E-104, ändert E-36). |
| 9, 10 | Eine voll ausgebaute Allianz nimmt weiter Spenden an (E-106). |
| 5 | Es verteidigt der Held, der den Truppen zu Hause am meisten hilft (E-107). |
| 6, 13 | Neue Nester alle 4 Stunden zu festen Uhrzeiten (E-108). |
| 9, 11, 12 | Die Anführung geht nur an Aktive; weitere kleine Fehler (E-109). |
| 16 | Eine abgebrochene Sicherung gilt nicht als Sicherung (E-110), ein doppeltes oder abgebrochenes Update behält den Rückweg (E-116). |
| 5, 7 | Konterbonus 50 % statt 25 %, Fahrzeuge 110 statt 120 Lebenspunkte. Damit schlägt jeder Typ den, den er kontert (E-111). |
| 12, 15 | Bestand bleibt aktuell, Angriffe auf Sammelmärsche nennen das Feld (E-112), Hinweise auf Sammelangriffe und Beitrittsanfragen (E-113), Ausweg, wenn App und Server nicht zusammenpassen (E-114). |
| 12 | Marsch-Dialog mit Empfehlung, festen Knöpfen und den Stärken der Helden (E-115). |
| 5 | Hermes gibt 4 % statt 1 % Marschtempo je Stufe (E-117). |

**Änderungen vom 28.12.2026: Felder, Zombiestufen und Boss** (E-119 bis E-124)

| Abschnitt | Änderung |
| --- | --- |
| 6 | Felder mit weniger als 30 % Vorrat verschwinden, wenn niemand sie nutzt (E-119). |
| 7, 8 | Zwei Sammelmärsche kämpfen um ein Feld, der Sieger sammelt weiter (E-120). |
| 6 | Warnung vor dem Angriff, wenn der Platz im Lazarett nicht reicht (E-121). |
| 6, 10, 14 | 30 statt 50 Zombiestufen. Stufe 1 bis 20 bleiben, 21 bis 30 ersetzen 21 bis 50 (E-122, ändert E-50). |
| 12 | Sechs Arten von Zombiegruppen, alle fünf Stufen eine neue (E-123). |
| 1, 6, 7, 9, 10, 13, 14, 15 | Dreimal pro Woche ein Boss auf der Karte, der seinen Schaden behält, mit Beute für alle und einer Trophäe für den letzten Schlag (E-124). |

**Änderungen vom 29.12.2026: Lebendige Welt, Festungen, Statistiken, Heilen und Aufwerten** (E-125 bis E-137)

| Abschnitt | Änderung |
| --- | --- |
| 4, 5 | Heilen kostet 35 % statt 50 % und vor allem Zeit: 10 Sekunden je Einheit, schneller mit jeder Lazarettstufe. Feldmedizin senkt die Kosten (E-125). |
| 6, 7 | Wer Zombies klar überlegen ist, hat vor allem Leichtverwundete, die weitermarschieren. „Überlegen“ heißt höchstens 5 % im Lazarett (E-126). |
| 7 | Nach einem gezielten Angriff auf einen Sammelmarsch übernimmt der Sieger die Ladung und sammelt weiter, dazu ein gemeinsamer Knopf (E-127, ergänzt E-120). |
| 6, 9 | Den Boss greift nur an, wer in einer Allianz ist, allein genügt (E-128, ändert E-124). |
| 5, 15 | Truppen lassen sich aufwerten (E-129). |
| 11, 14, 15 | Ranglisten für Kills, Beute, Bosse, Zombies und Hilfe, je Woche und insgesamt, auch im Profil (E-130). |
| 6 | Straßen, Ruinen, Höfe und besondere Orte gelten auch für die Regeln, alles steht frei. In Zone 3 stehen 54 statt 160 Zombiegruppen und 30 statt 60 Felder (E-131, E-133). |
| 12 | Eine große Ruinenstadt in der Mitte (E-132), Außenposten als Ruine oder in Betrieb (E-134), elf besondere Orte (E-135), Schilder flach auf dem Boden (E-136). |
| 10, 12 | Acht Festungen mit eigenem Entwurf statt Farbtönen (E-137). |
| 15 | Die nächste veröffentlichte Version ist 0.4.0. Was hier vorher 0.4.0 und 0.5.0 hieß, war nie veröffentlicht und gehört dazu. |

**Änderungen vom 30.12.2026: Minispiel „Zombie-Säuberung“ und Zombieangriff** (E-151 bis E-162)

| Abschnitt | Änderung |
| --- | --- |
| 1, 10, 12 | Neues Minispiel „Zombie-Säuberung“: ein Tower Defense ohne Ende und ohne Belohnung, das mit dem HQ wächst. Minispiele standen bisher unter „Bewusst nicht in v1“. |
| 11, 15 | Eine Rangliste dafür: die meisten geschafften Wellen, daneben das HQ. |
| 13, 14, 15, 17 | Das Handy spielt, der Server rechnet nach (E-151). Drei neue Tabellen, zwei neue Aufrufe, Testspieler. Den Zufall gibt er in Abschnitten heraus, damit niemand vorausrechnen kann (E-158). |
| 12 | Neue untere Leiste: Basis oder Karte, Allianz, Säuberung, Nachrichten, Mehr. Helden stehen unter „Mehr“, Chat und Berichte teilen sich ein Fenster (E-159). |
| 8, 12, 13, 14, 15 | Zombieangriff: einmal in der Woche eine Horde vor dem eigenen Tor, die man in der Zombie-Säuberung aufhält. Geschafft bringt ein Geschenk, sonst wird ein Fünftel der Einheiten verwundet (E-160 bis E-162). |

**Änderungen vom 31.12.2026: Rückmeldungen nach dem Spielen** (E-163 bis E-173)

| Abschnitt | Änderung |
| --- | --- |
| 5, 7 | Märsche brauchen nur noch halb so lang, der Rückweg noch einmal die Hälfte (E-163). Späher sind immer doppelt so schnell wie Fahrzeuge (E-164). |
| 6 | Zombiegruppen bringen 20 % weniger Beute, weil man in derselben Zeit viel mehr davon schafft. Die Kisten vom Boss sind weiter so viel wert wie 10 Gruppen, also auch 20 % weniger (E-173). |
| 7, 12, 14, 15 | Blitzangriff ab HQ 15: alle 72 Stunden in 3 Sekunden am Ziel (E-165). |
| 9, 12 | Neue Geschichten für die besonderen Orte (E-167). „Empfehlung“ auch beim Sammeln (E-166). Keine Rückfrage mehr vor Angriffen auf Spieler, nur wenn der eigene Schutz endet (E-168). |
| 12 | Schlankere Leisten: Macht neben den Vorräten, die Karte ohne Schutz, Ziel und Umzug, Belohnungen als Geschenk rechts unten, „Post“ statt „Nachrichten“ (E-169). |
| 12 | Neue Spielhilfe mit Artikeln, Kategorien, Suche und „?“ in den Fenstern, dafür weniger Erklärungen dort (E-170). |
| 12 | Hellere Nacht, Scheinwerfer, Rücklichter und kleine Lampen (E-171). |
| 1, 12, 16 | Benachrichtigung bei Heimkehr, ohne Push-Dienst und ohne Änderung am Server (E-172). |
