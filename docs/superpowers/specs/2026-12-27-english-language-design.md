# German and English: design

Date: 27.12.2026.

Status: postponed until the game gets closer to version 1.0. Nothing of it is built yet. The plan is in
[2026-12-27-english-language.md](../plans/2026-12-27-english-language.md).

The owner asked for the game in German and English. Agreed in the conversation: hints and reports of the server are translated,
purely technical errors are English only, and the server needs no language setting. Decisions made by the implementer are marked
**(D)** and listed again at the end.

## Intent

People who do not speak German can play on any Ruinborn server, together with German players on the same server. Everybody sees the
game in their own language.

## Goals

1. Every text the app shows exists in German and English, including refusals, reports and answers to admin commands.
2. Two players on one server can use different languages. The server does not know which one.
3. German players notice nothing. Every German text stays exactly as it is.
4. Released apps keep working with a new server, and a new app keeps working with an older server.
5. A missing translation is found by the compiler or a test, not by a player.

## Non-goals

- More languages. The structure allows them, nothing is prepared beyond that.
- Translating what people write: chat, announcements, ban reasons, names, alliance descriptions, the admin's own server rules.
- Translating reports that are already stored. They stay German.
- `deploy/install.sh`, the `--new-world` prompt, the audit log and log messages. They stay as they are.
- Time zones. Times are shown for Europe/Berlin as today.

## Approaches

| Approach | For | Against |
| --- | --- | --- |
| **A. The server sends a key and values next to the German text (chosen by the owner)** | No language on the server. Old apps keep reading the German text. Stored reports work in both languages, also after switching. | About 200 sentences in the server get a key. |
| B. The app sends its language, the server answers in it | The app stays simple. | Reports are written when nobody is asking, so the language would have to be stored per account and fixed forever in each report. |
| C. All server texts in English only | Least work. | Most of them are normal hints of the game, German players would read them in English. Discussed and rejected. |
| D. The app recognizes German sentences and replaces them | No change of the formats. | Breaks silently with every reworded sentence, values inside sentences cannot be translated. |

## How texts travel

### One list of server texts: `Msg`

`shared` gets an enum `Msg`. Every entry holds the German and the English sentence side by side:

```kotlin
MARCH_TOO_LATE("Dein Marsch käme zu spät an.", "Your march would arrive too late."),
HQ_NEEDS("HQ {0} erfordert {1} {2}.", "HQ {0} requires {1} {2}."),
```

- An entry without English does not compile. The usual file `strings.properties` cannot promise that, and neither `server` nor
  `client` can read it. That is why these texts do not live there **(D)**.
- `Msg.HQ_NEEDS(10, label, 5)` creates a `GameText`: the finished German sentence and a `TextRef` with key and values.
- `fail()` and `ensure()` only accept a `GameText`. A refusal without a translation is therefore impossible. Technical errors go through
  `technical(code, "…")`, which has no key and is always English.
- The name of an entry is stored in reports. It is never renamed, and the meaning of its placeholders never changes. A sentence that
  needs other values gets a new entry.

### Values

A value (`TextArg`) always carries its German text. It may also say how the app builds it itself:

| Kind | Example | English app shows |
| --- | --- | --- |
| plain | `10`, `Max` | the text |
| `label` | `Forschungslabor`, label `BuildingType.LAB` | the entry of the app's own texts, else the German text |
| `time` | `27.12.2026 18:00` | the time in the app's format |
| `ref` | reason inside another sentence | that sentence in English |

`TextArg` is one class with optional fields and not a sealed class, because an older app could not read a new kind of a sealed class.

### Formats

Only additions with a default value, so `CompatibilityTest` stays green without an entry in `intended`:

- `ErrorDto.ref`, `ReportDto.titleRef`, `SystemReport.titleRef` and `textRef`, `BattleParticipant.nameRef`
- `AdminCommandResponse.ref`, `ChatPostResponse.systemRef`, `RulesDto.english`
- `StoredReport.titleRef` in the database column `report.payload`. It is JSON, so no migration is needed.

`WsEvent.SessionEnded` stays unchanged. Its three reasons are fixed sentences.

### What the app shows

| Situation | German app | English app |
| --- | --- | --- |
| text with a known key | German text of the server, unchanged | English sentence from `Msg` |
| no key, but the German sentence is a fixed one in `Msg` (older server, `SessionEnded`) | German text | English sentence from `Msg` |
| unknown key (newer server), old report, free text | text as it came | text as it came |

An English app on a server before this version therefore still shows some German sentences, those with values in them.

## Texts of the app

