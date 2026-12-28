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

#ifndef BACKENDS_PLATFORM_ANDROID_DUO_MENU_H
#define BACKENDS_PLATFORM_ANDROID_DUO_MENU_H

#include <jni.h>

#include "common/array.h"
#include "common/events.h"
#include "common/str.h"

/**
 * ScummVM Duo: the in-game menu on the lower display. The menu key (Start,
 * Menu) pauses the game behind a small "Paused" dialog on the top screen while
 * the Java side shows the saves on the lower screen; what the user picks there
 * comes back through command() and is carried out on the engine's thread.
 * Without a lower display, or for an engine that can neither save nor load
 * from a menu, ScummVM's own main menu opens as before.
 */
namespace DuoMenu {

enum Command {
	kCommandResume = 0,
	kCommandSave = 1,     // slot, description
	kCommandLoad = 2,     // slot
	kCommandMainMenu = 3, // ScummVM's own menu
	kCommandLauncher = 4, // back to the library
	kCommandDelete = 5,   // slot
	kCommandSaveAndQuit = 6 // slot (a free one), description; back to the library once the save is written
};

/** A save as the menu shows it. */
struct SaveInfo {
	int slot = -1;
	Common::String description;
	Common::String date;
	bool autosave = false;
	int width = 0, height = 0;
	Common::Array<uint32> pixels; // 0xAARRGGBB
};

/** JNI: ScummVM.duoMenuCommand(int command, int slot, String description). */
void command(JNIEnv *env, jobject self, jint cmd, jint slot, jstring description);

/**
 * Opens the menu for the main menu event (default-events.cpp). False when it
 * isn't shown (no lower display, an engine without saving and loading, or
 * "ScummVM menu" picked in it): ScummVM's own menu opens then.
 */
bool open();

/**
 * Called for every event poll: goes back to the library once the save that
 * "Save and quit" asked for is written (SCUMM saves on its next frame).
 */
void poll();

} // End of namespace DuoMenu

#endif
