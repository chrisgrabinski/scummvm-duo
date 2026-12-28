# Custom bottom-screen interfaces

The bottom screen of most SCUMM games is drawn by the app in a style made for the game,
instead of showing the game's own interface pixels. The game says what it offers
(sentence, verbs, items, answers), the app draws it from a layout file, and taps go back
as meanings ("verb 7", "item 3"), not positions. The game's own scripts do the rest.

Games: Fate of Atlantis, Monkey Island 1 (CD and floppy) and 2, Day of the Tentacle,
Indiana Jones and the Last Crusade, Zak McKracken (versions 1, 2 and FM Towns), Maniac
Mansion (versions 1 and 2). Which game does what is in `engines/scumm/dualscreen/games.cpp`.

## What the engine reports

`ScummEngine::updateLowerInterface()` (`engines/scumm/dualscreen/interface.cpp`) builds an
`OSystem::LowerInterface` once per frame and sends it when it changes:

| Field | Content |
|---|---|
| `mode` | `kModeBlank` (cutscenes: black), `kModePlay`, `kModeTalk` (a conversation), `kModeFight` (a fist fight) |
| `game` | the layout's name (the game id, or `TextInterface::layout`) |
| `sentence` | the sentence line (verb 100; versions 1 and 2: the engine's sentence buffer) |
| `verbs` | Play: the verbs, in the game's order; then text items; then the game's two item arrows with empty names. Talk: the answers top to bottom, then the game's two arrows (empty names, up first, `active` when shown) |
| `items`, `itemObjects` | games with item pictures: how many, and their objects (the pictures come with `setLowerInterfaceItems()`) |
| `character` | the actor played (`VAR_EGO`), for layouts per character (DOTT) |

The texts are also sent drawn in the game's own font (`setLowerInterfaceTexts()`): one
image row per word, the app flows them in its tiles.

What counts as what (found with verb dumps on the Duo):

- The sentence line is verb 100. Answers are verbs 120 and up (on the sentence row too);
  Indy3's travel destinations are 90-92 and are shown as answers.
- Conversation arrows are image verbs, or text verbs drawn only with arrow glyphs (MI1's
  sword fights: verb 110), up or down by where they sit.
- Games with text items (`kSplitStyleText`, `TextInterface`): item slots and arrows are
  verb numbers per game (Indy3 and MI1 floppy 101-106 and 107/108, Zak FM Towns 101-110 and
  115/116). From version 3 the engine sends the whole inventory instead (ids 1001 and up)
  when every shown slot is an inventory item; a tap on an item the slots don't show clicks
  the game's arrows until they do, then clicks its slot (`processTextTap`). Versions 1 and
  2 build the inventory in the engine: all items as 1001 and up, a tap runs the game's
  inventory click.

### Fist fights

Fate of Atlantis and the Last Crusade draw the fighters' names and gauges where the verbs
were, and take a keypad key per move. While its fight script runs (`FightInterface` in `games.cpp`), the
engine sends `kModeFight`: the moves with their keys as verb numbers (three punches, three
blocks, a step back, the sucker punch), the names, and `gauges` (who stands where, health and
power in percent). A tap sends the key to the game's input script. Punches are always at the
opponent's side. The moves' names are ours, in English: the game has no texts for them.
In Fate of Atlantis, stepping back three times in a row runs away, as in the original. The
Last Crusade has no sucker punch, a punch or step back drops the guard until the next block
(so no block is lit then), and its health gauge has two parts: stamina, which blows
take first and which comes back, on top of the health.

To get into a fight for a test: in the Last Crusade's gym (room 73), open the debugger
(Ctrl+Alt+D) and enter `script 203 run`, then pick an answer.
From any room, `script 33 run` starts a fight with a guard on the zeppelin. For the mirrored
buttons, swap the fighters during it: `actor 1 x 172`, `actor 10 x 140`, `actor 1 anim 248`,
`actor 10 anim 249`, `script 35 run`. Don't save after this: the game's state is mixed up.

## Taps

The app sends `EVENT_LOWER_SCREEN_TOUCH` with `kLowerInterfaceTapVerb` or
`kLowerInterfaceTapItem` (+1 for a long press, the right button) and the number.
`handleLowerInterfaceTap()` runs the game's input script for it, as a click on that verb
or item in the game's own interface would.

## Layout files

`dists/android/res/raw/duo_layout_<name>.json`, listed in `LowerInterfaceView.kt`. Lengths
are CSS px of an 800 x 600 screen, scaled to the bottom screen. A layout may name a `base`
and give only what differs.

| Key | Meaning |
|---|---|
| `space-sm`, `space-md`, `font-size`, `icon-size`, `tile-min-width` | sizes |
| `surface`, `section-border-*`, `tile-bg`, `tile-border-*`, `tile-color`, `tile-color-active`, `tile-color-hover`, `tile-shadow-color*`, `action-color`, `item-color` | colours (`transparent` allowed) |
| `action-font` `game`, `action-font-pixel` | the sentence in the game's font, at a fixed whole multiple |
| `talk-font-step` | answers (and text items) this many scale steps from the verbs' size |
| `verbs.columns`, `verbs.weight`, `verbs.font` `game`, `verbs.font-scale`, `verbs.hide` | the verb grid; `hide` lists verb numbers not shown |
| `inventory.weight`, `inventory.columns`, `inventory.tile-aspect` | the item area |
| `inventory.side` | items shown apart next to the arrows (DOTT's faces: image verbs sent as negative numbers) |
| `inventory.text-items` | `[first, last]`: these verbs (and all from 1001) are items as text tiles, which grow with their text |
| `fight.health`, `-low`, `-critical`, `fight.stamina`, `fight.power`, `fight.gauge-bg` | the gauges' colours in a fist fight (health up to 40 % and up to 20 %) |
| `characters` | per actor number, overrides of the rest |

`files/duo-interface.txt` on the device holds the last state the app got (readable over
adb), for writing a new layout.

## Not covered

Games without an entry keep the old bottom screen (the game's pixels, cut and scaled).
Sam & Max and The Curse of Monkey Island have their own ways (see DESIGN.md).
