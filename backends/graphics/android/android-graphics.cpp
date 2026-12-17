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

// Allow use of stuff in <time.h>
#define FORBIDDEN_SYMBOL_EXCEPTION_time_h

// Disable printf override in common/forbidden.h to avoid
// clashes with log.h from the Android SDK.
// That header file uses
//   __attribute__ ((format(printf, 3, 4)))
// which gets messed up by our override mechanism; this could
// be avoided by either changing the Android SDK to use the equally
// legal and valid
//   __attribute__ ((format(printf, 3, 4)))
// or by refining our printf override to use a varadic macro
// (which then wouldn't be portable, though).
// Anyway, for now we just disable the printf override globally
// for the Android port
#define FORBIDDEN_SYMBOL_EXCEPTION_printf

#include "backends/platform/android/android.h"
#include "backends/platform/android/jni-android.h"
#include "backends/graphics/android/android-graphics.h"
#include <android/log.h>
#include "backends/graphics/android/lower-display.h"
#include "backends/graphics/opengl/pipelines/pipeline.h"
#include "backends/graphics/opengl/texture.h"

#include "common/config-manager.h"
#include "graphics/blit.h"
#include "graphics/managed_surface.h"

//
// AndroidGraphicsManager
//
AndroidGraphicsManager::AndroidGraphicsManager() :
	_touchcontrols(nullptr),
	_old_touch_mode(OSystem_Android::TOUCH_MODE_TOUCHPAD) {
	ENTER();

	// Initialize our OpenGL ES context.
	initSurface();

	_rendering3d = (_renderer3d != nullptr);
	// maybe in 3D, not in GUI
	dynamic_cast<OSystem_Android *>(g_system)->applyTouchSettings(_rendering3d, false);
	dynamic_cast<OSystem_Android *>(g_system)->applyOrientationSettings();
}

AndroidGraphicsManager::~AndroidGraphicsManager() {
	ENTER();

	deinitSurface();

	delete _touchcontrols;
}

void AndroidGraphicsManager::initSurface() {
	LOGD("initializing 2D surface");

	assert(!JNI::haveSurface());
	if (!JNI::initSurface()) {
		error("JNI::initSurface failed");
	}

	if (JNI::egl_bits_per_pixel == 16) {
		// We default to RGB565 and RGBA5551 which is closest to what we setup in Java side
		notifyContextCreate(OpenGL::kContextGLES2,
				new OpenGL::Backbuffer(),
				Graphics::PixelFormat(2, 5, 6, 5, 0, 11, 5, 0, 0),
				Graphics::PixelFormat(2, 5, 5, 5, 1, 11, 6, 1, 0));
	} else {
		// If not 16, this must be 24 or 32 bpp so make use of them
		notifyContextCreate(OpenGL::kContextGLES2,
				new OpenGL::Backbuffer(),
				OpenGL::Texture::getRGBPixelFormat(),
				OpenGL::Texture::getRGBAPixelFormat()
		);
	}

	if (_touchcontrols) {
		_touchcontrols->recreate();
		_touchcontrols->updateGLTexture();
	} else {
		_touchcontrols = createSurface(_defaultFormatAlpha);
	}
	dynamic_cast<OSystem_Android *>(g_system)->getTouchControls().setDrawer(
	    this, JNI::egl_surface_width, JNI::egl_surface_height);

	handleResize(JNI::egl_surface_width, JNI::egl_surface_height);
}

void AndroidGraphicsManager::deinitSurface() {
	if (!JNI::haveSurface())
		return;

	LOGD("deinitializing 2D surface");

	// Deregister us from touch control
	dynamic_cast<OSystem_Android *>(g_system)->getTouchControls().setDrawer(
	    nullptr, 0, 0);
	if (_touchcontrols) {
		_touchcontrols->destroy();
	}

	AndroidLowerDisplay::release();
	setLowerDisplaySize(0, 0);

	notifyContextDestroy();

	JNI::deinitSurface();
}