- German stays in `assets/i18n/strings.properties`. English goes to `assets/i18n/en/strings.properties` with the same keys.
- The usual name `strings_en.properties` does not work here: libGDX looks for a file of the *system* language if there is no
  `strings_de`. On an English system the German app would become English. A folder of its own avoids that.
- `Fmt` gets both languages: `12,3k` / `12.3k`, `9.999` / `9,999`, `5 %` / `5%`, `5 Tage 12 h` / `5 days 12 h`, `vor 3 h` / `3 h ago`,
  `27.12. 18:00` / `27 Dec 18:00`.
- The nine outposts have German names in `balance.json`. The app translates them by name (`outpost.name.Großfarm`). A name an admin
  has changed has no entry and stays as it is **(D)**. This needs no change of the balance format.

## Choosing the language

- The app follows the device: German on a German device, English on every other **(D)**.
- Settings get a row "Sprache / Language" with `Automatisch`, `Deutsch`, `English`. The choice is stored on the device.
- The login screen has a small button with the name of the other language, because the settings can only be opened after the login **(D)**.
- Switching works at once. The screens are built again, the connection and the state stay.

## Server rules

- The built-in rules exist in both languages.
- `rules.txt` of an installed server holds the same German default. As long as it is unchanged, English apps show the English default.
- An admin with own rules can put `rules.en.txt` next to `rules.txt`. Without it everybody sees the own rules as written, never the
  default ones, because the rules a player accepts must be the ones that count **(D)**.
- `deploy/install.sh` does not change.

## English only

- Requests the app never sends: unreadable body, unknown id, unknown channel, access past the proxy
- internal errors, server shutting down, unreadable answers and balance data in the app
- everything that stops the server at the start: problems in `config.json` and `balance.json`

## Wording

American English, short sentences, "you" **(D)**. One word per thing:

| German | English | German | English |
| --- | --- | --- | --- |
| Stufe | level | Sammelangriff | rally |
| Macht, Kampfkraft | power, combat power | Außenposten | outpost |
| Hauptquartier, HQ | headquarters, HQ | Besatzung | garrison |
| Lazarett | hospital | Verstärkung | reinforcement |
| Lagerhaus | warehouse | Aufklärung | scouting |
| Forschungslabor | research lab | Nest, Horde | nest, horde |
| Fahrzeugfabrik | vehicle factory | Umzugsgutschein | relocation voucher |
| Schießstand | shooting range | Vorratskiste | supply chest |
| Sammelpunkt | rally point | Beschleuniger | speed-up |
| Allianzzentrum | alliance center | Ehrenabzeichen | badges of honor |
| Nahrung, Holz, Stahl | food, wood, steel | Kürzel | tag |

Outposts: Grand Farm, Timber Port, Steelworks, Field Hospital, Builders' Yard, University, Barracks, Airfield, Government District.

## Tests

- `MsgTest` (`shared`): both sentences use the same placeholders, German fixed sentences are unique, English has no umlauts, keys and
  values survive JSON, unknown keys fall back.
- `TranslationTest` (`server`): real refusals and one report of every kind carry their key, and rendering it in English leaves no German.
- `AssetsTest`: both files have the same keys and placeholders, the fonts can draw the English texts and all of `Msg`.
- `DialogWidthTest`: every dialog also fits in English, with all three test worlds, and shows no German text there.
- `LanguageTest` (`core`): device language, stored choice, switching with an open session, login button.
- `FmtTest`: the English formats.
- Existing tests keep running in German. `LaunchOptions.language` is `"de"` by default and only the launchers pass the language of the
  device, so `TestApp` does not depend on the machine.

### Existing tests that have to change

They need the owner's approval (CLAUDE.md, Tests):

| Test | Now | Then | Why |
| --- | --- | --- | --- |
| `BalanceAndDtoTest` lines 73 and 79 | starts with `balance.json unlesbar` | `balance.json unreadable` | English startup errors |
| `LongGameRulesTest` line 77 | contains `Lagerhaus` | `warehouse` | same |
| `OutpostRulesTest` lines 61 and 62 | contains `überlappt`, `doppelt` | `overlaps`, `twice` | same |
| `AdminTest` line 62, `SystemTest` line 179 | the answer is a `String` | `.message` added | the answer now carries its key, the checked German text stays the same |

## Decisions of the implementer

1. `Msg` in `shared` instead of `strings.properties` for texts of the server
2. English on every device that is not German
3. A button on the login screen besides the settings
4. Outposts are translated by name in the app, changed names stay
5. Own server rules are never replaced by the English default
6. American English and the word list above
