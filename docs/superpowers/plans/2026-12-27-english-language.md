# German and English Implementation Plan

> **Status:** postponed until the game gets closer to version 1.0. Written against commit `0b41357`. Compare files, line numbers and the next free
> decision number with the code before starting. The changes to existing tests listed in the spec are not approved yet.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The whole game in German and English, chosen on the device, with players of both languages on one server.

**Architecture:** The enum `Msg` in `shared` holds every sentence of the server in both languages. The server sends the finished German
text as before and next to it a `TextRef` (key and values), from which an English app builds its own sentence. The texts of the app
get a second file, and `Texts` decides in one place what is shown.

**Tech Stack:** Kotlin Multiplatform, kotlinx.serialization, Ktor, Exposed/SQLite, libGDX with KTX.

**Spec:** docs/superpowers/specs/2026-12-27-english-language-design.md

## Global Constraints

- Every German text the player sees today stays exactly as it is, character by character.
- New DTO fields have a default value. `CompatibilityTest` stays green with an empty `intended`. `numbers.txt` does not change.
- Entries of `Msg` are never renamed, the meaning of a placeholder never changes. Placeholders are `{0}`, `{1}` …
- English: American spelling, short sentences, "you", the word list of the spec.
- No `java.*` in `commonMain`. `runCatching`, `.not()`, KDoc and comments in English.
- Test first, watch it fail for the right reason. Existing tests change only where the table in the spec says so.
- No branch, no commit by the implementer: `git add` by name. The owner signs. Good points for a commit: after task 6 and after task 10.
- Gradle only with `--no-daemon`.
- The version number is not raised here. Whoever raises it records `compat/<version>.json`.

## Review Focus

- A ban reason or an announcement contains `{1}`: it appears as typed, it is not replaced (task 1).
- A known key arrives with fewer values than its sentence needs: the German text is shown, nothing crashes (task 1).
- The player switches the language with an open session and dialog: state and connection stay, the old bars no longer react (task 9).
- An English app on a server of version 0.2.0, or with a report stored before the update: fixed sentences in English, the rest in German (tasks 1, 7).
- The own rules of an admin are shown as written, never the English default instead (task 5).

---

### Task 0: Concept and decision

The concept is the binding specification and changes before the code.

**Files:** Modify `Ruinborn – Spielkonzept v1.md`, `docs/DECISIONS.md`.

- [ ] **Step 1:** Concept (German): line 39 without „andere Sprachen als Deutsch“, section 12 (both files, choice of the language, what is not translated), section 15 (key and values
  next to the text), section 16 (`rules.en.txt`), row „Sprache“ in section 19, one row in section 20.
- [ ] **Step 2:** `DECISIONS.md`: E-87 with the approach and the six decisions of the spec, note at E-23.

### Task 1: `Msg` and the formats

**Files:**
- Create: `shared/src/commonMain/kotlin/bayern/kickner/ruinborn/shared/text/GameText.kt`, `…/shared/text/Msg.kt`
- Modify: `shared/…/dto/Dtos.kt`, `shared/…/dto/Reports.kt`
- Test: `shared/src/commonTest/kotlin/bayern/kickner/ruinborn/shared/MsgTest.kt`

**Interfaces (produces):**
- `@Serializable data class TextRef(val key: String, val args: List<TextArg> = emptyList())`
- `@Serializable data class TextArg(val text: String, val label: String? = null, val time: Long? = null, val ref: TextRef? = null)`
- `data class GameText(val message: String, val ref: TextRef? = null)`
- `enum class Msg(val de: String, val en: String)` with `operator fun invoke(vararg args: Any): GameText`. A `TextArg` is taken as it is,
  a `GameText` becomes `TextArg(message, ref = ref)`, everything else `TextArg(toString())`.
