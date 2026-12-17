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

#include "common/algorithm.h"
#include "common/file.h"
#include "common/fs.h"
#include "scumm/actor.h"
#include "scumm/charset.h"
#include "scumm/he/intern_he.h"
#include "scumm/macgui/macgui.h"
#include "scumm/object.h"
#include "scumm/resource.h"
#include "scumm/scumm_v0.h"
#include "scumm/scumm_v7.h"
#include "scumm/string_v7.h"
#include "scumm/verbs.h"

namespace Scumm {

enum {
	kInventoryUpArrow = 4,
	kInventoryDownArrow = 5,
	kSentenceLine = 6
};

struct VerbSettings {
	int id;
	int x_pos;
	int y_pos;
	const char *name;
};

static const VerbSettings v0VerbTable_English[] = {
	{kVerbOpen,     8, 0, "Open"},
	{kVerbClose,    8, 1, "Close"},
	{kVerbGive,     0, 2, "Give"},
	{kVerbTurnOn,  32, 0, "Turn on"},
	{kVerbTurnOff, 32, 1, "Turn off"},
	{kVerbFix,     32, 2, "Fix"},
	{kVerbNewKid,  24, 0, "New Kid"},
	{kVerbUnlock,  24, 1, "Unlock"},
	{kVerbPush,     0, 0, "Push"},
	{kVerbPull,     0, 1, "Pull"},
	{kVerbUse,     24, 2, "Use"},
	{kVerbRead,     8, 2, "Read"},
	{kVerbWalkTo,  15, 0, "Walk to"},
	{kVerbPickUp,  15, 1, "Pick up"},
	{kVerbWhatIs,  15, 2, "What is"}
};

static const VerbSettings v0VerbTable_German[] = {
	{kVerbOpen,     7, 0, "$ffne"},
	{kVerbClose,   13, 1, "Schlie*e"},
	{kVerbGive,     0, 2, "Gebe"},
	{kVerbTurnOn,  37, 1, "Ein"},
	{kVerbTurnOff, 37, 0, "Aus"},
	{kVerbFix,     23, 1, "Repariere"},
	{kVerbNewKid,  34, 2, "Person"},
	{kVerbUnlock,  23, 0, "Schlie*e auf"},
	{kVerbPush,     0, 0, "Dr<cke"},
	{kVerbPull,     0, 1, "Ziehe"},
	{kVerbUse,     23, 2, "Benutz"},
	{kVerbRead,     7, 2, "Lese"},
	{kVerbWalkTo,  13, 0, "Gehe zu"},
	{kVerbPickUp,   7, 1, "Nimm"},
	{kVerbWhatIs,  13, 2, "Was ist"}
};

struct VerbDemo {
	int color;
	const char *str;
};
static const VerbDemo v0DemoStr[] = {
	{7,  "        MANIAC MANSION DEMO DISK        "},
	{5,  "          from Lucasfilm Games          "},
	{5,  "    Copyright = 1987 by Lucasfilm Ltd.  "},
	{5,  "           All Rights Reserved.         "},
	{0,  "                                        "},
	{16, "       Press F7 to return to menu.      "}
};

int ScummEngine_v0::verbPrepIdType(int verbid) {
	switch (verbid) {
	case kVerbUse: // depends on object1
		return kVerbPrepObject;
	case kVerbGive:
		return kVerbPrepTo;
	case kVerbUnlock: case kVerbFix:
		return kVerbPrepWith;
	default:
		return kVerbPrepNone;
	}
}

void ScummEngine_v0::verbDemoMode() {
	int i;

	for (i = 1; i < 16; i++)
		killVerb(i);

	for (i = 0; i < 6; i++) {
		verbDrawDemoString(i);
	}

#ifdef USE_TTS
	Common::String ttsMessage;
	for (i = 0; i < 6; i++) {
		ttsMessage += v0DemoStr[i].str;
		ttsMessage += "\n";
	}

	if (_previousSaid != ttsMessage) {
		sayText(ttsMessage);
		_previousSaid = ttsMessage;
	}
#endif
}

void ScummEngine_v0::verbDrawDemoString(int VerbDemoNumber) {
	byte string[80];
	const char *ptr = v0DemoStr[VerbDemoNumber].str;
	int i = 0, len = 0;

	// Maximum length of printable characters
	int maxChars = 40;
	while (*ptr) {
		if (*ptr != '@')
			len++;
		if (len > maxChars) {
			break;
		}

		string[i++] = *ptr++;

	}
	string[i] = 0;
	int pixelYOffset = (_game.platform == Common::kPlatformC64) ? 1 : 0;
	int pixelXOffset = (_game.platform == Common::kPlatformC64) ? 1 : 0;

	_string[2].charset = 1;
	_string[2].ypos = _virtscr[kVerbVirtScreen].topline + (8 * VerbDemoNumber) + pixelYOffset;
	_string[2].xpos = 0 + pixelXOffset;
	_string[2].right = _virtscr[kVerbVirtScreen].w - 1 + pixelXOffset;
	_string[2].color = v0DemoStr[VerbDemoNumber].color;
	drawString(2, (byte *)string);
}

void ScummEngine_v0::resetVerbs() {
	VirtScreen *virt = &_virtscr[kVerbVirtScreen];
	VerbSlot *vs;
	const VerbSettings *vtable;
	int i;

	switch (_language) {
	case Common::DE_DEU:
		vtable = (const VerbSettings*)v0VerbTable_German;
		break;
	default:
		vtable = (const VerbSettings*)v0VerbTable_English;
	}

	for (i = 1; i < 16; i++)
		killVerb(i);

	for (i = 1; i < 16; i++) {
		vs = &_verbs[i];
		vs->verbid = vtable[i - 1].id;
		vs->color = (_game.platform == Common::kPlatformApple2GS && !enhancementEnabled(kEnhVisualChanges)) ? 1 : 5;
		vs->hicolor = (_game.platform == Common::kPlatformApple2GS && !enhancementEnabled(kEnhVisualChanges)) ? 1 : 7;
		vs->dimcolor = (_game.platform == Common::kPlatformApple2GS && !enhancementEnabled(kEnhVisualChanges)) ? 1 : 11;
		vs->type = kTextVerbType;
		vs->charset_nr = _string[0]._default.charset;
		vs->curmode = 1;
		vs->saveid = 0;
		vs->key = 0;
		vs->center = 0;
		vs->imgindex = 0;
		vs->prep = verbPrepIdType(vtable[i - 1].id);
		vs->curRect.left = vs->origLeft = vtable[i - 1].x_pos * 8;
		vs->curRect.top = vtable[i - 1].y_pos * 8 + virt->topline + 8;
		loadPtrToResource(rtVerb, i, (const byte*)vtable[i - 1].name);
	}
}

void ScummEngine_v0::switchActor(int slot) {
	resetSentence();

	// actor switching only allowed during normal gamplay (not cutscene, ...)
	if (_currentMode != kModeNormal)
		return;

	VAR(VAR_EGO) = VAR(97 + slot);
	actorFollowCamera(VAR(VAR_EGO));
}

void ScummEngine_v2::initV2MouseOver() {
	int i;
	int arrow_color, color;
	_hiLiteColorVerbArrow = _hiLiteColorInvSentence = 14;
	if (_renderMode == Common::kRenderCGA || _renderMode == Common::kRenderCGAComp)
		_hiLiteColorInvSentence = 15;
	else if (_renderMode == Common::kRenderHercA || _renderMode == Common::kRenderHercG || _renderMode == Common::kRenderCGA_BW)
		_hiLiteColorVerbArrow = _hiLiteColorInvSentence = 15;

	if (_game.platform == Common::kPlatformC64 || _game.platform == Common::kPlatformApple2GS) {
		color = (_game.platform == Common::kPlatformApple2GS && !enhancementEnabled(kEnhVisualChanges)) ? 1 : 16;
		_hiLiteColorVerbArrow = _hiLiteColorInvSentence = (_game.platform == Common::kPlatformApple2GS && !enhancementEnabled(kEnhVisualChanges)) ? 1 : 7;
		arrow_color = (_game.platform == Common::kPlatformApple2GS && !enhancementEnabled(kEnhVisualChanges)) ? 1 : 6;
	} else {
		color = 13;
		arrow_color = 1;
	}

	_mouseOverBoxV2 = -1;

	int pixelYOffset = (_game.platform == Common::kPlatformC64) ? 1 : 0;
	int pixelXOffset = (_game.platform == Common::kPlatformC64) ? 1 : 0;

	// Inventory items

	for (i = 0; i < 2; i++) {
		_mouseOverBoxesV2[2 * i].rect.left = 0 + pixelXOffset;
		_mouseOverBoxesV2[2 * i].rect.right = 144 + pixelXOffset;
		_mouseOverBoxesV2[2 * i].rect.top = 32 + 8 * i + pixelYOffset;
		_mouseOverBoxesV2[2 * i].rect.bottom = _mouseOverBoxesV2[2 * i].rect.top + 8;

		_mouseOverBoxesV2[2 * i].color = color;
		_mouseOverBoxesV2[2 * i].hicolor = _hiLiteColorInvSentence;

		_mouseOverBoxesV2[2 * i + 1].rect.left = 176 + pixelXOffset;
		_mouseOverBoxesV2[2 * i + 1].rect.right = 320 + pixelXOffset;
		_mouseOverBoxesV2[2 * i + 1].rect.top = _mouseOverBoxesV2[2 * i].rect.top;
		_mouseOverBoxesV2[2 * i + 1].rect.bottom = _mouseOverBoxesV2[2 * i].rect.bottom;

		_mouseOverBoxesV2[2 * i + 1].color = color;
		_mouseOverBoxesV2[2 * i + 1].hicolor = _hiLiteColorInvSentence;
	}

	// Inventory arrows

	_mouseOverBoxesV2[kInventoryUpArrow].rect.left = 144 + pixelXOffset;
	_mouseOverBoxesV2[kInventoryUpArrow].rect.right = 176 + pixelXOffset;
	_mouseOverBoxesV2[kInventoryUpArrow].rect.top = 32 + pixelYOffset;
	_mouseOverBoxesV2[kInventoryUpArrow].rect.bottom = 40 + pixelYOffset;

	_mouseOverBoxesV2[kInventoryUpArrow].color = arrow_color;
	_mouseOverBoxesV2[kInventoryUpArrow].hicolor = _hiLiteColorVerbArrow;

	_mouseOverBoxesV2[kInventoryDownArrow].rect.left = 144 + pixelXOffset;
	_mouseOverBoxesV2[kInventoryDownArrow].rect.right = 176 + pixelXOffset;
	_mouseOverBoxesV2[kInventoryDownArrow].rect.top = 40 + pixelYOffset;
	_mouseOverBoxesV2[kInventoryDownArrow].rect.bottom = 48 + pixelYOffset;

	_mouseOverBoxesV2[kInventoryDownArrow].color = arrow_color;
	_mouseOverBoxesV2[kInventoryDownArrow].hicolor = _hiLiteColorVerbArrow;

	// Sentence line

	_mouseOverBoxesV2[kSentenceLine].rect.left = 0 + pixelXOffset;
	_mouseOverBoxesV2[kSentenceLine].rect.right = 320 + pixelXOffset;
	_mouseOverBoxesV2[kSentenceLine].rect.top = 0 + pixelYOffset;
	_mouseOverBoxesV2[kSentenceLine].rect.bottom = 8 + pixelYOffset;

	_mouseOverBoxesV2[kSentenceLine].color = color;
	_mouseOverBoxesV2[kSentenceLine].hicolor = _hiLiteColorInvSentence;
}

void ScummEngine_v2::initNESMouseOver() {
	int i;
	int arrow_color, color, hi_color;

	color = 0;
	hi_color = 0;
	arrow_color = 0;

	_mouseOverBoxV2 = -1;

	// Inventory items

	for (i = 0; i < 2; i++) {
		_mouseOverBoxesV2[2 * i].rect.left = 16;
		_mouseOverBoxesV2[2 * i].rect.right = 120;
		_mouseOverBoxesV2[2 * i].rect.top = 48 + 8 * i;
		_mouseOverBoxesV2[2 * i].rect.bottom = _mouseOverBoxesV2[2 * i].rect.top + 8;

		_mouseOverBoxesV2[2 * i].color = color;
		_mouseOverBoxesV2[2 * i].hicolor = hi_color;

		_mouseOverBoxesV2[2 * i + 1].rect.left = 152;
		_mouseOverBoxesV2[2 * i + 1].rect.right = 256;
		_mouseOverBoxesV2[2 * i + 1].rect.top = _mouseOverBoxesV2[2 * i].rect.top;
		_mouseOverBoxesV2[2 * i + 1].rect.bottom = _mouseOverBoxesV2[2 * i].rect.bottom;

		_mouseOverBoxesV2[2 * i + 1].color = color;
		_mouseOverBoxesV2[2 * i + 1].hicolor = hi_color;
	}

	// Inventory arrows

	_mouseOverBoxesV2[kInventoryUpArrow].rect.left = 128;
	_mouseOverBoxesV2[kInventoryUpArrow].rect.right = 136;
	_mouseOverBoxesV2[kInventoryUpArrow].rect.top = 48;
	_mouseOverBoxesV2[kInventoryUpArrow].rect.bottom = 56;

	_mouseOverBoxesV2[kInventoryUpArrow].color = arrow_color;
	_mouseOverBoxesV2[kInventoryUpArrow].hicolor = hi_color;

	_mouseOverBoxesV2[kInventoryDownArrow].rect.left = 136;
	_mouseOverBoxesV2[kInventoryDownArrow].rect.right = 144;
	_mouseOverBoxesV2[kInventoryDownArrow].rect.top = 48;
	_mouseOverBoxesV2[kInventoryDownArrow].rect.bottom = 56;

	_mouseOverBoxesV2[kInventoryDownArrow].color = arrow_color;
	_mouseOverBoxesV2[kInventoryDownArrow].hicolor = hi_color;

	// Sentence line

	_mouseOverBoxesV2[kSentenceLine].rect.left = 16;
	_mouseOverBoxesV2[kSentenceLine].rect.right = 256;
	_mouseOverBoxesV2[kSentenceLine].rect.top = 0;
	_mouseOverBoxesV2[kSentenceLine].rect.bottom = 8;

	_mouseOverBoxesV2[kSentenceLine].color = color;
	_mouseOverBoxesV2[kSentenceLine].hicolor = hi_color;
}

void ScummEngine_v2::checkV2MouseOver(Common::Point pos) {
	VirtScreen *vs = &_virtscr[kVerbVirtScreen];
	Common::Rect rect;
	byte *dst;
	int i, x, y, new_box = -1;

	// Don't do anything unless the inventory is active
	if (!(_userState & USERSTATE_IFACE_INVENTORY)) {
		_mouseOverBoxV2 = -1;
		return;
	}

	if (_cursor.state > 0) {
		for (i = 0; i < ARRAYSIZE(_mouseOverBoxesV2); i++) {
			if (_mouseOverBoxesV2[i].rect.contains(pos.x, pos.y - vs->topline)) {
				new_box = i;
				break;
			}
		}
	}

	if ((new_box != _mouseOverBoxV2) || (_game.version == 0)) {
		if (_mouseOverBoxV2 != -1) {
			rect = _mouseOverBoxesV2[_mouseOverBoxV2].rect;

			dst = vs->getPixels(rect.left, rect.top);

			// Remove highlight.
			for (y = rect.height() - 1; y >= 0; y--) {
				for (x = rect.width() - 1; x >= 0; x--) {
					if (dst[x] == _mouseOverBoxesV2[_mouseOverBoxV2].hicolor)
						dst[x] = _mouseOverBoxesV2[_mouseOverBoxV2].color;
				}
				dst += vs->pitch;
			}

			markRectAsDirty(kVerbVirtScreen, rect);
		}

		if (new_box != -1) {
			rect = _mouseOverBoxesV2[new_box].rect;

			dst = vs->getPixels(rect.left, rect.top);

			// Apply highlight
			for (y = rect.height() - 1; y >= 0; y--) {
				for (x = rect.width() - 1; x >= 0; x--) {
					if (dst[x] == _mouseOverBoxesV2[new_box].color)
						dst[x] = _mouseOverBoxesV2[new_box].hicolor;
				}
				dst += vs->pitch;
			}

			markRectAsDirty(kVerbVirtScreen, rect);
		}

		_mouseOverBoxV2 = new_box;
	}
}

int ScummEngine_v2::checkV2Inventory(int x, int y) {
	bool isNES = (_game.platform == Common::kPlatformNES);
	int inventoryArea = isNES ? 48 : 32;
	int object = 0;

	y -= _virtscr[kVerbVirtScreen].topline;

	if ((y < inventoryArea) || !(_mouseAndKeyboardStat & MBS_LEFT_CLICK))
		return 0;

	if (_mouseOverBoxesV2[kInventoryUpArrow].rect.contains(x, y)) {
		if (_inventoryOffset >= 2) {
			_inventoryOffset -= 2;
			redrawV2Inventory();
		}
	} else if (_mouseOverBoxesV2[kInventoryDownArrow].rect.contains(x, y)) {
		if (_inventoryOffset + (isNES ? 2 : 4) < getInventoryCount(_scummVars[VAR_EGO])) {
			_inventoryOffset += 2;
			redrawV2Inventory();
		}
	}

	for (object = 0; object < 4; object++) {
		if (_mouseOverBoxesV2[object].rect.contains(x, y)) {
			break;
		}
	}

	if (object >= 4)
		return 0;

	return findInventory(_scummVars[VAR_EGO], object + 1 + _inventoryOffset);
}

void ScummEngine_v2::redrawV2Inventory() {
	VirtScreen *vs = &_virtscr[kVerbVirtScreen];
	int maxVisibleInv, invCount, obj;
	Common::Rect inventoryBox;
	bool isNES = (_game.platform == Common::kPlatformNES);
	int inventoryArea = isNES ? 48 : 32;
	int maxChars = isNES ? 13 : 18;
	int pixelYOffset = (_game.platform == Common::kPlatformC64) ? 1 : 0;
	int pixelXOffset = (_game.platform == Common::kPlatformC64) ? 1 : 0;

	_mouseOverBoxV2 = -1;

	if (!(_userState & USERSTATE_IFACE_INVENTORY))	// Don't draw inventory unless active
		return;

	// Clear on all invocations
	inventoryBox.top = vs->topline + inventoryArea + pixelYOffset;
	inventoryBox.bottom = vs->topline + vs->h + pixelYOffset;
	inventoryBox.left = 0 + pixelXOffset;
	inventoryBox.right = vs->w + pixelXOffset;
	restoreBackground(inventoryBox);

	_string[1].charset = 1;

	invCount = getInventoryCount(_scummVars[VAR_EGO]);
	maxVisibleInv = invCount - _inventoryOffset;
	if (maxVisibleInv > 4)
		maxVisibleInv = 4;

	for (int i = 0; i < maxVisibleInv; i++) {
		if (isNES) {
			obj = findInventory(_scummVars[VAR_EGO], invCount - _inventoryOffset - i);
		} else {
			obj = findInventory(_scummVars[VAR_EGO], i + 1 + _inventoryOffset);
		}

		if (obj == 0)
			break;

		_string[1].ypos = _mouseOverBoxesV2[i].rect.top + vs->topline;
		_string[1].xpos = _mouseOverBoxesV2[i].rect.left;
		_string[1].right = _mouseOverBoxesV2[i].rect.right - 1;
		_string[1].color = _mouseOverBoxesV2[i].color;

		const byte *tmp = getObjOrActorName(obj);
		assert(tmp);

		// Prevent inventory entries from overflowing by truncating the text
		byte msg[20];
		msg[maxChars] = 0;
		strncpy((char *)msg, (const char *)tmp, maxChars);

		// Draw it
		drawString(1, msg);
	}


	// If necessary, draw "up" arrow
	if (_inventoryOffset > 0) {
		_string[1].xpos = _mouseOverBoxesV2[kInventoryUpArrow].rect.left;
		_string[1].ypos = _mouseOverBoxesV2[kInventoryUpArrow].rect.top + vs->topline;
		_string[1].right = _mouseOverBoxesV2[kInventoryUpArrow].rect.right - 1;
		_string[1].color = _mouseOverBoxesV2[kInventoryUpArrow].color;
		if (isNES)
			drawString(1, (const byte *)"\x7E");
		else
			drawString(1, (const byte *)" \1\2");
	}

	// If necessary, draw "down" arrow
	if (_inventoryOffset + (isNES ? 2 : 4) < getInventoryCount(_scummVars[VAR_EGO])) {
		_string[1].xpos = _mouseOverBoxesV2[kInventoryDownArrow].rect.left;
		_string[1].ypos = _mouseOverBoxesV2[kInventoryDownArrow].rect.top + vs->topline;
		_string[1].right = _mouseOverBoxesV2[kInventoryDownArrow].rect.right - 1;
		_string[1].color = _mouseOverBoxesV2[kInventoryDownArrow].color;
		if (isNES)
			drawString(1, (const byte *)"\x7F");
		else
			drawString(1, (const byte *)" \3\4");
	}
}

void ScummEngine_v2::addSplitScreenInventory(Common::Array<OSystem::SplitScreenElement> &elements) {
	if (!(_userState & USERSTATE_IFACE_INVENTORY))
		return;

	const int top = _virtscr[kVerbVirtScreen].topline;
	const int invCount = getInventoryCount(_scummVars[VAR_EGO]);
	OSystem::SplitScreenElement e;

	for (int i = 0; i < 4 && i < invCount - _inventoryOffset; i++) {
		const int obj = findInventory(_scummVars[VAR_EGO], i + 1 + _inventoryOffset);
		if (obj == 0)
			break;
		const byte *name = getObjOrActorName(obj);
		if (!name)
			continue;
		const int chars = MIN<int>(strlen((const char *)name), 18);
		if (chars == 0)
			continue;
		e.group = 2;
		e.src = Common::Rect(_mouseOverBoxesV2[i].rect.left, _mouseOverBoxesV2[i].rect.top + top,
		                     _mouseOverBoxesV2[i].rect.left + chars * 8, _mouseOverBoxesV2[i].rect.bottom + top);
		elements.push_back(e);
	}

	e.group = 3;
	if (_inventoryOffset > 0) {
		e.src = _mouseOverBoxesV2[kInventoryUpArrow].rect;
		e.src.translate(0, top);
		elements.push_back(e);
	}
	if (_inventoryOffset + 4 < invCount) {
		e.src = _mouseOverBoxesV2[kInventoryDownArrow].rect;
		e.src.translate(0, top);
		elements.push_back(e);
	}
}

// In Sam & Max the inventory is a box made of room objects that covers the scene. While it
// is open, keep showing the scene on the upper screen and the box on the lower one.
void ScummEngine::updateScreenSnapshot() {
	finishLowerScreen();

	if (_game.id != GID_SAMNMAX || !g_system->hasFeature(OSystem::kFeatureSplitScreen))
		return;

	const int kBoxObject = 995;
	bool open = false;
	for (int i = 1; i < _numLocalObjects && !open; i++)
		open = _objs[i].obj_nr == kBoxObject && _objs[i].state != 0;

	// The game puts the button that opens the box, the actor 1, in the corner of the rooms that
	// have an inventory. Allow a moment after a change of room for it to be put there.
	Actor *button = _actors[1];
	if (button && button->isInCurrentRoom()) {
		_lowerPanelRoom = _currentRoom;
		_lowerPanelWait = 0;
	} else if (_lowerPanelRoom != _currentRoom) {
		_lowerPanelWait++;
	}
	const bool hasInventory = _lowerPanelRoom == _currentRoom ||
	                          (_lowerPanelWait < 30 && _screenSnapshotMode == OSystem::kSnapshotLowerScreen);

	const OSystem::ScreenSnapshotMode mode = open ? OSystem::kSnapshotFrozenTop :
		(hasInventory ? OSystem::kSnapshotLowerScreen : OSystem::kSnapshotRolling);
	if (mode != _screenSnapshotMode) {
		_screenSnapshotMode = mode;
		g_system->setScreenSnapshotMode(mode);
		_lowerPanelSignature.clear();
	}
	if (mode == OSystem::kSnapshotLowerScreen) {
		// Keep the button out of the room, as the box is always shown on the lower screen
		if (button && button->isInCurrentRoom())
			button->putActor(0, 0, 0);
		if (_lowerPanelRoom == _currentRoom)
			updateLowerPanel();
	}
}

// Sam & Max: the inventory box is a menu made of room objects (global scripts 59, 60 and 62).
// The lower screen shows the same box, drawn here offscreen, and a tap on it does what script 60
// would do with the box open, without ever opening it.
void ScummEngine_v6::updateLowerPanel() {
	// Not while the game does not take input, for example in cutscenes
	const int kInventoryArray = 178;
	if (!_scummVars[kInventoryArray] || _userPut <= 0)
		return;
	const ArrayHeader *ah = getArray(kInventoryArray);
	if (!ah || FROM_LE_16(ah->dim1) * FROM_LE_16(ah->dim2) <= 80)
		return;

	Common::String sig = Common::String::format("%d|%d|", _currentRoom, _scummVars[181]);
	for (int i = 1; i <= 80; i++)
		sig += Common::String::format("%d,", readArray(kInventoryArray, 0, i));
	if (sig == _lowerPanelSignature)
		return;
	if (!_currentRoom || !getResourceAddress(rtBuffer, 9))
		return;

	_lowerPanelSignature = sig;
	renderLowerPanel();
}

void ScummEngine_v6::renderLowerPanel() {
	struct Icon {
		int obj, room, x, y;
	};
	Common::Array<Icon> icons;

	const int kInventoryArray = 178;
	const int kBoxObject = 995;
	icons.push_back({kBoxObject, 94, 0, 0});

	// The five verbs, then the inventory, in a grid of 40x24 pixel cells
	for (int i = 1; i <= 80; i++) {
		const int obj = readArray(kInventoryArray, 0, i);
		const int x = 5 + 5 * ((i - 1) % 6), y = 3 + 3 * ((i - 1) / 6);
		if (!obj || y > 18)
			continue;
		if (i <= 5) {
			icons.push_back({obj, 93, x, y});
		} else if (obj != _scummVars[181]) {
			// The object's own script tells which icon to show
			int args[25] = {0};
			runObjectScript(obj, 91, false, true, args);
			if (_scummVars[182])
				icons.push_back({_scummVars[182], 94, x, y});
		}
	}

	VirtScreen &vs = _virtscr[kMainVirtScreen];
	const int w = vs.w, h = vs.h;

	// Draw with the regular object code, into a buffer in place of the main screen
	byte *maskBuf = getResourceAddress(rtBuffer, 9);
	const int maskSize = maskBuf ? getResourceSize(rtBuffer, 9) : 0;
	Common::Array<byte> savedMask(maskBuf, maskSize);
	uint16 savedTop[ARRAYSIZE(vs.tdirty)], savedBottom[ARRAYSIZE(vs.bdirty)];
	memcpy(savedTop, vs.tdirty, sizeof(savedTop));
	memcpy(savedBottom, vs.bdirty, sizeof(savedBottom));
	uint32 savedUsage[ARRAYSIZE(gfxUsageBits)];
	memcpy(savedUsage, gfxUsageBits, sizeof(savedUsage));
	// The screen is a window sliding along one buffer: keep the pointer to its start
	void *savedPixels = vs.Graphics::Surface::getPixels();
	byte *savedBack = vs.backBuf;
	const bool savedTwo = vs.hasTwoBuffers;
	const bool savedSkip = _skipDrawObject;

	Common::Array<byte> buffer(vs.pitch * (h + 4));
	memset(buffer.data(), 0, buffer.size());
	vs.setPixels(buffer.data());
	vs.backBuf = nullptr;
	vs.hasTwoBuffers = false;
	_skipDrawObject = false;

	for (uint i = 0; i < icons.size(); i++) {
		loadFlObject(icons[i].obj, icons[i].room);
		const int idx = getObjectIndex(icons[i].obj);
		if (idx < 0)
			continue;
		ObjectData &od = _objs[idx];
		const int savedState = getState(icons[i].obj);
		od.x_pos = _screenStartStrip * 8 + icons[i].x * 8;
		od.y_pos = icons[i].y * 8;
		// Without the "ignore boxes" class, the object does not also write into the masks
		const bool savedClass = getClass(icons[i].obj, kObjectClassIgnoreBoxes);
		putClass(icons[i].obj, kObjectClassIgnoreBoxes, false);
		putState(icons[i].obj, 1);
		drawObject(idx, 0);
		putState(icons[i].obj, savedState);
		putClass(icons[i].obj, kObjectClassIgnoreBoxes, savedClass);
	}

	_skipDrawObject = savedSkip;
	vs.setPixels(savedPixels);
	vs.backBuf = savedBack;
	vs.hasTwoBuffers = savedTwo;
	memcpy(gfxUsageBits, savedUsage, sizeof(savedUsage));
	memcpy(vs.tdirty, savedTop, sizeof(savedTop));
	memcpy(vs.bdirty, savedBottom, sizeof(savedBottom));
	if (maskSize)
		memcpy(maskBuf, savedMask.data(), maskSize);

	// To the format of the backend's overlay, with the current palette
	const Graphics::PixelFormat format = g_system->getOverlayFormat();
	Graphics::Surface image;
	image.create(w, h, format);
	for (int y = 0; y < h; y++) {
		const byte *src = &buffer[y * vs.pitch + vs.xstart];
		uint32 *dst = (uint32 *)image.getBasePtr(0, y);
		for (int x = 0; x < w; x++)
			dst[x] = format.ARGBToColor(255, _currentPalette[src[x] * 3], _currentPalette[src[x] * 3 + 1], _currentPalette[src[x] * 3 + 2]);
	}
	g_system->setLowerScreenImage(&image);
	image.free();
}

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
	byte gameId;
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
};

