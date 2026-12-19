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

// ScummVM Duo: the OpenGL side of the dual-screen layouts. The game screen split at a
// row over both displays, the stacked screens (a snapshot above, the live screen or an
// image of the engine's below) and the lower display, drawn with the same GL context.
// Members of OpenGLGraphicsManager; the layouts' geometry is in windowed.h and
// split-screen-layout.h.

#include "backends/graphics/opengl/opengl-graphics.h"
#include "backends/graphics/opengl/framebuffer.h"
#include "backends/graphics/opengl/texture.h"
#include "backends/graphics/opengl/pipelines/pipeline.h"
#include "graphics/opengl/debug.h"

namespace OpenGL {

void OpenGLGraphicsManager::setScreenSnapshotMode(OSystem::ScreenSnapshotMode mode) {
	_snapshotRolling = mode == OSystem::kSnapshotRolling || mode == OSystem::kSnapshotLowerScreen;
	if (mode == OSystem::kSnapshotOff) {
		delete _snapshot;
		_snapshot = nullptr;
	}
	if (mode != OSystem::kSnapshotFrozenTop) {
		delete _snapshotDiff;
		_snapshotDiff = nullptr;
	}
	if (mode != OSystem::kSnapshotLowerScreen && mode != OSystem::kSnapshotFrozenTop) {
		delete _lowerScreen;
		_lowerScreen = nullptr;
	}

	const bool lowerPanel = mode == OSystem::kSnapshotLowerScreen;
	const bool stacked = lowerPanel || (mode == OSystem::kSnapshotFrozenTop && _snapshot);
	if (stacked != _stackedScreens || lowerPanel != _stackedLowerPanel) {
		_stackedScreens = stacked;
		_stackedLowerPanel = lowerPanel;
		recalculateDisplayAreas();
		recalculateCursorScaling();
	}
}

void OpenGLGraphicsManager::setLowerScreenImage(const Graphics::Surface *image) {
	if (!image) {
		delete _lowerScreen;
		_lowerScreen = nullptr;
		return;
	}

	if (!_lowerScreen || _lowerScreen->getWidth() != image->w || _lowerScreen->getHeight() != image->h) {
		delete _lowerScreen;
		_lowerScreen = createSurface(_defaultFormatAlpha);
		_lowerScreen->allocate(image->w, image->h);
	}

	_lowerScreen->copyRectToTexture(0, 0, image->w, image->h, image->getPixels(), image->pitch);
	_forceRedraw = true;
}

void OpenGLGraphicsManager::updateSnapshot() {
	const Graphics::Surface *src = _gameScreen->getSurface();
	if (!_snapshot || _snapshot->getWidth() != src->w || _snapshot->getHeight() != src->h) {
		delete _snapshot;
		_snapshot = createSurface(src->format, false, false);
		_snapshot->allocate(src->w, src->h);
	}

	_snapshot->copyRectToTexture(0, 0, src->w, src->h, src->getPixels(), src->pitch);
	if (_snapshot->hasPalette())
		_snapshot->setPalette(0, 256, _gamePalette);
}

void OpenGLGraphicsManager::updateSnapshotDiff() {
	const Graphics::Surface *live = _gameScreen->getSurface();
	const Graphics::Surface *old = _snapshot->getSurface();
	if (live->format.bytesPerPixel != 1 || live->w != old->w || live->h != old->h)
		return;

	if (!_snapshotDiff || _snapshotDiff->getWidth() != live->w || _snapshotDiff->getHeight() != live->h) {
		delete _snapshotDiff;
		_snapshotDiff = createSurface(live->format, false, false);
		_snapshotDiff->allocate(live->w, live->h);
	}

	// What did not change since the snapshot becomes black
	byte black = 0;
	for (int i = 0; i < 256; i++) {
		if (!_gamePalette[i * 3] && !_gamePalette[i * 3 + 1] && !_gamePalette[i * 3 + 2]) {
			black = i;
			break;
		}
	}

	Common::Array<byte> pixels(live->w * live->h);
	for (int y = 0; y < live->h; y++) {
		const byte *a = (const byte *)live->getBasePtr(0, y);
		const byte *b = (const byte *)old->getBasePtr(0, y);
		byte *dst = &pixels[y * live->w];
		for (int x = 0; x < live->w; x++)
			dst[x] = (a[x] == b[x]) ? black : a[x];
	}

	_snapshotDiff->copyRectToTexture(0, 0, live->w, live->h, pixels.data(), live->w);
	if (_snapshotDiff->hasPalette())
		_snapshotDiff->setPalette(0, 256, _gamePalette);
	_snapshotDiff->updateGLTexture();
}

bool OpenGLGraphicsManager::renderLowerDisplay(int width, int height) {
	const bool inUse = _gameScreen && hasLowerDisplay() && (isSplitScreenInGame() || isStackedInGame());

	// Draw as into a window that has the lower display below the real one,
	// and show only that lower part
	const int virtualHeight = _windowHeight + lowerDisplayVirtualHeight();
	_pipeline->activate();
	_targetBuffer->setSize(_windowWidth, virtualHeight);
	_targetBuffer->setViewport(0, 0, width, (int)((int64)virtualHeight * width / _windowWidth));
	_targetBuffer->enableScissorTest(false);
	GL_CALL(glClear(GL_COLOR_BUFFER_BIT));

	if (inUse) {
		_targetBuffer->enableBlend(Framebuffer::kBlendModeOpaque);
		drawGameScreenLayer();
		if (_cursorVisible && _cursor && _cursorY >= _windowHeight)
			renderCursor();
	}

	_targetBuffer->setSize(_windowWidth, _windowHeight);
	return inUse;
}

void OpenGLGraphicsManager::updateDualScreenTextures() {
	if (_snapshot && isStackedInGame() && !_stackedLowerPanel) {
		_snapshot->updateGLTexture();
		if (!_lowerScreen)
			updateSnapshotDiff();
	}
	if (_lowerScreen && (isStackedInGame() || (isSplitScreenInGame() && _splitScreenPanel))) {
		_lowerScreen->updateGLTexture();
	}
}

bool OpenGLGraphicsManager::drawDualScreenLayer() {
	if (_gameScreen && isStackedInGame() && _stackedLowerPanel) {
		_pipeline->drawTexture(_gameScreen->getGLTexture(), _splitTopRect.left, _splitTopRect.top, _splitTopRect.width(), _splitTopRect.height());
		if (_lowerScreen)
			_pipeline->drawTexture(_lowerScreen->getGLTexture(), _splitBottomRect.left, _splitBottomRect.top, _splitBottomRect.width(), _splitBottomRect.height());
	} else if (_gameScreen && isStackedInGame() && _snapshot) {
		_pipeline->drawTexture(_snapshot->getGLTexture(), _splitTopRect.left, _splitTopRect.top, _splitTopRect.width(), _splitTopRect.height());
		_pipeline->drawTexture((_lowerScreen ? _lowerScreen : (_snapshotDiff ? _snapshotDiff : _gameScreen))->getGLTexture(), _splitBottomRect.left, _splitBottomRect.top, _splitBottomRect.width(), _splitBottomRect.height());
	} else if (_gameScreen && isSplitScreenInGame()) {
		const Texture &tex = _gameScreen->getGLTexture();
		const Common::Rect topClip(0, 0, _gameScreen->getWidth(), _splitScreenRow);
		const Common::Rect bottomClip(0, _splitScreenRow, _gameScreen->getWidth(), _gameScreen->getHeight());
		_pipeline->drawTexture(tex, _splitTopRect.left, _splitTopRect.top, _splitTopRect.width(), _splitTopRect.height(), topClip);
		if (_splitScreenPanel) {
			const Common::Array<SplitScreenLayout::Cell> &cells = _splitLayout.cells();
			for (uint i = 0; i < cells.size(); i++) {
				if (cells[i].draw.isEmpty() || (cells[i].lower && !_lowerScreen))
					continue;
				_pipeline->drawTexture(cells[i].lower ? _lowerScreen->getGLTexture() : tex,
				                       cells[i].draw.left, cells[i].draw.top, cells[i].draw.width(), cells[i].draw.height(), cells[i].src);
			}
		} else {
			_pipeline->drawTexture(tex, _splitBottomRect.left, _splitBottomRect.top, _splitBottomRect.width(), _splitBottomRect.height(), bottomClip);
		}
	} else {
		return false;
	}
	return true;
}

} // End of namespace OpenGL