- `Msg.Companion.byGerman(text: String): Msg?`, only entries without placeholders
- `fun Enum<*>.arg(german: String = name): TextArg` with label `<class>.<name>`, `fun outpostArg(name: String): TextArg` with label `outpost.name.<name>`
- `fun TextRef.english(show: (TextArg) -> String = { it.ref?.english() ?: it.text }): String?`, `null` for an unknown key or missing values.
  Placeholders are replaced in a single pass (`Regex("""\{(\d+)}""")`), so values are never searched again.
- `ErrorDto.ref`, `ReportDto.titleRef`, `SystemReport.titleRef`, `SystemReport.textRef`, `BattleParticipant.nameRef`,
  `AdminCommandResponse.ref`, `ChatPostResponse.systemRef` (all `TextRef? = null`, last in the list), `RulesDto.english: String? = null`

- [ ] **Step 1: Write the failing tests** in `MsgTest`:
  - `germanAndEnglishUseTheSameValues`: the sets of placeholders of `de` and `en` are equal for every entry, numbered from 0 without gaps.
  - `englishIsEnglish`: no entry has an empty `en` or one of `äöüßÄÖÜ` in it.
  - `fixedGermanSentencesAreUnique`: no two entries without placeholders share `de`.
  - `valuesAreFilledIn`: `Msg.HQ_NEEDS(10, BuildingType.LAB.arg("Forschungslabor"), 5).message == "HQ 10 erfordert Forschungslabor 5."`, and
    `english { if (it.label == "BuildingType.LAB") "Research lab" else it.text } == "HQ 10 requires Research lab 5."`
  - `valuesAreNotSearchedForPlaceholders`: `Msg.BANNED_BECAUSE("{0} {1}")` gives `Dein Konto ist gesperrt: {0} {1}` and `Your account is banned: {0} {1}`.
  - `sentenceInsideASentence`: `Msg.TARGET_GONE_BECAUSE(4, 5, Msg.OUTPOST_IS_OURS())` contains no German in English.
  - `unknownKeyOrMissingValuesGiveNothing`: `TextRef("NEW_KEY").english() == null`, `TextRef("HQ_NEEDS").english() == null`.
  - `survivesJson`: an `ErrorDto` with a `ref` equals itself after `ApiJson`. `{"code":"NOT_FOUND","message":"x"}` reads with `ref == null`,
    and `ErrorDto(NOT_FOUND, "x")` writes no `ref`.
- [ ] **Step 2:** `./gradlew --no-daemon :shared:jvmTest --tests '*MsgTest*'` → does not compile, `Msg` is missing.
- [ ] **Step 3: Implement.** `Msg` starts with the entries the tests name. The other entries come with the task that uses them.
- [ ] **Step 4:** The same command → PASS. `./gradlew --no-daemon :server:test --tests '*CompatibilityTest*'` → PASS.

### Task 2: Refusals

**Files:**
- Modify: `server/…/engine/Basics.kt`, every file with `fail(` or `ensure(` (`engine/*`, `admin/Admin.kt`), `api/Routes.kt`, `App.kt`,
  `shared/…/rules/Validation.kt`, `shared/…/text/Msg.kt`
- Test: create `server/src/test/kotlin/bayern/kickner/ruinborn/server/TranslationTest.kt`

**Interfaces:**
- Consumes: `Msg`, `GameText`, `TextArg`, `Enum.arg()` (task 1)
- Produces:
  - `data class GameError(val code: ErrorCode, val text: GameText) { val message: String get() = text.message }`
  - `fun fail(code: ErrorCode, text: GameText)`, `inline fun ensure(condition: Boolean, code: ErrorCode, text: () -> GameText)`
  - `fun technical(code: ErrorCode, english: String): ResultOf2.Failure<GameError>`
  - `fun Ctx.timeArg(ms: Long) = TextArg(formatTime(ms), time = ms)`
  - `ApplicationCall.respondError(status, code, text: GameText)`, and `respondTechnical(status, code, english: String)`
  - every function of `Validation` returns `GameText?` instead of `String?`

The functions with a `String` are removed, so the compiler lists every place that is left. Usage: `ensure(x, CODE) { Msg.HERO_BUSY() }`.