static const SplitInventory kSplitInventories[] = {
	{ GID_MONKEY,   34,  0, 118, 4, 133, 200,  8, 208, 376, 99, 1032, 1031, 40, 24, 1, 1, 39, 23, 0 },
	{ GID_MONKEY2,  34,  0, 119, 4, 134, 200,  8, 208, 302, 94,  956,  897, 40, 24, 1, 1, 39, 23, 0 },
	{ GID_INDY4,   342,  1, 126, 5, 141, 101, 10, 111, 161, 96,    0, 1261, 32, 24, 0, 0, 32, 24, 30 },
	{ GID_TENTACLE, 34,  0,   0, 3,   0, 200,  6, 208, 186, 60,  624,  624, 40, 24, 1, 0, 39, 22, 0 }
};

static const int kSplitItemPitch = 48;

const SplitInventory *ScummEngine::splitInventory() const {
	if (_game.version < 5 || (_game.features & GF_SMALL_HEADER))
		return nullptr;
	for (uint i = 0; i < ARRAYSIZE(kSplitInventories); i++) {
		// Only where the scripts are the ones described: the inventory script is set
		if (kSplitInventories[i].gameId == _game.id && _scummVars[kSplitInventories[i].scriptVar])
			return &kSplitInventories[i];
	}
	return nullptr;
}

