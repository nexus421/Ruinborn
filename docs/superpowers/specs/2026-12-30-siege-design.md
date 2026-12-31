# Entwurf: Minispiel „Abwehr“ und wöchentlicher Alarm

Stand: 30.12.2026. Status: **freigegeben am 30.12.2026**, einschließlich der Punkte in Abschnitt 13 und der vier Tests in Abschnitt 9. Gebaut wird erst, wenn der Grafikumbau fertig ist.
Vorlage ist der Prototyp. Seine Regeln stehen in `logic.js` (Regeln Nr. 4), seine Zahlen in `siege.json`, sein Aussehen in `art-real.js` und `bilder-von-oben/`. Wo dieser
Entwurf nichts anderes sagt, gilt, was der Prototyp tut. Was ich festgelegt habe, ohne dass du es entschieden hast, trägt ein **(V)**. Alles davon, was
man beim Spielen merkt, steht gesammelt in Abschnitt 13.

**Nach der Freigabe nachgezogen, am Spiel ändert sich dadurch nichts:** Im Code heißt alles `siege` und `alarm`, denn `defense` meint dort schon die Mauer. Der Prototyp rechnet jetzt
selbst nur noch mit dem, was überall gleich herauskommt (Regeln Nr. 4 statt 3, gleiche Ergebnisse). Es liegen alle 24 Alarme vor statt zwölf, neu gemessen
und mit einer zweiten Proberunde, die einzelne zu schwere Fälle entschärft. Weiche Effekte liegen auf der
Bilderseite `ui`, weil eine Farbpalette sie sprenkeln würde. Umgesetzt wird nach zwei Plänen: `2026-12-30-siege.md` und `2026-12-30-siege-alarm.md`.

**Nachtrag vom 30.12.2026, freigegeben („Ja, so machen“): Der Zufall kommt in Abschnitten.** Mit dem Startwert für den ganzen Lauf könnte ein Bot alles
vorausberechnen, tausend Varianten durchspielen und nur die beste schicken. Deshalb gibt der Server ihn stückweise heraus, hält Gemeldetes fest und prüft die Zeit. Der Preis: Alle paar Minuten
braucht ein Lauf kurz Netz. Eingearbeitet in die Abschnitte 2, 3 und 8 und in Punkt 15 von Abschnitt 13. Der Alarm bekommt nur die Zeitprüfung, seine Horde ist mit Absicht jedes Mal dieselbe.

**Nachtrag vom 31.12.2026, freigegeben: Platz in der App.** Die Abwehr bekommt einen eigenen Knopf in der unteren Leiste. Dafür ziehen die Helden unter „Mehr“ um, Chat und Berichte teilen sich den Knopf
„Nachrichten“. Der Alarm steht als Horde mit Ausrufezeichen vor dem Tor der Basis. Eingearbeitet in Abschnitt 6 und in Punkt 13 von Abschnitt 13.

**Nachtrag vom 31.12.2026: Neue Namen.** Im Spiel heißt „Abwehr“ jetzt „Zombie-Säuberung“ (auf dem Knopf „Säuberung“) und „Alarm“ jetzt „Zombieangriff“. In diesem Entwurf und in den Plänen stehen noch die alten Namen.

## 1. Worum es geht

Heute baut man in Ruinborn aus, schickt Märsche los und wartet. Das Minispiel gibt jederzeit etwas zu tun: ein kleines Tower Defense von oben, hochkant, mit
einer Hand spielbar. Es hängt am HQ, damit Ausbauen sich auch hier lohnt. Einmal pro Woche wird daraus Ernst: Beim Alarm steht eine Horde vor dem eigenen Tor.

**Ziele**
- Man kann es jederzeit anfangen, jederzeit weglegen und später genau dort weiterspielen.
- Fordernd, aber mit Spaß: Kein Lauf gleicht dem anderen, und wer länger dabei ist, kommt weiter.
- Der Alarm ist für jeden zu schaffen, der sich ein paar Minuten nimmt.

**Gehört nicht dazu**
- Einzelne Level mit Sternen, Belohnungen im Unendlichkeitsmodus, eine Ausdauer oder Eintrittspreise.
- Verbündete, die beim Alarm einspringen. Mehrspieler-Läufe.
- Helden und Forschung wirken nicht im Minispiel **(V)**.
- Schräge 3D-Ansicht.

**Daran wäre es gescheitert:** Man muss es spielen, um im Hauptspiel mitzuhalten. Der Alarm fühlt sich wie Strafe an. Rekorde lassen sich fälschen. Es macht das
Hauptspiel langsamer oder die App deutlich größer. Bilder überlappen unsauber oder sind bunt.

**Rahmen**
- Der Server ist die einzige Wahrheit, auch hier. Alle Zahlen stehen in `balance.json`. Es gibt vor 1.1 keine Push-Nachrichten.
- Kein Vorteil durch Geld, Fleiß darf stärker machen. Der Unendlichkeitsmodus gibt deshalb nichts außer dem Rekord.
- Es läuft auf Servern mit echten Spielern, also mit Migration und ohne dass ältere Apps abstürzen.

