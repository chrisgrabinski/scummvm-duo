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

// ScummVM Duo: the interface on the lower screen. Where the verbs, the
// sentence line and the inventory are, for the backend to lay them out
// (OSystem::setSplitScreenElements), the games with a slot inventory drawn
// item by item, and taps on the lower screen; which game does what is in
// games.cpp. Called from hooks in verbs.cpp,
// gfx.cpp, input.cpp and script.cpp; see docs/duo/DESIGN.md.

#include "common/algorithm.h"
#include "common/config-manager.h"
#include "scumm/actor.h"
#include "scumm/charset.h"
#include "scumm/dualscreen/games.h"
#include "scumm/he/intern_he.h"
#include "scumm/object.h"
#include "scumm/resource.h"
#include "scumm/scumm_v0.h"
#include "scumm/scumm_v7.h"
#include "scumm/verbs.h"

namespace Scumm {

// As in verbs.cpp
enum {
	kInventoryUpArrow = 4,
	kInventoryDownArrow = 5
};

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
		e.group = OSystem::kSplitInventoryItem;
		e.src = Common::Rect(_mouseOverBoxesV2[i].rect.left, _mouseOverBoxesV2[i].rect.top + top,
		                     _mouseOverBoxesV2[i].rect.left + chars * 8, _mouseOverBoxesV2[i].rect.bottom + top);
		elements.push_back(e);
	}

	e.group = OSystem::kSplitInventoryArrow;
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

	if (!dualScreenGame(_game).snapshotPanel)
		return;

	if (!useLowerScreen()) {
		if (_screenSnapshotMode != OSystem::kSnapshotOff) {
			_screenSnapshotMode = OSystem::kSnapshotOff;
			g_system->setScreenSnapshotMode(OSystem::kSnapshotOff);
			_lowerPanelSignature.clear();
		}
		// The lower screen went away in this room: the game needs its inventory button again
		if (_lowerButtonTaken && _userPut > 0) {
			Actor *taken = _actors[1];
			if (_lowerPanelRoom == _currentRoom && taken && !taken->isInCurrentRoom())
				taken->putActor(_lowerButtonPos.x, _lowerButtonPos.y, _currentRoom);
			_lowerButtonTaken = false;
		}
		return;
	}

	const int kBoxObject = 995;
	bool open = false;
	for (int i = 1; i < _numLocalObjects && !open; i++)
		open = _objs[i].obj_nr == kBoxObject && _objs[i].state != 0;

	// The box was opened on the only screen before there was a lower one: there is no picture of the
	// scene to keep above it, and taps on the upper screen would be ignored. It stays there until closed
	if (open && _screenSnapshotMode == OSystem::kSnapshotOff)
		return;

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
		if (button && button->isInCurrentRoom()) {
			_lowerButtonPos = button->getRealPos();
			_lowerButtonTaken = true;
			button->putActor(0, 0, 0);
		}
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

static const int kSplitItemPitch = 48;

const SplitInventory *ScummEngine::splitInventory() const {
	if (_game.version < 5 || (_game.features & GF_SMALL_HEADER))
		return nullptr;
	// Only where the scripts are the ones described: the inventory script is set
	const SplitInventory *inv = dualScreenGame(_game).inventory;
	return (inv && _scummVars[inv->scriptVar]) ? inv : nullptr;
}

bool ScummEngine::splitIconExists(int room, int obj) {
	if (obj <= 0)
		return false;
	const byte *roomptr = getResourceAddress(rtRoom, room);
	if (!roomptr)
		return false;
	ResourceIterator obims(roomptr, (_game.features & GF_SMALL_HEADER) != 0);
	while (const byte *obim = obims.findNext(MKTAG('O','B','I','M'))) {
		if (getObjectIdFromOBIM(obim) == obj)
			return true;
	}
	return false;
}