int ScummEngine::splitSlotObject(int slot) {
	return _scummVars[splitInventory()->slotVar + slot];
}

void ScummEngine::splitScrollTo(int obj, int index) {
	// Try the rows from the one the item should be on, until it is in a slot
	const SplitInventory &inv = *splitInventory();
	const int script = _scummVars[inv.scriptVar];
	const int guess = index / inv.perRow;
	for (int d = 0; d < 2 * guess + 4; d++) {
		const int row = guess + ((d & 1) ? -(d + 1) / 2 : d / 2);
		if (row < 0)
			continue;
		_scummVars[inv.scrollVar] = row;
		int args[NUM_SCRIPT_LOCAL] = {inv.keepArg};
		runScript(script, false, false, args);
		for (int k = 0; k < inv.numSlots; k++) {
			if (splitSlotObject(k) == obj)
				return;
		}
	}
}

int ScummEngine_v6::splitSlotObject(int slot) {
	const int kSlotObjects = 211;
	return readArray(kSlotObjects, 0, slot);
}

void ScummEngine_v6::splitScrollTo(int obj, int index) {
	// Given an item, the inventory script of Day of the Tentacle scrolls to it,
	// but only down: for items above the slots, click its arrows as a player would
	runInventoryScript(obj);
	const SplitInventory &inv = *splitInventory();
	for (int a = 0; a < 2; a++) {
		if (!_splitArrowVerb[a])
			continue;
		for (int tries = 0; tries < 32; tries++) {
			for (int k = 0; k < inv.numSlots; k++) {
				if (splitSlotObject(k) == obj)
					return;
			}
			const int before = splitSlotObject(0);
			runInputScript(kVerbClickArea, _splitArrowVerb[a], 1);
			if (splitSlotObject(0) == before)
				break; // That arrow does not scroll any further
		}
	}
}

