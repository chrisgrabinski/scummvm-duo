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

// ScummVM Duo: The Curse of Monkey Island's inventory chest on the lower
// screen. Hooks in ScummEngine_v6::drawBlastObjects() and drawBlastObject()
// (object.cpp) call these.

#include "scumm/actor.h"
#include "scumm/bomp.h"
#include "scumm/he/intern_he.h"
#include "scumm/object.h"
#include "scumm/resource.h"
#include "scumm/scumm_v0.h"
#include "scumm/scumm_v8.h"
#include "scumm/usage_bits.h"
#include "scumm/util.h"

namespace Scumm {

// The Curse of Monkey Island: the inventory chest is made of blast objects, which the script 47 queues
// (the chest, the scroll arrows and one per item). They are shown on the lower screen, always: when the
// game has not opened it, they are queued here, so that the game can find what a tap there hit.
bool ScummEngine_v6::setupComiChest() {
	const int kChestObject = 114, kDrawScript = 47, kModeVar = 312, kScrollVar = 315, kOpenMode = 3;

	_chestStart = -1;

	// The game opened the chest itself, on the only screen before there was a lower one. It ignores
	// clicks on the scene until the player closes it, so it stays there until then
	if (!_chestOnLower && _chestTapFrames == 0 && _scummVars[kModeVar] == kOpenMode)
		return false;

	for (int i = 0; i < _blastObjectQueuePos; i++) {
		if (_blastObjectQueue[i].number == kChestObject) {
			_chestStart = i;
			break;
		}
	}

	// While the pointer is over the chest, the game keeps looking at it
	if (_lowerHover && !_lowerDown && _scummVars[kModeVar] == kOpenMode && _chestTapFrames > 0)
		_chestTapFrames = 6;

	if (_chestTapFrames > 0 && --_chestTapFrames == 0 && _scummVars[kModeVar] == kOpenMode)
		_scummVars[kModeVar] = 1;
	if (_scummVars[kModeVar] == 1 && _chestTapFrames == 0)
		_coinFromLower = false;

	// Only when playing: Guybrush is in the room, not in the menu
	const int ego = VAR(VAR_EGO);
	const bool inGame = ego > 0 && ego < _numActors && _actors[ego] && _actors[ego]->isInCurrentRoom() &&
	                    vm.cutSceneStackPointer == 0;

	const bool ownChest = _chestStart >= 0;
	const bool playable = inGame && _userPut > 0 && _currentRoom != 0 &&
	                      (_scummVars[kModeVar] == 1 || _chestTapFrames > 0 || (_coinFromLower && _scummVars[kModeVar] == 2));
	if (!ownChest && playable) {
		Common::String sig = Common::String::format("%d|%d|", getInventoryCount(VAR(VAR_EGO)), _scummVars[kScrollVar]);
		for (int i = 1; i <= getInventoryCount(VAR(VAR_EGO)); i++)
			sig += Common::String::format("%d,", findInventory(VAR(VAR_EGO), i));

		bool refresh = sig != _chestSignature || ++_chestAge >= 8 || _chestBlasts.empty();
		for (uint i = 0; i < _chestBlasts.size() && !refresh; i++)
			refresh = getObjectIndex(_chestBlasts[i].number) == -1; // The game unloaded it
		if (refresh) {
			_chestSignature = sig;
			_chestAge = 0;
			const int before = _blastObjectQueuePos;
			runScript(kDrawScript, false, false, nullptr);
			_chestBlasts.clear();
			for (int i = before; i < _blastObjectQueuePos; i++) {
				if (getObjectIndex(_blastObjectQueue[i].number) != -1)
					_chestBlasts.push_back(_blastObjectQueue[i]);
			}
			_blastObjectQueuePos = before;
		}

		// Queue them again for the game to find what was clicked, and for us to draw
		if (_blastObjectQueuePos + (int)_chestBlasts.size() <= ARRAYSIZE(_blastObjectQueue)) {
			_chestStart = _blastObjectQueuePos;
			for (uint i = 0; i < _chestBlasts.size(); i++)
				_blastObjectQueue[_blastObjectQueuePos++] = _chestBlasts[i];
		}
	}

	// The verb coin (modes 2 and 4) is drawn on the main screen: while it is open after a tap on the
	// lower screen, the top screen stays as it was and the coin is shown on the lower one
	const bool coinOpen = _coinFromLower && (_scummVars[kModeVar] == 2 || _scummVars[kModeVar] == 4);

	// Keep the lower screen as it is while the game does not take input, for example in a dialog
	const bool drawLower = _chestStart >= 0;
	const bool layout = drawLower || (_chestOnLower && inGame);
	if (layout != _chestOnLower || (layout && coinOpen != _chestFrozen)) {
		_chestOnLower = layout;
		_chestFrozen = layout && coinOpen;
		g_system->setScreenSnapshotMode(!layout ? OSystem::kSnapshotOff :
			(_chestFrozen ? OSystem::kSnapshotFrozenTop : OSystem::kSnapshotLowerScreen));
	}

	return drawLower;
}

// Without a lower screen (any more): the chest is the game's own again, opened as on any computer
void ScummEngine_v6::dropComiChest() {
	const int kModeVar = 312;
	_chestStart = -1;
	if (!_chestOnLower)
		return;
	if (_scummVars[kModeVar] == 3 && _chestTapFrames > 0)
		_scummVars[kModeVar] = 1; // Its inventory mode was only for a tap below
	if (_lowerDown) {
		// The release of that tap never comes
		Common::Event event;
		event.type = Common::EVENT_LBUTTONUP;
		event.mouse = _mouse;
		g_system->getEventManager()->pushEvent(event);
	}
	_chestOnLower = _chestFrozen = _lowerPending = false;
	_lowerDown = _lowerHover = _coinFromLower = false;
	_chestTapFrames = 0;
	_chestSignature.clear();
	_chestBlasts.clear();
	g_system->setScreenSnapshotMode(OSystem::kSnapshotOff);
}

void ScummEngine_v6::drawBlastObjectsToLowerScreen(int first, bool coin) {
	const int w = _virtscr[kMainVirtScreen].w, h = _virtscr[kMainVirtScreen].h;
	_blastBuffer.resize(w * h);
	memset(_blastBuffer.data(), 0, _blastBuffer.size());

	Graphics::Surface dst;
	dst.init(w, h, w, _blastBuffer.data(), Graphics::PixelFormat::createFormatCLUT8());
	_blastDst = &dst;
	for (int i = first; i < _blastObjectQueuePos; i++) {
		if (getObjectIndex(_blastObjectQueue[i].number) != -1)
			drawBlastObject(&_blastObjectQueue[i]);
	}
	_blastDst = nullptr;

	// The rest is done at the end of the frame, when everything is drawn
	_lowerPending = true;
}

void ScummEngine_v6::finishLowerScreen() {
	if (!_lowerPending)
		return;
	_lowerPending = false;

	const VirtScreen &vs = _virtscr[kMainVirtScreen];
	const int w = vs.w, h = vs.h;
	if ((int)_blastBuffer.size() != w * h)
		return;

	if (!_chestFrozen) {
		// Remember the main screen, to see the verb coin on it later
		_prevMain.resize(w * h);
		for (int y = 0; y < h; y++)
			memcpy(&_prevMain[y * w], vs.getPixels(0, y), w);
	} else if ((int)_prevMain.size() == w * h) {
		// The verb coin is drawn on the main screen: copy what changed there around it over the chest
		const int cx = _scummVars[318] - (VAR(VAR_CAMERA_POS_X) - w / 2);
		const int cy = _scummVars[319] - (VAR(VAR_CAMERA_POS_Y) - h / 2) - 44; // The coin is drawn above this point
		const int kRadius = 76;
		const Common::Rect area(MAX(cx - kRadius, 0), MAX(cy - kRadius, 0), MIN(cx + kRadius, w), MIN(cy + kRadius, h));
		for (int y = area.top; y < area.bottom; y++) {
			const byte *cur = (const byte *)vs.getPixels(0, y);
			for (int x = area.left; x < area.right; x++) {
				const int dx = x - cx, dy = y - cy;
				if (dx * dx + dy * dy <= kRadius * kRadius && cur[x] != _prevMain[y * w + x])
					_blastBuffer[y * w + x] = cur[x];
			}
		}
	}

	const Graphics::PixelFormat format = g_system->getOverlayFormat();
	Graphics::Surface image;
	image.create(w, h, format);
	for (int y = 0; y < h; y++) {
		const byte *src = &_blastBuffer[y * w];
		uint32 *out = (uint32 *)image.getBasePtr(0, y);
		for (int x = 0; x < w; x++)
			out[x] = format.ARGBToColor(255, _currentPalette[src[x] * 3], _currentPalette[src[x] * 3 + 1], _currentPalette[src[x] * 3 + 2]);
	}
	g_system->setLowerScreenImage(&image);
	image.free();
}

} // End of namespace Scumm