Sentences built from pieces become entries of their own:

| Today | Entries |
| --- | --- |
| `banText` | `BANNED`, `BANNED_BECAUSE(reason)`, `BANNED_FOR_GOOD`, `BANNED_FOR_GOOD_BECAUSE(reason)`; `banText` returns `GameText` |
| `fieldRequirementText`, `producerName` | `FIELD_NEEDS_FARM(level)`, `FIELD_NEEDS_SAWMILL(level)`, `FIELD_NEEDS_STEEL_MILL(level)` |
| `germanName` in `HQ … erfordert …` | `HQ_NEEDS(level, type.arg(type.germanName), needed)`; the resource buildings get `Msg.RESOURCE_BUILDING()` as value |
| `bildet ${unit.name} aus` | `BUILDING_TRAINS(unit.arg())` |
| `LEVEL_GAP_TEXT` | `LEVEL_GAP`, the constant goes away |
| `outpostRallyObsolete` | returns `GameText?` |
| no chests | `NO_CHESTS`, `NO_CHESTS_OF_RESOURCE` |

Technical, English only: `Ungültige Anfrage.` → `Invalid request.`, `Interner Fehler.` → `Internal error.`, `Server fährt herunter.` →
`The server is shutting down.`, `Zugriff nur über den Proxy.` → `Access only through the proxy.`, all `Unbekannte…` of `Routes.kt`,
the unknown channel, action and ranking. `Basis fehlt.` stays a normal entry, `RejectionTest` checks its text.

- [ ] **Step 1: Write the failing tests** in `TranslationTest`:
  - `refusalsCarryTheirKey`: over HTTP like `ApiAccessTest`. A login with a wrong password gives `message == "Name oder Passwort falsch."` and
    `ref!!.english() == "Wrong name or password."`; a march to a tile outside the map gives `"This tile is outside the map."`.
  - `namesInsideRefusalsCanBeTranslated`: the refusal of `HQ 10` without the lab has the message `HQ 10 erfordert Forschungslabor 5.` and a value
    with label `BuildingType.LAB`.
  - `timesInsideRefusalsCanBeTranslated`: a muted player writes, the value has `time == mutedUntil`.
  - `technicalErrorsAreEnglish`: `POST /api/build` with the body `{` gives `message == "Invalid request."` and no `ref`.
- [ ] **Step 2:** `./gradlew --no-daemon :server:test --tests '*TranslationTest*'` → FAIL, `ref` is `null`.
- [ ] **Step 3: Implement**, file by file until everything compiles.
- [ ] **Step 4:** `./gradlew --no-daemon :shared:jvmTest :server:test` → PASS without a change to an existing test. A failure in
  `RejectionTest` means a German text has changed: fix the entry, not the test.

### Task 3: Reports

**Files:**
- Modify: `server/…/engine/MapView.kt`, `Queries.kt`, `Battle.kt`, `Fights.kt`, `Rallies.kt`, `Marches.kt`, `Outposts.kt`, `AllianceTech.kt`,
  `Alliances.kt`, `BaseCommands.kt`, `Progress.kt`, `Shop.kt`, `admin/Admin.kt` (announcement), `Msg.kt`
- Test: `TranslationTest.kt`

**Interfaces (produces):**
- `StoredReport(title: String, data: ReportPayload, titleRef: TextRef? = null)`
- `Ctx.addReport(pid: Long, payload: ReportPayload, title: String, titleRef: TextRef? = null): Long` (existing tests call it without the last value)
- `Ctx.addReport(pid: Long, payload: ReportPayload, title: GameText): Long`
- `Ctx.addSystemReport(pid: Long, title: GameText, text: GameText): Long`
- `Fighter.nameRef: TextRef? = null` (last), `Ctx.monsterFighter(name: GameText, level: Int)`, `Ctx.targetUnavailable(m: MarchRow, reason: GameText? = null)`,
  `Ctx.informAlliance(allianceId: Long, title: GameText, text: GameText, except: Set<Long>)`