bool ScummEngine::addSplitScreenItems(Common::Array<OSystem::SplitScreenElement> &elements) {
	const SplitInventory *inv = splitInventory();
	if (!inv)
		return false;
	// Not while the game does not show its inventory, for example in conversations
	const int arrow = getVerbSlot(inv->arrowVerb, 0);
	if (!arrow || !_verbs[arrow].curmode)
		return false;

	const int ego = VAR(VAR_EGO);
	Common::Array<int> items;
	const int count = getInventoryCount(ego);
	for (int i = 1; i <= count; i++) {
		const int obj = findInventory(ego, i);
		if (!obj || (inv->hiddenClass && getClass(obj, inv->hiddenClass)))
			continue;
		// Fate of Atlantis keeps this one out of its slots
		if (_game.id == GID_INDY4 && obj == 933 && getClass(obj, 158))
			continue;
		items.push_back(obj);
	}

	// Without an image for an empty slot, keep the look of one the game shows
	if (!inv->emptyIcon && splitSlotObject(inv->numSlots - 1) == 0) {
		VirtScreen &vs = _virtscr[kVerbVirtScreen];
		const int x0 = 160 + (inv->numSlots / 2 - 1) * inv->w, y0 = 8 + inv->h;
		if (vs.Graphics::Surface::getPixels() && x0 + inv->w <= vs.w && y0 + inv->h <= vs.h) {
			_splitEmptySlot.resize(inv->w * inv->h);
			for (int y = 0; y < inv->h; y++)
				memcpy(&_splitEmptySlot[y * inv->w], vs.getBasePtr(x0 + vs.xstart, y0 + y), inv->w);
		}
	}

	// The game shows its arrows only when it has more items than slots
	if ((int)items.size() > inv->numSlots)
		captureSplitArrows(*inv);
	if (!_splitArrowsFromGame)
		makeSplitArrows();

#ifdef __ANDROID__
	{
		// TEMPORARY: what the engine sees of the verbs, for finding the arrows
		Common::String d = Common::String::format("items %u slots %d first %d arrows %u/%u verbs %d,%d\n", items.size(), inv->numSlots,
		                                          inv->firstVerb, _splitArrows[0].size(), _splitArrows[1].size(), _splitArrowVerb[0], _splitArrowVerb[1]);
		for (int i = 1; i < _numVerbs; i++) {
			const VerbSlot &v = _verbs[i];
			if (!v.verbid)
				continue;
			d += Common::String::format("slot %d id %d mode %d type %d save %d rect %d,%d-%d,%d\n", i, v.verbid, v.curmode, v.type, v.saveid,
			                            v.curRect.left, v.curRect.top, v.curRect.right, v.curRect.bottom);
		}
		static Common::String last;
		if (d != last) {
			last = d;
			Common::DumpFile f;
			if (f.open(Common::FSNode("/sdcard/Android/data/app.scummvmduo/files/duo-verbs.txt"))) {
				f.writeString(d);
				f.close();
			}
		}
	}
#endif

	// Drawn again when the items, the icons the game shows or the palette change
	uint32 palette = 0;
	for (int i = 0; i < 768; i++)
		palette = palette * 31 + _currentPalette[i];
	Common::String sig = Common::String::format("%d|%d|%u|%u|%u|%d|", ego, _currentRoom, palette, _splitEmptySlot.size(), _splitArrows[1].size(), _splitArrowsFromGame);
	for (int i = 0; i < inv->numSlots; i++) {
		const int slot = getVerbSlot(inv->firstVerb + i, 0);
		sig += Common::String::format("%d,", slot ? _verbs[slot].imgindex : -1);
	}
	for (uint i = 0; i < items.size(); i++)
		sig += Common::String::format("%d,", items[i]);
	if (sig != _splitItemsSignature) {
		_splitItemsSignature = sig;
		_splitItems = items;
		renderSplitScreenItems(*inv);
	}

	OSystem::SplitScreenElement e;
	e.group = 9; // The empty slot
	e.src = Common::Rect(0, 0, inv->w, inv->h);
	elements.push_back(e);
	e.group = 8; // The items
	for (uint i = 0; i < _splitItems.size(); i++) {
		const int x = (i + 1) * kSplitItemPitch;
		e.src = Common::Rect(x + inv->left, inv->top, x + inv->right, inv->bottom);
		elements.push_back(e);
	}
	if (!_splitArrows[0].empty() && !_splitArrows[1].empty()) {
		// The arrows, after the items: the backend scrolls its grid with them
		for (int a = 0; a < 2; a++) {
			const int x = (_splitItems.size() + 1 + a) * kSplitItemPitch;
			e.group = 10 + a;
			e.src = Common::Rect(x, 0, x + _splitArrowW[a], _splitArrowH[a]);
			elements.push_back(e);
		}
	}
	return true;
}

// Simple arrows in the brightest color of the palette, for the grid to scroll
// with when the game's own are not known (yet)
void ScummEngine::makeSplitArrows() {
	int bright = 0, best = -1;
	for (int i = 0; i < 256; i++) {
		const int l = _currentPalette[i * 3] + _currentPalette[i * 3 + 1] + _currentPalette[i * 3 + 2];
		if (l > best) {
			best = l;
			bright = i;
		}
	}
	const int w = 17, h = 12;
	for (int a = 0; a < 2; a++) {
		_splitArrowW[a] = w;
		_splitArrowH[a] = h;
		_splitArrows[a].resize(w * h);
		for (int y = 0; y < h; y++) {
			const int row = a == 0 ? y : h - 1 - y; // Pointing up, or down
			const int half = row * (w / 2) / (h - 1);
			for (int x = 0; x < w; x++)
				_splitArrows[a][y * w + x] = ABS(x - w / 2) <= half ? bright : 0;
		}
	}
}

// Keeps the look of the two arrows next to the game's slots, when it shows them:
// the shown verbs other than the slots, beside the slots and as high as they are
void ScummEngine::captureSplitArrows(const SplitInventory &inv) {
	Common::Rect slots;
	bool hasSlots = false;
	for (int k = 0; k < inv.numSlots; k++) {
		const int slot = getVerbSlot(inv.firstVerb + k, 0);
		if (!slot || !_verbs[slot].curmode)
			return;
		if (hasSlots)
			slots.extend(_verbs[slot].curRect);
		else
			slots = _verbs[slot].curRect;
		hasSlots = true;
	}
	if (!hasSlots)
		return;

	// Candidates: shown verbs other than the slots, no wider than a slot, within
	// the height of the slots and beside them. The verbs of the verb box can be
	// beside them too: prefer images, then the ones closest to the slots
	struct Candidate { int slot, rank; };
	Common::Array<Candidate> candidates;
	for (int i = 1; i < _numVerbs; i++) {
		const VerbSlot &v = _verbs[i];
		if (!v.verbid || v.curmode != 1 || v.saveid || v.curRect.isEmpty())
			continue;
		if (v.verbid >= inv.firstVerb && v.verbid < inv.firstVerb + inv.numSlots)
			continue;
		const Common::Rect &r = v.curRect;
		if (r.top < slots.top - 2 || r.bottom > slots.bottom + 2 || r.width() > kSplitItemPitch || r.height() > slots.height())
			continue;
		int gap;
		if (r.right <= slots.left + 2)
			gap = slots.left - r.right;
		else if (r.left >= slots.right - 2)
			gap = r.left - slots.right;
		else
			continue;
		Candidate c = { i, (v.type == kImageVerbType ? 0 : 1000) + ABS(gap) };
		candidates.push_back(c);
	}
	if (candidates.size() < 2)
		return;
	Common::sort(candidates.begin(), candidates.end(), [](const Candidate &a, const Candidate &b) { return a.rank < b.rank; });
	int found[2] = { candidates[0].slot, candidates[1].slot };
	// One above the other, not side by side
	const Common::Rect &r0 = _verbs[found[0]].curRect, &r1 = _verbs[found[1]].curRect;
	if (r0.top < r1.bottom && r1.top < r0.bottom)
		return;
	// Alike, as arrows are (two verbs of the box rarely are)
	if (_verbs[found[0]].type != _verbs[found[1]].type || ABS(r0.width() - r1.width()) > 1 || ABS(r0.height() - r1.height()) > 1)
		return;
	if (r0.top > r1.top)
		SWAP(found[0], found[1]);

	_splitArrowsFromGame = true;
	_splitArrowVerb[0] = _verbs[found[0]].verbid;
	_splitArrowVerb[1] = _verbs[found[1]].verbid;

	VirtScreen &vs = _virtscr[kVerbVirtScreen];
	if (!vs.Graphics::Surface::getPixels())
		return;
	for (int a = 0; a < 2; a++) {
		Common::Rect r = _verbs[found[a]].curRect;
		r.translate(0, -vs.topline);
		r.clip(Common::Rect(vs.w, vs.h));
		if (r.isEmpty())
			return;
		_splitArrowW[a] = r.width();
		_splitArrowH[a] = r.height();
		_splitArrows[a].resize(r.width() * r.height());
		for (int y = 0; y < r.height(); y++)
			memcpy(&_splitArrows[a][y * r.width()], vs.getBasePtr(r.left + vs.xstart, r.top + y), r.width());
	}
}

