# Roadmap to 1.0

The plan to get ScummVM Duo to a release. Agreed 2026-12-17.

## Goals

1. **Android only**, for dual-screen handhelds (Retroid Pocket Duo, AYN Thor), with a fallback for one screen on phones and tablets.
2. **A modern frontend** in the style of Azahar RF and [Joey64](https://github.com/JoeysRetroHandhelds/Joey64): built for controllers, a box-art library, settings for each game, simple to add games.
3. **Modular code**, so that dual-screen support for current and new games stays easy to maintain and to rebase onto upstream.
4. **Mods**: optional improvements for each game, such as fullscreen modes.

Not in 1.0: engines other than SCUMM, shaders, and widescreen. The wide-room experiment stays on its own branch for now.

## Where it started (2026-12-17)

- `duo` is 51 commits on top of upstream `e9c3c1b`. Layouts exist for Zak/Maniac, Fate of Atlantis, Monkey Island 1 and 2, Day of the Tentacle, Sam & Max and The Curse of Monkey Island. All were checked by eye on a single-screen phone.
- Both areas are drawn into **one window**. Sending each area to its own physical display is not built yet, and the app has not run on a Duo or a Thor.
- The code for each game sits in the base `ScummEngine` (`verbs.cpp`, `scumm.h`) and relies on fixed script, variable and object numbers. The `OSystem` API numbers its element groups 0–9.
- Release builds still use the official application ID `org.scummvm.scummvm`. There is no CI and no signing key.

## Architecture

1. **`OSystem` API (`common/`), kept small.** A dual-screen interface with named element roles (sentence, verbs, inventory, …) instead of group numbers. The engine fills the lower screen either with areas of the game frame or with an image of its own. Taps on the lower screen come back as their own event. This is the only part that touches shared upstream files.
2. **Backend (`backends/graphics/dualscreen/`):**
   - A **layout engine** in plain C++ without GL, unit-tested with `make test`.
   - **Renderers:** a single window with the areas stacked, and two displays (an Android `Presentation` or a second activity on the secondary display, sharing the GL context).
   - An **input router** that maps taps on either screen to game coordinates.
   - **Device profiles:** Duo (1920×1080 on top, 1280×960 below), Thor, and a fallback for everything else. Hot-plug, sleep and a switched-off screen fall back to the single window.
3. **Engine adapters (`engines/scumm/dualscreen/`):** one class for each game, with a data table of its scripts, variables and slots, keyed by game variant or MD5. An unknown version gets the plain stretched strip. `ScummEngine` keeps only about 10 hook calls. A new game means one file and a table row, in the style of Joey64's `gamedb/games.json`, where each fix comes with its reason.

## Frontend

A Kotlin and Jetpack Compose launcher in front of the native engine:

- **Library:** add a folder once through Android's folder picker, and ScummVM's own detection (over JNI) adds the games. A cover grid from ScummVM's icon pack, search, recently played and favourites.
- **Settings:** global and for each game. They read and write `scummvm.ini`, so nobody edits the ini by hand. They cover display, audio and MIDI, controls, the dual-screen layout and mods.
- **Controls:** built for controllers, with gamepad mapping, mouse touch mode by default and a button combination for the in-game menu.
- **Launch integration:** accepts `scummvm:<id>` intents from NeoStation, ES-DE and Daijisho without the strict intent filter, so no launch is refused with result -92.
- **ScummVM's own launcher** stays reachable under "Advanced".
- **Update check** in the About screen, and an Obtainium link in the README.

## Mods

A registry of mods. Each mod has an ID, the games it applies to, its settings, and a switch for each game in the frontend.

- Fullscreen modes: stretch, crop to fill, integer scale.
- The game's text line on the bottom screen.
- Bottom screen: text size and theme, and what it shows (interface, nothing).

Later, not in 1.0: shaders, and widescreen once the experiment works.

## Milestones

| # | Milestone | Content | Done when |
|---|---|---|---|
| M0 | Clean up | GitHub Actions builds the arm64 APK. `duo` is rebased onto the latest upstream release tag. The app gets its own application ID (`app.scummvmduo`), name and icon, and a release signing key. Stale branches are removed. | A CI-built APK installs next to the official ScummVM on the Duo |
| M1 | Two-display spike | A rough prototype: scene on the top display, interface on the bottom one, taps working | Zak and Monkey Island play across both Duo screens |
| M2 | Restructure | The architecture above. Every game moved to an adapter. Layout unit tests, and repeatable screenshot checks over adb from savegames | Same behaviour as before, and a rebase touches only a few files |
| M3 | Dual display done properly | Device profiles, fallbacks, sleep and resume, frame pacing on both screens | Stable on the Duo, with the phone fallback working |
| M4 | Frontend | Library, settings, controls, launch intents | Add a folder and play, without touching the ini |
| M5 | Mods | Registry, fullscreen modes, bottom-screen options | Each mod can be switched on or off for each game |
| M6 | Release 1.0 | Compatibility list, user docs, versioning, GitHub Releases with a source tag, Obtainium | The checklist below is met |

## Release checklist for 1.0

- Every supported game has been played through its key scenes on a Duo.
- The app has its own name, application ID and icon, and is marked as unofficial in the app and the README. No game data is included.
- GPL: each release links to its source tag. Oboe and ScummVM are credited, and the AI disclosure is kept.
- The fork is synced with every ScummVM release. See `MAINTAINING.md`.

## Builds and tests

- APKs are built by GitHub Actions. The Android build needs more memory than a small machine has: Gradle has run out of memory on a 4 GB machine.
- Testing in CI uses the freely downloadable SCUMM demos. Full games are checked on a real Duo with the owner's own copies.