- `activateShield(pid, durationMs, label: String)` keeps its signature, tests call it. The value is `TextArg(label, ref = Msg.byGerman(label)?.invoke()?.ref)`,
  with entries for `Friedensschild`, `Erholungsschild` and `Sperrschild`.

Rules for the entries:
- Titles with two outcomes become two entries, e.g. `WON_AGAINST(name)` and `LOST_AGAINST(name)`.
- Names of outposts are passed as `outpostArg(site.name)`, items as `item.arg()`, alliance progress as `tech.arg(tech.label())`.
- Gift for everyone: `GIFT_TEXT(message, count, item.arg())`, the message is the admin's text or `Msg.GIFT_DEFAULT()`.
- Announcement: the title is `ANNOUNCEMENT(text.take(40))`, the text itself stays free text without a key.

- [ ] **Step 1: Write the failing tests** in `TranslationTest`:
  - `everyKindOfReportIsTranslated`: produces a won and a lost fight against zombies, base, gathering march, nest and outpost, a horde, a scout
    report on both sides, a gathering report, a shield (start, end), alliance progress, a gift for everyone, a march without a target and a cancelled rally.
    Reuse the way `CompatibilityTest.answers` and `OutpostTest` set up their worlds. For every report `titleRef!!.english()` is not `null`, and title, text
    and names of the fighters contain no match of `Regex("[äöüßÄÖÜ]|\\b(der|das|und|nicht|ist|eine?|deine?|Stufe|gegen|für|mit|von|kein|bei)\\b")`
    apart from names of players and outposts.
  - `announcementsStayAsWritten`: the text `Heute {0} Neustart` arrives unchanged with `textRef == null`.
  - `reportsFromBeforeTheUpdateStayReadable`: a stored `{"title":"Schild beendet","data":{"type":"system","title":"Schild beendet","text":"x"}}`
    opens with this title and `titleRef == null`.
- [ ] **Step 2:** `./gradlew --no-daemon :server:test --tests '*TranslationTest*'` → FAIL, `titleRef` is `null`.
- [ ] **Step 3: Implement.**
- [ ] **Step 4:** `./gradlew --no-daemon :server:test` → PASS without a change to an existing test.

### Task 4: Answers to admin commands

**Files:** Modify `server/…/admin/Admin.kt`, `api/Routes.kt`, `Msg.kt`. Test: `TranslationTest.kt`, and with the owner's approval
`AdminTest.kt:62` and `SystemTest.kt:179` (`.message` added).

**Interfaces (produces):** `Ctx.adminCommand(adminId: Long, cmd: AdminCommand, passwordHash: String? = null): Res<GameText>`.
`ADMIN_HELP` becomes `Msg.ADMIN_HELP`, the commands themselves stay the same, only their placeholders are translated (`<name> <duration> [reason]`).
Several lines (`/reports`) are joined with `Msg.TWO_LINES("{0}\n{1}")`.

- [ ] **Step 1: Write the failing test** `adminAnswersAreTranslated`: `/mute max 30m` through `POST /api/admin/command` and through `POST /api/chat/world` both carry a
  reference whose English text starts with `max may not write until`. `/reports` with two open reports gives two lines in English.
- [ ] **Step 2:** `./gradlew --no-daemon :server:test --tests '*TranslationTest*'` → FAIL.
- [ ] **Step 3: Implement** and add `.message` in the two approved places.
- [ ] **Step 4:** `./gradlew --no-daemon :server:test` → PASS.

### Task 5: Server rules

**Files:** Create `server/src/main/resources/rules-default.en.txt` (translation of `rules-default.txt`, first line `Server rules`). Modify `ServerRules.kt`, `App.kt`, `Routes.kt`.
Test: `TranslationTest.kt`.

