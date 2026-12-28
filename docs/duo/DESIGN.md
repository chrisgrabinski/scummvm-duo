# Split screen design

## Overview

SCUMM games draw everything into one 320x200 frame: the scene and text line at the top, and a
verb and inventory bar in the bottom rows (from the verb virtual screen's `topline`, 144 for most
games). The Android backend can show that frame as two stacked areas:

- **Top area:** rows above the split, with their aspect ratio kept, centered.
- **Bottom area:** the interface, drawn by the backend.

Everything is drawn from the game's own texture, so the game logic, fonts and colors are
untouched.

## Parts

### OSystem API (`common/system.h`)

- `kFeatureSplitScreen`: turns the layout on or off. The split row is passed in the transient
  config key `split_screen_row`.
- `setSplitScreenElements()`: the engine reports `SplitScreenElement`s (a rectangle in game
  coordinates and a role, `OSystem::SplitScreenRole`) so the backend can lay them out.

Group ids: 0 sentence line, 1 verbs, 2 inventory items, 3 inventory arrows, 4 and 5 boxes shown
whole (verb box, inventory box), 6 verb texts inside the verb box, 7 inventory slots inside the
inventory box, 8 inventory items and 9 the empty slot, both in the image set with
`setLowerScreenImage()` rather than in the game screen.

### Backend

- `backends/graphics/windowed.h`: split state, the area computation and the two coordinate
  conversions (`convertWindowToVirtual`, `convertVirtualToWindow`), which map taps in the bottom
  area to the game position of what was tapped.
Our backend code is in `backends/graphics/dualscreen/`; upstream files only call into it.

- `backends/graphics/dualscreen/split-screen-layout.h`: the layout of the bottom area. It has three modes:
  - plain: the bottom rows of the frame, scaled to the width and centered (on a bottom display;
    stretched up to 150 % in a single window);
  - rows: sentence line, then verbs and inventory as rows of separately scaled texts, at most 4
    verb columns (the verbs of extra columns go on a last row);
  - boxes: whole boxes of the frame, stacked. The verb box is redrawn in column slices so that its
    columns are equal and its texts keep their proportions.
- `backends/graphics/dualscreen/opengl-dualscreen.cpp`: draws the cells from the game texture, the
  stacked screens (snapshot and lower screen image) and the bottom display (`renderLowerDisplay`).
  `opengl-graphics.cpp` only calls `drawDualScreenLayer()` and `updateDualScreenTextures()`.
- `backends/graphics/dualscreen/android-input.cpp`: where taps on the bottom area go (lower screen
  image touches, item grid arrows).
- `backends/graphics/android/android-graphics.*`: enables the feature and forwards the elements.

### SCUMM engine

- `engines/scumm/dualscreen/interface.cpp` (called from a hook in `gfx.cpp`): `updateSplitScreen()` enables the layout when the verb screen exists
  (SCUMM v0-v6 without Humongous Entertainment games, not Mac, FM Towns or NES) and disables it otherwise, for example in cutscenes.
- `canSplitScreen()` in `games.cpp` says which versions of the games can have it. Everything else keeps its
  normal picture, for example translations with two-byte fonts (Japanese, Korean, Chinese) and Hebrew,
  whose texts the app can't draw yet. Test: `test/engines/scumm/split_screen_games.h`.