## 2. Wer rechnet: die Wege

Die eine Entscheidung, von der der Rest abhängt: Woher weiß der Server, dass ein Rekord oder ein gewonnener Alarm stimmt?

| Weg | Vorteil | Nachteil |
| --- | --- | --- |
| **1. Das Handy spielt, der Server rechnet nach (gewählt, V)** | flüssig auch bei schlechtem Netz, fälschungssicher, wenig Verkehr | die Regeln müssen auf beiden Seiten auf den Punkt gleich rechnen |
| 2. Das Handy meldet nur das Ergebnis | am einfachsten | jeder kann sich einen Rekord und jede Woche den Bonus schicken |
| 3. Der Server spielt, das Handy zeigt an | keine doppelten Regeln | jede Verzögerung im Netz ist spürbar, unterwegs unspielbar, 30 Schritte je Sekunde und Spieler auf dem Server |

Weg 1 ist im Prototyp ausprobiert: Aus Startwert und Zügen kommt immer derselbe Lauf heraus. 66 Spielminuten sind in rund einer Sekunde nachgerechnet, ein
gewöhnlicher Lauf also in weniger als einer halben.

Nachrechnen allein verhindert erfundene Rekorde, aber keine vorausberechneten. Dagegen kommt der Zufall in Abschnitten (Abschnitt 8).

| Trick | verhindert? |
| --- | --- |
| Rekord erfinden | ja, durch Nachrechnen |
| Rekord Sekunden nach dem Start melden | ja, durch die Zeitprüfung |
| ganzen Lauf vorausberechnen und die beste Variante schicken | ja, bekannt sind nur der laufende und der nächste Abschnitt |
| eine schlechte Welle heimlich wiederholen, bekannte Wellen beliebig oft durchprobieren | nur innerhalb dessen, was noch nicht gemeldet ist, also höchstens zehn Wellen weit. Eine Höchstzeit gibt es nicht, denn Pausieren ist erlaubt |
| so oft neu starten, bis Karte und erste Wellen ideal sind | nein, mit Absicht ohne Grenze (entschieden am 30.12.2026). Für einen kleinen eigenen Server reicht das, und wer erwischt wird, lässt sich sperren |
| ein Bot, der in Echtzeit mitspielt | nein. Das kann bei offenem Quellcode niemand sicher verhindern, und es bringt nur einen Platz in der Rangliste |

## 3. Der Unendlichkeitsmodus

### Ablauf

1. Man startet bei Welle 1 oder bei der Hälfte des eigenen Rekords. Vor der ersten Welle ist die Zeit unbegrenzt.
2. Türme kommen auf feste Bauplätze neben der Straße. Tippen auf einen Platz öffnet die Auswahl, Tippen auf einen Turm Ausbau und Verkauf.
3. Die nächste Welle kommt neun Sekunden, nachdem der letzte Zombie der vorigen erschienen ist, oder kurz nachdem das Feld leer ist. Wer sie selbst früher ruft, bekommt je gesparter
   Sekunde 2 Schrott.
4. Nach jeder fünften Welle muss das Feld leer sein, dann wählt man einen von drei Funden. Die Auswahl muss man bestätigen, damit niemand aus Versehen etwas nimmt.
5. Kommt ein Zombie durchs Tor, kostet das Lebenspunkte. Bei null ist der Lauf vorbei.
6. Eine Welle ist geschafft, wenn alle ihre Zombies weg sind, ob besiegt oder durchs Tor, und noch Lebenspunkte übrig sind. Nur geschaffte Wellen zählen für den Rekord.

Pause und Tempo (1- bis 3-fach) gehen immer. In der Pause darf man weiterbauen.

### Feld und Karten

9 × 13 Felder. Neun Straßenverläufe, zufällig gewählt und gespiegelt, unten immer das eigene Tor. Kurze und geteilte Straßen gleicht ein Faktor auf das Leben der
Zombies aus (`maps.ease`). Bauplätze liegen nie direkt nebeneinander, höchstens über Eck. So bleibt die Karte offen.

### Türme

Preise sind fest: Weder der zweite Turm einer Art noch eine höhere Stufe kostet mehr. Jede Stufe bringt den Grundschaden einmal dazu, jede dritte zusätzlich 10 %
Reichweite. Neue Türme beginnen bei einem Drittel der erlaubten Höchststufe, Verkaufen bringt 70 % zurück.

