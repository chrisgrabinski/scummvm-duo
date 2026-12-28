# ScummVM Duo

An **unofficial** fork of [ScummVM](https://www.scummvm.org/) for Android, aimed at **dual-screen
Android devices such as the Retroid Pocket Duo or the AYN Thor**. It shows classic SCUMM
adventures the way a dual-screen handheld is meant to be used:

- **Top screen:** only the scene (and the game's text line), scaled to the available space.
- **Bottom screen:** the interface, laid out for touch: the sentence line, the verbs and the
  inventory stacked vertically, with larger text and bigger tap targets.

This fork is not affiliated with or endorsed by the ScummVM team. For the regular ScummVM, see
the [official site](https://www.scummvm.org/). The original project README is kept in
[README.scummvm.md](README.scummvm.md).

## What it does

- **Two screens:** the scene on the top display, a touch interface on the bottom display.
- **Touch interfaces made for the bottom screen** for these games:

  | Game | Bottom screen |
  | --- | --- |
  | Indiana Jones and the Fate of Atlantis, The Secret of Monkey Island (CD), Monkey Island 2, Day of the Tentacle | Large verb tiles, the items as pictures in a grid, conversations as one tile per answer with scroll buttons. Each game in its own colours (Day of the Tentacle: one theme per kid) |
  | Indiana Jones and the Last Crusade, The Secret of Monkey Island (floppy), Zak McKracken (C64, DOS, Amiga, FM Towns), Maniac Mansion (v1, v2) | The same layout in the game's own font and colours, the items as text in two columns of tiles. Indy3's travel destinations and Monkey Island's sword-fight insults use the conversation view |
  | Sam & Max Hit the Road | The cardboard-box inventory stays on the bottom screen |
  | The Curse of Monkey Island | The chest stays on the bottom screen |
  | Other SCUMM games | The game's own interface strip, enlarged, on the bottom screen |

- **Every other game ScummVM supports** plays as usual on the top screen.
- **A game library** with covers: add a folder, pick a game, change its settings (touch mode,
  music, subtitles, volume) without editing `scummvm.ini`. Works with a controller.
- **Fist fights on the bottom screen** in Fate of Atlantis and the Last Crusade: a button per
  move, with both fighters' health and power.
- **A pause menu on the bottom screen** (Start): your saves as pictures, save, load, overwrite,
  delete, quit to the library.
- Mouse touch mode by default; a long press on the bottom screen is a right click.
- The app checks for a newer release on request (Settings).

Made for and tested on the **Retroid Pocket Duo**. Other Android devices with two displays,
such as the AYN Thor, should work but have not been tested.

## Installing

1. Download `ScummVM-Duo.apk` from the [latest release](https://github.com/chrisgrabinski/scummvm-duo/releases/latest)
   (or add this repository to [Obtainium](https://github.com/ImranR98/Obtainium) to get updates).
2. Install it. It needs Android 11 or newer on a 64-bit ARM device.
3. Open ScummVM Duo, add the folder with your games and start one.

The app installs as `app.scummvmduo`, so it sits next to the official ScummVM.

To turn the dual-screen layout off for a game, use the game's settings in the library. Without a
second screen, or while it is off, games show their normal picture on the one screen.

Known limitations:

- In Indiana Jones and the Last Crusade and Zak McKracken (FM Towns) the items are listed in a
  different order than on the game's own screen.
- Japanese, Korean, Chinese and Hebrew versions show their normal picture, without a bottom screen.
- Some rooms and versions (translations, other platforms) have not been looked at.

## How it works

See [docs/duo/DESIGN.md](docs/duo/DESIGN.md). To keep the fork up to date with ScummVM, see
[docs/duo/MAINTAINING.md](docs/duo/MAINTAINING.md). In short, the SCUMM engine tells the backend where
its interface elements are on the 320x200 game screen, and the Android OpenGL backend redraws
them in the bottom area and maps taps back to the original positions.

## Game data

No game data is included or provided. You need your own copies of the games.

## Credits and license

- [ScummVM](https://www.scummvm.org/) and its contributors (see [AUTHORS](AUTHORS) and
  [COPYRIGHT](COPYRIGHT)), which this is based on. Based on the ScummVM release
  `v2026.4.0`.
- [Oboe](https://github.com/google/oboe) (Apache-2.0) is needed to build the Android audio
  backend; it is not included in this repository.
- The dual-screen changes were written with AI assistance (Claude, by Anthropic) and directed and
  reviewed by the repository owner. ScummVM's
  [AI-GUIDELINES.md](AI-GUIDELINES.md) apply to contributions to the ScummVM project; these
  changes are not meant for upstream as they stand.

ScummVM is licensed under the GPL, version 3 or later (see [COPYING](COPYING) and
[LICENSES](LICENSES)). The changes in this fork are released under the same license.