- Without a lower display (`useLowerScreen()`; the backend's `hasFeature()` answers for the moment), all games
  keep their normal picture on the one screen. It is asked every frame, so the lower screen can come and go
  during a game: `LowerDisplay.java` looks for it again whenever a display changes.
- `engines/scumm/dualscreen/interface.cpp`: `updateSplitScreenElements()` reports the interface elements once
  per frame when they change. Zak and Maniac Mansion report text verbs and inventory entries;
  Fate of Atlantis and Monkey Island (VGA) report the boxes to show whole.

## Sam & Max

The inventory box of Sam & Max is a set of room objects drawn over the scene, so the scene and
the box can never be shown apart by moving rectangles. `OSystem::setScreenSnapshotMode()` lets the
engine ask the backend to keep a copy of the latest frame (`kSnapshotRolling`) and, while the box
is open (room object 995), to show the game screen twice, stacked: the copy from just before the
box opened on top (the scene, frozen) and below it the live screen with everything that is
unchanged from that copy painted black, so that only the box remains. Taps on the upper screen are
ignored; taps on the lower one go to the game. The box is still opened and closed with the game's
own button.

The lower screen (`kSnapshotLowerScreen`) shows the box all the time. The engine draws the box
and its icons (the objects script 59 would draw) offscreen with the regular object code, by
temporarily pointing the main virtual screen at a spare buffer, and gives the result to the
backend with `setLowerScreenImage()`. Taps there arrive as `EVENT_LOWER_SCREEN_TOUCH` and make the
engine run script 60, the box's click script, with the position of the tap; while it runs, scripts
59 (draw the box) and 62 (close it) are not run, only the verb that closing would start. The game
uses the cursors 875-878 for look, pick up, talk and use inside the box and 883-886 in the scene,
so the engine converts between them around the call. The button that opens the box is actor 1, which
the game keeps in the bottom left corner of the scene (clicking it opens the box); it is kept out
of the room.

## The Curse of Monkey Island

The inventory chest of The Curse of Monkey Island is made of blast objects (the chest, the scroll
arrows and one per item), which the game's scripts queue every frame while it is open; the game finds what
was clicked by testing the mouse position against them. While the chest is open, the engine draws these
objects into a separate image (`drawBlastObjectsToLowerScreen()`) shown on the lower screen with
`kSnapshotLowerScreen`, and does not draw them on the main screen. A tap on the lower screen is pushed
back as mouse events at the same position, so the game's own code handles it. The game still freezes
the camera while the chest is open.

The chest is always on the lower screen. When the game has not opened it, `setupComiChest()` runs the
drawing script (47) itself, keeps the resulting blast objects and queues them again each frame, so the
game can hit-test them. Details that took some care:

- Presses on the lower screen count only on items and arrows (or on the coin), so an empty part of the
  chest never clicks through to the scene. The game is put in its inventory mode (variable 312 = 3) for a
  tap and, while the pointer hovers there, for as long as it stays, so the cursor reacts to items.
- The verb coin is drawn on the main screen, not as blast objects. While it is open after a press on the
  lower screen, the top screen is frozen (`kSnapshotFrozenTop`) and a circle around the coin is copied from
  the main screen over the chest at the end of the frame (`finishLowerScreen()`). The circle's size and
  center were measured by eye from screenshots.
- A right click on the top screen would open the game's own inventory, so it is dropped while the
  chest is on the lower screen.
- The chest is shown only while the hero is in the room, not in menus or cutscenes.

## Monkey Island, Monkey Island 2 and Day of the Tentacle

These games keep the verbs in the left 144 columns of the verb screen and the inventory at their
right. `updateSplitScreenElements()` reports the verb texts (`kSplitVerbText`), a verb box (`kSplitVerbBox`) and an
inventory box (`kSplitInventoryBox`), and the layout shows the two boxes whole, one above the other.

- The verb box is stretched to the full width, with equal columns and each text centered in its
  column (`addStretchedBox()`). The column is filled with the background just right of its texts:
  Day of the Tentacle has its verbs at the left edge of dark plates, so its verb box is reported
  from the left of the verbs.
- Monkey Island 2 also reports its inventory slots (`kSplitInventorySlot`): two scroll arrow cells and a 4 by 2 grid
  of 40 by 24 pixel slots, from measurements of what the game draws (only used when the version's
  scripts are not the known ones; see below). They go through the same code: the
  slot columns are of equal width and stretched, filled with a plain background column, and each icon
  is kept at its size and centered. The first column (the arrows) keeps its own width at the left,
  with no extra background. The arrow cells are always reported, as the arrows come and go.
- A conversation replaces the verbs by lines of text, which are wider than the verb box. It is
  detected by a text verb wider than 150 pixels (Monkey Island 2), or by a text verb at the left edge
  (Monkey Island 1: its lines are small and narrow, and no normal verb starts there). Then the lines are reported as rows (`kSplitVerb`), the
  first line included, which would else look like the sentence line, and there are no boxes.

### All the inventory items (Monkey Island, Monkey Island 2, Fate of Atlantis, Day of the Tentacle)

These games show a few items at a time, in slot verbs scrolled by two arrow verbs; the split screen
shows all of them, below the verbs, in a grid of four columns of cells shaped like the game's slots
(`addItemGrid()`), as many full rows as fit. The engine also sends the look of the game's two arrows
next to its slots (`kSplitScrollUpImage` and `kSplitScrollDownImage`, found by `captureSplitArrows()`: the two shown verbs beside the
slots); they go in a column left of the items, and a tap on one scrolls the grid by a row
(`AndroidGraphicsManager::filterItemGridEvent()`). An arrow shows only when it can scroll. A tap on an
item has the game scroll its own slots to it first (`splitScrollTo()`); Day of the Tentacle's script
only scrolls down, so for items above its slots the engine clicks the game's arrows. It replaces the inventory box while the game shows its arrow verb (not in
conversations and cutscenes).

