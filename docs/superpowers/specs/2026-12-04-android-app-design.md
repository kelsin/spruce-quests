# Quests for Android (ES-DE) — design

## Intent

Bring Quests to Android handhelds (Retroid, AYN, Anbernic Android devices) for people who use the
ES-DE frontend. It works like the spruce app: four quests at a time, finished automatically from
real play, with a suggested game per quest. Both apps live in this repo and must keep the same
quest rules, so the rules get one home that both implement and both test against.

## Goals

- The same quest rules as spruce (slots, types, targets, crediting), defined once in `rules/`.
- Accurate play tracking on Android without a frontend fork: who played what, from when to when,
  excluding sleep.
- Completion found in the background, with a notification; the confirm screen on the next open,
  as on spruce.
- Controller-first UI with the same flow: board → suggestion (A Start, X Another, B Back) →
  completion confirm.
- The same 29 languages from the same translation files.

## Non-goals (v1)

- Launching a game inside ES-DE or launching emulators directly (see Launch).
- Play Store distribution, Storage Access Framework (SAF) storage, a home-screen widget,
  notifications during play.
- Frontends other than ES-DE (Daijishō, Beacon, Pegasus), and RetroArch's `.lrtl` runtime logs
  as a tracking source.

## Anti-goals

- The Kotlin and Python apps disagreeing on a rule without a CI failure.
- Crediting an idle or sleeping device: one forgotten session must not finish every quest.
- Quests changing behind the user's back: the background job never assigns or replaces quests.
- Writing to any file ES-DE owns other than the scripts Quests installs (mirrors the spruce rule
  of never writing spruce-owned files).

## Repo layout

```
rules/                     single definition of the quest rules (shared)
  RULES.md                 the rules in plain words; normative
  rules.json               slots, quest types, targets, thresholds
  cases/                   conformance cases; both test suites run every one
App/Quests/                spruce app (Python implementation), unchanged location
android/                   Android app (Kotlin implementation), self-contained Gradle project
scripts/gen_rules.py       rules.json -> App/Quests/quests/core/rules.py and android/.../core/Rules.kt
scripts/gen_android_strings.py  lang JSON -> android/app/src/main/res/values-*/strings.xml
```

`android/` is separate: its own Gradle build, its own CI workflow (path-filtered to `android/**`,
`rules/**` and the lang files). Releases are shared: one release-please package, one version and
tag (`vX.Y.Z`) for both apps, each release carrying the spruce zip and the APK. Nothing in `App/Quests` imports from `android/` or the reverse.

## Rules: one definition, two implementations

This is the answer to "where are the rules defined": **in `rules/`**. Each app's `core` is an
implementation of it, not a definition.

- `rules/RULES.md` states every rule in plain words: slots and bonus types, targets, the
  "only play that started after assignment counts" rule, independent crediting, the comeback and
  new-game history rules, eligibility for assignment (e.g. a system needs 5 games), vanished-quest
  replacement, folding, and how progress text is phrased. It is the reference when the code and a
  reader disagree.
- `rules/rules.json` holds every number and enum now in `quests/core/model.py` (`PLAY_TIME_S`,
  `SLOTS`, `BONUS_TYPES`, `MIN_SYSTEM_GAMES`, ...). `scripts/gen_rules.py` generates
  `quests/core/rules.py` (stdlib constants, imported by `model.py`) and `Rules.kt`. Generated
  files are committed with a "generated, do not edit" header, and CI fails if regenerating
  changes them. (Generated code, not runtime JSON loading, so the spruce zip needs no extra file
  and both cores stay dependency-free.)
- `rules/cases/` holds language-neutral JSON cases, grouped by area:
  - `progress/`: intervals + quest + now → `done`, `remaining_s`/`remaining_count`, `credited`.
  - `assign/`: catalog + intervals + recents + now → eligible slot results (eligible bonus types,
    eligible systems, eligible games), not the random pick.
  - `board/`: slots + intervals + catalog → kept / completed / replaced-because-vanished slots.
  - `folding/`: paths + launch files → game ids.
  - `describe/`: quest + progress → string key and placeholder values (not translated text).
  Python runs them in `tests/test_rules_cases.py`; Kotlin runs them in a JUnit parameterized test
  that reads `../rules/cases`. Both CIs run both on any change to `rules/`.
- Changing a rule = edit `RULES.md`, `rules.json` and/or cases, then make both implementations
  pass. CI stays red on the side that lags.
- Existing pytest unit tests stay; the cases cover cross-app behaviour, unit tests cover each
  implementation's own code (activity parsing, storage, data layer).
- Randomness is not part of the contract: cases test eligibility, implementations pick with their
  own RNG. Python's `assign` may need eligibility split out into testable functions; that refactor
  is in scope.
- `CLAUDE.md` changes: "targets are constants in `model.py`" becomes "rules are defined in
  `rules/`; never edit generated `rules.py` / `Rules.kt`".

## Play tracking on Android