| Turm | ab HQ | Bau | Ausbau | Reichweite | Schaden auf Stufe 1 | stark gegen | schwach gegen |
| --- | --- | --- | --- | --- | --- | --- | --- |
| MG-Nest | 1 | 60 | 45 | 2,35 | 5 alle 0,17 s | Beißer, Albträume | Gepanzerte, Schläger |
| Stacheldraht | 1 | 50 | 35 | 1,5 | 5 je s, bremst 28 % und mehr | alles, was läuft | Albträume, die bremst er nicht |
| Scharfschütze | 3 | 95 | 70 | 3,9 | 41 alle 1,7 s, zielt auf den Zähesten | Gepanzerte, Schläger, Boss | Beißer, Mutanten |
| Mörser | 6 | 110 | 80 | 1,2–4,2 | 29 alle 2,1 s, Fläche | Schlurfer, Gepanzerte | Beißer, Albträume, Boss |
| Flammenwerfer | 12 | 115 | 85 | 2,0 | 19 je s, brennt gut 2 s nach | Mutanten, Schlurfer | Gepanzerte, Albträume, Boss |
| Funkturm | 20 | 130 | 70 | 1,65 | keiner, Türme in seinem Kreis schießen 18 % und mehr schneller | | |
| Starkstrom | 35 | 160 | 115 | 2,7 | 23 alle 0,9 s, springt auf 4 | Albträume, Gepanzerte | Schläger, Mutanten |
| Raketenwerfer | 60 | 220 | 160 | 1,5–4,4 | 104 alle 3,3 s, Fläche | Schläger, Boss | Beißer, Mutanten |

Die Faktoren je Turm und Zombieart liegen zwischen 0,25 und 1,8 (`towers.*.against`). Die App zeigt sie als „Stark gegen“ und „Schwach gegen“. Wer nur
eine Turmart baut, kommt meist weniger weit als mit einer Mischung, gesperrt ist es nicht.

**Stacheldraht liegt sichtbar auf der Straße**, quer auf jedem Feld, dessen Mitte in Reichweite ist, in Kurven schräg. Gebremst wird, wer auf einem solchen Feld läuft, sonst niemand. Schon
beim Aussuchen des Bauplatzes sieht man, welche Felder Draht bekommen. Nebel verkürzt ihn nicht, denn er muss nichts sehen.

### Zombies und Wellen

Die Arten kennt man aus dem Hauptspiel: Schlurfer, Beißer (schnell), Gepanzerte, Schläger (zäh), Mutanten (heilen sich, solange sie nicht brennen), Albträume
(nicht zu bremsen) und Bosse. Wellen kommen in Zehnerblöcken: Vorhut, gemischt, an Stelle 3, 5 und 7 eine besondere (Rudel, Panzerzug, Kolosse, Nebel, Eilmarsch,
Mutanten, Albträume), an Stelle 8 sehr viele Schwache und an Stelle 10 ein Boss: Rufer, Panzerkoloss oder Seuchenmutter. Die App kündigt jede Welle an, mit der
Turmart, die dagegen hilft.

### Granaten, Tor, Funde

- **Granaten:** drei zum Start, eine weitere je gehaltener Welle, höchstens fünf auf Vorrat **(V)**. Für den Notfall, nicht als Dauerfeuer.
- **Tor flicken:** 60 Schrott für einen Lebenspunkt, bis zum Höchststand. Der Zähler heißt „Lebenspunkte“.
- **Funde** gelten für den ganzen Lauf und verändern, wie man spielt, etwa brennende MG-Munition oder zwei Bauplätze mehr. 29 gibt es, 21 davon von Anfang an. Acht
  entdeckt man durch Aufgaben, zum Beispiel zehn Wellen mit höchstens fünf Türmen. Einmal entdeckt, tauchen sie in jedem Lauf auf **(V)**.

### Kopplung ans HQ

Jede HQ-Stufe bringt genau eine Sache **(V)**: einen neuen Turm, eine höhere Höchststufe oder einen Bauplatz. Die vollständige Leiter rechnet `SiegeLadder` aus (im Prototyp `LADDER` in `logic.js`).
- Neue Türme wie in der Tabelle.
- Bauplätze: 8 am Anfang, je einer mehr bei HQ 4, 9, 15, 25, 40, 55, 70, 85 und 100, also 17.
- Alle übrigen Stufen heben die Höchststufe des Turms, der gerade am niedrigsten steht: von 2 bei HQ 1 auf 13 bis 14 bei HQ 100.

Das Fenster beim HQ-Aufstieg nennt das Neue mit. Ein laufender Lauf behält den Stand vom Start.

So weit kommt man damit (mittlerer Lauf ab Welle 1, einfaches Tempo):

| HQ | Wellen | Minuten | alles gebaut ab Welle |
| --- | --- | --- | --- |
| 1 | 23 | 11 | 10 |
| 5 | 28 | 12 | 14 |
| 12 | 33 | 15 | 20 |
| 20 | 38 | 16 | 25 |
| 35 | 43 | 17 | 30 |
| 60 | 52 | 19 | 44 |
| 100 | 56 | 20 | 58 |

Je 40 Läufe mit einem Testspieler, der alle vier Sekunden etwas tut. Ein guter Mensch kommt weiter.

### Unterbrechen

Gespeichert wird auf dem Handy: nach jedem Zug, nach jeder Welle und beim Verlassen. Es sind nur Startwert und Züge, wenige Kilobyte. Beim Weiterspielen rechnet
die App den Lauf bis zu genau dieser Stelle nach. Zurückspringen und eine Welle neu versuchen geht deshalb nicht. Es gibt höchstens einen offenen Lauf und einen
offenen Alarm.