void AndroidGraphicsManager::resizeSurface() {

	// If we had lost surface just init it again
	if (!JNI::haveSurface()) {
		initSurface();
		return;
	}

	// Recreate the EGL surface, context is preserved
	JNI::deinitSurface();
	if (!JNI::initSurface()) {
		error("JNI::initSurface failed");
	}

	dynamic_cast<OSystem_Android *>(g_system)->getTouchControls().setDrawer(
	    this, JNI::egl_surface_width, JNI::egl_surface_height);

	handleResize(JNI::egl_surface_width, JNI::egl_surface_height);
}


void AndroidGraphicsManager::updateScreen() {
	//ENTER();

	if (!JNI::haveSurface())
		return;

	// Sets _forceRedraw if needed
	dynamic_cast<OSystem_Android *>(g_system)->getTouchControls().beforeDraw();

	// ScummVM Duo: pick up a lower display that appeared or went away
	int lowerWidth, lowerHeight;
	if (AndroidLowerDisplay::update(lowerWidth, lowerHeight)) {
		setLowerDisplaySize(lowerWidth, lowerHeight);
		_forceRedraw = true;
	}

	OpenGLGraphicsManager::updateScreen();
}

void AndroidGraphicsManager::displayMessageOnOSD(const Common::U32String &msg) {
	ENTER("%s", msg.encode().c_str());

	JNI::displayMessageOnOSD(msg);
}

void AndroidGraphicsManager::recalculateDisplayAreas() {
	Common::Rect oldDrawRect = _activeArea.drawRect;

	OpenGLGraphicsManager::recalculateDisplayAreas();

	int offsetX = _activeArea.drawRect.left - oldDrawRect.left;
	int offsetY = _activeArea.drawRect.top - oldDrawRect.top;

	int newX = _cursorX + offsetX;
	int newY = _cursorY + offsetY;

	newX = CLIP<int16>(newX, _activeArea.drawRect.left, _activeArea.drawRect.right);
	newY = CLIP<int16>(newY, _activeArea.drawRect.top, _activeArea.drawRect.bottom);

	setMousePosition(newX, newY);
}

void AndroidGraphicsManager::showOverlay(bool inGUI) {
	if (_overlayVisible && inGUI == _overlayInGUI)
		return;

	// Don't change touch mode when not changing mouse coordinates
	if (inGUI) {
		_old_touch_mode = JNI::getTouchMode();
		// maybe in 3D, in overlay
		dynamic_cast<OSystem_Android *>(g_system)->applyTouchSettings(_renderer3d != nullptr, true);
		dynamic_cast<OSystem_Android *>(g_system)->applyOrientationSettings();
	} else if (_overlayInGUI) {
		// Restore touch mode active before overlay was shown
		JNI::setTouchMode(_old_touch_mode);
	}

	OpenGL::OpenGLGraphicsManager::showOverlay(inGUI);

	// The split is off in the GUI: draw the game behind it in the normal way,
	// not stretched over the areas of the split (which can reach below the window)
	if (_splitScreenActive)
		recalculateDisplayAreas();
}

void AndroidGraphicsManager::hideOverlay() {
	if (!_overlayVisible)
		return;

	if (_overlayInGUI) {
		// Restore touch mode active before overlay was shown
		JNI::setTouchMode(_old_touch_mode);
		dynamic_cast<OSystem_Android *>(g_system)->applyOrientationSettings();
	}

	OpenGL::OpenGLGraphicsManager::hideOverlay();

	// The game areas may have been recalculated without the split while the
	// overlay was shown (the split is off in the GUI): taps would else stay
	// limited to the upper area
	if (_splitScreenActive)
		recalculateDisplayAreas();
}

bool AndroidGraphicsManager::hasFeature(OSystem::Feature f) const {
	if (f == OSystem::kFeatureSplitScreen)
		return true;
	return OpenGL::OpenGLGraphicsManager::hasFeature(f);
}

void AndroidGraphicsManager::setFeatureState(OSystem::Feature f, bool enable) {
	if (f != OSystem::kFeatureSplitScreen) {
		OpenGL::OpenGLGraphicsManager::setFeatureState(f, enable);
		return;
	}

	const int row = enable ? ConfMan.getInt("split_screen_row", Common::ConfigManager::kTransientDomain) : 0;
	enable = enable && row > 0;
	if (enable == _splitScreenActive && row == _splitScreenRow)
		return;

	_splitScreenActive = enable;
	_splitScreenRow = row;
	if (!enable)
		_splitScreenPanel = false;
	recalculateDisplayAreas();
}