void ScummEngine::renderSplitScreenItems(const SplitInventory &inv) {
	// A free verb slot to draw the icons with
	int verb = 0;
	for (int i = 1; i < _numVerbs && !verb; i++) {
		if (!_verbs[i].verbid)
			verb = i;
	}
	if (!verb)
		return;

	Common::Array<int> icons;
	icons.push_back(inv.emptyIcon);
	const int savedIcon = _scummVars[inv.iconVar];
	for (uint i = 0; i < _splitItems.size(); i++) {
		int icon = inv.defaultIcon;
		if (getVerbEntrypoint(_splitItems[i], 91)) {
			int args[NUM_SCRIPT_LOCAL] = {0};
			runObjectScript(_splitItems[i], 91, false, true, args);
			icon = _scummVars[inv.iconVar];
		}
		icons.push_back(icon);
	}
	_scummVars[inv.iconVar] = savedIcon;

	// Draw like the game draws a slot, into a buffer in place of the verb screen
	VirtScreen &vs = _virtscr[kVerbVirtScreen];
	const VerbSlot savedVerb = _verbs[verb];
	uint16 savedTop[ARRAYSIZE(vs.tdirty)], savedBottom[ARRAYSIZE(vs.bdirty)];
	memcpy(savedTop, vs.tdirty, sizeof(savedTop));
	memcpy(savedBottom, vs.bdirty, sizeof(savedBottom));
	void *savedPixels = vs.Graphics::Surface::getPixels();
	byte *savedBack = vs.backBuf;
	const bool savedTwo = vs.hasTwoBuffers;

	Common::Array<byte> buffer(vs.pitch * vs.h);
	vs.setPixels(buffer.data());
	vs.backBuf = nullptr;
	vs.hasTwoBuffers = false;

	const Graphics::PixelFormat format = g_system->getOverlayFormat();
	const bool arrows = !_splitArrows[0].empty() && !_splitArrows[1].empty();
	const int imageH = MAX(inv.h, arrows ? MAX(_splitArrowH[0], _splitArrowH[1]) : 0);
	Graphics::Surface image;
	image.create((icons.size() + (arrows ? 2 : 0)) * kSplitItemPitch, imageH, format);
	image.fillRect(Common::Rect(image.w, image.h), format.ARGBToColor(255, 0, 0, 0));
	for (uint i = 0; i < icons.size(); i++) {
		memset(buffer.data(), 0, buffer.size());
		const byte *pixels = &buffer[vs.xstart];
		int pitch = vs.pitch;
		if (icons[i]) {
			setVerbObject(inv.iconRoom, icons[i], verb);
			drawVerbBitmap(verb, 0, vs.topline);
		} else if (_splitEmptySlot.size() == (uint)(inv.w * inv.h)) {
			pixels = _splitEmptySlot.data();
			pitch = inv.w;
		}
		for (int y = 0; y < inv.h && y < vs.h; y++) {
			const byte *src = pixels + y * pitch;
			for (int x = 0; x < inv.w; x++)
				image.setPixel(i * kSplitItemPitch + x, y, format.ARGBToColor(255, _currentPalette[src[x] * 3], _currentPalette[src[x] * 3 + 1], _currentPalette[src[x] * 3 + 2]));
		}
	}

	for (int a = 0; arrows && a < 2; a++) {
		const int x0 = (icons.size() + a) * kSplitItemPitch;
		for (int y = 0; y < _splitArrowH[a]; y++) {
			for (int x = 0; x < _splitArrowW[a]; x++) {
				const byte c = _splitArrows[a][y * _splitArrowW[a] + x];
				image.setPixel(x0 + x, y, format.ARGBToColor(255, _currentPalette[c * 3], _currentPalette[c * 3 + 1], _currentPalette[c * 3 + 2]));
			}
		}
	}

	_res->nukeResource(rtVerb, verb);
	_verbs[verb] = savedVerb;
	vs.setPixels(savedPixels);
	vs.backBuf = savedBack;
	vs.hasTwoBuffers = savedTwo;
	memcpy(vs.tdirty, savedTop, sizeof(savedTop));
	memcpy(vs.bdirty, savedBottom, sizeof(savedBottom));

	g_system->setLowerScreenImage(&image);
	image.free();
}

// Has the game scroll its slots to the item and then click its slot, as a tap on it would
void ScummEngine::tapSplitScreenItem(int index, bool right) {
	const SplitInventory *inv = splitInventory();
	if (!inv || _userPut <= 0 || index < 0 || index >= (int)_splitItems.size())
		return;
	const int obj = _splitItems[index];

	splitScrollTo(obj, index);
	for (int k = 0; k < inv->numSlots; k++) {
		if (splitSlotObject(k) != obj)
			continue;
		const int slot = getVerbSlot(inv->firstVerb + k, 0);
		if (slot && _verbs[slot].curmode == 1)
			runInputScript(kVerbClickArea, inv->firstVerb + k, right ? 2 : 1);
		return;
	}
}

void ScummEngine::handleLowerScreenTouch(Common::Point p, int what) {
	// What happened: 0 left press, 1 right press, 2 left release, 3 right release
	if (what == 0 || what == 1)
		tapSplitScreenItem(p.x / kSplitItemPitch - 1, what == 1);
}

void ScummEngine_v6::handleLowerScreenTouch(Common::Point p, int what) {
	if (_game.id == GID_TENTACLE) {
		ScummEngine::handleLowerScreenTouch(p, what);
		return;
	}

	if (_game.id == GID_SAMNMAX && what != 0)
		return;

	if (what == 4) {
		// The pointer moved over the lower screen: the chest reacts to hovering, with a different cursor
		const bool hovering = _scummVars[312] == 3 && _chestTapFrames > 0;
		if (_game.id == GID_CMI && _chestOnLower && !_lowerDown && (_scummVars[312] == 1 || hovering)) {
			// The game looks at the chest, not at the scene, only in its inventory mode: it is in it for a moment
			_scummVars[312] = 3;
			_chestTapFrames = 6;
			Common::Event event;
			event.type = Common::EVENT_MOUSEMOVE;
			event.mouse = p;
			_lowerHover = true;
			_lowerPushed++;
			g_system->getEventManager()->pushEvent(event);
		}
		return;
	}

	if (_game.id == GID_CMI) {
		// The chest is the game's own: a press there is a click at the same position
		const int kModeVar = 312;
		if (what < 2) {
			// Only the items and the arrows take it: the rest of the chest is not to click through
			// to the scene, which is what the game would do with an item in hand
			bool onItem = false;
			for (uint i = 0; i < _chestBlasts.size(); i++)
				onItem = onItem || (_chestBlasts[i].number != 114 && _chestBlasts[i].rect.contains(p));
			if (!onItem && (_scummVars[kModeVar] == 1 || _scummVars[kModeVar] == 3)) {
				_lowerDown = false;
				return;
			}

			_lowerDown = true;
			if (_scummVars[kModeVar] == 1) {
				// The game takes it as a click in its inventory, for as long as it is held
				_scummVars[kModeVar] = 3;
			}
			if (_scummVars[kModeVar] == 3)
				_chestTapFrames = 90;
			_coinFromLower = true; // The verb coin may open, and is then shown there too
		} else {
			if (!_lowerDown)
				return;
			_lowerDown = false;
			if (_chestTapFrames > 0)
				_chestTapFrames = 12;
		}

		Common::EventManager *events = g_system->getEventManager();
		Common::Event event;
		event.mouse = p;
		event.type = Common::EVENT_MOUSEMOVE;
		_lowerHover = true;
		_lowerPushed += 2;
		events->pushEvent(event);
		static const Common::EventType types[4] = { Common::EVENT_LBUTTONDOWN, Common::EVENT_RBUTTONDOWN, Common::EVENT_LBUTTONUP, Common::EVENT_RBUTTONUP };
		event.type = types[what & 3];
		events->pushEvent(event);
		return;
	}

	if (!_scummVars[178] || _userPut <= 0 || _lowerPanelRoom != _currentRoom)
		return;

	// Run the script the box uses for clicks (script 60) as if the box were open and
	// the tap was in it
	_scummVars[VAR_VIRT_MOUSE_X] = _scummVars[VAR_CAMERA_POS_X] - 160 + p.x;
	_scummVars[VAR_VIRT_MOUSE_Y] = p.y;
	// The verb cursors are 875-878 (look, pick up, talk, use) in the box and 883-886 in the
	// scene, where 889 is walking: use the box's while its script runs, and the scene's after
	int &cursor = _scummVars[177];
	if (cursor >= 883 && cursor <= 886)
		cursor -= 8;
	else if (cursor == 889)
		cursor = 875;

	int args[25] = {2, 0, 1};
	_lowerPanelRunning = true;
	runScript(60, false, false, args);
	_lowerPanelRunning = false;

	if (cursor >= 875 && cursor <= 878) {
		cursor += 8;
		setCursorFromImg(cursor, 93, 1);
	}
}

void ScummEngine::updateSplitScreenElements() {
	if (!g_system->getFeatureState(OSystem::kFeatureSplitScreen))
		return;
	if (_game.version == 0 || (_game.version > 2 && _game.id != GID_INDY4 && _game.id != GID_MONKEY && _game.id != GID_MONKEY2 && _game.id != GID_TENTACLE))
		return;
	// Monkey Island (VGA), Monkey Island 2 and Day of the Tentacle have the verbs at the left and the inventory at their right
	const bool monkey = _game.id == GID_MONKEY || _game.id == GID_MONKEY2 || _game.id == GID_TENTACLE;

	const VirtScreen &vs = _virtscr[kVerbVirtScreen];
	Common::Array<OSystem::SplitScreenElement> elements;
	OSystem::SplitScreenElement e;
	Common::Rect verbTexts;
	// Fate of Atlantis: all the items in place of the inventory box
	const bool boxItems = _game.id == GID_INDY4 && addSplitScreenItems(elements);

	// A conversation replaces the verbs by lines of text, which are wider than the verb box
	bool dialog = false;
	if (monkey) {
		for (int i = 1; i < _numVerbs; i++) {
			const VerbSlot &v = _verbs[i];
			if (!v.verbid || v.saveid || !v.curmode || v.type == kImageVerbType)
				continue;
			// Wide lines (Monkey Island 2), or lines at the left edge, where no verb is (Monkey Island)
			if ((v.curRect.top >= vs.topline + 8 && v.curRect.right - v.curRect.left > 150) || v.curRect.left < 8)
				dialog = true;
		}
	}

	if (_game.version <= 2) {
		e.group = 0;
		e.src = Common::Rect(0, vs.topline, _screenWidth, vs.topline + 8);
		elements.push_back(e);
	}

	if (_game.version > 2 || (_userState & USERSTATE_IFACE_VERBS)) {
		for (int i = 1; i < _numVerbs; i++) {
			const VerbSlot &v = _verbs[i];
			if (!v.verbid || v.saveid || !v.curmode)
				continue;
			if (v.curRect.right <= v.curRect.left || v.curRect.bottom <= v.curRect.top || v.curRect.top < vs.topline)
				continue;

			e.src = v.curRect;
			if (_game.version <= 2) {
				e.group = 1;
			} else if (!dialog && v.type != kImageVerbType && v.curRect.top < vs.topline + 8) {
				_splitSentenceRect = v.curRect;
				continue;
			} else if (monkey && dialog) {
				if (v.type == kImageVerbType)
					continue;
				e.group = 1; // Lines of text, each in its own row
			} else if (monkey) {
				// Verbs are in the left 144 columns and the inventory, which is shown whole, at their right
				if (v.type == kImageVerbType || v.curRect.left >= 144)
					continue;
				// Centered verbs are not always inside curRect: use the rectangle they were drawn in
				e.group = 6;
				e.src = v.oldRect.isEmpty() ? v.curRect : v.oldRect;
				e.src.left--;
				e.src.right++;
				if (verbTexts.isEmpty())
					verbTexts = e.src;
				else
					verbTexts.extend(e.src);
			} else {
				// The verb box and the inventory box (at its right) are shown whole
				if (v.curRect.left >= 128) {
					if (boxItems)
						continue;
					e.group = 5;
				} else
					e.group = (v.type == kImageVerbType) ? 4 : 6; // 6: verb texts
			}
			elements.push_back(e);
		}
	}

	if (monkey && !dialog && !verbTexts.isEmpty()) {
		const int top = MAX<int>(vs.topline + 8, verbTexts.top - 2);
		const int bottom = MIN<int>(_screenHeight, verbTexts.bottom + 2);
		// The verbs of Day of the Tentacle are at the left edge of their plates: start the box
		// at them, so that its columns are split between the texts
		e.group = 4;
		e.src = Common::Rect(_game.id == GID_TENTACLE ? verbTexts.left : 0, top, 144, bottom);
		elements.push_back(e);
		// All the items, not only the ones the game shows, drawn into the lower screen image;
		// else the inventory box
		const bool items = addSplitScreenItems(elements);
		if (!items) {
			e.group = 5;
			e.src = Common::Rect(144, top, _screenWidth, bottom);
			elements.push_back(e);
		}

		if (_game.id == GID_MONKEY2 && !items) {
			// The inventory is a grid of slots, 40 by 24 pixels, at the right of two scroll arrow cells
			// (always reported, as the arrows come and go); the box is stretched to the full width
			e.group = 7;
			for (int row = 0; row < 2; row++) {
				const int y = vs.topline + 8 + row * 24;
				e.src = Common::Rect(144, y, 160, y + 24);
				elements.push_back(e);
				for (int col = 0; col < 4; col++) {
					e.src = Common::Rect(160 + col * 40, y, 200 + col * 40, y + 24);
					elements.push_back(e);
				}
			}
		}
	}

	if (_game.version > 2 && !dialog) {
		if (_splitSentenceRect.isEmpty())
			_splitSentenceRect = Common::Rect(0, vs.topline, _screenWidth, vs.topline + 8);
		e.group = 0;
		e.src = _splitSentenceRect;
		elements.push_back(e);
	}

	if (_game.version <= 2)
		addSplitScreenInventory(elements);

	if (_splitScreenElementsSent && elements == _splitScreenElements)
		return;
	_splitScreenElements = elements;
	_splitScreenElementsSent = true;
	g_system->setSplitScreenElements(elements);
}