**Netz:** Der Server gibt den Zufall für je fünf Wellen heraus, immer einen Abschnitt im Voraus. Ein Funkloch von einigen Minuten merkt man deshalb nicht. Dauert es länger, wartet das Spiel bei
einem Fund, bis wieder Verbindung da ist. Verloren geht dabei nichts.

## 4. Die Rangliste

Eine einzige: **Wer hat die meisten Wellen geschafft.** Sie steht bei den Ranglisten in der Gruppe Spieler, ohne Wochenschalter und ohne Belohnung. Sie ist kein neuer Wert in `Stat`, denn sie
ist keine Summe und ältere Apps könnten ihn nicht lesen.
- Neben dem Rekord steht das HQ, mit dem er entstand **(V)**. So sieht man, wer für seine Größe weit kommt.
- Bei gleicher Wellenzahl steht vorn, wer sie zuerst hatte.
- Wer bei der Hälfte seines Rekords anfängt, für den zählen die übersprungenen Wellen mit. Er bekommt dafür nur 65 % des Schrotts, den sie gebracht hätten.
- Der eigene Rekord steht auch im Profil.
- Wer gesperrt ist, steht nicht in der Liste, solange die Sperre läuft (entschieden am 30.12.2026). Danach ist der Rekord wieder da. Die anderen Ranglisten ändern sich nicht.

## 5. Der Alarm

### Wann

- Der Server würfelt jede Woche einen Tag aus, für alle denselben. Er nimmt einen der vier Tage ohne Boss **(V)** und verrät ihn nicht.
- Für jeden beginnt der Alarm, wenn er an diesem Tag (ab dem Tagesreset um 4 Uhr) oder danach zum ersten Mal in der App ist. Ab dann laufen **24 Stunden**. Als „in der App“ zählt erst ein
  Tippen **(V)**: Eine offen gelassene App lädt auch von selbst nach und würde den Alarm sonst nachts um 4 Uhr unbemerkt starten.
- Wer bis Montag 4 Uhr gar nicht da war, hat keinen Alarm verpasst und verliert nichts **(V)**. Ein schon laufender Alarm behält seine 24 Stunden.
- Es geht ab HQ 5 los **(V)**. Wer den Alarm gar nicht spielen kann, bekommt auch keinen: zu alte Apps und die automatischen Nachbarn (`tools/player`).

### Ablauf

- In der Basis steht die Horde vor dem Tor, ein rotes Banner in Basis und Karte zeigt sie mit der Restzeit an. Tippen auf die Horde öffnet das Alarmfenster: Horde, eigene Lebenspunkte, was man gewinnt, was man verliert.
- Zehn Wellen vor dem eigenen Tor, die letzte mit Boss, rund fünf Minuten reine Spielzeit. Vier Sorten: Nebel, Rudel, Panzerzug, zwei Bosse. Alle auf dem Server bekommen
  in einer Woche dieselbe Horde, jeder in der Stärke seines HQ.
- Man darf es in den 24 Stunden beliebig oft versuchen. Es ist jedes Mal dieselbe Horde, man lernt also dazu.
- Wer kurz vor Schluss angefangen hat, darf fertig spielen: Bis zu 30 Minuten nach Ablauf zählt ein Sieg noch, wenn der Versuch vorher begann **(V)**.

### Mauer

Ist die Mauer so hoch wie das HQ, hat man 20 Lebenspunkte. Für jede Stufe, die sie zurückliegt, fehlen 4 **(V)**. Mehr als eine Stufe kann sie im Hauptspiel nicht
zurückliegen, es sind also 20 oder 16. Unter 4 fällt der Wert nie. Das Fenster der Mauer sagt das dazu.

### Ausgang

**Geschafft:** ein Geschenk in Höhe des HQ-Geschenks der eigenen Stufe, also Vorratskisten und Beschleuniger, ohne die Extras runder Stufen **(V)**. Geschätzt mit
`longrun.py` bringt das HQ 100 zwei bis drei Prozent früher.

**Nicht geschafft oder ignoriert:** 20 % der eigenen Einheiten werden verwundet. Niemand stirbt.
- Gezählt werden alle gesunden Einheiten, auch die unterwegs und die in Aufwertung, ohne die in Ausbildung. Ins Lazarett gehen sie aus der Basis, anteilig aus jeder Art und Stufe.
- Steht dort nicht genug, bleibt es bei denen, die da sind **(V)**. Wer kurz vor Schluss alles wegschickt, kommt also davon. Das ist mehr Mühe als fünf Minuten Verteidigen, und die
  Alternative wäre, bei jeder Heimkehr nachträglich abzuziehen.