// Whether one of the object's scripts runs (or waits, as in a cutscene). Its icon script
// (verb 91) must not run then: ending, it stops every script of the object, and a stopped
// cutscene is a fatal error ("Object 1056 stopped with active cutscene/override" when Fate of
// Atlantis gives Indy the spiral design in the middle of a cutscene)
bool ScummEngine::splitObjectBusy(int obj) const {
	for (int i = 0; i < NUM_SCRIPT_SLOT; i++) {
		const ScriptSlot &ss = vm.slot[i];
		if (ss.number == obj && ss.status != ssDead &&
		    (ss.where == WIO_ROOM || ss.where == WIO_INVENTORY || ss.where == WIO_FLOBJECT))
			return true;
	}
	return false;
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
		// Fate of Atlantis keeps one out of its slots
		if (inv->keptOut && obj == inv->keptOut && getClass(obj, inv->keptOutClass))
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

	// The image verbs beside the items the game shows now (the kids' faces)
	Common::Array<int> sideVerbs;
	for (int k = 0; k < inv->numSideVerbs; k++) {
		const int slot = getVerbSlot(inv->sideVerb + k, 0);
		if (slot && _verbs[slot].curmode == 1 && _verbs[slot].type == kImageVerbType)
			sideVerbs.push_back(inv->sideVerb + k);
	}

	// The game shows its arrows only when it has more items than slots
	if ((int)items.size() > inv->numSlots)
		captureSplitArrows(*inv);
	if (!_splitArrowsFromGame)
		makeSplitArrows();



	// Drawn again when the items, the icons the game shows or the palette change
	uint32 palette = 0;
	for (int i = 0; i < 768; i++)
		palette = palette * 31 + _currentPalette[i];
	Common::String sig = Common::String::format("%d|%d|%u|%u|%u|%d|", ego, _currentRoom, palette, _splitEmptySlot.size(), _splitArrows[1].size(), _splitArrowsFromGame * 4 + _splitArrowLit[0] * 2 + _splitArrowLit[1]);
	for (int i = 0; i < inv->numSlots; i++) {
		const int slot = getVerbSlot(inv->firstVerb + i, 0);
		sig += Common::String::format("%d,", slot ? _verbs[slot].imgindex : -1);
	}
	for (uint i = 0; i < items.size(); i++)
		sig += Common::String::format(splitObjectBusy(items[i]) ? "%d*," : "%d,", items[i]);
	for (uint i = 0; i < sideVerbs.size(); i++)
		sig += Common::String::format("v%d,", sideVerbs[i]);
	if (sig != _splitItemsSignature) {
		_splitItemsSignature = sig;
		_splitItems = items;
		_splitSideVerbs = sideVerbs;
		renderSplitScreenItems(*inv);
	}

	OSystem::SplitScreenElement e;
	e.group = OSystem::kSplitEmptySlotImage; // The empty slot
	e.src = Common::Rect(0, 0, inv->w, inv->h);
	elements.push_back(e);
	e.group = OSystem::kSplitItemImage; // The items
	for (uint i = 0; i < _splitItems.size(); i++) {
		const int x = (i + 1) * kSplitItemPitch;
		e.src = Common::Rect(x + inv->left, inv->top, x + inv->right, inv->bottom);
		elements.push_back(e);
	}
	if (!_splitArrows[0].empty() && !_splitArrows[1].empty()) {
		// The arrows, after the items and the side verbs: the backend scrolls its grid with them
		for (int a = 0; a < 2; a++) {
			const int x = (_splitItems.size() + _splitSideVerbs.size() + 1 + a) * kSplitItemPitch;
			e.group = OSystem::kSplitScrollUpImage + a;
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
		// Shown (mode 1) or shown dimmed (mode 2): an arrow that cannot scroll any further
		if (!v.verbid || v.curmode == 0 || v.saveid || v.curRect.isEmpty())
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
		// A dimmed arrow is taken only until the game shows it lit
		const bool lit = _verbs[found[a]].curmode == 1;
		if (!lit && _splitArrowLit[a])
			continue;
		_splitArrowLit[a] = lit;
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
		const int obj = _splitItems[i];
		int icon = inv.defaultIcon;
		if (splitObjectBusy(obj)) {
			// Its last icon for now; drawn again when its scripts are done (see the signature)
			if (_splitIcons.contains(obj))
				icon = _splitIcons[obj];
		} else if (getVerbEntrypoint(obj, 91)) {
			int args[NUM_SCRIPT_LOCAL] = {0};
			runObjectScript(obj, 91, false, true, args);
			icon = _scummVars[inv.iconVar];
			_splitIcons[obj] = icon;
		}
		// An icon the room lacks would stop the game (findObjectInRoom errors out), as Fate
		// of Atlantis did while its table named the wrong room
		if (icon && !splitIconExists(inv.iconRoom, icon))
			icon = splitIconExists(inv.iconRoom, inv.defaultIcon) ? inv.defaultIcon : 0;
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
	const int sides = _splitSideVerbs.size();
	image.create((icons.size() + sides + (arrows ? 2 : 0)) * kSplitItemPitch, imageH, format);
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

	// The side verbs' own images, in their own size (drawing sets their rectangles: kept as they
	// were). Cut to the item cell in the image above, sent whole with setLowerInterfaceSideItems().
	Common::Array<Common::Array<byte> > sidePixels(sides);
	int sideW = 0, sideH = 0;
	for (int k = 0; k < sides; k++) {
		const int slot = getVerbSlot(_splitSideVerbs[k], 0);
		if (!slot)
			continue;
		memset(buffer.data(), 0, buffer.size());
		const VerbSlot savedSide = _verbs[slot];
		drawVerbBitmap(slot, 0, vs.topline);
		const int w = MIN<int>(_verbs[slot].curRect.width(), vs.w), h = MIN<int>(_verbs[slot].curRect.height(), vs.h);
		_verbs[slot] = savedSide;
		const byte *pixels = &buffer[vs.xstart];
		sideW = MAX(sideW, w);
		sideH = MAX(sideH, h);
		sidePixels[k].resize(vs.w * vs.h);
		for (int y = 0; y < vs.h; y++)
			memcpy(&sidePixels[k][y * vs.w], pixels + y * vs.pitch, vs.w);
		const int x0 = (icons.size() + k) * kSplitItemPitch;
		for (int y = 0; y < inv.h && y < vs.h; y++) {
			const byte *src = pixels + y * vs.pitch;
			for (int x = 0; x < inv.w; x++)
				image.setPixel(x0 + x, y, format.ARGBToColor(255, _currentPalette[src[x] * 3], _currentPalette[src[x] * 3 + 1], _currentPalette[src[x] * 3 + 2]));
		}
	}

	for (int a = 0; arrows && a < 2; a++) {
		const int x0 = (icons.size() + sides + a) * kSplitItemPitch;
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
	if (dualScreenGame(_game).customInterface)
		g_system->setLowerInterfaceItems(&image, kSplitItemPitch, Common::Rect(inv.left, inv.top, inv.right, inv.bottom));
	image.free();

	if (dualScreenGame(_game).customInterface && sides && sideW > 0 && sideH > 0) {
		Graphics::Surface sideImage;
		sideImage.create(sides * sideW, sideH, format);
		for (int k = 0; k < sides; k++) {
			for (int y = 0; y < sideH; y++) {
				for (int x = 0; x < sideW; x++) {
					const byte c = sidePixels[k].empty() ? 0 : sidePixels[k][y * vs.w + x];
					sideImage.setPixel(k * sideW + x, y, format.ARGBToColor(255, _currentPalette[c * 3], _currentPalette[c * 3 + 1], _currentPalette[c * 3 + 2]));
				}
			}
		}
		g_system->setLowerInterfaceSideItems(&sideImage, sideW, Common::Rect(sideW, sideH));
		sideImage.free();
	}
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
	if (what >= OSystem::kLowerInterfaceTapVerb) {
		handleLowerInterfaceTap(what, p.x);
		return;
	}
	// What happened: 0 left press, 1 right press, 2 left release, 3 right release
	if (what == 0 || what == 1)
		tapSplitScreenItem(p.x / kSplitItemPitch - 1, what == 1);
}

void ScummEngine_v6::handleLowerScreenTouch(Common::Point p, int what) {
	const LowerTouch touch = dualScreenGame(_game).touch;
	if (touch == kLowerTouchItems || what >= OSystem::kLowerInterfaceTapVerb) {
		ScummEngine::handleLowerScreenTouch(p, what);
		return;
	}

	if (touch == kLowerTouchPanelScript && what != 0)
		return;

	if (what == 4) {
		// The pointer moved over the lower screen: the chest reacts to hovering, with a different cursor
		const bool hovering = _scummVars[312] == 3 && _chestTapFrames > 0;
		if (touch == kLowerTouchChest && _chestOnLower && !_lowerDown && (_scummVars[312] == 1 || hovering)) {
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

	if (touch == kLowerTouchChest) {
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
	if (useLowerScreen() != _lowerScreenUsed)
		updateSplitScreen();
	if (!g_system->getFeatureState(OSystem::kFeatureSplitScreen))
		return;
	const DualScreenGame &game = dualScreenGame(_game);
	if (game.style == kSplitStyleNone)
		return;
	const bool classic = game.style == kSplitStyleClassic;
	// Indiana Jones and the Last Crusade, Monkey Island (floppy): verbs and items are all texts
	const bool textStyle = game.style == kSplitStyleText;
	// Monkey Island (VGA), Monkey Island 2 and Day of the Tentacle have the verbs at the left and the inventory at their right
	const bool monkey = game.style == kSplitStylePanel;

	const VirtScreen &vs = _virtscr[kVerbVirtScreen];
	Common::Array<OSystem::SplitScreenElement> elements;
	OSystem::SplitScreenElement e;
	Common::Rect verbTexts;
	// Fate of Atlantis: all the items in place of the inventory box
	const bool boxItems = game.itemsInBox && addSplitScreenItems(elements);
	bool itemsShown = boxItems;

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

	if (classic || textStyle) {
		e.group = OSystem::kSplitSentence;
		e.src = Common::Rect(0, vs.topline, _screenWidth, vs.topline + 8);
		elements.push_back(e);
	}

	// kSplitStyleText: the app draws verbs and items (OSystem::LowerInterface), only the sentence
	// is reported
	if (!textStyle && (!classic || (_userState & USERSTATE_IFACE_VERBS))) {
		for (int i = 1; i < _numVerbs; i++) {
			const VerbSlot &v = _verbs[i];
			if (!v.verbid || v.saveid || !v.curmode)
				continue;
			if (v.curRect.right <= v.curRect.left || v.curRect.bottom <= v.curRect.top || v.curRect.top < vs.topline)
				continue;

			e.src = v.curRect;
			if (classic || textStyle) {
				e.group = OSystem::kSplitVerb;
			} else if (!dialog && v.type != kImageVerbType && v.curRect.top < vs.topline + 8) {
				_splitSentenceRect = v.curRect;
				continue;
			} else if (monkey && dialog) {
				if (v.type == kImageVerbType)
					continue;
				e.group = OSystem::kSplitVerb; // Lines of text, each in its own row
			} else if (monkey) {
				// Verbs are in the left 144 columns and the inventory, which is shown whole, at their right
				if (v.type == kImageVerbType || v.curRect.left >= 144)
					continue;
				// Centered verbs are not always inside curRect: use the rectangle they were drawn in
				e.group = OSystem::kSplitVerbText;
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
					e.group = OSystem::kSplitInventoryBox;
				} else
					e.group = (v.type == kImageVerbType) ? OSystem::kSplitVerbBox : OSystem::kSplitVerbText;
			}
			elements.push_back(e);
		}
	}

	if (monkey && !dialog && !verbTexts.isEmpty()) {
		const int top = MAX<int>(vs.topline + 8, verbTexts.top - 2);
		const int bottom = MIN<int>(_screenHeight, verbTexts.bottom + 2);
		// The verbs of Day of the Tentacle are at the left edge of their plates: start the box
		// at them, so that its columns are split between the texts
		e.group = OSystem::kSplitVerbBox;
		e.src = Common::Rect(game.verbBoxFromTexts ? verbTexts.left : 0, top, 144, bottom);
		elements.push_back(e);
		// All the items, not only the ones the game shows, drawn into the lower screen image;
		// else the inventory box
		const bool items = addSplitScreenItems(elements);
		itemsShown = items;
		if (!items) {
			e.group = OSystem::kSplitInventoryBox;
			e.src = Common::Rect(144, top, _screenWidth, bottom);
			elements.push_back(e);
		}

		if (game.slotGrid && !items) {
			// The inventory is a grid of slots, 40 by 24 pixels, at the right of two scroll arrow cells
			// (always reported, as the arrows come and go); the box is stretched to the full width
			e.group = OSystem::kSplitInventorySlot;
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

	if (!classic && !textStyle && !dialog) {
		if (_splitSentenceRect.isEmpty())
			_splitSentenceRect = Common::Rect(0, vs.topline, _screenWidth, vs.topline + 8);
		e.group = OSystem::kSplitSentence;
		e.src = _splitSentenceRect;
		elements.push_back(e);
	}

	if (classic)
		addSplitScreenInventory(elements);

	if (game.customInterface)
		updateLowerInterface(itemsShown);


	if (_splitScreenElementsSent && elements == _splitScreenElements)
		return;
	_splitScreenElements = elements;
	_splitScreenElementsSent = true;
	g_system->setSplitScreenElements(elements);
}

bool ScummEngine::useLowerScreen() const {
	return g_system->hasFeature(OSystem::kFeatureSplitScreen) &&
	       (!ConfMan.hasKey("dual_screen") || ConfMan.getBool("dual_screen"));
}

void ScummEngine::updateSplitScreen() {
	const VirtScreen &verbs = _virtscr[kVerbVirtScreen];
	const bool lower = useLowerScreen();
	if (lower != _lowerScreenUsed) {
		// Send everything again to a lower screen that is new
		_lowerScreenUsed = lower;
		_splitScreenElementsSent = false;
		_splitItemsSignature.clear();
	}
	const bool split = lower && !_macScreen && verbs.h > 0 && canSplitScreen(_game, _language, _useCJKMode);

	if (split)
		ConfMan.setInt("split_screen_row", verbs.topline, Common::ConfigManager::kTransientDomain);
	g_system->setFeatureState(OSystem::kFeatureSplitScreen, split);
	if (!split) {
		_splitScreenElementsSent = false;
		clearLowerInterface();
	}
}

// An inventory item's place (1 and up) by its name as the game's slots show it; 0: none
int ScummEngine::textItemIndex(const Common::String &bytes) {
	const int count = getInventoryCount(VAR(VAR_EGO));
	for (int k = 1; k <= count && k <= 200; k++) {
		const int obj = findInventory(VAR(VAR_EGO), k);
		const byte *name = obj ? getObjOrActorName(obj) : nullptr;
		if (name && !bytes.empty() && lowerInterfaceName(name) == bytes)
			return k;
	}
	return 0;
}

// A tapped item (see _textTapObj): click its slot once the game shows it, else scroll the slots
// toward it with the game's arrows, one click at a time, after the last one has changed them
void ScummEngine::processTextTap() {
	if (!_textTapObj)
		return;
	const TextInterface *ui = dualScreenGame(_game).text;
	if (!ui || _userPut <= 0 || ++_textTapFrames > 600 || _textTapTries > 40) {
		_textTapObj = 0;
		return;
	}
	const byte *objName = getObjOrActorName(_textTapObj);
	const Common::String name = objName ? lowerInterfaceName(objName) : Common::String();
	Common::String shown;
	int first = 0, last = 0;
	for (int id = ui->firstItem; id <= ui->lastItem; id++) {
		const int slot = getVerbSlot(id, 0);
		if (!slot || _verbs[slot].curmode != 1)
			continue;
		const Common::String bytes = lowerInterfaceBytes(slot);
		if (!bytes.empty() && bytes == name) {
			runInputScript(kVerbClickArea, id, _textTapRight ? 2 : 1);
			_textTapObj = 0;
			return;
		}
		const int k = textItemIndex(bytes);
		if (k > 0) {
			first = first ? MIN(first, k) : k;
			last = MAX(last, k);
		}
		shown += bytes + "|";
	}
	// Wait for the last scroll to show (up to half a second)
	if (_textTapTries > 0 && shown == _textTapShown && _textTapFrames - _textTapScrolled < 30)
		return;
	int target = 0;
	const int count = getInventoryCount(VAR(VAR_EGO));
	for (int k = 1; k <= count && !target; k++) {
		if (findInventory(VAR(VAR_EGO), k) == _textTapObj)
			target = k;
	}
	int arrow = (first && target < first) ? ui->upArrow : ui->downArrow;
	int slot = getVerbSlot(arrow, 0);
	if (!slot || _verbs[slot].curmode != 1) {
		arrow = arrow == ui->upArrow ? ui->downArrow : ui->upArrow;
		slot = getVerbSlot(arrow, 0);
	}
	if (!target || !slot || _verbs[slot].curmode != 1) {
		_textTapObj = 0;
		return;
	}
	runInputScript(kVerbClickArea, arrow, 1);
	_textTapShown = shown;
	_textTapScrolled = _textTapFrames;
	_textTapTries++;
}

// The verb the sentence starts with ("Pick up" in "Pick up whip"): the active one, or -1
template<class T>
static int activeVerb(const Common::Array<T> &verbs, const Common::U32String &sentence) {
	int active = -1;
	uint best = 0;
	for (uint i = 0; i < verbs.size(); i++) {
		const Common::U32String &name = verbs[i].verb.name;
		if (name.size() <= best || name.size() > sentence.size())
			continue;
		bool prefix = sentence.size() == name.size() || sentence[name.size()] == ' ';
		for (uint k = 0; prefix && k < name.size(); k++)
			prefix = sentence[k] == name[k];
		if (prefix) {
			best = name.size();
			active = i;
		}
	}
	return active;
}

// ScummVM Duo: the lower screen drawn by the app in a style of its own, for games with
// drawn items: the verb box of Fate of Atlantis (kSplitStyleBoxes) or the verbs at the left
// of Monkey Island and Day of the Tentacle (kSplitStylePanel), and all the items. In conversations, whose lines
// replace the verbs and hide the items, the lower screen stays as before.
void ScummEngine::updateLowerInterface(bool items) {
	if (const FightInterface *fight = activeFight()) {
		updateFightInterface(*fight);
		return;
	}
	_fightGuard = 1; // As the game starts each fight
	const VirtScreen &vs = _virtscr[kVerbVirtScreen];
	const int verbsRight = dualScreenGame(_game).style == kSplitStylePanel ? 144 : 128;
	// Items as texts (kSplitStyleText): the item slots are sent as verbs after the others, then
	// the two arrows with empty names (active: the game can scroll that way). The style knows
	// the item slots' numbers
	const TextInterface *textUi = dualScreenGame(_game).text;
	OSystem::LowerInterface next;
	next.game = textUi ? textUi->layout : _game.gameid;
	next.character = VAR(VAR_EGO);

	struct Placed {
		Common::Rect rect;
		OSystem::LowerInterfaceVerb verb;
		int slot;
		LowerText text; // Without a slot (versions 1 and 2: the inventory)
	};
	// Versions 1 and 2 (Zak McKracken, Maniac Mansion) build the sentence and the inventory in
	// the engine: the sentence from its buffer, every item as text item firstItem + its index
	const bool engineItems = textUi && _game.version <= 2;
	LowerText sentenceText;
	int sentenceSlot = 0;
	Common::Array<Placed> verbs, textItems;
	bool textAnswers = false;
	for (int i = 1; i < _numVerbs; i++) {
		const VerbSlot &v = _verbs[i];
		if (!v.verbid || v.saveid || !v.curmode || v.type == kImageVerbType)
			continue;
		if (v.curRect.top < vs.topline || v.curRect.right <= v.curRect.left)
			continue;
		if (textUi && (v.verbid == textUi->upArrow || v.verbid == textUi->downArrow ||
		               v.verbid == textUi->talkUp || v.verbid == textUi->talkDown))
			continue; // Sent after the rest
		if (textUi && v.verbid >= textUi->firstItem && v.verbid <= textUi->lastItem) {
			const Common::U32String name = lowerInterfaceText(i);
			if (name.empty())
				continue;
			Placed placed;
			placed.rect = v.curRect;
			placed.verb.id = v.verbid;
			placed.verb.name = name;
			placed.slot = i;
			textItems.push_back(placed);
			continue;
		}
		const Common::U32String text = lowerInterfaceText(i);
		// The sentence line, above the boxes (verb 100 in Monkey Island 1 and 2 and Day of the
		// Tentacle); an answer on its row (verbs 120 and up, in all four games) is a
		// conversation's first line. In versions 1 and 2 the sentence is no verb, and the first
		// verbs can start on its row (Zak McKracken, C64)
		if (!engineItems && v.curRect.top < vs.topline + 8 && v.verbid < 120) {
			next.sentence = text;
			sentenceSlot = i;
			continue;
		}
		// The verbs are at the left; the inventory at their right is drawn from the items
		if ((!textUi && v.curRect.left >= verbsRight) || text.empty())
			continue;
		// Answers (120 and up) and Indiana Jones 3's travel destinations (90 and up, Cancel 92)
		if (textUi && v.verbid >= 90 && v.verbid != 100)
			textAnswers = true;
		Placed placed;
		placed.rect = v.curRect;
		placed.verb.id = v.verbid;
		placed.verb.name = text;
		placed.slot = i;
		verbs.push_back(placed);
	}

	if (engineItems) {
		if (!(_userState & USERSTATE_IFACE_VERBS))
			verbs.clear();
		const int charset = verbs.empty() ? 0 : _verbs[verbs[0].slot].charset_nr;
		if (_userState & USERSTATE_IFACE_SENTENCE) {
			sentenceText.bytes = lowerInterfaceName((const byte *)lowerInterfaceSentence().c_str());
			sentenceText.charset = charset;
			next.sentence = Common::U32String(sentenceText.bytes, getDialogCodePage());
		}
		const int count = (_userState & USERSTATE_IFACE_INVENTORY) ? getInventoryCount(VAR(VAR_EGO)) : 0;
		for (int k = 1; k <= count && k <= textUi->lastItem - textUi->firstItem + 1; k++) {
			const int obj = findInventory(VAR(VAR_EGO), k);
			const byte *name = obj ? getObjOrActorName(obj) : nullptr;
			Placed placed;
			placed.text.bytes = name ? lowerInterfaceName(name) : Common::String();
			if (placed.text.bytes.empty())
				continue;
			placed.text.charset = charset;
			placed.text.id = textUi->firstItem + k - 1;
			placed.rect = Common::Rect(0, k, 1, k + 1); // In the inventory's order
			placed.verb.id = placed.text.id;
			placed.verb.name = Common::U32String(placed.text.bytes, getDialogCodePage());
			placed.slot = 0;
			textItems.push_back(placed);
		}
	}

	// From version 3: the whole inventory in place of the game's few slots, when every slot shown
	// is an item of it (else the slots as they are)
	bool allItems = false;
	if (textUi && !engineItems && !textItems.empty()) {
		bool known = true;
		for (uint i = 0; i < textItems.size() && known; i++)
			known = textItemIndex(lowerInterfaceBytes(textItems[i].slot)) > 0;
		if (known) {
			allItems = true;
			const int charset = _verbs[textItems[0].slot].charset_nr;
			textItems.clear();
			const int count = getInventoryCount(VAR(VAR_EGO));
			for (int k = 1; k <= count && k <= 200; k++) {
				const int obj = findInventory(VAR(VAR_EGO), k);
				const byte *name = obj ? getObjOrActorName(obj) : nullptr;
				Placed placed;
				placed.text.bytes = name ? lowerInterfaceName(name) : Common::String();
				if (placed.text.bytes.empty())
					continue;
				placed.text.charset = charset;
				placed.text.id = 1000 + k;
				placed.rect = Common::Rect(0, k, 1, k + 1);
				placed.verb.id = placed.text.id;
				placed.verb.name = Common::U32String(placed.text.bytes, getDialogCodePage());
				placed.slot = 0;
				textItems.push_back(placed);
			}
		}
	}

	Common::Array<LowerText> verbTexts; // In the order sent
	if (verbs.empty() && !next.sentence.empty() && _userPut > 0) {
		// The game hides the verbs and the items but keeps its sentence line (Monkey Island 2's
		// coffin boat: "Row to"): only that line. Not in cutscenes (no player control): black
		next.mode = OSystem::LowerInterface::kModePlay;
	} else if (verbs.empty()) {
		next.mode = OSystem::LowerInterface::kModeBlank;
	} else if (textUi && !textAnswers) {
		next.mode = OSystem::LowerInterface::kModePlay;
		// The verbs by columns, then rows: the game's columns become rows of the app's grid
		Common::sort(verbs.begin(), verbs.end(), [](const Placed &a, const Placed &b) {
			if (ABS(a.rect.left - b.rect.left) > 3)
				return a.rect.left < b.rect.left;
			return a.rect.top < b.rect.top;
		});
		// The items as the game shows them: by rows, then columns
		Common::sort(textItems.begin(), textItems.end(), [](const Placed &a, const Placed &b) {
			if (ABS(a.rect.top - b.rect.top) > 3)
				return a.rect.top < b.rect.top;
			return a.rect.left < b.rect.left;
		});
		const int active = activeVerb(verbs, next.sentence);
		for (uint i = 0; i < verbs.size(); i++) {
			verbs[i].verb.active = (int)i == active;
			next.verbs.push_back(verbs[i].verb);
			verbTexts.push_back(lowerTextOfSlot(verbs[i].slot));
		}
		for (uint i = 0; i < textItems.size(); i++) {
			next.verbs.push_back(textItems[i].verb);
			verbTexts.push_back(textItems[i].slot ? lowerTextOfSlot(textItems[i].slot) : textItems[i].text);
		}
		if (textUi->upArrow && !allItems)
			addTextArrows(next, textUi->upArrow, textUi->downArrow, true);
	} else if (items && !textUi) {
		next.mode = OSystem::LowerInterface::kModePlay;
		// The side verbs after the items, as negative numbers (verb 103: -103)
		next.itemObjects = _splitItems;
		for (uint k = 0; k < _splitSideVerbs.size(); k++)
			next.itemObjects.push_back(-_splitSideVerbs[k]);
		next.items = next.itemObjects.size();
		// By rows, then columns
		Common::sort(verbs.begin(), verbs.end(), [](const Placed &a, const Placed &b) {
			if (ABS(a.rect.top - b.rect.top) > 3)
				return a.rect.top < b.rect.top;
			return a.rect.left < b.rect.left;
		});
		int active = activeVerb(verbs, next.sentence);
		// Verbs that are one glyph each (see lowerInterfaceBytes) are not in the sentence, which
		// spells them out: by the number the game keeps
		const SplitInventory *inv = splitInventory();
		if (active < 0 && inv && inv->activeVerbVar && !next.sentence.empty()) {
			for (uint i = 0; i < verbs.size(); i++) {
				if (verbs[i].verb.id == _scummVars[inv->activeVerbVar])
					active = i;
			}
		}
		for (uint i = 0; i < verbs.size(); i++) {
			verbs[i].verb.active = (int)i == active;
			next.verbs.push_back(verbs[i].verb);
			verbTexts.push_back(lowerTextOfSlot(verbs[i].slot));
		}
	} else {
		// A conversation: the answer lines top to bottom, then the game's scroll arrows (image
		// verbs in the verb screen, not the side verbs), up first, with empty names
		next.mode = OSystem::LowerInterface::kModeTalk;
		// No sentence line in a conversation
		next.sentence.clear();
		sentenceSlot = 0;
		Common::sort(verbs.begin(), verbs.end(), [](const Placed &a, const Placed &b) {
			if (ABS(a.rect.top - b.rect.top) > 3)
				return a.rect.top < b.rect.top;
			return a.rect.left < b.rect.left;
		});
		// The game's scroll arrows: image verbs, or text verbs drawn only with arrow glyphs (no
		// letters: Monkey Island's sword fights, verb 110), up or down by where they are; sent
		// as both, up first, active when the game shows them (id 0: none)
		OSystem::LowerInterfaceVerb arrows[2];
		const int middle = vs.topline + vs.h / 2;
		const SplitInventory *inv = splitInventory();
		for (int i = 1; i < _numVerbs; i++) {
			const VerbSlot &v = _verbs[i];
			if (!v.verbid || v.saveid || v.curmode != 1 || v.curRect.top < vs.topline || v.curRect.right <= v.curRect.left)
				continue;
			if (inv && v.verbid >= inv->sideVerb && v.verbid < inv->sideVerb + inv->numSideVerbs)
				continue;
			if (textUi && (v.verbid == textUi->talkUp || v.verbid == textUi->talkDown || v.verbid == textUi->upArrow ||
			               v.verbid == textUi->downArrow || (v.verbid >= textUi->firstItem && v.verbid <= textUi->lastItem)))
				continue;
			if (v.type != kImageVerbType && (v.verbid == 100 || !getResourceAddress(rtVerb, i) || !lowerInterfaceBytes(i).empty()))
				continue;
			OSystem::LowerInterfaceVerb &a = arrows[(v.curRect.top + v.curRect.bottom) / 2 < middle ? 0 : 1];
			if (!a.id) {
				a.id = v.verbid;
				a.active = true;
			}
		}
		for (uint i = 0; i < verbs.size(); i++) {
			next.verbs.push_back(verbs[i].verb);
			verbTexts.push_back(lowerTextOfSlot(verbs[i].slot));
		}
		if (arrows[0].id || arrows[1].id) {
			next.verbs.push_back(arrows[0]);
			next.verbs.push_back(arrows[1]);
		}
		if (textUi && textUi->talkUp)
			addTextArrows(next, textUi->talkUp, textUi->talkDown, false);
	}

	if (_lowerInterfaceSent && next == _lowerInterface)
		return;
	_lowerInterface = next;
	_lowerInterfaceSent = true;
	g_system->setLowerInterface(next);
	if (next.mode == OSystem::LowerInterface::kModePlay || next.mode == OSystem::LowerInterface::kModeTalk)
		sendLowerInterfaceTexts(sentenceText.charset >= 0 ? sentenceText : lowerTextOfSlot(sentenceSlot), verbTexts);
}

// The scroll arrows of kSplitStyleText, which are text verbs: up, then down, with empty names;
// active when the game offers them. always: send both even when neither is offered
void ScummEngine::addTextArrows(OSystem::LowerInterface &next, int up, int down, bool always) {
	const int ids[2] = { up, down };
	bool any = false;
	bool on[2];
	for (int k = 0; k < 2; k++) {
		const int slot = getVerbSlot(ids[k], 0);
		on[k] = slot && _verbs[slot].curmode == 1;
		any = any || on[k];
	}
	if (!any && !always)
		return;
	for (int k = 0; k < 2; k++) {
		OSystem::LowerInterfaceVerb arrow;
		arrow.id = ids[k];
		arrow.active = on[k];
		next.verbs.push_back(arrow);
	}
}

// The fist fight going on, if the game has them (and is a version whose variables we know)
// (readVar: VAR() takes a byte, and these variables are above 255)
const FightInterface *ScummEngine::activeFight() {
	const FightInterface *fight = dualScreenGame(_game).fight;
	if (!fight || VAR(VAR_VERB_SCRIPT) != fight->verbScript || !isScriptRunning(fight->script))
		return nullptr;
	return readVar(fight->guardKeys) == fight->guardHigh && readVar(fight->guardKeys + 1) == fight->guardMiddle ? fight : nullptr;
}

// A fist fight: the moves as buttons, which send the game's keys, and the gauges it draws
void ScummEngine::updateFightInterface(const FightInterface &fight) {
	OSystem::LowerInterface next;
	next.mode = OSystem::LowerInterface::kModeFight;
	const TextInterface *textUi = dualScreenGame(_game).text;
	next.game = textUi ? textUi->layout : _game.gameid;
	next.character = VAR(VAR_EGO);

	const int stance = readVar(fight.stanceVar) - fight.stanceHigh;
	if (stance >= 0 && stance <= 2)
		_fightGuard = stance;
	else if (!fight.guardReturns)
		_fightGuard = -1;

	const int charset = lowerVerbCharset(1);
	Common::Array<LowerText> texts;
	auto add = [&](int id, const Common::String &name, bool active) {
		LowerText text;
		text.bytes = name;
		text.charset = charset;
		text.id = id;
		texts.push_back(text);
		OSystem::LowerInterfaceVerb verb;
		verb.id = id;
		verb.name = Common::U32String(name, getDialogCodePage());
		verb.active = active;
		next.verbs.push_back(verb);
	};
	static const char *const punches[] = { "High punch", "Mid punch", "Low punch" };
	static const char *const blocks[] = { "High block", "Mid block", "Low block" };
	for (int i = 0; i < 3; i++)
		add(readVar(fight.guardKeys + 3 + i), punches[i], false);
	for (int i = 0; i < 3; i++)
		add(readVar(fight.guardKeys + i), blocks[i], i == _fightGuard);
	add(readVar(fight.guardKeys + 6), "Step back", false);
	add(fight.suckerPunchKey, fight.suckerPunchKey ? "Sucker punch" : "", false);
	// Texts, not keys: ids 1 to 4
	const byte *opponent = fight.nameString ? getStringAddress(fight.nameString) : getObjOrActorName(readVar(fight.opponentVar));
	Common::String opponentName = opponent ? lowerInterfaceName(opponent) : Common::String();
	add(1, fight.name, false);
	add(2, opponentName.empty() ? Common::String(fight.opponentName) : opponentName, false);
	add(3, "Health", false);
	add(4, "Power", false);

	auto percent = [](int v, int m) {
		if (v <= 0 || m <= 0)
			return 0;
		return CLIP(v * 100 / m, 1, 100); // Not empty while there is some left
	};
	next.gauges.push_back(readVar(fight.facingVar) > 0 ? 1 : 0);
	// With stamina, a full gauge is half health, half stamina
	const bool stamina = fight.stamina != 0;
	next.gauges.push_back(percent(readVar(fight.health), stamina ? 2 * fight.fullHealth : readVar(fight.maxHealth)));
	next.gauges.push_back(percent(readVar(fight.power), readVar(fight.maxPower)));
	next.gauges.push_back(percent(readVar(fight.opponentHealth), stamina ? 2 * fight.fullHealth : readVar(fight.opponentMaxHealth)));
	next.gauges.push_back(percent(readVar(fight.opponentPower), readVar(fight.opponentMaxPower)));
	next.gauges.push_back(stamina ? percent(readVar(fight.stamina), 2 * fight.fullHealth) : 0);
	next.gauges.push_back(stamina ? percent(readVar(fight.opponentStamina), 2 * fight.fullHealth) : 0);

	if (_lowerInterfaceSent && next == _lowerInterface)
		return;
	// The gauges change all the time, the texts only from fight to fight
	bool sameTexts = _lowerInterfaceSent && _lowerInterface.mode == next.mode && _lowerInterface.verbs.size() == next.verbs.size();
	for (uint i = 0; sameTexts && i < next.verbs.size(); i++)
		sameTexts = _lowerInterface.verbs[i].id == next.verbs[i].id && _lowerInterface.verbs[i].name == next.verbs[i].name;
	_lowerInterface = next;
	_lowerInterfaceSent = true;
	g_system->setLowerInterface(next);
	if (!sameTexts)
		sendLowerInterfaceTexts(LowerText(), texts);
}

// The font of the game's verbs, shown or not
int ScummEngine::lowerVerbCharset(int otherwise) {
	for (int i = 1; i < _numVerbs; i++) {
		const VerbSlot &v = _verbs[i];
		if (v.verbid && v.verbid != 100 && !v.saveid && v.type != kImageVerbType && getResourceAddress(rtVerb, i))
			return v.charset_nr;
	}
	return otherwise;
}

// blank: black in the theme (when the game closes), else no themed interface
void ScummEngine::clearLowerInterface(bool blank) {
	if (!_lowerInterfaceSent)
		return;
	_lowerInterfaceSent = false;
	_lowerInterface = OSystem::LowerInterface();
	if (blank) {
		_lowerInterface.mode = OSystem::LowerInterface::kModeBlank;
		_lowerInterface.game = _game.gameid;
	}
	g_system->setLowerInterface(_lowerInterface);
}

// An object's name (or a sentence) in versions 1 and 2, without the '@' fillers
Common::String ScummEngine::lowerInterfaceName(const byte *name) {
	Common::String text;
	for (const byte *b = name; *b && text.size() < 200; b++) {
		if (*b >= ' ' && *b != '@')
			text += (char)*b;
	}
	text.trim();
	return text;
}

// A verb's text as the game's font codes, without the '@' fillers
Common::String ScummEngine::lowerInterfaceBytes(int slot) {
	const byte *msg = getResourceAddress(rtVerb, slot);
	if (!msg)
		return Common::String();
	byte buf[270];
	convertMessageToString(msg, buf, sizeof(buf));
	buf[sizeof(buf) - 1] = 0;
	// convertMessageToString keeps the game's control codes: 0xFF 1 is a line break (long
	// answers), 2, 3 and 8 stand alone, 9 to 14 take two bytes more, which may be 0 (the
	// voice of an answer in the talkie versions comes first: 0xFF 10 four times)
	Common::String text;
	const byte *bufEnd = buf + sizeof(buf);
	for (const byte *b = buf; b < bufEnd && *b; b++) {
		// Up to version 6, 0xFE starts a control code as well (drawString)
		if ((*b == 0xFF || (*b == 0xFE && _game.version <= 6)) && b + 1 < bufEnd && b[1]) {
			const byte code = *++b;
			if (code == 1)
				text += '\n';
			else if (code >= 9 && code <= 14)
				b = MIN(b + 2, bufEnd - 1);
		} else if (*b == 127 && _game.id == GID_INDY4 && text.empty()) {
			// The bullet before Fate of Atlantis' answers: each has its own tile
		} else if (*b < ' ' && _game.id == GID_TENTACLE && _verbs[slot].verbid < 100) {
			// A verb of a translated Day of the Tentacle: its whole word is one glyph, from 1 on
			// in the German version, 21 on in the Spanish one (185 on in the Italian one)
			text += (char)*b;
		} else if (*b < ' ') {
			text += ' ';
		} else if (*b != '@') {
			text += (char)*b;
		}
	}
	// Not trim(): the verb glyphs 9, 11 and 12 count as white space
	while (!text.empty() && (text.firstChar() == ' ' || text.firstChar() == '\n'))
		text.deleteChar(0);
	while (!text.empty() && (text.lastChar() == ' ' || text.lastChar() == '\n'))
		text.deleteLastChar();
	return text;
}

Common::U32String ScummEngine::lowerInterfaceText(int slot) {
	const Common::String bytes = lowerInterfaceBytes(slot);
	Common::String text;
	for (uint i = 0; i < bytes.size(); i++) {
		// Day of the Tentacle's verb font draws "oo" and "ll" as one glyph each, to fit the plates
		if (_game.id == GID_TENTACLE && (byte)bytes[i] == 0xB0)
			text += "oo";
		else if (_game.id == GID_TENTACLE && (byte)bytes[i] == 0xB8)
			text += "ll";
		else
			text += bytes[i];
	}
	return Common::U32String(text, getDialogCodePage());
}

// A verb slot's text for sendLowerInterfaceTexts (slot 0: none)
ScummEngine::LowerText ScummEngine::lowerTextOfSlot(int slot) {
	LowerText t;
	if (slot > 0) {
		t.bytes = lowerInterfaceBytes(slot);
		t.charset = _verbs[slot].charset_nr;
		t.id = _verbs[slot].verbid;
	}
	return t;
}

// The sentence and the verbs drawn with the game's own font, for styles that use it
void ScummEngine::sendLowerInterfaceTexts(const LowerText &sentence, const Common::Array<LowerText> &verbs) {
	if (!_charset)
		return;
	// One row per word (the app flows them in its tiles): the sentence whole first, then each
	// verb's words, its id once per word; the game's line breaks are gaps between words.
	// charsets: the font of each row (-1: an empty row)
	Common::Array<int> charsets;
	Common::Array<Common::String> lines;
	Common::Array<int> ids;
	for (int i = -1; i < (int)verbs.size(); i++) {
		const LowerText &t = i < 0 ? sentence : verbs[i];
		Common::String all = t.bytes;
		for (uint k = 0; k < all.size(); k++) {
			if (all[k] == '\n')
				all.setChar(' ', k);
		}
		if (i < 0) {
			charsets.push_back(t.charset);
			lines.push_back(all);
			continue;
		}
		uint start = 0;
		bool any = false;
		while (start < all.size()) {
			while (start < all.size() && all[start] == ' ')
				start++;
			uint end = start;
			while (end < all.size() && all[end] != ' ')
				end++;
			if (end > start) {
				charsets.push_back(t.charset);
				lines.push_back(Common::String(all.c_str() + start, end - start));
				ids.push_back(t.id);
				any = true;
			}
			start = end;
		}
		if (!any) {
			charsets.push_back(-1);
			lines.push_back(Common::String());
			ids.push_back(t.id);
		}
	}

	// The sentence alone (Monkey Island 2's coffin boat: "Row to"): the app sizes the font by
	// the rows the verbs' letters use, so a stand-in for them in the font of a hidden verb (the
	// sentence's can be smaller), with a capital and a descender (id 0, no verb)
	if (verbs.empty() && sentence.charset >= 0 && !sentence.bytes.empty()) {
		charsets.push_back(lowerVerbCharset(sentence.charset));
		lines.push_back("Pg");
		ids.push_back(0);
	}

	const int savedCharset = _charset->getCurID();
	byte savedMap[sizeof(_charsetColorMap)];
	memcpy(savedMap, _charsetColorMap, sizeof(savedMap));
	for (uint i = 0; i < sizeof(_charsetColorMap); i++)
		_charsetColorMap[i] = i; // The font's own colour numbers: 1 the text, the rest its shadow
	// The fonts of versions 1-3 draw in the current text colour, not through the map (else the
	// app gets whatever the game drew last, a dark grey for it)
	const byte savedColor = _charset->getColor();
	if (_game.version <= 3)
		_charset->setColor(1);
	// What colour 1 became (FM Towns: 0x11, both layers' nibbles)
	const byte textColor = _game.version <= 3 ? _charset->getColor() : 1;

	int width = 1, height = 1;
	for (uint i = 0; i < lines.size(); i++) {
		if (charsets[i] < 0)
			continue;
		_charset->setCurID(charsets[i]);
		int w = 0;
		for (uint k = 0; k < lines[i].size(); k++)
			w += _charset->getCharWidth((byte)lines[i][k]);
		width = MAX(width, w);
		height = MAX(height, _charset->getFontHeight());
	}
	height++; // Some glyphs reach a row below the font's height: not into the next word

	Graphics::Surface image;
	image.create(width + 8, height * lines.size(), Graphics::PixelFormat::createFormatCLUT8());
	image.fillRect(Common::Rect(image.w, image.h), 0);
	for (uint i = 0; i < lines.size(); i++) {
		if (charsets[i] < 0)
			continue;
		_charset->setCurID(charsets[i]);
		int x = 0;
		for (uint k = 0; k < lines[i].size(); k++) {
			const int chr = (byte)lines[i][k];
			_charset->drawChar(chr, image, x, i * height);
			x += _charset->getCharWidth(chr);
		}
	}

	if (textColor != 1) {
		for (int y = 0; y < image.h; y++) {
			byte *row = (byte *)image.getBasePtr(0, y);
			for (int x = 0; x < image.w; x++) {
				if (row[x] == textColor)
					row[x] = 1;
			}
		}
	}

	// After the rows' ids: the width of a space in the verbs' font, as a negative number (the
	// app flows the words with it)
	if (!verbs.empty() && verbs[0].charset >= 0) {
		_charset->setCurID(verbs[0].charset);
		ids.push_back(-MAX(1, _charset->getCharWidth(' ')));
	}

	memcpy(_charsetColorMap, savedMap, sizeof(savedMap));
	if (_game.version <= 3)
		_charset->setColor(savedColor);
	_charset->setCurID(savedCharset);
	g_system->setLowerInterfaceTexts(&image, height, ids);
	image.free();
}

void ScummEngine::handleLowerInterfaceTap(int what, int id) {
	const bool right = (what & 1) != 0;
	if (what - right == OSystem::kLowerInterfaceTapItem) {
		if (id < (int)_splitItems.size()) {
			tapSplitScreenItem(id, right);
			return;
		}
		// A side verb (a kid's face): a click on it, as in the game
		id = id - _splitItems.size() < _splitSideVerbs.size() ? _splitSideVerbs[id - _splitItems.size()] : 0;
	}
	if (_userPut <= 0)
		return;
	// A move in a fist fight: its key
	if (const FightInterface *fight = activeFight()) {
		bool key = id != 0 && id == fight->suckerPunchKey;
		for (int i = 0; i < 9 && !key; i++)
			key = readVar(fight->guardKeys + i) == id;
		if (key)
			runInputScript(kKeyClickArea, id, 1);
		return;
	}
	// An item of versions 1 and 2: a click on it in the game's inventory
	const TextInterface *textUi = dualScreenGame(_game).text;
	if (textUi && _game.version <= 2 && id >= textUi->firstItem && id <= textUi->lastItem) {
		const int obj = findInventory(VAR(VAR_EGO), id - textUi->firstItem + 1);
		if (obj > 0)
			runInputScript(kInventoryClickArea, obj, 0);
		return;
	}
	// The whole inventory of version 3 and up (1001 and up): clicked through the game's slots
	if (textUi && _game.version >= 3 && id > 1000 && id <= 1200) {
		_textTapObj = findInventory(VAR(VAR_EGO), id - 1000);
		_textTapRight = right;
		_textTapFrames = _textTapTries = _textTapScrolled = 0;
		_textTapShown.clear();
		processTextTap();
		return;
	}
	const int slot = getVerbSlot(id, 0);
	if (slot && _verbs[slot].curmode == 1)
		runInputScript(kVerbClickArea, id, right ? 2 : 1);
}

// Sam & Max: while the lower screen runs the inventory box's click script (60), the
// box is neither drawn (59) nor closed (62), but the verb that closing it would run is
bool ScummEngine::lowerPanelSkipsScript(int script, int *lvarptr) {
	if (script == 59)
		return true;
	if (script == 62) {
		if (lvarptr && lvarptr[0] && (lvarptr[1] == 3 || lvarptr[1] == 4)) {
			int args[25] = {0};
			runObjectScript(lvarptr[0], lvarptr[1], false, true, args);
		}
		return true;
	}
	return false;
}

} // End of namespace Scumm
