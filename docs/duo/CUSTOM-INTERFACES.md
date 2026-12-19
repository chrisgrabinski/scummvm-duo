# Custom bottom-screen interfaces (plan)

Status: plan, not built. Pilot: Indiana Jones and the Last Crusade (VGA, `indy3`).

Today the bottom screen shows the game's own interface: the rows of the game screen
below the scene, cut into pieces and scaled (see DESIGN.md, "Backend"). A custom
interface instead draws its own buttons, in its own fonts and colours, from what the
game says is on offer, and sends taps back as meanings ("verb 7"), not positions.

## What the game reports

The SCUMM engine already holds everything an interface needs, in its verb slots
(`VerbSlot`, `engines/scumm/verbs.h`) and object tables:

| Part | Where it comes from | Per entry |
|---|---|---|
| Verbs | verb slots of type text | number (`verbid`), name (the game's own text, so translated versions work), state: shown, dimmed, hidden, highlighted |
| Sentence line | the sentence the game builds ("Walk to ticket taker") | text |
| Inventory | Indy3, Loom, Zak, Maniac: text entries (most likely verb slots too, in their own colour; confirmed with a dump, see "Pilot"). DOTT, Monkey Island 1/2, Fate of Atlantis: item pictures, as the bottom screen already draws them | number (object), name, picture if any; scroll arrows |
| Dialogue | the lines that replace the verbs during a conversation (verb slots with text) | number, text |
| Mode | normal, dialogue, or nothing to show (cutscene, fight, map) | |

`engines/scumm/dualscreen/` builds this as a small description each frame and passes it
on only when it changes (as the split-screen elements are today), through a new
`OSystem` call to the Android backend and on to the app over JNI.

## Who draws it

The app, on the bottom display, in the same window that already shows the in-game
menu (`LowerDisplay`, Kotlin + Compose). Text is drawn by Android: sharp at any size, in
any font. Fonts with a licence that allows bundling (e.g. OFL: Merriweather, Inter) go
into the app.

## Taps

A tap on a button sends its meaning back to ScummVM as an event: "verb N clicked",
"inventory object N clicked", "dialogue line N clicked", "scroll up/down". The engine
runs the game's own input script for it, exactly as when that verb is clicked in the
game's own interface (`runInputScript(kVerbClickArea, verb, button)`, as the bottom
screen already does for Fate of Atlantis and DOTT). So nothing depends on where a button
sits, and a long press is the right button as today.

## Layout files

One file per game, `dists/android/duo/layouts/<gameid>.json`, read by the app:

```json
{
  "game": "indy3",
  "theme": { "font": "Merriweather", "text": "#c8c0a0", "button": "#4a4234", "edge": "#1a1810" },
  "verbs": {
    "grid": { "columns": 4 },
    "order": [ "push", "open", "walk", "use", "pull", "close", "pickup", "turnon",
               "give", "look", "whatis", "turnoff", { "verb": "talk", "span": 2 }, { "verb": "travel", "span": 2 } ],
    "ids": { "push": 1, "open": 2, "walk": 3 }
  },
  "inventory": { "style": "text-list", "columns": 2, "arrows": true },
  "dialogue": { "style": "lines" }
}
```

(The numbers in `ids` are examples: the real ones come from the dump.) The order and
sizes come from the mockup; the names shown are the game's own. A verb the file doesn't
know, or a mode it has no style for, makes the bottom screen fall back to today's view for
as long as it lasts, so a game always stays playable.

## Indy3: what the design has to cover

- Normal play: the sentence line, 14 verbs (Push, Pull, Give, Open, Close, Look, Walk to,
  Pick up, What is, Use, Turn on, Turn off, Talk, Travel; Talk and Travel are often dimmed),
  the inventory (text, two columns, a few entries at a time, with arrows).
- Conversations: three to five lines of text in place of the verbs.
- Things with no interface below: cutscenes, the boxing matches (keys or the top screen),
  the travel map, the Grail diary pages, the IQ points screen. The bottom screen shows
  nothing there (or, later, something of our own, such as a map).

## Pilot steps

1. Dump: a debug option that logs every verb slot (number, name, colour, state, place)
   when it changes. A short session on the Duo gives Indy3's verb, inventory and
   dialogue numbers.
2. Engine side: build the description, `OSystem::setLowerInterface()` (Android only;
   other backends ignore it), event for taps.
3. App side: read `indy3.json`, draw it in the lower window, send taps.
4. Fallback to today's view for anything the file doesn't cover; a setting per game to
   turn the custom interface off.
5. Screenshot checks with the saves (`devtools/duo/screenshots.sh`) before and after.

Then the games with pictures (DOTT, Monkey Island, Fate of Atlantis), where the inventory
style is a grid of the pictures the bottom screen already makes.

## Decisions for Chris

1. Layout files: written by Claude from your mockups at first, later edited by you? Or
   only from mockups?
2. Button labels: the game's own text (works for every language version), or your own
   labels per game (English only unless translated)?
3. Inventory: like the game (a few entries, arrows), or all items at once in a scrolling
   list (as the bottom screen already does with pictures in DOTT)?
4. A tapped verb: highlighted until the action is done (as in the game), or only shown in
   the sentence line?
