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


// jni-android.h first: it brings the system headers, which must come before ScummVM's
#include "backends/platform/android/jni-android.h"
#include "backends/platform/android/duo-menu.h"

#include "common/algorithm.h"
#include "common/config-manager.h"
#include "common/mutex.h"
#include "common/queue.h"
#include "common/system.h"
#include "engines/engine.h"
#include "engines/metaengine.h"
#include "graphics/pixelformat.h"
#include "graphics/surface.h"
#include "gui/dialog.h"
#include "gui/gui-manager.h"
#include "gui/message.h"
#include "gui/widget.h"

namespace DuoMenu {

struct Request {
	int command;
	int slot;
	Common::String description;
};

static Common::Mutex &queueMutex() {
	static Common::Mutex mutex;
	return mutex;
}

static Common::Queue<Request> &queue() {
	static Common::Queue<Request> requests;
	return requests;
}

void command(JNIEnv *env, jobject self, jint cmd, jint slot, jstring description) {
	Request request;
	request.command = cmd;
	request.slot = slot;
	if (description) {
		const char *chars = env->GetStringUTFChars(description, nullptr);
		if (chars) {
			request.description = chars;
			env->ReleaseStringUTFChars(description, chars);
		}
	}
	Common::StackLock lock(queueMutex());
	queue().push(request);
}

static bool nextRequest(Request &request) {
	Common::StackLock lock(queueMutex());
	if (queue().empty())
		return false;
	request = queue().pop();
	return true;
}

static void clearRequests() {
	Common::StackLock lock(queueMutex());
	queue().clear();
}

// Reads the game's saves and shows the menu on the lower display; false when
// there is no lower display to show it on
static bool showMenu(const Common::String &message) {
	const Common::String target = ConfMan.getActiveDomainName();
	MetaEngine *metaEngine = g_engine->getMetaEngine();

	const bool canSave = g_engine->hasFeature(Engine::kSupportsSavingDuringRuntime) && g_engine->canSaveGameStateCurrently();
	const bool canLoad = g_engine->hasFeature(Engine::kSupportsLoadingDuringRuntime) && g_engine->canLoadGameStateCurrently();

	Common::Array<SaveInfo> saves;
	int newSlot = -1;
	if (metaEngine) {
		SaveStateList list = metaEngine->listSaves(target.c_str());
		Common::sort(list.begin(), list.end(), SaveStateDescriptorSlotComparator());
		const int autosave = metaEngine->getAutosaveSlot();
		// Thumbnails go to Java as 0xAARRGGBB
		const Graphics::PixelFormat argb(4, 8, 8, 8, 8, 16, 8, 0, 24);
		for (const SaveStateDescriptor &brief : list) {
			SaveInfo info;
			info.slot = brief.getSaveSlot();
			info.description = brief.getDescription();
			info.autosave = info.slot == autosave;
			const SaveStateDescriptor full = metaEngine->querySaveMetaInfos(target.c_str(), info.slot);
			info.date = full.getSaveDate();
			if (!full.getSaveTime().empty())
				info.date += (info.date.empty() ? "" : " ") + full.getSaveTime();
			if (info.description.empty())
				info.description = full.getDescription();
			const Graphics::Surface *thumbnail = full.getThumbnail();
			if (thumbnail && thumbnail->w > 0 && thumbnail->h > 0) {
				Graphics::Surface *converted = thumbnail->convertTo(argb);
				if (converted) {
					info.width = converted->w;
					info.height = converted->h;
					info.pixels.resize(info.width * info.height);
					for (int y = 0; y < info.height; ++y)
						memcpy(&info.pixels[y * info.width], converted->getBasePtr(0, y), info.width * 4);
					converted->free();
					delete converted;
				}
			}
			saves.push_back(info);
		}
		// The slot a new save goes to: the first free one, never the autosave's
		const int maxSlot = metaEngine->getMaximumSaveSlot();
		for (int slot = 0; slot <= maxSlot && newSlot < 0; ++slot) {
			if (slot == autosave)
				continue;
			bool used = false;
			for (const SaveInfo &info : saves)
				used = used || info.slot == slot;
			if (!used)
				newSlot = slot;
		}
	}

	const Common::String title = ConfMan.get("description", target);
	return JNI::duoMenuShow(title.empty() ? target : title, canSave, canLoad, newSlot, saves, message);
}

enum Result {
	kResultResume,
	kResultLoad,
	kResultSave,
	kResultSaveAndQuit,
	kResultMainMenu,
	kResultLauncher
};

// The game is paused behind this while the menu is on the lower display. It also
// runs what the menu asks for, on the engine's thread, between GUI frames.
class PausedDialog : public GUI::Dialog {
public:
	PausedDialog() : GUI::Dialog(0, 0, 10, 10), _result(kResultResume), _slot(-1) {
		const Common::U32String title("Paused");
		const Common::U32String hint("The menu is on the lower screen. Start resumes.");
		const int line = g_gui.getFontHeight() + 4;
		_w = MAX(g_gui.getStringWidth(title), g_gui.getStringWidth(hint)) + 4 * line;
		_w = MIN<int>(_w, g_system->getOverlayWidth() - 2 * line);
		_h = 4 * line;
		_x = (g_system->getOverlayWidth() - _w) / 2;
		_y = (g_system->getOverlayHeight() - _h) / 2;
		new GUI::StaticTextWidget(this, line, line, _w - 2 * line, line, title, Graphics::kTextAlignCenter);
		new GUI::StaticTextWidget(this, line, 2 * line, _w - 2 * line, line, hint, Graphics::kTextAlignCenter,
		                          Common::U32String(), GUI::ThemeEngine::kFontStyleNormal);
	}