void AndroidGraphicsManager::setSplitScreenElements(const Common::Array<OSystem::SplitScreenElement> &elements) {
	if (!_splitScreenActive)
		return;

	_splitLayout.setElements(elements);
	if (!_splitScreenPanel) {
		_splitScreenPanel = true;
		recalculateDisplayAreas();
	} else {
		_splitLayout.compute(_splitBottomRect, getWidth());
		_forceRedraw = true;
	}
}

bool AndroidGraphicsManager::getFeatureState(OSystem::Feature f) const {
	if (f == OSystem::kFeatureSplitScreen)
		return _splitScreenActive;
	return OpenGL::OpenGLGraphicsManager::getFeatureState(f);
}

float AndroidGraphicsManager::getHiDPIScreenFactor() const {
	JNI::DPIValues dpi;
	JNI::getDPI(dpi);
	// Scale down the Android factor else the GUI is too big and
	// there is not much options to go smaller
	return dpi[2] / 1.2f;
}

bool AndroidGraphicsManager::loadVideoMode(uint requestedWidth, uint requestedHeight, bool resizable, int antialiasing) {
	ENTER("%d, %d, %d, %d", requestedWidth, requestedHeight, resizable, antialiasing);

	// As GLES2 provides FBO, OpenGL graphics manager must ask us for a resizable surface
	assert(resizable);
	if (antialiasing != 0) {
		warning("Requesting antialiased video mode while not available");
	}

	const bool render3d = (_renderer3d != nullptr);
	if (_rendering3d != render3d) {
		_rendering3d = render3d;
		// 3D status changed: refresh the touch mode
		applyTouchSettings();
	}

	// We get this whenever a new resolution is requested. Since Android is
	// using a fixed output size we do nothing like that here.
	return true;
}

void AndroidGraphicsManager::refreshScreen() {
	//ENTER();

	// Last minute draw of touch controls
	dynamic_cast<OSystem_Android *>(g_system)->getTouchControls().draw();

	JNI::swapBuffers();

	// ScummVM Duo: then the lower display, with the same GL context
	if (hasLowerDisplay() && AndroidLowerDisplay::beginFrame()) {
		renderLowerDisplay(_lowerDisplayWidth, _lowerDisplayHeight);
		AndroidLowerDisplay::endFrame();
	}
}

void AndroidGraphicsManager::applyTouchSettings() const {
	// maybe in 3D, maybe in GUI
	dynamic_cast<OSystem_Android *>(g_system)->applyTouchSettings(_renderer3d != nullptr, _overlayVisible && _overlayInGUI);
}

void AndroidGraphicsManager::syncVirtkeyboardState(bool virtkeybd_on) {
	_screenAlign = SCREEN_ALIGN_CENTER;
	if (virtkeybd_on) {
		_screenAlign |= SCREEN_ALIGN_TOP;
	} else {
		_screenAlign |= SCREEN_ALIGN_MIDDLE;
	}
	recalculateDisplayAreas();
	_forceRedraw = true;
}

void AndroidGraphicsManager::touchControlInitSurface(const Graphics::ManagedSurface &surf) {
	if (_touchcontrols->getWidth() == (uint)surf.w && _touchcontrols->getHeight() == (uint)surf.h) {
		return;
	}

	_touchcontrols->allocate(surf.w, surf.h);
	Graphics::Surface *dst = _touchcontrols->getSurface();

	Graphics::crossBlit(
			(byte *)dst->getPixels(), (const byte *)surf.getPixels(),
			dst->pitch, surf.pitch,
			surf.w, surf.h,
			dst->format, surf.format);
	_touchcontrols->updateGLTexture();
}

