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

#ifndef BACKENDS_GRAPHICS_ANDROID_LOWER_DISPLAY_H
#define BACKENDS_GRAPHICS_ANDROID_LOWER_DISPLAY_H

#include <jni.h>

/**
 * ScummVM Duo: a second physical display (the lower screen of a dual-screen
 * handheld), shown by the Java side in an Android Presentation.
 *
 * The UI thread hands over the Presentation's Surface with setSurface(). The
 * ScummVM thread, which owns the GL context, picks it up with update(), makes
 * an EGL window surface for it on the same context, and draws into it with
 * beginFrame() / endFrame() after the main surface has been swapped.
 */
namespace AndroidLowerDisplay {

/** JNI: ScummVM.setLowerSurface(Surface, int, int). A null surface removes the display. */
void setSurface(JNIEnv *env, jobject self, jobject surface, jint width, jint height);

/**
 * On the ScummVM thread: applies a pending change. Returns true when the size
 * changed, and fills width and height (0 x 0 when there is no lower display).
 */
bool update(int &width, int &height);

/** On the ScummVM thread: makes the lower surface current. False if there is none. */
bool beginFrame();

/** Swaps the lower surface and makes the main surface current again. */
void endFrame();

/** On the ScummVM thread, before the GL context goes away: drops the EGL surface. */
void release();

} // End of namespace AndroidLowerDisplay

#endif