- Höchstens ein voller Marsch **(V)**. Sonst könnten es ab etwa HQ 30 mehr sein, als ein Lazarett fasst (geschätzt aus der 100-Tage-Simulation).
- Höchstens so viele, wie noch ins Lazarett passen **(V)**. Der Rest bleibt gesund.
- Es gibt nur ganz oder gar nicht: Einzelne gehaltene Wellen mindern den Verlust nicht **(V)**.

Beides kommt als Bericht. Schilde und Anfängerschutz ändern am Alarm nichts, sie schützen vor Spielern.

### Schaffbar für alle

Zufällige Wellen sind sehr verschieden schwer. Deshalb wird jeder Alarm vorher durchgespielt und über das Leben der Zombies so eingestellt, dass ein mittelmäßiger Testspieler
neun und ein unsicherer sechs von zehn Versuchen gewinnt. Dann wird er noch zehn Prozent leichter gemacht. Eine zweite Runde mit anderen
Versuchen und einer Mauer, die eine Stufe zurückliegt, fängt Glückstreffer ab: Schafft einer von drei Testspielern nicht mindestens jeden zweiten Versuch, wird die Horde noch leichter. Das
geschieht **für jede einzelne HQ-Stufe**, nie mit Zwischenwerten: Ein Bauplatz oder eine Turmstufe mehr ändert zu viel. 24 solche Alarme liegen in `balance.json` **(V)** und kommen in zufälliger
Reihenfolge reihum, dieselbe Horde also erst nach rund einem halben Jahr wieder. Die Ausgangsstärke (`alarm.typicalWave`) ist ein eigener Wert und muss nicht zur Tabelle in Abschnitt 3 passen.

| Testspieler | gewinnt je Versuch, Mauer auf HQ-Stufe | Mauer eine Stufe zurück |
| --- | --- | --- |
| ordentlich: tut alle vier Sekunden etwas Sinnvolles | 97–100 % | 93–100 % |
| mittelmäßig: ebenso oft, aber jedes dritte Mal nicht das Beste | 93–100 % | 90–100 % |
| unsicher: tut nur alle sieben Sekunden etwas, oft das Falsche | 75–92 % | 69–88 % |

Gemessen mit allen 24 Alarmen auf 24 HQ-Stufen, Mittel je Stufe. Der schwerste einzelne Fall lag bei gut 40 % je Versuch. Weil man es beliebig oft versuchen darf, schafft es
damit auch der Unsichere fast immer.

## 6. In der App

- **Einstieg:** ein Knopf „Abwehr“ in der unteren Leiste, in Basis und Karte. Die Leiste hat damit fünf Knöpfe: Karte oder Basis, Allianz, Abwehr, Nachrichten, Mehr.
- **Nachrichten:** Chat und Berichte in einem Fenster, oben schaltet man um. Es öffnet sich mit dem, was zuletzt offen war. Die Zahl ungelesener Berichte steht am Knopf und am Reiter.
- **Helden:** eine Kachel unter „Mehr“.
- **Alarm in der Basis:** Solange einer läuft, steht eine Horde vor dem Tor, darüber ein rotes Ausrufezeichen. Tippen auf sie öffnet das Alarmfenster. Die Zombies stehen dicht gedrängt und unregelmäßig, ohne Raster, in Klumpen am Tor
  und mit einzelnen Nachzüglern. Alle schauen ungefähr zum Tor, die vordersten hämmern dagegen. Keiner verdeckt einen anderen ganz. Jeder Alarm hat seine eigene Anordnung, die bis zum Ende gleich bleibt. Die Wachen, die sonst draußen vor
  dem Tor stehen, sind solange weg. Das Tor ist beim Öffnen der Basis nicht im Bild, deshalb zeigt auch ein rotes Banner Horde und Restzeit. Tippen darauf führt zur Horde.
- **Startseite:** Weiterspielen, Neuer Lauf (Welle 1 oder halber Rekord), Alarm (nur wenn einer läuft), Funde, Hilfe.
- **Spielfeld:** ein eigener Bildschirm, auch in der Desktop-App. Oben Welle, Lebenspunkte und Schrott, unten nächste Welle, Granate, Tempo und Pause. Fenster kommen von unten und schieben das Feld
  hoch, wenn sie den gewählten Bauplatz verdecken.
- **Zurück-Taste:** schließt erst das offene Fenster, dann pausiert sie, dann verlässt sie den Lauf (er bleibt gespeichert).
- **Anleitung:** beim allerersten Mal eine kurze Hilfe, danach nur auf Wunsch. Die Spielhilfe bekommt einen Absatz zu Abwehr und Alarm.
- Kommt während eines Laufs ein Angriff auf die eigene Basis, zeigt das Spielfeld das bekannte rote Banner. Tippen pausiert und führt zur Basis **(V)**.

## 7. Aussehen

Entschieden: **realistisch, Kamera senkrecht von oben**, gerendert aus denselben Modellen wie das Hauptspiel. Vorlage sind die Bilder des Prototyps, die Skripte dazu liegen
in `bilder-von-oben/`. Was sich dabei bewährt hat und so bleiben soll:

