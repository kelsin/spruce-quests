# quests

[![CI](https://github.com/kelsin/quests/actions/workflows/ci.yml/badge.svg)](https://github.com/kelsin/quests/actions/workflows/ci.yml)
[![spruce Development smoke](https://github.com/kelsin/quests/actions/workflows/spruce-dev.yml/badge.svg)](https://github.com/kelsin/quests/actions/workflows/spruce-dev.yml)

"Quests" is an app for [spruceOS](https://github.com/spruceUI/spruceOS) handhelds. It gives you
four quests at a time and marks them done from on-device play data. It is a native PyUI app
(`pyuiEntry`), so it runs inside PyUI's own process.

- **Slots and types**: `play_time` (any game, 30 min), `system_time` (a system with at least 5
  games, 20 min), `game_time` (one game, 10 min) and a `bonus` slot that is one of `variety`
  (3 games, 10 min each), `sampler` (3 systems, 10 min each), `comeback` (a game not played in
  30 days, 20 min) or `new_game` (a never-played game, 20 min).
- **Board**: the Quests screen lists the four slots with time or count left.
- **Completion**: only play that started after a quest was assigned counts, and every quest is
  credited independently. Quests are evaluated when the app opens; finished ones show a
  confirm screen and are replaced by a new quest.
- **Suggestion and launch**: A on a quest suggests a game and launches it through PyUI. The
  suggestion screen buttons are A Start, X Another and B Back. Folder-launched games (PSP,
  EasyRPG, CoCo) count as one game.
- **Languages**: screen text comes from `App/Quests/quests/res/lang/<Language>.json`, picked by
  spruce's language setting with per-string English fallback. The 28 non-English files are
  machine-translated and unreviewed: corrections welcome. Edit the JSON; keys and
  `{placeholders}` must match `English.json` (tests check this).
- **Not supported yet**: returning to the app after a game. Quests exits when a game starts.

**Rules**: [rules/RULES.md](rules/RULES.md) is the single definition of the quest rules, shared
with the planned Android port. Constants live in `rules/rules.json` (generating
`App/Quests/quests/core/rules.py` via `scripts/gen_rules.py`) and conformance cases in
`rules/cases/`, which every implementation runs.

State is kept in `<Saves>/quests.json`; each completed quest is appended to
`<Saves>/quests-history.jsonl`. Play data is read from spruce's `activity.jsonl`.
The launch path is untested on real hardware.

## Install

Copy the `App/Quests` folder to the `App/` folder of the SD card, so it ends up as
`/mnt/SDCARD/App/Quests`. spruce updates leave apps it does not know about alone.

Each [release](https://github.com/kelsin/quests/releases) has a `quests.zip` asset
holding `App/Quests/` as it sits on the card: unzip it at the root of the SD card.

## Develop

Requires [uv](https://docs.astral.sh/uv/) and a local spruceOS checkout (default `~/src/spruceOS`).
spruce is only read, never modified.

```sh
uv sync                                  # Python 3.10, pytest, pillow, pysdl2
scripts/dev.sh [spruce-checkout]         # windowed PyUI desktop with Quests installed
uv run python scripts/render_icon.py     # regenerate App/Quests/quests.png
```

`scripts/dev.sh` builds a test SD card under `.scratch/dev/` (`scripts/make-sdcard.sh`; symlinks,
except `Themes` which is copied) and runs spruce's `desktop.py` against it. Extra arguments go to
`desktop.py` but only after the checkout path: `scripts/dev.sh ~/src/spruceOS --res 1280x720`.

With no ROMs the board shows "No quest available" in every row; pass `--roms <dir>` (a folder
named `Roms` with `<SYSTEM>/` subfolders, e.g. `scripts/dev.sh ~/src/spruceOS --roms ~/Roms`).

## Test

```sh
uv run pytest                                                  # unit tests
uv run python scripts/smoke.py --spruce ~/src/spruceOS         # headless PyUI smoke test
```

The smoke test builds a card with fixture ROMs (6 GBA, 1 SFC, 1 MD; desktop mode does not
launch games) and seeds a
`play_time` quest plus a 1900 s play session. It opens Apps, then Quests, dismisses the
completion confirm, opens the `play_time` row's game suggestion, then backs out. It fails
on an app error in `pyui.log`, a missing `Quests:` marker (completed, board, suggest,
closed), a history file without one `play_time` record, or screens that do not change. Screenshots (`apps`, `board`, `suggest`, `back`) land in
`.scratch/smoke/shots/`.

## CI

- **CI** (`.github/workflows/ci.yml`): every push and pull request runs the unit tests on
  Python 3.10 and checks that `App/Quests/quests/core` imports no PyUI modules.
- **spruce Development smoke** (`.github/workflows/spruce-dev.yml`): daily, and on demand,
  sparse-clones `spruceUI/spruceOS@Development` and runs the smoke test. Screenshots and
  `pyui.log` are uploaded as an artifact.
- **Android** (`.github/workflows/android.yml`): builds and tests the Android port in `android/` and uploads the
  debug APK as an artifact.

A red daily run can mean spruce `Development` changed something the app depends on (PyUI
internals are not a stable API) or that our own app change broke it: push CI does not run the
smoke test. Run `scripts/smoke.py` locally to tell which. Look at the uploaded `pyui.log` and
screenshots, then fix `App/Quests/quests/app.py` or `App/Quests/quests/ui/`, the only code that imports PyUI.

GitHub disables scheduled workflows after 60 days without repo activity; re-enable the daily
run from the Actions tab.

- **Releases** (`.github/workflows/release-please.yml`): release-please keeps a release PR open
  from the conventional commits on `main`; merging it tags `vX.Y.Z`, writes `CHANGELOG.md` and
  `version.txt`, and attaches `quests.zip` (built by `scripts/package.py`). PR titles must be
  conventional commits (`.github/workflows/pr-title.yml`), since squash merges use them. The Android app shares
  the version: every release also attaches the signed `quests-android-vX.Y.Z.apk`.

## Layout

```
App/Quests/              the app, copied to the SD card
  config.json            app registration for PyUI
  quests.png             icon, rendered by scripts/render_icon.py
  quests/app.py          entry point and screen flow; imports PyUI (utils.logger) and ui/
  quests/ui/             PyUI screens and game library (imports PyUI)
  quests/core/           PyUI-free logic (activity reader, quest rules, state)
rules/                   quest rules: RULES.md, rules.json constants, conformance cases/
android/                 separate Gradle project: Kotlin/Compose Android port
scripts/                 dev.sh, make-sdcard.sh, smoke.py, render_icon.py, gen_rules.py
tests/                   pytest for quests/core and the app folder
.github/workflows/       ci.yml, spruce-dev.yml, android.yml, release-please.yml
docs/spruce-notes.md     what we learned about spruce, and why the repo is shaped this way
```

See [docs/spruce-notes.md](docs/spruce-notes.md) for the research behind the design.

## License

MIT, see [LICENSE](LICENSE).