**Interfaces (produces):** `ServerRules.english(path: String?): String?` next to the unchanged `load(path)`. It returns the content of `<name>.en.<extension>` beside
the file at `path` if there is one, else the English default if `load(path)` equals the German default, else `null`. `GET /api/rules` sends it in `RulesDto.english`.

- [ ] **Step 1: Write the failing tests:** `defaultRulesExistInEnglish` (no path, and a file with the text of the German default), `ownRulesAreNotReplaced` (own text → `null`),
  `ownRulesInEnglish` (`rules.en.txt` beside it → its text), `installScriptWritesTheDefaultRules` (the text between `<<'RULES'` and `RULES` in
  `deploy/install.sh` equals `rules-default.txt`; otherwise installed servers would silently lose the English rules).
- [ ] **Step 2:** `./gradlew --no-daemon :server:test --tests '*TranslationTest*'` → FAIL. **Step 3: Implement.** **Step 4:** the same → PASS.

### Task 6: Errors at the start in English

**Files:** Modify `shared/…/balance/BalanceValidator.kt`, `server/…/ServerConfig.kt` (`problems()`), `Main.kt` (messages before the exit), `sim/SimMain.kt`
(unreadable balance). Test, with the owner's approval: `BalanceAndDtoTest.kt:73,79`, `LongGameRulesTest.kt:77`, `OutpostRulesTest.kt:61,62`.

- [ ] **Step 1: Change the approved assertions** to `balance.json unreadable`, `warehouse`, `overlaps`, `twice`, and add `problemsAreEnglish` to `TranslationTest`:
  a config with port 0, an empty invite code and a wrong timezone, and a balance with a broken shop, give no text with `[äöüßÄÖÜ]` or `ungültig|muss|darf|fehl`.
- [ ] **Step 2:** `./gradlew --no-daemon :shared:jvmTest :server:test --tests '*TranslationTest*'` → these assertions FAIL.
- [ ] **Step 3: Implement.** The keys of the config and balance stay in the messages.
- [ ] **Step 4:** `./gradlew --no-daemon :shared:jvmTest :server:test` → PASS. The server part is complete and can be committed on its own.

### Task 7: The app knows two languages

**Files:**
- Create: `core/…/client/ui/Language.kt`
- Modify: `core/…/ui/Texts.kt`, `ui/Fmt.kt`, `ui/DisplaySettings.kt`, `RuinbornGame.kt` (`LaunchOptions`, order in `create()`), `Assets.kt`,
  `dialog/SocialDialogs.kt`, `dialog/MapDialogs.kt`, `dialog/AdminDialogs.kt`, `dialog/GameDialog.kt`, `dialog/ShopDialogs.kt`, `render/MapRenderer.kt`, `screen/LoginScreen.kt`,
  `client/…/net/ApiClient.kt`, `client/…/GameClient.kt`, both launchers
- Test: `core/src/test/…/client/FmtTest.kt` (additions), create `core/src/test/…/client/TextsTest.kt`

**Interfaces (produces):**
- `enum class Language { DE, EN }`, `enum class LanguageChoice { AUTO, DE, EN }`, `fun LanguageChoice.on(device: String): Language` (`AUTO`: `DE` if `device == "de"`, else `EN`)
- `LaunchOptions.language: String = "de"`. Both launchers pass `Locale.getDefault().language`, the desktop also takes `--language de|en`.
- `DisplaySettings.language: LanguageChoice` (key `language`, unknown values count as `AUTO`)
- `Texts.language: Language` (default `DE`, internal setter for tests), `Texts.load(language: Language)`. English is read from `i18n/en/strings` with `Locale.ROOT`, German from
  `i18n/strings` with `Locale.ROOT`.
- `Texts.find(key: String): String?`, `null` without an entry
- `Texts.server(message: String, ref: TextRef?): String` after the table "What the app shows" in the spec. Values: `time` → `Fmt.dateTime`, `label` →
  `find(label)`, `ref` → the same rules again, else `text`.