	Result result() const { return _result; }
	int slot() const { return _slot; }
	const Common::String &description() const { return _description; }

	void handleTickle() override {
		Request request;
		while (nextRequest(request)) {
			switch (request.command) {
			case kCommandResume:
				finish(kResultResume);
				return;
			case kCommandMainMenu:
				finish(kResultMainMenu);
				return;
			case kCommandLauncher:
				finish(kResultLauncher);
				return;
			case kCommandLoad:
				_slot = request.slot;
				finish(kResultLoad);
				return;
			case kCommandSave:
				// Engines such as SCUMM write the save on their next frame: it happens
				// once the game runs again
				_slot = request.slot;
				_description = request.description;
				finish(kResultSave);
				return;
			case kCommandSaveAndQuit:
				_slot = request.slot;
				_description = request.description;
				finish(kResultSaveAndQuit);
				return;
			case kCommandDelete: {
				MetaEngine *metaEngine = g_engine->getMetaEngine();
				const bool removed = metaEngine && metaEngine->removeSaveState(ConfMan.getActiveDomainName().c_str(), request.slot);
				showMenu(removed ? "Deleted." : "This save can't be deleted.");
				break;
			}
			default:
				break;
			}
		}
		GUI::Dialog::handleTickle();
	}

	// Escape, or a controller's B or Start that reaches the game window, resumes
	void handleKeyDown(Common::KeyState state) override {
		if (state.keycode == Common::KEYCODE_ESCAPE)
			finish(kResultResume);
		else
			GUI::Dialog::handleKeyDown(state);
	}

private:
	void finish(Result result) {
		_result = result;
		close();
	}

	Result _result;
	int _slot;
	Common::String _description;
};

// "Save and quit": the slot being saved to, -1 when there is none
static int quitSlot = -1;
static uint32 quitAsked = 0, quitChecked = 0;

static void returnToLauncher() {
	// As the main menu's "Return to Launcher" does
	Common::Event back;
	back.type = Common::EVENT_RETURN_TO_LAUNCHER;
	g_system->getEventManager()->pushEvent(back);
}

void poll() {
	if (quitSlot < 0)
		return;
	if (!g_engine) {
		quitSlot = -1;
		return;
	}
	const uint32 now = g_system->getMillis();
	if (now - quitChecked < 100)
		return;
	quitChecked = now;
	// The slot was free, so a save in it is the one asked for. Quitting earlier would
	// lose it: SCUMM leaves its loop before it writes a requested save
	MetaEngine *metaEngine = g_engine->getMetaEngine();
	if (metaEngine && metaEngine->querySaveMetaInfos(ConfMan.getActiveDomainName().c_str(), quitSlot).isValid()) {
		quitSlot = -1;
		returnToLauncher();
	} else if (now - quitAsked > 5000) {
		quitSlot = -1;
		g_system->displayMessageOnOSD(Common::U32String("Not saved, so the game is still open"));
	}
}

bool open() {
	if (!g_engine || g_engine->isPaused())
		return false;
	// Engines that can neither save nor load from a menu keep ScummVM's own
	if (!g_engine->hasFeature(Engine::kSupportsSavingDuringRuntime) &&
	    !g_engine->hasFeature(Engine::kSupportsLoadingDuringRuntime))
		return false;

	clearRequests();
	quitSlot = -1;
	if (!showMenu(""))
		return false; // no lower display

	Result result;
	int slot;
	Common::String description;
	{
		PauseToken pause = g_engine->pauseEngine();
		PausedDialog dialog;
		dialog.runModal();
		result = dialog.result();
		slot = dialog.slot();
		description = dialog.description();
	}
	JNI::duoMenuHide();

	switch (result) {
	case kResultLoad: {
		const Common::Error status = g_engine->loadGameState(slot);
		if (status.getCode() != Common::kNoError) {
			GUI::MessageDialog dialog(Common::U32String("Loading failed: " + status.getDesc()));
			dialog.runModal();
		}
		return true;
	}
	case kResultSave:
	case kResultSaveAndQuit: {
		const Common::Error status = g_engine->saveGameState(slot, description);
		if (status.getCode() == Common::kNoError) {
			if (result == kResultSaveAndQuit) {
				quitSlot = slot;
				quitAsked = quitChecked = g_system->getMillis();
			} else
				g_system->displayMessageOnOSD(Common::U32String("Saved"));
		} else {
			GUI::MessageDialog dialog(Common::U32String("Saving failed: " + status.getDesc()));
			dialog.runModal();
		}
		return true;
	}
	case kResultMainMenu:
		return false;
	case kResultLauncher:
		returnToLauncher();
		return true;
	default:
		return true;
	}
}

} // End of namespace DuoMenu