The numbers, in `kSplitInventories` (`dualscreen/interface.cpp`), are from the games' scripts, read with a
disassembler written for this (the scripts are not in this repository):

| | Monkey Island | Monkey Island 2 | Fate of Atlantis | Day of the Tentacle |
|---|---|---|---|---|
| Inventory script | 9 (var 34) | 9 (var 34) | 10 (var 342) | var 34 |
| Slot verbs, layout | 200-207, 4 by 2 | 200-207, 4 by 2 | 101-110, 5 by 2 | 200-205, 3 by 2 |
| Slot size | 40x24 | 40x24 | 32x24 | 40x24 |
| First row shown | var 118 | var 119 | var 126 | array 148, per actor |
| Object of slot k | var 133+k | var 134+k | var 141+k | array 211 |
| Icon: verb 91 sets | var 376, room 99 | var 302, room 94 | var 161, room 96 | var 186, room 60 |
| Empty slot image | 1032 | 956 | none (copied from the screen) | 624 |

- The inventory script draws the slots from the row shown. Given an argument, the Monkey Island scripts
  scroll to the end (0 keeps the row), the Fate of Atlantis script to the end unless it is given 1,
  and the Day of the Tentacle script to the object it is given.
- Fate of Atlantis hides the items of class 30, and object 933 when it has class 158.

`renderSplitScreenItems()` runs verb 91 of every item and draws the icons as the game draws a slot
(`setVerbObject()` and `drawVerbBitmap()` with a free verb slot, into a buffer in place of the verb
screen), one cell every 48 pixels after the empty slot, into the lower screen image. It is drawn again
when the items, the icons of the game's slots, the room or the palette change. A tap on an item
(`EVENT_LOWER_SCREEN_TOUCH`) scrolls the slots to it (`splitScrollTo()`: Day of the Tentacle's script
does it; for the others, the rows are tried from the one the item should be on) and runs the input
script as if its slot was clicked (left or right).

After a change to `dualscreen/split-screen-layout.h`, touch the `.cpp` files that include it (the build does
not notice a changed header).

## Adding a game

Report its interface in `ScummEngine::updateSplitScreenElements()`. For games whose interface is
bitmaps, report `kSplitVerbBox` and `kSplitInventoryBox` boxes (and `kSplitVerbText` verb texts if the verb box has a grid of
buttons). Games that report nothing use the plain stretched strip.

## Code layout (since 2026-12-18)

- The SCUMM side lives in `engines/scumm/dualscreen/`: `interface.cpp` (interface elements, slot
  inventories, taps on the lower screen, the Sam & Max script rule) and `comi-chest.cpp` (The Curse
  of Monkey Island's chest). ScummVM's own files (`gfx.cpp`, `input.cpp`, `object.cpp`,
  `script.cpp`, `scumm.cpp`, `scumm.h`) only keep the hook calls and declarations.
- Which game shows what is one table, `engines/scumm/dualscreen/games.cpp` (`DualScreenGame`): the
  interface style (classic versions 1–2, panel as in Monkey Island and Day of the Tentacle, boxes as
  in Fate of Atlantis), what a tap on the lower screen does (items, Sam & Max's box script, The
  Curse of Monkey Island's chest), the slot inventory numbers from the scripts, and a few
  switches. A new game starts with a line there; games not in it get the defaults for their version.
- Element roles are named (`OSystem::SplitScreenRole` in `common/system.h`); the values are the
  old group numbers.
- Unit tests for the layout: `test/backends/split_screen_layout.h`, run by the "Unit tests" job of
  `.github/workflows/duo-android.yml` (`./configure --backend=null --disable-all-engines && make test`).

## Screenshot checks

`devtools/duo/screenshots.sh` starts games at saves on a device over adb (link
`scummvm:<target>#slot=<n>`), takes both screens, and compares them with an earlier run (SSIM with
ffmpeg):

    devtools/duo/screenshots.sh capture shots.txt before/   # with the old build
    devtools/duo/screenshots.sh capture shots.txt after/    # with the new one
    devtools/duo/screenshots.sh compare before/ after/

`shots.txt` lists one shot per line (name, target, save slot, optional wait); the saves are your own.

