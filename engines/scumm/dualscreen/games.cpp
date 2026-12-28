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

#include "scumm/dualscreen/games.h"
#include "common/str.h"
#include "scumm/detection.h"

namespace Scumm {

//                                   script keep scroll per slot first slots arrow iconVar room empty default  w   h  l  t   r   b hidden keptOut  side  active
static const SplitInventory kMonkey1 = { 34,  0, 118,   4, 133, 200,   8,  208,  376,   99, 1032,  1031,  40, 24, 1, 1, 39, 23, 0,    0,   0, 0, 0, 0 };
static const SplitInventory kMonkey2 = { 34,  0, 119,   4, 134, 200,   8,  208,  302,   94,  956,   897,  40, 24, 1, 1, 39, 23, 0,    0,   0, 0, 0, 0 };
// The item icons (1260-1385, 1261 the default) are images of room 98 (CD version, checked with
// devtools/duo/obim-rooms.py); room 96 has only 1243 and 1244. A slot has a black edge of 2 pixels
// at the left and top and 1 at the right and bottom (measured on the Duo, 2026-12-19)
static const SplitInventory kIndy4   = {342,  1, 126,   5, 141, 101,  10,  111,  161,   98,    0,  1261,  32, 24, 2, 2, 31, 23, 30, 933, 158, 0, 0, 0 };
// Day of the Tentacle: verbs 103-105 are the faces of the kids to switch to, at the right of the slots.
// A slot's top row is black (seen on the Duo, 2026-12-19)
static const SplitInventory kTentacle= { 34,  0,   0,   3,   0, 200,   6,  208,  186,   60,  624,   624,  40, 24, 1, 1, 39, 22, 0,    0,   0, 103, 3, 139 };

//                                    layout           items     arrows    talk arrows
static const TextInterface kIndy3Text  = { "indy3",         101, 106, 107, 108, 124, 125 };
static const TextInterface kMonkeyText = { "monkey-floppy", 101, 106, 107, 108,   0,   0 };
// Zak McKracken, FM Towns (version 3; versions 1 and 2 have the classic interface)
static const TextInterface kZakText    = { "zak-towns",     101, 110, 115, 116,   0,   0 };
// Versions 1 and 2 (Zak McKracken, Maniac Mansion): the engine's inventory, all items, as 1001 and up
static const TextInterface kZakV2Text  = { "zak",          1001, 1200,   0,   0,   0,   0 };
// The Commodore 64 version (version 1): the same in its own colours
static const TextInterface kZakC64Text = { "zak-c64",      1001, 1200,   0,   0,   0,   0 };
static const TextInterface kManiacText = { "maniac",       1001, 1200,   0,   0,   0,   0 };

//                                        scripts  keys (keypad codes)  sucker stance facing opponent
static const FightInterface kIndy4Fight = { 46, 24, 357, 328, 332,       338,   319, 6, true, 346,   345, 0, "Opponent", "Indy",
//	                                        health, max, power, max: Indy's, the opponent's
	                                        322, 321, 341, 339,      326, 350, 332, 330,     0, 0, 0 };
// The keys are digits here. String 9: the menu's save names use it too, but not in a fight
static const FightInterface kIndy3Fight = { 35, 19, 231, '8', '5',       0,     191, 6, false, 220,   219, 9, "Nazi Guard", "Indy",
	                                        193, 0, 214, 212,        195, 0, 202, 200,       194, 196, 1000 };

static const DualScreenGame kGames[] = {
	//  game          style               touch                   inventory  verbBox slotGrid inBox  snapshot custom text     fight
	{ GID_MONKEY,   kSplitStylePanel, kLowerTouchItems,       &kMonkey1, false, false, false, false, true,  nullptr, nullptr },
	{ GID_MONKEY2,  kSplitStylePanel, kLowerTouchItems,       &kMonkey2, false, true,  false, false, true,  nullptr, nullptr },
	{ GID_INDY4,    kSplitStyleBoxes, kLowerTouchItems,       &kIndy4,   false, false, true,  false, true,  nullptr, &kIndy4Fight },
	{ GID_TENTACLE, kSplitStylePanel, kLowerTouchItems,       &kTentacle,true,  false, false, false, true,  nullptr, nullptr },
	{ GID_SAMNMAX,  kSplitStyleNone,  kLowerTouchPanelScript, nullptr,   false, false, false, true,  false, nullptr, nullptr },
	{ GID_INDY3,      kSplitStyleText, kLowerTouchItems,      nullptr,   false, false, false, false, true,  &kIndy3Text, &kIndy3Fight },
	{ GID_MONKEY_VGA, kSplitStyleText, kLowerTouchItems,      nullptr,   false, false, false, false, true,  &kMonkeyText, nullptr },
	{ GID_MONKEY_EGA, kSplitStyleText, kLowerTouchItems,      nullptr,   false, false, false, false, true,  &kMonkeyText, nullptr },
	{ GID_ZAK,        kSplitStyleText, kLowerTouchItems,      nullptr,   false, false, false, false, true,  &kZakText, nullptr },
	{ GID_CMI,      kSplitStyleNone,  kLowerTouchChest,       nullptr,   false, false, false, false, false, nullptr, nullptr },
};

static const DualScreenGame kZakV2    = { GID_ZAK,    kSplitStyleClassic, kLowerTouchItems, nullptr, false, false, false, false, true, &kZakV2Text, nullptr };
static const DualScreenGame kZakC64   = { GID_ZAK,    kSplitStyleClassic, kLowerTouchItems, nullptr, false, false, false, false, true, &kZakC64Text, nullptr };
static const DualScreenGame kManiacV2 = { GID_MANIAC, kSplitStyleClassic, kLowerTouchItems, nullptr, false, false, false, false, true, &kManiacText, nullptr };
static const DualScreenGame kOther   = { 0, kSplitStyleNone,    kLowerTouchItems, nullptr, false, false, false, false, false, nullptr, nullptr };

const DualScreenGame &dualScreenGame(const GameSettings &game) {
	// Versions 1 and 2 share one interface (version 0, the Commodore 64 Maniac Mansion, differs)
	if (game.version == 1 || game.version == 2) {
		if (game.id == GID_ZAK)
			return game.platform == Common::kPlatformC64 ? kZakC64 : kZakV2;
		if (game.id == GID_MANIAC)
			return kManiacV2;
	}
	for (uint i = 0; i < ARRAYSIZE(kGames); i++) {
		if (kGames[i].gameId == game.id)
			return kGames[i];
	}
	return kOther;
}

bool canSplitScreen(const GameSettings &game, Common::Language language, bool twoByteFont) {
	if (game.version > 6 || game.heversion != 0 || game.platform == Common::kPlatformNES)
		return false;
	// FM Towns only for Zak McKracken (its text interface is drawn by the app): the upper
	// screen shows the game's rows above the verbs
	if (game.platform == Common::kPlatformFMTowns && game.id != GID_ZAK)
		return false;
	// The texts for the app are drawn letter by letter, from the left: two bytes per letter, or
	// Hebrew, would come out garbled
	if (dualScreenGame(game).customInterface && (twoByteFont || language == Common::HE_ISR))
		return false;
	return true;
}

} // End of namespace Scumm