void ScummEngine::redrawVerbs() {
	if (_game.version <= 2 && !(_userState & USERSTATE_IFACE_VERBS)) // Don't draw verbs unless active
		return;

	int i, verb = 0;
	if (_cursor.state > 0)
		verb = findVerbAtPos(_mouse.x, _mouse.y);

	// Iterate over all verbs.
	// Note: This is the correct order (at least for MI EGA, MI2, Full Throttle).
	// Do not change it! If you discover, based on disasm, that some game uses
	// another (e.g. the reverse) order here, you have to use an if/else construct
	// to add it as a special case!
	for (i = 0; i < _numVerbs; i++) {
		if (i == verb && _verbs[verb].hicolor)
			drawVerb(i, 1);
		else
			drawVerb(i, 0);
	}
	_verbMouseOver = verb;
}

void ScummEngine::handleMouseOver(bool updateInventory) {
	if (_completeScreenRedraw) {
		verbMouseOver(0);
	} else {
		if (_cursor.state > 0) {
			int verb = findVerbAtPos(_mouse.x, _mouse.y);
			verbMouseOver(verb);
#ifdef USE_TTS
			if (verb == 0) {
				_previousVerb = 0;
			}
#endif
		}
	}
}

void ScummEngine_v2::handleMouseOver(bool updateInventory) {
	ScummEngine::handleMouseOver(updateInventory);

	if (updateInventory) {
		// FIXME/TODO: Reset and redraw the sentence line
		_inventoryOffset = 0;
	}
	if (_completeScreenRedraw || updateInventory) {
		redrawV2Inventory();
	}
	checkV2MouseOver(_mouse);
}

void ScummEngine_v0::handleMouseOver(bool updateInventory) {
	ScummEngine_v2::handleMouseOver(updateInventory);
}

#ifdef ENABLE_HE
void ScummEngine_v72he::checkExecVerbs() {
	VAR(VAR_MOUSE_STATE) = 0;

	if (_userPut <= 0 || _mouseAndKeyboardStat == 0)
		return;

	VAR(VAR_MOUSE_STATE) = _mouseAndKeyboardStat;

	ScummEngine::checkExecVerbs();
}
#endif

void ScummEngine::checkExecVerbs() {
	int i, over;
	VerbSlot *vs;

	if (_userPut <= 0 || _mouseAndKeyboardStat == 0)
		return;

	if (_mouseAndKeyboardStat < MBS_MAX_KEY) {
		bool ignoreVerbKeys = false;

		// This is disabled in the SegaCD version as the "vs->key" values setup
		// by script-17 conflict with the values expected by the generic keyboard
		// input script. See tracker item #2013.
		if (_game.id == GID_MONKEY && _game.platform == Common::kPlatformSegaCD)
			ignoreVerbKeys = true;

		// The Mac version of Last Crusade handles verb shortcut keys on
		// its own, so that is also disabled here.
		if (_macGui && _macGui->isVerbGuiActive())
			ignoreVerbKeys = true;

		/* Check keypresses */
		if (!ignoreVerbKeys) {
			vs = &_verbs[1];
			for (i = 1; i < _numVerbs; i++, vs++) {
				if (vs->verbid && vs->saveid == 0 && vs->curmode == 1) {
					if (_mouseAndKeyboardStat == vs->key) {
						// Trigger verb as if the user clicked it
						runInputScript(kVerbClickArea, vs->verbid, 1);
						return;
					}
				}
			}
		}

		if ((_game.id == GID_INDY4 || _game.id == GID_PASS) && _mouseAndKeyboardStat >= '0' && _mouseAndKeyboardStat <= '9') {
			// To support keyboard fighting in FOA, we need to remap the number keys.
			// FOA apparently expects PC scancode values (see script 46 if you want
			// to know where I got these numbers from). Oddly enough, the Indy 3
			// part of the "Passport to Adventure" demo expects the same keyboard
			// mapping, even though the full game doesn't.
			static const int numpad[10] = {
				'0',
				335, 336, 337,
				331, 332, 333,
				327, 328, 329
			};
			_mouseAndKeyboardStat = numpad[_mouseAndKeyboardStat - '0'];
		}

		if (_game.platform == Common::kPlatformFMTowns && _game.version == 3) {
			// HACK: In the FM-TOWNS games Indy3, Loom and Zak the most significant bit is set for special keys
			// like F5 (=0x8005) or joystick buttons (mask 0xFE00, e.g. SELECT=0xFE40 for the save/load menu).
			// Hence the distinction with (_mouseAndKeyboardStat < MBS_MAX_KEY) between mouse- and key-events is not applicable
			// to this games, so we have to remap the special keys here.
			if (_mouseAndKeyboardStat == 319) {
				_mouseAndKeyboardStat = 0x8005;
			}
		}

		if ((_game.platform == Common::kPlatformFMTowns && _game.id == GID_ZAK) &&
			(_mouseAndKeyboardStat >= 315 && _mouseAndKeyboardStat <= 318)) {
			// Hack: Handle switching to a person via F1-F4 keys.
			// This feature isn't available in the scripts of the FM-TOWNS version.
			int fKey = _mouseAndKeyboardStat - 314;
			int switchSlot = getVerbSlot(36, 0);
			// check if switch-verb is enabled
			if (_verbs[switchSlot].curmode == 1) {
				// Check if person is available (see script 23 from ZAK_FM-TOWNS and script 4 from ZAK_PC).
				// Zak: Var[144 Bit 15], Annie: Var[145 Bit 0], Melissa: Var[145 Bit 1], Leslie: Var[145 Bit 2]
				if (!readVar(0x890E + fKey)) {
					runInputScript(kVerbClickArea, 36 + fKey, 0);
				}
			}
			return;
		}

		// Generic keyboard input
		runInputScript(kKeyClickArea, _mouseAndKeyboardStat, 1);
	} else if (_mouseAndKeyboardStat & MBS_MOUSE_MASK) {
		const byte code = (_game.version > 3) ? (_mouseAndKeyboardStat & MBS_LEFT_CLICK ? 1 : 2) : 0;
		if (_game.id == GID_SAMNMAX) {
			// This has been simplified for SAMNMAX while DOTT still has the "normal" implementation
			// (which makes sense, since it still has the "normal" verb interface). Anyway, we need this,
			// it fixes bug #13761 ("SAMNMAX: Can't shoot names during the credits").
			runInputScript(kSceneClickArea, 0, code);
			return;
		}

		VirtScreen *zone = findVirtScreen(_mouse.y);
		// Fixes bug #2773: "MANIACNES: Crash on click in speechtext-area"
		if (!zone)
			return;

		if (_macGui && _macGui->isVerbGuiActive() && zone->number == kVerbVirtScreen)
			return;

		over = findVerbAtPos(_mouse.x, _mouse.y);
		if (over != 0) {
			// Verb was clicked
			runInputScript(kVerbClickArea, _verbs[over].verbid, code);
		} else {
			// Scene was clicked
			runInputScript((zone->number == kMainVirtScreen) ? kSceneClickArea : kVerbClickArea, 0, code);
		}
	}
}

void ScummEngine_v2::checkExecVerbs() {
	int i, over;
	VerbSlot *vs;

	if (_userPut <= 0 || _mouseAndKeyboardStat == 0)
		return;

	if (_mouseAndKeyboardStat < MBS_MAX_KEY) {
		/* Check keypresses */
		vs = &_verbs[1];
		for (i = 1; i < _numVerbs; i++, vs++) {
			if (vs->verbid && vs->saveid == 0 && vs->curmode == 1) {
				if (_mouseAndKeyboardStat == vs->key) {
					// Trigger verb as if the user clicked it
					runInputScript(kVerbClickArea, vs->verbid, 1);
					return;
				}
			}
		}

		// Simulate inventory picking and scrolling keys
		int object = -1;

		switch (_mouseAndKeyboardStat) {
		case 'u': // arrow up
			if (_inventoryOffset >= 2) {
				_inventoryOffset -= 2;
				redrawV2Inventory();
			}
			return;
		case 'j': // arrow down
			if (_inventoryOffset + 4 < getInventoryCount(_scummVars[VAR_EGO])) {
				_inventoryOffset += 2;
				redrawV2Inventory();
			}
			return;
		case 'i': // object
			object = 0;
			break;
		case 'o':
			object = 1;
			break;
		case 'k':
			object = 2;
			break;
		case 'l':
			object = 3;
			break;
		default:
			break;
		}

		if (object != -1) {
			object = findInventory(_scummVars[VAR_EGO], object + 1 + _inventoryOffset);
			if (object > 0)
				runInputScript(kInventoryClickArea, object, 0);
			return;
		}

		// Generic keyboard input
		runInputScript(kKeyClickArea, _mouseAndKeyboardStat, 1);
	} else if (_mouseAndKeyboardStat & MBS_MOUSE_MASK) {
		VirtScreen *zone = findVirtScreen(_mouse.y);
		const byte code = _mouseAndKeyboardStat & MBS_LEFT_CLICK ? 1 : 2;
		const int inventoryArea = (_game.platform == Common::kPlatformNES) ? 48: 32;

		// Fixes bug #2773: "MANIACNES: Crash on click in speechtext-area"
		if (!zone)
			return;

		if (zone->number == kVerbVirtScreen && _mouse.y <= zone->topline + 8) {
			// Click into V2 sentence line
			runInputScript(kSentenceClickArea, 0, 0);
		} else if (zone->number == kVerbVirtScreen && _mouse.y >= zone->topline + inventoryArea) {
			// Click into V2 inventory
			int object = checkV2Inventory(_mouse.x, _mouse.y);
			if (object > 0)
				runInputScript(kInventoryClickArea, object, 0);
		} else {
			over = findVerbAtPos(_mouse.x, _mouse.y);
			if (over != 0) {
				// Verb was clicked
				runInputScript(kVerbClickArea, _verbs[over].verbid, code);
			} else {
				// Scene was clicked
				runInputScript((zone->number == kMainVirtScreen) ? kSceneClickArea : kVerbClickArea, 0, code);
			}
		}
	}
}