- `fun outpostName(name: String): String = Texts.find("outpost.name.$name") ?: name`
- `ApiResult.Fail(code, message, status = 0, ref: TextRef? = null)`
- `GameClient.textOf: (String, TextRef?) -> String = { message, _ -> message }`, used for the toast in `command` and the reason in `endSession`. `RuinbornGame` sets it to `Texts::server`.
- `Fmt` reads `Texts.language`. Its few words (`Tage`, `gerade eben` …) stay in `Fmt`, `FmtTest` runs without the text files.

Places that show texts of the server and go through `Texts.server`: `LoginScreen` (error), `GameDialog:264` (error), `AdminDialogs:196`, the system lines in the chat,
`ReportDto.title`, `SystemReport.text`, `BattleParticipant.name`, results of `Validation`. A deleted chat message shows `tr("chat.deleted")` (new key, German
`Nachricht entfernt`). Names of outposts go through `outpostName`: `MapRenderer:505`, `MapDialogs` (4 places), `SocialDialogs` (territory row, `RallyDto.targetName` if
`targetKind == OUTPOST`, `BattleReport.targetName`). `RulesDialog` and the login screen show `english ?: text` in English, and the dialog also removes the English title.
Fixed texts of `ApiClient` and `GameClient`: `NO_CONNECTION` and `SIGN_IN_AGAIN` become entries of `Msg`, the four about unreadable answers become English.

- [ ] **Step 1: Write the failing tests.**
  - `FmtTest`, each inside `english { … }`, which sets the language and always restores German: `12_345 → "12.3k"`, `9_999 → "9,999"`, `1.5 → "1.5"`,
    `0.015 → "1.5%"`, `rough(132 h) → "5 days 12 h"`, `rough(26 h) → "1 day 2 h"`, `age(0) → "just now"`, `age(3 h) → "3 h ago"`, `age(2 days) → "2 days ago"`,
    `dateTime(T) → "27 Dec 18:00"`, `date(T) → "27 Dec 2026"` with T = 27.12.2026 18:00 in Berlin.
  - `TextsTest`: `deviceDecidesUnlessThePlayerDid` (`AUTO` with `de`, `en`, `fr` → `DE`, `EN`, `EN`; `DE` with `en` → `DE`),
    `germanShowsTheTextOfTheServer` (message `A`, any reference → `A`), `englishBuildsItsOwnSentence`, `englishKnowsFixedSentencesWithoutAKey`
    (`"Der Held ist bereits unterwegs."` without a reference → `"This hero is already on the move."`), `unknownStaysAsItCame`, `unknownStoredLanguageCountsAsAutomatic`.
- [ ] **Step 2:** `./gradlew --no-daemon :core:test --tests '*FmtTest*' --tests '*TextsTest*'` → does not compile, `Language` is missing.
- [ ] **Step 3: Implement.** For this task `assets/i18n/en/strings.properties` is a copy of the German file, task 8 translates it.
- [ ] **Step 4:** `./gradlew --no-daemon :client:jvmTest :core:test :server:test` → PASS. All existing tests of the app run in German without a change.

### Task 8: The English texts

**Files:** Modify `assets/i18n/en/strings.properties` (883 entries plus the new ones), `assets/i18n/strings.properties` (new keys). Test: `AssetsTest.kt` (additions).

New keys in both files: `outpost.name.<German name>` for the nine outposts, `chat.deleted`, `settings.language`, `settings.language.text`, `settings.language.AUTO`, `.DE`, `.EN`
(the last two read `Deutsch` and `English` in both files), `login.language` (German file: `English`, English file: `Deutsch`).

- [ ] **Step 1: Write the failing tests** in `AssetsTest`:
  - `bothLanguagesHaveTheSameKeys`, `bothLanguagesUseTheSameValues` (sets of placeholders per key)
  - `englishTextsAreTranslated`: no value of the English file has an umlaut or equals the German one. Words that are the same in both languages stand in a list
    in the test, e.g. `Chat`, `Shop`, `Name`, `Maximum`, `HQ {0}`, `Deutsch`.
  - `fontsCanDrawEnglishTexts`: like `fontsCanDrawEveryText`, for the English file, both languages of `Msg` and the months of `Fmt`.
  - `everyOutpostHasAnEnglishName`: for all names in `BalanceCodec.default.outposts.sites`.