- **Schärfe:** Jedes Bild hat so viele Bildpunkte, wie es bei 144 Punkten je Feld wirklich braucht. Figuren stehen größer im Bild als ihr Modell und brauchen entsprechend mehr. Zu
  kleine Bilder waren der Grund für die Unschärfe in Fassung 4.
- **Drehen statt vieler Richtungen:** eine Blickrichtung je Figur mit acht Schritten, das Spiel dreht sie. Alles, was sich dreht, bekommt Licht von senkrecht oben, sein Schatten
  wird im Spiel als dunkle Kopie nach rechts unten gelegt. Alles Feste hat Sonne von links oben und seinen Schatten im Bild.
- **Lesbar von oben:** Von oben zählt nur der Umriss. Deshalb eigene Fassungen, wo das Modell des Hauptspiels von oben nicht zu deuten ist: gerollter Draht, große Schüssel auf dem
  Funkturm, Kupferspirale mit Ring beim Starkstrom, Ruinen mit Boden und Dachrest, Lamellen statt Halbkugeln auf den Schultern der Gepanzerten.
- **Abheben:** Figuren haben einen feinen dunklen Rand, sonst verschwimmen Haufen mit dem Asphalt. Randpunkte nehmen die Farbe von innen an, sonst sprenkeln sie.
- **Sauber:** Nichts ragt über sein Feld hinaus, Schatten ausgenommen. Das prüft ein Test für jedes Bild, auch in der größten zufälligen Vergrößerung.
- **Ruhige Farben:** Hautfarben und Kleidung sind matter als im Hauptspiel, weil das Licht von oben die ganze Fläche trifft.
- Straße, Wiese, Kulisse und Mauer werden je Lauf einmal in ein Bild gemalt, danach wird nur noch gezeichnet, was sich bewegt. Die Mauer wächst mit dem HQ:
  Holz, ab 5 Schrott, ab 20 Beton, ab 75 Stahl. Angelegte Festungen ändern sie nicht **(V)**, das wären acht weitere Sätze aus Mauer, Tor und Pfosten.
- Alle Bilder zusammen auf eine Seite von höchstens 2048 × 2048 (sie belegen gut zwei Drittel davon), die erst beim Öffnen des Minispiels geladen und beim Verlassen wieder freigegeben wird. Die App
  wächst um höchstens 2 MB.
- Im Energiesparmodus entfallen Rauch, Wackeln und Nebelschwaden.

## 8. Technik

### Regeln

Neues Paket `shared/…/siege`, nur `commonMain`, ohne Bezug zu Datenbank oder Anzeige. Es enthält Zustand, einen Schritt (1/30 s), die Züge und das Nachrechnen.

- **Gleich auf den Punkt:** Erlaubt sind nur + − × ÷ und Wurzel, die rechnen Android und Server gleich. Winkel, Exponential- und Kreisfunktionen sind in den Regeln verboten. Der
  Prototyp hält sich seit Regeln Nr. 4 daran, die Fassung in Kotlin stimmt mit ihm auf jede Stelle überein.
- Eigener kleiner Zufallsgenerator in `shared` (der des Prototyps), nicht der von Kotlin. Reihenfolgen nie aus einer Hash-Tabelle.
- **Abschnitte:** Ein Lauf im Unendlichkeitsmodus besteht aus Abschnitten von je `findEvery` Wellen (fünf), jeder mit eigenem Startwert. Aus ihm kommen Zusammensetzung und Reihenfolge der Wellen und der Fund am
  Ende. Karte und Bauplätze kommen aus dem ersten. Ein neuer Abschnitt beginnt mit der Wahl des Fundes, ohne seinen Startwert lässt sich der Fund nicht nehmen. Welche besonderen Wellen ein Zehnerblock hat, entscheidet der
  Abschnitt, in dem der Block beginnt, sonst käme dieselbe zweimal. Alarme und aufgezeichnete Läufe haben einen einzigen Startwert, für sie ändert sich nichts.
- Zahlen in einem neuen Teil `siege` von `balance.json`, mit Prüfung im `BalanceValidator`.
- Jeder Lauf merkt sich eine Kennung aus Regelnummer und Zahlen. Nur der Server berechnet sie, die App vergleicht. Passt sie nach einem Update nicht mehr, endet der Lauf mit einem Hinweis. Rekord und Funde bleiben.
- Die Zahlen holt die App vom Server, dafür braucht es kein App-Update. Ändert sich dagegen der Regelcode, steigt `MIN_CLIENT_VERSION` mit, denn Server werden vor den Apps aktualisiert. So
  rechnen immer beide mit denselben Regeln.

### Server

| Aufruf | Zweck |
| --- | --- |
| `POST /api/siege/runs` | beginnt einen Lauf oder Alarmversuch. Der Server legt Startwert, HQ, Mauer, Startwelle und verfügbare Funde fest. Ein offener Lauf derselben Art endet damit |
| `POST /api/siege/alarm` | die App meldet beim ersten Tippen, dass der Spieler da ist. Erst damit beginnen die 24 Stunden |
| `POST /api/siege/runs/{id}/report` | die App schickt alle Züge bis zu einer bestimmten Stelle, der Server rechnet nach und antwortet mit Wellen, Rekord, neuen Funden, den Startwerten der nächsten Abschnitte und Ausgang des Alarms |