int ScummEngine_v0::getVerbPrepId() {
	if (_verbs[_activeVerb].prep != 0xFF) {
		return _verbs[_activeVerb].prep;
	} else {
		byte *ptr = getOBCDFromObject(_activeObject, true);
		assert(ptr);
		return (*(ptr + 11) >> 5);
	}
}

int ScummEngine_v0::activeVerbPrep() {
	if (!_activeVerb || !_activeObject)
		return 0;
	return getVerbPrepId();
}

void ScummEngine_v0::verbExec() {
	_sentenceNum = 0;
	_sentenceNestedCount = 0;

	if (_activeVerb == kVerbWhatIs)
		return;

	if (!(_activeVerb == kVerbWalkTo && _activeObject == 0)) {
		doSentence(_activeVerb, _activeObject, _activeObject2);
		if (_activeVerb != kVerbWalkTo) {
			_activeVerb = kVerbWalkTo;
			_activeObject = 0;
			_activeObject2 = 0;
		}
		_walkToObjectState = kWalkToObjectStateDone;
		return;
	}

	Actor_v0 *a = (Actor_v0 *)derefActor(VAR(VAR_EGO), "verbExec");
	int x = _virtualMouse.x / V12_X_MULTIPLIER;
	int y = _virtualMouse.y / V12_Y_MULTIPLIER;

	// 0xB31
	VAR(6) = x;
	VAR(7) = y;

	if (a->_miscflags & kActorMiscFlagFreeze)
		return;

	a->startWalkActor(VAR(6), VAR(7), -1);
}

bool ScummEngine_v0::checkSentenceComplete() {
	if (_activeVerb && _activeVerb != kVerbWalkTo && _activeVerb != kVerbWhatIs) {
		if (_activeObject && (!activeVerbPrep() || _activeObject2))
			return true;
	}
	return false;
}

void ScummEngine_v0::checkExecVerbs() {
	Actor_v0 *a = (Actor_v0 *)derefActor(VAR(VAR_EGO), "checkExecVerbs");
	VirtScreen *zone = findVirtScreen(_mouse.y);

	bool execute = false;

	if (_mouseAndKeyboardStat & MBS_MOUSE_MASK) {
		int over = findVerbAtPos(_mouse.x, _mouse.y);
		// click region: verbs
		if (over) {
			if (_activeVerb != over) { // new verb
				// keep first object if no preposition is used yet
				if (activeVerbPrep())
					_activeObject = 0;
				_activeObject2 = 0;
				_activeVerb = over;
				_redrawSentenceLine = true;
			} else {
				// execute sentence if complete
				if (checkSentenceComplete())
					execute = true;
			}
		}
	}

	if (a->_miscflags & kActorMiscFlagHide) {
		if (_activeVerb != kVerbNewKid) {
			_activeVerb = kVerbNone;
		}
	}

	if (_currentMode != kModeCutscene) {
		if (_currentMode == kModeKeypad) {
			_activeVerb = kVerbPush;
		}

		if (!zone || (_mouseAndKeyboardStat > 0 && _mouseAndKeyboardStat < MBS_MAX_KEY)) {
			// keys already checked by input handler
		} else if ((_mouseAndKeyboardStat & MBS_MOUSE_MASK) || _activeVerb == kVerbWhatIs) {
			// click region: sentence line
			if (zone->number == kVerbVirtScreen && _mouse.y <= zone->topline + 8) {
				if (_activeVerb == kVerbNewKid) {
					if (_currentMode == kModeNormal) {
						int kid;
						int lineX = _mouse.x >> V12_X_SHIFT;
						if (lineX < 11)
							kid = 0;
						else if (lineX < 25)
							kid = 1;
						else
							kid = 2;
						_activeVerb = kVerbWalkTo;
						_redrawSentenceLine = true;
						drawSentenceLine();
						switchActor(kid);
					}
					_activeVerb = kVerbWalkTo;
					_redrawSentenceLine = true;
					return;
				} else {
					// execute sentence if complete
					if (checkSentenceComplete())
						execute = true;
				}
			// click region: inventory or main screen
			} else if ((zone->number == kVerbVirtScreen && _mouse.y > zone->topline + 32) ||
			           (zone->number == kMainVirtScreen))
			{
				int obj = 0;

				// click region: inventory
				if (zone->number == kVerbVirtScreen && _mouse.y > zone->topline + 32) {
					// click into inventory
					int invOff = _inventoryOffset;
					obj = checkV2Inventory(_mouse.x, _mouse.y);
					if (invOff != _inventoryOffset) {
						// inventory position changed (arrows pressed, do nothing)
						return;
					}
					// the second object of a give-to command has to be an actor
					if (_activeVerb == kVerbGive && _activeObject)
						obj = 0;
				// click region: main screen
				} else if (zone->number == kMainVirtScreen) {
					// click into main screen
					if (_activeVerb == kVerbGive && _activeObject) {
						int actor = getActorFromPos(_virtualMouse.x, _virtualMouse.y);
						if (actor != 0)
							obj = OBJECT_V0(actor, kObjectV0TypeActor);
					} else {
						obj = findObject(_virtualMouse.x, _virtualMouse.y);
					}
				}

				if (!obj) {
					if (_activeVerb == kVerbWalkTo) {
						_activeObject = 0;
						_activeObject2 = 0;
					}
				} else {
					if (activeVerbPrep() == kVerbPrepNone) {
						if (obj == _activeObject)
							execute = true;
						else
							_activeObject = obj;
						// immediately execute action in keypad/selection mode
						if (_currentMode == kModeKeypad)
							execute = true;
					} else {
						if (obj == _activeObject2)
							execute = true;
						if (obj != _activeObject) {
							_activeObject2 = obj;
							if (_currentMode == kModeKeypad)
								execute = true;
						}
					}
				}

				_redrawSentenceLine = true;
				if (_activeVerb == kVerbWalkTo && zone->number == kMainVirtScreen) {
					_walkToObjectState = kWalkToObjectStateDone;
					execute = true;
				}
			}
		}
	}

	if (_drawDemo && _game.features & GF_DEMO) {
		verbDemoMode();
	}

	if (_redrawSentenceLine)
		drawSentenceLine();

	if (!execute || !_activeVerb)
		return;

	if (_activeVerb == kVerbWalkTo)
		verbExec();
	else if (_activeObject) {
		// execute if we have a 1st object and either have or do not need a 2nd
		if (activeVerbPrep() == kVerbPrepNone || _activeObject2)
			verbExec();
	}
}

void ScummEngine::verbMouseOver(int verb) {
	// Don't do anything unless verbs are active
	if (_game.version <= 2 && !(_userState & USERSTATE_IFACE_VERBS))
		return;

	if (_game.id == GID_FT)
		return;

	if (_verbMouseOver != verb) {
		if (_verbs[_verbMouseOver].type != kImageVerbType) {
			drawVerb(_verbMouseOver, 0);
			_verbMouseOver = verb;
		}

		if (_verbs[verb].type != kImageVerbType && _verbs[verb].hicolor) {
			drawVerb(verb, 1);
			_verbMouseOver = verb;
		}
	}
}

int ScummEngine::findVerbAtPos(int x, int y) const {
	if (!_numVerbs)
		return 0;

	VerbSlot *vs;
	int i = _numVerbs - 1;

	vs = &_verbs[i];
	do {
		if (vs->curmode != 1 || !vs->verbid || vs->saveid || y < vs->curRect.top || y >= vs->curRect.bottom)
			continue;
		if (vs->center) {
			if (x < -(vs->curRect.right - 2 * vs->curRect.left) || x >= vs->curRect.right)
				continue;
		} else {
			if (x < vs->curRect.left || x >= vs->curRect.right)
				continue;
		}

		return i;
	} while (--vs, --i);

	return 0;
}

#ifdef ENABLE_SCUMM_7_8
void ScummEngine_v7::drawVerb(int verb, int mode, Common::TextToSpeechManager::Action ttsAction) {
	VerbSlot *vs;

	if (!verb)
		return;

	vs = &_verbs[verb];

	if (!vs->saveid && vs->curmode && vs->verbid) {
		if (vs->type == kImageVerbType) {
			drawVerbBitmap(verb, vs->curRect.left, vs->curRect.top);
			return;
		}

		uint8 color = vs->color;
		if (vs->curmode == 2)
			color = vs->dimcolor;
		else if (mode && vs->hicolor)
			color = vs->hicolor;

		TextStyleFlags flags = kStyleAlignLeft;
		int xpos = vs->origLeft;
		int ypos = vs->curRect.top;

		if (vs->center) {
			flags = kStyleAlignCenter;
		} else if (_language == Common::HE_ISR) {
			flags = kStyleAlignRight;
			xpos = _screenWidth - 1 - vs->origLeft;
		}

		const byte *msg = getResourceAddress(rtVerb, verb);
		if (!msg)
			return;

		// Convert the message, and skip a few remaining 0xFF codes (they
		// occur in FT; subtype 10, which is used for the speech associated
		// with the string).
		byte buf[384];
		memset(buf, 0, sizeof(buf));
		convertMessageToString(msg, buf, sizeof(buf));
		msg = buf;
		while (*msg == 0xFF)
			msg += 4;

		// Set the specified charset id
		int oldID = _charset->getCurID();
		_charset->setCurID(vs->charset_nr);

		// Compute the text rect
		vs->curRect = _textV7->calcStringDimensions((const char*)msg, xpos, vs->curRect.top, flags);

		const int maxWidth = _screenWidth - vs->curRect.left;
		int finalWidth = maxWidth;

		if (_game.version == 8 && _textV7->getStringWidth((const char*)buf) > maxWidth) {
			byte tmpBuf[384];
			int len = resStrLen(msg);
			memcpy(tmpBuf, msg, len);
			len--;

			while (len >= 0) {
				if (tmpBuf[len] == ' ') {
					tmpBuf[len] = 0;
					if ((finalWidth = _textV7->getStringWidth((const char*)tmpBuf)) <= maxWidth) {
						break;
					}
				}
				--len;
			}

			enqueueText(tmpBuf, xpos, ypos, color, vs->charset_nr, flags);
			enqueueText(&msg[len + 1], xpos, ypos + _verbLineSpacing, color, vs->charset_nr, flags);
			vs->curRect.right = vs->curRect.left + finalWidth;
			vs->curRect.bottom += _verbLineSpacing;
		} else {
			enqueueText(msg, xpos, ypos, color, vs->charset_nr, flags, color == vs->hicolor);
		}

		vs->oldRect = vs->curRect;
		vs->curRect.top = ypos;
		_charset->setCurID(oldID);
	}
}
#endif