void AndroidGraphicsManager::touchControlDraw(uint8 alpha, int16 x, int16 y, int16 w, int16 h, const Common::Rect &clip) {
	_targetBuffer->enableBlend(OpenGL::Framebuffer::kBlendModeTraditionalTransparency);
	OpenGL::Pipeline *pipeline = getPipeline();
	pipeline->activate();
	if (alpha != 255) {
		pipeline->setColor(1.0f, 1.0f, 1.0f, alpha / 255.0f);
	}
	pipeline->drawTexture(_touchcontrols->getGLTexture(),
	                      x, y, w, h, clip);
	if (alpha != 255) {
		pipeline->setColor(1.0f, 1.0f, 1.0f, 1.0f);
	}
}

void AndroidGraphicsManager::touchControlNotifyChanged() {
	// Make sure we redraw the screen
	_forceRedraw = true;
}

int AndroidGraphicsManager::filterItemGridEvent(Common::Event &event) {
	const bool grid = isSplitScreenInGame() && _splitScreenPanel && _splitLayout.itemGridScrollable() && !_overlayVisible;
	const Common::Point p = event.mouse;
	if (event.type == Common::EVENT_LBUTTONDOWN || event.type == Common::EVENT_LBUTTONUP)
		__android_log_print(ANDROID_LOG_INFO, "ScummVMDuo", "grid %s at %d,%d: grid %d, in %d, pressed %d, dragging %d",
		                    event.type == Common::EVENT_LBUTTONDOWN ? "down" : "up", p.x, p.y, grid,
		                    grid && _splitLayout.itemGridArea().contains(p), _gridPressed, _gridDragging);
	if (!grid) {
		_gridPressed = false;
		return -1;
	}

	// Moves of more than a third of a cell (in window pixels) scroll rather than tap
	const int threshold = MAX(_splitLayout.itemCellHeight() / 3, 40);

	switch (event.type) {
	case Common::EVENT_LBUTTONDOWN:
		// Every press starts afresh, so a press whose release went missing cannot turn later taps into swipes
		_gridPressed = _splitLayout.itemGridArea().contains(p);
		_gridDragging = false;
		if (!_gridPressed)
			return -1;
		_gridPressPoint = p;
		_gridPressScroll = _splitLayout.itemScroll();
		setMousePosition(p.x, p.y);
		return 2;

	case Common::EVENT_MOUSEMOVE: {
		if (!_gridPressed)
			return -1;
		const int dy = p.y - _gridPressPoint.y;
		if (!_gridDragging && (ABS(dy) > threshold || ABS(p.x - _gridPressPoint.x) > threshold))
			_gridDragging = true;
		if (_gridDragging) {
			_splitLayout.setItemScroll(_gridPressScroll - dy);
			_splitLayout.compute(_splitBottomRect, getWidth());
			_forceRedraw = true;
		}
		setMousePosition(p.x, p.y);
		return 2;
	}

	case Common::EVENT_LBUTTONUP: {
		if (!_gridPressed)
			return -1;
		_gridPressed = false;
		if (_gridDragging)
			return 2;
		// A tap: the engine reacts to the press, so send that now
		Common::Point inImage;
		const bool hit = _splitLayout.windowToLowerImage(_gridPressPoint.x, _gridPressPoint.y, inImage);
		__android_log_print(ANDROID_LOG_INFO, "ScummVMDuo", "grid tap: hit %d, image %d,%d", hit, inImage.x, inImage.y);
		if (!hit)
			return 2;
		event.type = Common::EVENT_LOWER_SCREEN_TOUCH;
		event.customType = 0;
		event.mouse = inImage;
		return 1;
	}

	default:
		return -1;
	}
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

bool AndroidGraphicsManager::notifyMousePosition(Common::Point &mouse) {
	mouse.x = CLIP<int16>(mouse.x, _activeArea.drawRect.left, _activeArea.drawRect.right);
	mouse.y = CLIP<int16>(mouse.y, _activeArea.drawRect.top, _activeArea.drawRect.bottom);

	setMousePosition(mouse.x, mouse.y);
	mouse = convertWindowToVirtual(mouse.x, mouse.y);

	return true;
}

WindowedGraphicsManager::Insets AndroidGraphicsManager::getSafeAreaInsets() const {
	return WindowedGraphicsManager::Insets{
		(int16)JNI::cutout_insets[0], (int16)JNI::cutout_insets[1],
		(int16)JNI::cutout_insets[2], (int16)JNI::cutout_insets[3]};
}
