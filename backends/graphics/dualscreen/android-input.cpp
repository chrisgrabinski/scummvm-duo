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

// ScummVM Duo: where taps on the lower part of the split screen go. Taps on the
// cells drawn from the engine's lower screen image become EVENT_LOWER_SCREEN_TOUCH
// events in that image's coordinates; the arrows of the item grid scroll it here.
// Members of AndroidGraphicsManager; the layout is in split-screen-layout.h.

#include "backends/graphics/android/android-graphics.h"
#include "common/events.h"

int AndroidGraphicsManager::filterItemGridEvent(Common::Event &event) {
	// A tap on an arrow of the item grid scrolls it by a row; its release goes nowhere
	if (event.type == Common::EVENT_LBUTTONUP && _gridArrowPressed) {
		_gridArrowPressed = false;
		return 2;
	}
	if (event.type != Common::EVENT_LBUTTONDOWN || !isSplitScreenInGame() || !_splitScreenPanel || _overlayVisible)
		return -1;
	const int rows = _splitLayout.itemArrowAt(event.mouse.x, event.mouse.y);
	if (!rows)
		return -1;
	_gridArrowPressed = true;
	_splitLayout.scrollItems(rows);
	_splitLayout.compute(_splitBottomRect, getWidth());
	_forceRedraw = true;
	setMousePosition(event.mouse.x, event.mouse.y);
	return 2;
}

int AndroidGraphicsManager::filterLowerScreenEvent(Common::Event &event) {
	const int grid = filterItemGridEvent(event);
	if (grid >= 0)
		return grid;

	// Taps on the cells of the split screen layout drawn from the lower screen image go there too
	Common::Point inImage;
	const bool inPanel = !isInLowerScreen(event.mouse.y) && isSplitScreenInGame() && _splitScreenPanel &&
	                     _splitLayout.windowToLowerImage(event.mouse.x, event.mouse.y, inImage);
	if (!inPanel && !isInLowerScreen(event.mouse.y))
		return 0;

	// customType tells the engine what happened: 0 left press, 1 right press, 2 left release, 3 right release
	switch (event.type) {
	case Common::EVENT_LBUTTONDOWN:
		event.customType = 0;
		break;
	case Common::EVENT_RBUTTONDOWN:
		event.customType = 1;
		break;
	case Common::EVENT_LBUTTONUP:
		event.customType = 2;
		break;
	case Common::EVENT_RBUTTONUP:
		event.customType = 3;
		break;
	case Common::EVENT_MOUSEMOVE:
		// The pointer is shown there, and the engine hears of it, for things that react to hovering
		setMousePosition(event.mouse.x, event.mouse.y);
		event.customType = 4;
		break;
	default:
		setMousePosition(event.mouse.x, event.mouse.y);
		return 2;
	}

	event.type = Common::EVENT_LOWER_SCREEN_TOUCH;
	event.mouse = inPanel ? inImage : windowToLowerScreen(event.mouse.x, event.mouse.y);
	return 1;
}