void ScummEngine::drawVerb(int verb, int mode, Common::TextToSpeechManager::Action ttsAction) {
	VerbSlot *vs;
	bool tmp;
	int pixelYOffset = (_game.platform == Common::kPlatformC64) ? (_game.id == GID_ZAK ? 2 : 1) : 0;
	int pixelXOffset = (_game.platform == Common::kPlatformC64) ? 1 : 0;

	if (_macGui && _game.id == GID_INDY3)
		return;

	if (!verb)
		return;

	vs = &_verbs[verb];

	if (!vs->saveid && vs->curmode && vs->verbid) {
		if (vs->type == kImageVerbType) {
			drawVerbBitmap(verb, vs->curRect.left, vs->curRect.top);
			return;
		}

		restoreVerbBG(verb);

		const bool isRtl = _language == Common::HE_ISR && !vs->center;
		_string[4].charset = vs->charset_nr;
		_string[4].xpos = isRtl ? vs->origLeft : vs->curRect.left + pixelXOffset;
		_string[4].ypos = vs->curRect.top + pixelYOffset;
		_string[4].right = _screenWidth - 1 + pixelXOffset;
		_string[4].center = vs->center;

		if (vs->curmode == 2)
			_string[4].color = vs->dimcolor;
		else if (mode && vs->hicolor)
			_string[4].color = vs->hicolor;
		else
			_string[4].color = vs->color;

		// FIXME For the future: Indy3 and under inv scrolling
		/*
		   if (verb >= 31 && verb <= 36)
		   verb += _inventoryOffset;
		 */

		const byte *msg = getResourceAddress(rtVerb, verb);
		if (!msg)
			return;

#ifdef USE_TTS
		// If _voiceNextString is true at this point, it's not a typical selected verb that's filtered with _previousVerb,
		// so use the previously said text instead
		if (_voiceNextString) {
			_checkPreviousSaid = true;
		}

		if (_string[4].color == vs->hicolor && _previousVerb != verb) {
			_voiceNextString = true;
			_previousVerb = verb;
		}
#endif

		tmp = _charset->_center;
		drawString(4, msg, ttsAction);
		_charset->_center = tmp;

		if (isRtl)
			vs->curRect.left = _charset->_str.left;
		vs->curRect.right = pixelXOffset + ((_game.version <= 2) ? MIN<int>(vs->curRect.left + (getResourceSize(rtVerb, verb) - 1) * 8, _screenWidth) : _charset->_str.right);
		vs->curRect.bottom = _charset->_str.bottom + pixelYOffset;
		vs->oldRect = _charset->_str;
		_charset->_str.left = _charset->_str.right;
	} else if (_game.id != GID_FT) {
		restoreVerbBG(verb);
	}
}

void ScummEngine::restoreVerbBG(int verb) {
	if (_macGui && _game.id == GID_INDY3)
		return;

	VerbSlot *vs;

	vs = &_verbs[verb];
	uint8 col =
#ifndef DISABLE_TOWNS_DUAL_LAYER_MODE
		((_game.platform == Common::kPlatformFMTowns) && (_game.id == GID_MONKEY2 || _game.id == GID_INDY4) && (vs->bkcolor == _townsOverrideShadowColor)) ? 0 :
#endif
		vs->bkcolor;

	if (vs->oldRect.left != -1) {
		// Clip the dialog choices to a rectangle starting 35 pixels from the left
		// for Japanese Monkey Island 1 SegaCD. _scummVars[451] is set by script 187,
		// responsible for handling the dialog horizontal scrolling.
		bool isSegaCDDialogChoice = _game.platform == Common::kPlatformSegaCD &&
									_language == Common::JA_JPN &&  _scummVars[451] == 1;
		if (isSegaCDDialogChoice && vs->oldRect.left < 35)
			vs->oldRect.left = 35;

		restoreBackground(vs->oldRect, col);
		vs->oldRect.left = -1;
	}
}

void ScummEngine::drawVerbBitmap(int verb, int x, int y) {
	VerbSlot *vst = &_verbs[verb];
	VirtScreen *vs;
	bool twobufs;
	const byte *imptr = nullptr;
	int ydiff, xstrip;
	int imgw, imgh;
	int i, tmp;
	byte *obim;
	uint32 size;

	if ((vs = findVirtScreen(y)) == nullptr)
		return;

	_gdi->disableZBuffer();

	twobufs = vs->hasTwoBuffers;
	vs->hasTwoBuffers = false;

	xstrip = x / 8;
	ydiff = y - vs->topline;

	if (_game.version == 4)
		ydiff &= ~7;

	obim = getResourceAddress(rtVerb, verb);
	assert(obim);
	if (_game.features & GF_OLD_BUNDLE) {
		imgw = obim[0];
		imgh = obim[1] / 8;
		imptr = obim + 2;
	} else if (_game.features & GF_SMALL_HEADER) {
		size = READ_LE_UINT32(obim);

		if (_game.id == GID_LOOM && _game.platform == Common::kPlatformPCEngine) {
			imgw = (*(obim + size + 10));
			imgh = (*(obim + size + 15)) / 8;
		} else {
			imgw = (*(obim + size + 11));
			imgh = (*(obim + size + 17)) / 8;
		}
		imptr = getObjectImage(obim, 1);
	} else {
		const ImageHeader *imhd = (const ImageHeader *)findResourceData(MKTAG('I','M','H','D'), obim);
		if (_game.version >= 7) {
			imgw = READ_LE_UINT16(&imhd->v7.width) / 8;
			imgh = READ_LE_UINT16(&imhd->v7.height) / 8;
		} else {
			imgw = READ_LE_UINT16(&imhd->old.width) / 8;
			imgh = READ_LE_UINT16(&imhd->old.height) / 8;
		}
		imptr = getObjectImage(obim, 1);
	}
	assert(imptr);

	if (_game.id == GID_LOOM && _game.platform == Common::kPlatformPCEngine) {
		_gdi->_distaff = (vst->verbid != 54);
	}

	for (i = 0; i < imgw; i++) {
		tmp = xstrip + i;
		_gdi->drawBitmap(imptr, vs, tmp, ydiff, imgw * 8, imgh * 8, i, 1, Gdi::dbAllowMaskOr | Gdi::dbObjectMode);
	}

	if (_game.id == GID_LOOM && _game.platform == Common::kPlatformPCEngine) {
		_gdi->_distaff = false;
	}

	vst->curRect.right = vst->curRect.left + imgw * 8;
	vst->curRect.bottom = vst->curRect.top + imgh * 8;
	vst->oldRect = vst->curRect;

	_gdi->enableZBuffer();

	vs->hasTwoBuffers = twobufs;
}

int ScummEngine::getVerbSlot(int id, int mode) const {
	int i;
	for (i = 1; i < _numVerbs; i++) {
		if (_verbs[i].verbid == id && _verbs[i].saveid == mode) {
			return i;
		}
	}
	return 0;
}

void ScummEngine::killVerb(int slot) {
	VerbSlot *vs;

	if (slot == 0)
		return;

	vs = &_verbs[slot];
	vs->verbid = 0;
	vs->curmode = 0;

	_res->nukeResource(rtVerb, slot);

	if (_game.version <= 6 && vs->saveid == 0) {
		drawVerb(slot, 0);
		verbMouseOver(0);
	}
	vs->saveid = 0;
}

void ScummEngine::setVerbObject(uint room, uint object, uint verb) {
	const byte *obimptr;
	const byte *obcdptr;
	uint32 size, size2;
	FindObjectInRoom foir;
	int i;

	if (_game.heversion >= 70) { // Windows titles. Here we always ignore room
		room = getObjectRoom(object);
	}

	if (whereIsObject(object) == WIO_FLOBJECT)
		error("Can't grab verb image from flobject");

	// HACK: When the straw changes to gold, or the other way around, the
	// object image changes, but the text is not undrawn. This causes the
	// two object names to overlap each other. The text can be undrawn by
	// script 8, but the logic for it is more convoluted in the Mac version
	// than in the EGA DOS version, and I can't figure out how to bend it
	// to my will. So hard-code the clearing here.
	if (_game.id == GID_LOOM && verb == 53 && _game.platform == Common::kPlatformMacintosh)
		drawBox(232, 152, 312, 192, 0);

	if (_game.features & GF_OLD_BUNDLE) {
		for (i = (_numLocalObjects-1); i > 0; i--) {
			if (_objs[i].obj_nr == object) {
				findObjectInRoom(&foir, foImageHeader, object, room);
				size = READ_LE_UINT16(foir.obim);
				byte *ptr = _res->createResource(rtVerb, verb, size + 2);
				obcdptr = getResourceAddress(rtRoom, room) + getOBCDOffs(object);
				ptr[0] = *(obcdptr + 9);	// Width
				ptr[1] = *(obcdptr + 15);	// Height
				memcpy(ptr + 2, foir.obim, size);
				return;
			}
		}
	} else if (_game.features & GF_SMALL_HEADER) {
		for (i = (_numLocalObjects-1); i > 0; i--) {
			if (_objs[i].obj_nr == object) {
				// FIXME: the only thing we need from the OBCD is the image size!
				// So we could use almost the same code (except for offsets)
				// as in the GF_OLD_BUNDLE code. But of course that would break save games
				// unless we insert special conversion code... <sigh>
				findObjectInRoom(&foir, foImageHeader, object, room);
				size = READ_LE_UINT32(foir.obim);
				obcdptr = getResourceAddress(rtRoom, room) + getOBCDOffs(object);
				size2 = READ_LE_UINT32(obcdptr);
				_res->createResource(rtVerb, verb, size + size2);
				obimptr = getResourceAddress(rtRoom, room) - foir.roomptr + foir.obim;
				obcdptr = getResourceAddress(rtRoom, room) + getOBCDOffs(object);
				memcpy(getResourceAddress(rtVerb, verb), obimptr, size);
				memcpy(getResourceAddress(rtVerb, verb) + size, obcdptr, size2);
				return;
			}
		}
	} else {
		findObjectInRoom(&foir, foImageHeader, object, room);
		size = READ_BE_UINT32(foir.obim + 4);
		_res->createResource(rtVerb, verb, size);
		obimptr = getResourceAddress(rtRoom, room) - foir.roomptr + foir.obim;
		memcpy(getResourceAddress(rtVerb, verb), obimptr, size);
	}
}

} // End of namespace Scumm
