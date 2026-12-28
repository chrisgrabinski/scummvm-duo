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

// ScummVM Duo: a game's interface drawn by the app on the lower display, in a style made
// for that game (OSystem::LowerInterface). What the engine reports goes to Java here; taps
// come back as verb numbers and item indexes. The Java side is LowerInterfaceView.

// As in events.cpp: <time.h>, and Android's log.h, which clashes with the printf override
#define FORBIDDEN_SYMBOL_EXCEPTION_time_h
#define FORBIDDEN_SYMBOL_EXCEPTION_printf

// android.h first: it brings the system headers, which must come before ScummVM's
#include "backends/platform/android/android.h"
#include "backends/platform/android/jni-android.h"

#include "common/events.h"
#include "graphics/surface.h"

void OSystem_Android::setLowerInterface(const LowerInterface &lowerInterface) {
	Common::Array<int> ids;
	Common::Array<Common::U32String> names;
	Common::Array<bool> active;
	for (const LowerInterfaceVerb &verb : lowerInterface.verbs) {
		ids.push_back(verb.id);
		names.push_back(verb.name);
		active.push_back(verb.active);
	}
	JNI::duoInterface(lowerInterface.mode, lowerInterface.game, lowerInterface.sentence, ids, names, active, lowerInterface.itemObjects, lowerInterface.character, lowerInterface.gauges);
}

static void sendLowerInterfaceItems(const Graphics::Surface *image, int pitch, const Common::Rect &cell, bool side) {
	if (!image || pitch <= 0 || cell.isEmpty())
		return;
	const int cells = image->w / pitch;
	const int w = cell.width(), h = cell.height();
	if (cells <= 0 || cell.right > pitch || cell.bottom > image->h)
		return;
	// 0xAARRGGBB, one cell after the other
	Common::Array<uint32> pixels(cells * w * h);
	for (int i = 0; i < cells; i++) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				uint8 a, r, g, b;
				image->format.colorToARGB(image->getPixel(i * pitch + cell.left + x, cell.top + y), a, r, g, b);
				pixels[(i * h + y) * w + x] = ((uint32)a << 24) | (r << 16) | (g << 8) | b;
			}
		}
	}
	JNI::duoInterfaceItems(pixels, w, h, cells, side);
}

void OSystem_Android::setLowerInterfaceItems(const Graphics::Surface *image, int pitch, const Common::Rect &cell) {
	sendLowerInterfaceItems(image, pitch, cell, false);
}

void OSystem_Android::setLowerInterfaceSideItems(const Graphics::Surface *image, int pitch, const Common::Rect &cell) {
	sendLowerInterfaceItems(image, pitch, cell, true);
}

void OSystem_Android::setLowerInterfaceTexts(const Graphics::Surface *image, int rowHeight, const Common::Array<int> &verbIds) {
	if (!image || image->format.bytesPerPixel != 1 || rowHeight <= 0 || image->w <= 0 || image->h < rowHeight)
		return;
	// Empty: transparent, the text: white, the font's shadow: black (the app colours them)
	Common::Array<uint32> pixels(image->w * image->h);
	for (int y = 0; y < image->h; y++) {
		const byte *src = (const byte *)image->getBasePtr(0, y);
		for (int x = 0; x < image->w; x++)
			pixels[y * image->w + x] = src[x] == 0 ? 0 : src[x] == 1 ? 0xFFFFFFFF : 0xFF000000;
	}
	JNI::duoInterfaceTexts(pixels, image->w, image->h, rowHeight, verbIds);
}