- Gemeldet wird nach jeder fünften gehaltenen Welle und am Ende. Ohne Netz merkt sich die App die Meldung und schickt sie beim nächsten Mal, auf jeden Fall bevor ein neuer Lauf oder Versuch beginnt.
- **Startwerte:** Am Anfang bekommt die App die ersten zwei Abschnitte. Mit jedem gemeldeten Abschnitt kommt einer dazu. Sie stammen aus einem Zufallsgenerator, den man nicht aus früheren Werten vorhersagen kann.
- **Gemeldetes steht fest:** Jede Meldung muss die vorige fortsetzen, Zug für Zug. Tut sie das nicht, lehnt der Server sie ab, und es bleibt bei dem, was gemeldet war.
- **Zeit:** Ein Abschnitt kann frühestens begonnen haben, als sein Startwert herausging, und schneller als dreifach (`maxSpeed`) spielt niemand. Kommt eine Meldung früher, als das möglich ist, sagt der Server
  „noch nicht“, und die App versucht es später noch einmal. Niemand verliert dadurch etwas, auch nicht, wenn eine Uhr falsch geht. Diese Prüfung gilt auch für Alarme.
- Nachgerechnet wird **außerhalb des Schreib-Threads**, höchstens ein Lauf gleichzeitig. Erst das geprüfte Ergebnis geht als gewöhnlicher Befehl in die Engine. Dort zählt
  nur, was besser ist, doppelte Meldungen schaden also nicht.
- Grenzen gegen Missbrauch: höchstens 2.000 Züge (passt in die 64 KB, die der Server je Anfrage annimmt, üblich sind 100 bis 250) und 3 Stunden Spielzeit je Lauf. Darüber endet
  der Lauf mit dem bis dahin Erreichten.
- Die App schickt mit, was sie selbst ausgerechnet hat. Weicht es ab, gilt der Server und schreibt eine Zeile ins Log. So fällt auf, wenn ein Gerät anders rechnet.
- Alarmtag und Horde der Woche liegen wie die Bosstage in `server_meta`. Der Spielstand sagt nur, dass ein Alarm wartet. Er entsteht erst mit der Meldung der App, sein Ende ist ein geplantes
  Ereignis wie das Schildende. Das bloße Laden des Spielstands löst nichts aus. War der Server in der Frist aus, verlängert sie sich um diese Zeit.
- `PlayerState` bekommt einen Teil `siege` (Rekord, Funde, laufender Alarm), alles mit Vorgabewerten für ältere Apps.
- Nur bei `devMode` gibt es `/alarm <name>`, der sofort einen Alarm auslöst **(V)**.

### Daten

Eine Migration mit drei Tabellen, alle hängen am Spieler und verschwinden mit ihm:
- `siege_player`: Rekord, HQ dabei, Zeitpunkt, besiegte Zombies, entdeckte Funde.
- `siege_run`: offene Läufe mit Art, Startwert, HQ, Mauer, Startwelle, Funden, Regelkennung, Beginn, gemeldeten Zügen und den Zeitpunkten, zu denen die Startwerte herausgingen.
- `siege_alarm`: Woche, Horde, Beginn, Ende, Zahl der Versuche, Ausgang und Verluste.

Eine neue Welt löscht sie wie die Statistik.

## 9. Abstimmen und testen

- **Testspieler:** Die automatischen Spieler des Prototyps wandern in das Simulationspaket des Servers. Ein Lauf darüber zeigt je HQ-Stufe Wellen, Dauer, Anteil je Turm und die
  Gewinnquote der Alarme. Nach jeder Änderung an den Zahlen werden die Alarme neu geprobt. Ein Test schlägt fehl, wenn jemand das vergisst.
- **Zielwerte als Test:** Wer mehr HQ hat, kommt im Mittel nicht weniger weit. Alarme je HQ-Stufe, auch mit einer Mauer, die eine Stufe zurückliegt: ordentlicher Spieler im Mittel
  mindestens 90 % je Versuch, unsicherer mindestens 60 %, kein einzelner Alarm unter 35 %.
- **Feste Läufe:** gespeicherte Züge mit bekanntem Ergebnis. Ändert sich eines, ist das eine Änderung der Regeln und braucht eine neue Regelnummer.
- Dazu, was das Projekt ohnehin verlangt: `PlayerActionsTest`, `DialogWidthTest`, `RejectionTest` für jede Ablehnung, `GameNumbersTest`, `CompatibilityTest` und Bildtests für Überstand
  und Größe.
- Einmal auf einem echten Handy der unteren Klasse: 60 Zombies, 17 Türme, dreifaches Tempo, ohne spürbares Ruckeln.

