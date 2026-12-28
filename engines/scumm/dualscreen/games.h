/* ScummVM - Graphic Adventure Engine
 *
 * ScummVM is the legal property of its developers, whose names
 * are too numerous to list here. Please refer to the COPYRIGHT
 * file distributed with this source distribution.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *
 */

// ScummVM Duo: what each game shows on the lower screen and how taps there reach it,
// in one table. The code in interface.cpp and comi-chest.cpp asks these properties,
// not for game ids. See docs/duo/DESIGN.md.

#ifndef SCUMM_DUALSCREEN_GAMES_H
#define SCUMM_DUALSCREEN_GAMES_H

#include "common/language.h"
#include "common/scummsys.h"

namespace Scumm {

struct GameSettings;

// The games below show a few inventory items at a time, in slot verbs scrolled by two arrow
// verbs. Their inventory script fills the slots from the first row shown, puts the object of each
// slot in a variable (an array in Day of the Tentacle) and draws the slot with the object of the
// icon room that the item's verb 91 names (defaultIcon if it has none), or with emptyIcon. All
// numbers are from the games' scripts (Monkey Island and Monkey Island 2: global script 9, Fate
// of Atlantis: global script 10, Day of the Tentacle: the inventory script).
//
// For the split screen, all the items are drawn, as the game draws a slot, into the lower screen
// image: one cell every kSplitItemPitch pixels, after one for the empty slot. A tap on an item
// scrolls the game's slots to it and clicks its slot.
struct SplitInventory {
	int scriptVar;      // Holds the number of the inventory script
	int keepArg;        // The argument of the inventory script that keeps the row shown
	int scrollVar;      // The first row shown
	int perRow;
	int slotVar;        // The object of slot k is in this variable + k
	int firstVerb, numSlots, arrowVerb;
	int iconVar, iconRoom, emptyIcon, defaultIcon;
	int w, h;           // Of a slot
	int left, top, right, bottom; // The part of a slot that is drawn, without its black edges
	int hiddenClass;    // Items of this class are not shown
	int keptOut, keptOutClass; // This object is not shown while it has this class (0: none)
	int sideVerb, numSideVerbs; // Image verbs beside the items, shown with them (Day of the Tentacle: the kids' faces)
	int activeVerbVar;          // The number of the verb chosen (0: only known from the sentence line)
};

// Games whose items are texts in verb slots (Indiana Jones and the Last Crusade, Monkey Island's
// floppy versions): the slots firstItem-lastItem show a few items, which the verbs upArrow and
// downArrow scroll; conversation answers are verbs 120 and up, which talkUp and talkDown (0: none)
// scroll. All numbers from the verb slots the games set up (files/verbs-<game>.txt, 2026-12-19).
struct TextInterface {
	const char *layout;  // The app's style (OSystem::LowerInterface::game)
	int firstItem, lastItem;
	int upArrow, downArrow;
	int talkUp, talkDown;
};

// Fist fights (Fate of Atlantis, the Last Crusade): while script runs, with verbScript handling the input, the game
// takes a key per move and draws the fighters' names and gauges where the verbs were. The keys are
// in variables, as they depend on who stands where: from guardKeys high, middle and low block, then
// the three punches, then three for a step back. All from the games' scripts (Fate of Atlantis 24, 46-50 and 72,
// the Last Crusade 19, 35-46, 80 and 81).
struct FightInterface {
	int script, verbScript;
	int guardKeys;             // Their first two variables hold the keys guardHigh and guardMiddle,
	int guardHigh, guardMiddle; // whoever stands where: else it's not the version we know
	int suckerPunchKey;        // 0: the game has none
	int stanceVar, stanceHigh; // The player's move; from stanceHigh: guards high, middle, low
	bool guardReturns;         // Punches and steps end in the guard held before; else there is none until the next block
	int facingVar;             // Above 0: the opponent is at the right
	int opponentVar;           // The opponent's actor, whose name is shown; or, if nameString isn't 0,
	int nameString;            // the string with the opponent's name
	const char *opponentName;  // The name when there is none
	const char *name;          // The player, as the game writes it
	int health, maxHealth, power, maxPower;
	int opponentHealth, opponentMaxHealth, opponentPower, opponentMaxPower;
	// The Last Crusade: blows take the stamina first, which comes back, up to the health left
	// (0: no stamina). Both are at most fullHealth there, and maxHealth isn't used
	int stamina, opponentStamina, fullHealth;
};

/** The parts of the interface the lower screen shows. */
enum SplitStyle {
	kSplitStyleNone,    // Nothing: the game stays on the upper screen (or has its own way)
	kSplitStyleClassic, // Versions 1 and 2: sentence line, verbs as rows, inventory rows
	kSplitStylePanel,   // Verb texts at the left, the inventory at their right (Monkey Island, Day of the Tentacle)
	kSplitStyleBoxes,   // A verb box and an inventory box (Fate of Atlantis)
	kSplitStyleText     // Verbs and items as texts in verb slots (see TextInterface)
};

/** What a tap on the lower screen does. */
enum LowerTouch {
	kLowerTouchItems,      // Taps on the items drawn by renderSplitScreenItems, else nothing
	kLowerTouchPanelScript,// Sam & Max: the inventory box's click script runs as if the box were open
	kLowerTouchChest       // The Curse of Monkey Island: the chest is the game's own, taps are clicks
};

struct DualScreenGame {
	byte gameId;
	SplitStyle style;
	LowerTouch touch;
	const SplitInventory *inventory; // Items drawn one by one (nullptr: the game's own slots)
	bool verbBoxFromTexts;  // The verb box starts at the verb texts (they sit at the left of their plates)
	bool slotGrid;          // Without drawn items, the inventory is reported as a grid of slots
	bool itemsInBox;        // All the items are shown in place of the inventory box
	bool snapshotPanel;     // The inventory box covers the scene: keep a snapshot of the scene above
	bool customInterface;   // The app draws the lower screen in a style made for the game (OSystem::LowerInterface)
	const TextInterface *text; // kSplitStyleText: which verbs are items and arrows
	const FightInterface *fight; // Fist fights shown with kModeFight (nullptr: none)
};

/** The entry for a game; a default one (by version) for games not in the table. */
const DualScreenGame &dualScreenGame(const GameSettings &game);

/**
 * Whether the game's interface can be shown on a lower screen. If not, the game keeps its
 * normal picture on the upper one. twoByteFont: the version has Japanese, Korean or Chinese texts.
 */
bool canSplitScreen(const GameSettings &game, Common::Language language, bool twoByteFont);

} // End of namespace Scumm

#endif