void JNI::duoInterface(int mode, const Common::String &gameId, const Common::U32String &sentenceText, const Common::Array<int> &verbIds,
                       const Common::Array<Common::U32String> &verbNames, const Common::Array<bool> &verbActive, const Common::Array<int> &itemObjects, int character,
                       const Common::Array<int> &gauges) {
	JNIEnv *env = JNI::getEnv();
	const jsize count = verbIds.size();
	jclass stringClass = env->FindClass("java/lang/String");
	jintArray ids = env->NewIntArray(count);
	jobjectArray names = env->NewObjectArray(count, stringClass, nullptr);
	jbooleanArray active = env->NewBooleanArray(count);
	for (jsize i = 0; i < count; i++) {
		const jint id = verbIds[i];
		env->SetIntArrayRegion(ids, i, 1, &id);
		jstring name = env->NewStringUTF(verbNames[i].encode().c_str());
		env->SetObjectArrayElement(names, i, name);
		env->DeleteLocalRef(name);
		const jboolean on = verbActive[i];
		env->SetBooleanArrayRegion(active, i, 1, &on);
	}
	jintArray objects = env->NewIntArray(itemObjects.size());
	if (!itemObjects.empty())
		env->SetIntArrayRegion(objects, 0, itemObjects.size(), (const jint *)itemObjects.data());
	jintArray levels = env->NewIntArray(gauges.size());
	if (!gauges.empty())
		env->SetIntArrayRegion(levels, 0, gauges.size(), (const jint *)gauges.data());
	jstring game = env->NewStringUTF(gameId.c_str());
	jstring sentence = env->NewStringUTF(sentenceText.encode().c_str());

	env->CallVoidMethod(_jobj, _MID_duoInterface, (jint)mode, game, sentence, ids, names, active, objects, (jint)character, levels);
	if (env->ExceptionCheck()) {
		LOGE("Error trying to show the lower screen's interface");
		env->ExceptionDescribe();
		env->ExceptionClear();
	}

	env->DeleteLocalRef(sentence);
	env->DeleteLocalRef(game);
	env->DeleteLocalRef(levels);
	env->DeleteLocalRef(objects);
	env->DeleteLocalRef(active);
	env->DeleteLocalRef(names);
	env->DeleteLocalRef(ids);
	env->DeleteLocalRef(stringClass);
}

void JNI::duoInterfaceTexts(const Common::Array<uint32> &pixels, int width, int height, int rowHeight, const Common::Array<int> &verbIds) {
	JNIEnv *env = JNI::getEnv();
	jintArray array = env->NewIntArray(pixels.size());
	env->SetIntArrayRegion(array, 0, pixels.size(), (const jint *)pixels.data());
	jintArray ids = env->NewIntArray(verbIds.size());
	if (!verbIds.empty())
		env->SetIntArrayRegion(ids, 0, verbIds.size(), (const jint *)verbIds.data());
	env->CallVoidMethod(_jobj, _MID_duoInterfaceTexts, array, width, height, rowHeight, ids);
	if (env->ExceptionCheck()) {
		LOGE("Error trying to send the lower screen's texts");
		env->ExceptionDescribe();
		env->ExceptionClear();
	}
	env->DeleteLocalRef(ids);
	env->DeleteLocalRef(array);
}

void JNI::duoInterfaceItems(const Common::Array<uint32> &pixels, int width, int height, int cells, bool side) {
	JNIEnv *env = JNI::getEnv();
	jintArray array = env->NewIntArray(pixels.size());
	env->SetIntArrayRegion(array, 0, pixels.size(), (const jint *)pixels.data());
	env->CallVoidMethod(_jobj, _MID_duoInterfaceItems, array, width, height, cells, (jboolean)side);
	if (env->ExceptionCheck()) {
		LOGE("Error trying to send the lower screen's items");
		env->ExceptionDescribe();
		env->ExceptionClear();
	}
	env->DeleteLocalRef(array);
}

void JNI::duoInterfaceTap(JNIEnv *env, jobject self, jint what, jint id) {
	if (!_ready_for_events || !_system)
		return;
	Common::Event event;
	event.type = Common::EVENT_LOWER_SCREEN_TOUCH;
	event.customType = what;
	event.mouse = Common::Point(id, 0);
	_system->pushEvent(event);
}