**Bestehende Tests, die sich ändern müssen.** Das braucht deine Freigabe, sie gilt mit der Freigabe dieses Entwurfs. Alle anderen bleiben unberührt.

| Test | Änderung | Warum |
| --- | --- | --- |
| `SystemTest`, `UpdateTest`, `OldWorldTest` | Nummer der letzten Migration, Zahl der Tabellen, Liste der neuen Tabellen | prüfen den Stand der Datenbank, das ändert jede Migration |
| `PlayerActionsTest` | in `everyDialogCanBeReached` vier Wege: Helden über „Mehr“, Chat über „Nachrichten“, Berichte und einzelner Bericht über „Nachrichten“ und „Berichte“ (freigegeben am 31.12.2026) | die Knöpfe sind umgezogen |
| `RankingsTest` | die neue Liste kommt zu den Ausnahmen | er verlangt, dass jede Liste eine Summe aus `Stat` ist. Die beste Welle ist keine |

## 10. Reihenfolge

1. **Abwehr:** Regeln, Nachrechnen, Bildschirm, Rangliste. Für sich spielbar und ohne Wirkung auf das Hauptspiel.
2. **Alarm:** baut darauf auf und greift ins Hauptspiel ein.

Beides kann in einer Version kommen **(V)**. Getrennt gebaut und geprüft wird es trotzdem, damit der Eingriff ins Hauptspiel klein und überschaubar bleibt.

## 11. Konzept zuerst

Abschnitt 1 nennt Minispiele noch unter „Bewusst nicht in v1“. Vor dem Bau ändern sich: 1 (Umfang), 8 (Alarm und Schutz), 10 (Geschenk), 11 (Rangliste), 12 (Bildschirm, Banner, Hilfe),
13 und 15 (Nachrechnen, Aufrufe), 14 (Tabellen), 17 (Simulation), 20 (Änderungen). Dazu `DECISIONS.md`, `OPERATIONS.md` und die Release Notes. Dieser Entwurf zieht dann nach
`docs/superpowers/specs/` um.

## 12. Dem Umsetzer überlassen

Aufteilung der Klassen, Namen in Code und Datenbank, Aufbau der Dialoge im Rahmen von Abschnitt 6, genaue Texte, Effekte im Rahmen von Abschnitt 7, Versionsnummer, Zeitpunkt der
Meldungen im Detail und die Feinabstimmung der Zahlen, solange die Zielwerte aus Abschnitt 9 halten.

**Bekannte Schwäche:** Mit kleinem HQ ist früh alles gebaut (HQ 1 ab Welle 10 von 23, HQ 12 ab Welle 20 von 33). Danach bleiben Tor flicken, Granaten und Funde. Das ist so gewollt, bis sich
im echten Spiel zeigt, dass es stört.

## 13. Festgelegt und freigegeben

Diese Punkte kamen beim Ausarbeiten dazu. Sie sind mit dem Entwurf am 30.12.2026 freigegeben.

1. **Granaten:** „pro Level eine“ heißt bei mir: je gehaltener Welle eine, höchstens fünf auf Vorrat.
2. **Alarm ganz oder gar nicht:** Wer sieben von zehn Wellen hält, verliert trotzdem die vollen 20 %.
3. **Obergrenze für den Verlust:** höchstens ein voller Marsch, nie mehr, als ins Lazarett passt, und nur Einheiten, die gerade in der Basis stehen.
4. **Belohnung:** ein HQ-Geschenk der eigenen Stufe, ohne die Extras runder Stufen.
5. **Mauer:** 4 Lebenspunkte weniger je fehlender Stufe.
6. **Alarmtag:** einer der vier Tage ohne Boss, für alle derselbe, ab HQ 5.
7. **Beginn:** Die 24 Stunden laufen ab dem ersten Tippen in der App. Wer bis Montag 4 Uhr gar nicht da war, verliert nichts.
8. **Fertig spielen:** 30 Minuten Nachfrist für einen Versuch, der rechtzeitig begann.
9. **24 vorab geprobte Alarme**, dann wiederholen sie sich.
10. **HQ-Leiter:** Jede Stufe bringt genau eine Sache. Helden und Forschung wirken nicht mit.
11. **Funde entdecken:** acht der 29 Funde muss man sich durch Aufgaben freispielen.
12. **Rangliste:** Das HQ steht neben dem Rekord, übersprungene Wellen zählen mit.
13. **Einstieg:** ein eigener Knopf in der unteren Leiste, dafür Helden unter „Mehr“ und Chat mit Berichten in „Nachrichten“ (geändert am 31.12.2026).
14. **Mauerbild:** vier Arten nach HQ, angelegte Festungen ändern sie nicht.
15. **Technik:** Das Handy spielt, der Server rechnet nach und gibt den Zufall in Abschnitten heraus. Ein Lauf braucht deshalb alle paar Minuten kurz Netz. Neuer Regelcode heißt: Alle müssen die App aktualisieren.
16. **Reihenfolge:** erst Abwehr, dann Alarm, gern beides in derselben Version.