Research (ES-DE master, Dec 2026) found:
- `gamelist.xml` has `playcount`, `lastplayed` (local time, `%Y%m%dT%H%M%S`) and cumulative
  `playtime`, written when ES-DE returns to the foreground. Not enough on its own: it keeps only
  the latest date, counts sleep, and loses a session if Android kills ES-DE.
- ES-DE custom event scripts run on Android (`sh script args`), off by default. `game-start` gets
  the ROM path; `game-end` fires only when ES-DE wakes, not when the game exits. Arguments are
  wrapped in `"` with the ROM path backslash-escaped; the game name is not escaped.
- Android usage access (`UsageStatsManager`) records which package is in the foreground and when
  the screen turns off, in milliseconds, kept about 10 days. It does not know the ROM.

Design:
1. **Start + identity: ES-DE scripts.** Quests writes `game-start/quests.sh` and
   `startup/quests.sh` into `<ES-DE>/scripts/`. Each appends one tab-separated line
   (`event`, `date +%s`, ROM path) to `<ES-DE>/quests/activity.tsv`. Scripts locate the log via
   `dirname "$0"`, exit 0 if the `quests/` folder is gone, log only `$1`, and stay tiny (ES-DE
   waits for them). The reader removes ES-DE's backslash escapes.
2. **End: usage access.** The emulator is the first package resumed within ~15 s after a START that
   is not ES-DE, the launcher or System UI. The session ends at the earliest of: that package
   pausing/stopping (short grace period), screen off, the next START, or an ES-DE `startup` line.
   Screen on + emulator resumed starts a new interval for the same game, like spruce's wake START.
   Usage access is **required**; without it there is no way to exclude sleep.
   **Resume rule** (my call): a later resume of the same emulator package continues the last
   START's game only if there is no newer START or ES-DE `startup` line, and either the screen
   went off in between (sleep, any length) or the emulator was away under 30 minutes (Home,
   Recents). Anything else (e.g. RetroArch opened from the launcher hours later) is not credited,
   because the game is unknown.
3. **Own store.** Built intervals are saved in app storage, since usage events age out after about
   10 days. The background job runs often enough (hourly) to never miss that window.