- [ ] **Step 2:** `./gradlew --no-daemon :core:test --tests '*AssetsTest*'` → `englishTextsAreTranslated` FAILS with the whole list.
- [ ] **Step 3: Translate** section by section, with the word list of the spec. Look at the place in the code where a text is short (buttons, tabs, bars) or put together
  from several keys (`Hud`, `ShopDialogs:21`, `SocialDialogs:113–138`).
- [ ] **Step 4:** The same command → PASS.

### Task 9: Switching

**Files:** Modify `RuinbornGame.kt`, `ui/Hud.kt`, `screen/WorldScreen.kt`, `screen/LoginScreen.kt`, `dialog/MoreDialogs.kt` (`SettingsDialog`).
Test: create `core/src/test/…/client/app/LanguageTest.kt`, additions to `DialogWidthTest.kt`.

**Interfaces (produces):** `RuinbornGame.setLanguage(choice: LanguageChoice)`: stores the choice, loads the texts, closes the dialogs, removes, disposes and creates all three
screens and shows the same one again. `Hud.dispose()` ends its subscription (`GameStore.listen` returns the function for it) and is called by `WorldScreen.dispose()`.
Without that the old bars would keep updating on a disposed stage.

- [ ] **Step 1: Write the failing tests.** Every test puts the app back to German in `finally`, all tests share one app.
  - `switchingInTheSettings`: tap `English` in the settings. The base is shown with English bars, `game.client.state` is the same object, nothing was sent to the server.
  - `switchingBackAndForthLeavesNothingBehind`: switch four times, then change the state. The number of listeners of the store is the same as before (read by reflection).
  - `switchingOnTheLoginScreen`: tap `English`. The fields have English hints and the typed server address is still there.
  - `choiceIsStored`: after the switch the preferences hold `language = EN`.
  - `DialogWidthTest.noGermanLeft` (there, because it needs the private list of dialogs): in English, every dialog plus the bars of base and map. No visible text matches the expression from task 3 or equals a German value from
    `strings.properties` that differs from the English one. Texts contained in an answer of `normalWorld` (names, chat, reports) are left out.
  - `DialogWidthTest.fitsInEnglish`: `check()` with `normalWorld`, `hugeWorld` and `emptyWorld` in English.
- [ ] **Step 2:** `./gradlew --no-daemon :core:test --tests '*LanguageTest*' --tests '*DialogWidthTest*'` → does not compile, `setLanguage` is missing.
- [ ] **Step 3: Implement.** The row in the settings uses the existing `choice()`. The login button sits below the version and switches to the other language. It keeps what was
  typed into the server field.
- [ ] **Step 4:** The same command → PASS. Texts that are too wide get a shorter wording, not a smaller font.

### Task 10: Documents and a look at the real app

**Files:** Modify `docs/DEVLOG.md`, `docs/OPERATIONS.md`, `docs/RELEASE_NOTES.md`, `README.md`, `CLAUDE.md`.

- [ ] **Step 1:** `CLAUDE.md`: texts of the app in both files, texts of the server only as `Msg` with both languages, `technical()` for the rest, entries are never renamed.
  `OPERATIONS.md`: `rules.en.txt`. `README.md` lines 21 and 87 and the release notes: the game is in German and English. `DEVLOG.md`: a new section.
- [ ] **Step 2:** `./gradlew --no-daemon build` → BUILD SUCCESSFUL, `git diff --stat -- '*numbers.txt' '*compat*'` → empty.
- [ ] **Step 3:** Start the local server (`dev/config.json`) and the desktop client with `--language en`, `--login` and `--screenshot` for base, map, reports, alliance, settings and login.
  Look at every picture. Provoke one refusal and read one battle report in English and in German.