4. **No history before install.** Tracking starts when Quests is set up; play from before that is
   ignored (user's decision). Recents are empty on Android. Accepted consequences: `new_game`
   means "not played since Quests was set up", and `comeback` has no eligible games until a game
   played under Quests goes 30 days unplayed, so the bonus slot picks other types until then
   (existing eligibility logic already handles this).
5. **Game ids.** The data layer turns every absolute path into `Roms/<system>/<path under the
   system folder>`, so the shared rules see the same id shape as spruce. Paths are normalized
   (`/sdcard` → `/storage/emulated/0`). ES-DE game folders (`Game.ps3/`) arrive as the folder,
   so no folding; ES-DE folder links fold to the folder via gamelist `<folderlink>`.
6. **Health check.** Warn on the board when `CustomEventScripts` is off in `es_settings.xml`,
   when usage access is revoked, or when a gamelist `playcount` rose with no START line.

## Catalog

- ROM folder from `es_settings.xml` (`ROMDirectory`), per-system overrides from
  `custom_systems/es_systems.xml`.
- A system table (folder → full name, extensions) generated by script from ES-DE's MIT-licensed
  Android `es_systems.xml` and committed.
- Titles from gamelist `name`, else the file name. Skip `hidden` and `nogamecount` entries, the
  `androidapps` system, and disc files listed by an `.m3u`.
- SD card unmounted: ES-DE keeps all systems under one `ROMDirectory`, so an unmounted card means
  the catalog lists nothing, and the existing shared rule already covers it (an empty catalog
  keeps every quest instead of replacing them). The Android catalog must therefore return an empty
  list, not an error, when `ROMDirectory` is unreadable. No new per-system rule: a system whose
  folder is gone is treated as vanished, the same as on spruce. (Simplified from an earlier
  per-system proposal; a `custom_systems` folder on a second volume is the only case it misses.)

## Art

- Game art from ES-DE's scraped media: `<ES-DE>/downloaded_media/<system>/<type>/<rom stem>.<ext>`
  (or `MediaDirectory` from `es_settings.xml` when set). Preference: `miximages`, then `covers`,
  then `screenshots`, then `titlescreens`; `.png` or `.jpg`. Shown on the board rows and the
  suggestion screen; no art → text only.
- Theme art is not used: downloaded and bundled ES-DE themes live in app-internal storage that
  other apps can't read, and theme layouts differ.
- System logos: bundled SVGs taken from the MIT-licensed Linear theme source, only for systems in
  the system table and only logos whose terms (Linear's CREDITS) allow redistribution; no logo →
  the system's full name as text.

## Launch

ES-DE has no incoming intent, deep link or command line on Android, and reads collection files
only at startup. v1: the suggestion screen shows the game and system, and A opens ES-DE (its
launcher intent) for the user to start it. Launching emulators directly is out: it ignores the
emulator the user picked in ES-DE and double-counts with ES-DE's pending game-end.

## Background and state

- WorkManager periodic job (hourly) and on app open: read new script lines and usage events, save
  intervals, evaluate quests read-only, post one notification per newly finished quest
  (`POST_NOTIFICATIONS`).
- Only the app (on open) runs the board refresh: completion confirm, history append, replacement.
  One writer for state (single-process lock / transaction).
- State `quests.json` (same nested shape as the spruce `quests.json`) and `history.jsonl` in
  app-private storage.

## App

- Kotlin, Jetpack Compose, minSdk 30, single activity, D-pad focus; A/B via defaults, X handled
  explicitly. Leanback/touchscreen declared optional.
- Permissions: all-files access (as ES-DE uses), usage access, notifications. Setup flow walks
  through each, installs the scripts and tells the user to enable custom event scripts in ES-DE.
- Strings: generated from `App/Quests/quests/res/lang/*.json` (`{mins}` → `%1$d`). Android-only
  strings (setup, health check) live in `android/lang/<Language>.json` with the same
  matching-keys tests.
- Icon: `scripts/render_icon.py` also renders the adaptive-icon foreground.
- Distribution: signed APK attached to each `v*` GitHub release (see below).

## Approaches considered

- Tracking: gamelist `playtime` snapshots (no ES-DE setting change, but coarse, counts sleep,
  loses killed sessions) and RetroArch `.lrtl` logs (RetroArch only). Chosen: scripts + usage
  access, the closest match to spruce's START/STOP log.
- Rules sharing: one Python implementation on Android via Chaquopy (one copy of the code, but tens
  of MB, Python in the background job, a language bridge). Chosen by the user: shared `rules/`
  definition with generated constants and conformance cases run by both apps.
- Launch: ES-DE custom collection (not reloaded while ES-DE runs) and direct RetroArch intents
  (wrong emulator, double counting). Chosen: open ES-DE.
- Storage: SAF (Play-friendly, but can't reach ROMs on SD cards well and is slow). Chosen:
  all-files access, sideloaded.

## Phase 0: on-device checks before building the data layer

The interval builder's timing rules depend on behaviour only a device shows. The user runs the
checks on a Retroid Pocket Duo (dual screen); a single-screen run is the same device with ES-DE
and the game on one screen.

To make this mechanical, the first Android build is a debug **probe**: the app skeleton plus a
diagnostics screen that installs the two ES-DE scripts, asks for usage access, and exports a
report file (the raw `activity.tsv` plus every usage event for the last N hours, with package,
class and type). The user plays through a fixed scenario list, exports the report, and hands it
over; nobody reads events by hand. Scenarios:
1. Start a game whose file name has spaces, an apostrophe, `&` and parentheses (script arguments).
2. RetroArch: play 2 minutes, quit back to ES-DE.
3. Play, sleep 2 minutes, wake, play, quit.
4. Play, press Home, open another app, return through Recents, quit.
5. Play, force-stop ES-DE from Android settings, quit the game, reopen ES-DE (startup line).
6. Repeat 2 with two standalone emulators (e.g. PPSSPP, DuckStation).
7. Dual screen: ES-DE on one screen, game on the other; touch ES-DE mid-game; quit.

The build pauses after the device-independent work (rules, Python refactor, probe, UI, catalog,
strings) until the report is in. Findings go in `docs/android-notes.md` (the Android counterpart of
`docs/spruce-notes.md`) and set the grace and startup-window values. If a scenario breaks the
design (e.g. dual-screen sessions can't be ended reliably), the data-layer part of this doc is
revised with the user before building it; dual-screen support may move out of v1.

## Identity, signing and release

- App ID and Kotlin package: `io.github.kelsin.quests` (permanent).
- Signing copies `kelsin/android-mdns`: `android/scripts/setup-signing.sh` creates the keystore
  outside the repo and sets four Actions secrets (`ANDROID_KEYSTORE_BASE64`,
  `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) through `gh secret set`;
  the user runs it once. Unlike android-mdns (clipboard), it also saves everything to 1Password
  with `op item create`, as an item titled "Android Quest Keystore and Password": the password, a "Release signing" section with the keystore file attached,
  key alias, keystore type (PKCS12, one password), certificate SHA-256 and the repo/secret names
  (the same layout now on the android-mdns item). It then reads the attachment back and checks it
  matches the keystore before finishing. `app/build.gradle.kts` reads them from the environment; without them a
  release build is unsigned and CI fails with a pointer to the README.
- `versionName` from the root `version.txt`, `versionCode` computed from it (`1.2.3` → `1002003`).
- One release-please package for both apps (tag `vX.Y.Z`). The release job builds
  `assembleRelease`, verifies with `apksigner`, uploads `quests-android-vX.Y.Z.apk` next to
  `quests.zip`.

## Left to the builder

Gradle module layout, Room vs plain files for the interval store, exact case file schema,
grace-period and startup-window values (from Phase 0), the eligibility refactor shape in Python,
release-please multi-package config details, CI job layout.
