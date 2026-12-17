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

// See android-graphics.cpp for why these are needed on Android
#define FORBIDDEN_SYMBOL_EXCEPTION_time_h
#define FORBIDDEN_SYMBOL_EXCEPTION_printf

#include <EGL/egl.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <pthread.h>
#include <time.h>

#include "backends/graphics/android/lower-display.h"

#define LOWER_LOG(...) __android_log_print(ANDROID_LOG_INFO, "ScummVM", __VA_ARGS__)

namespace AndroidLowerDisplay {

namespace {

pthread_mutex_t g_mutex = PTHREAD_MUTEX_INITIALIZER;
pthread_cond_t g_cond = PTHREAD_COND_INITIALIZER;

// Handed over by the UI thread, guarded by g_mutex
ANativeWindow *g_pendingWindow = nullptr;
int g_pendingWidth = 0, g_pendingHeight = 0;
bool g_pending = false;

// Owned by the ScummVM thread
ANativeWindow *g_window = nullptr;
EGLSurface g_surface = EGL_NO_SURFACE;
int g_width = 0, g_height = 0;

// The main surface, to go back to after a lower frame
EGLDisplay g_display = EGL_NO_DISPLAY;
EGLContext g_context = EGL_NO_CONTEXT;
EGLSurface g_mainDraw = EGL_NO_SURFACE, g_mainRead = EGL_NO_SURFACE;

void destroySurface() {
	if (g_surface != EGL_NO_SURFACE) {
		EGLDisplay display = eglGetCurrentDisplay();
		eglDestroySurface(display, g_surface);
		g_surface = EGL_NO_SURFACE;
	}
	if (g_window) {
		ANativeWindow_release(g_window);
		g_window = nullptr;
	}
	g_width = g_height = 0;
}

bool createSurface(ANativeWindow *window) {
	EGLDisplay display = eglGetCurrentDisplay();
	EGLContext context = eglGetCurrentContext();
	if (display == EGL_NO_DISPLAY || context == EGL_NO_CONTEXT)
		return false;

	// The lower surface must use the main context's config to share it
	EGLint configId = 0;
	eglQueryContext(display, context, EGL_CONFIG_ID, &configId);
	const EGLint attribs[] = { EGL_CONFIG_ID, configId, EGL_NONE };
	EGLConfig config;
	EGLint count = 0;
	if (!eglChooseConfig(display, attribs, &config, 1, &count) || count < 1) {
		LOWER_LOG("Lower display: no EGL config 0x%x", eglGetError());
		return false;
	}

	EGLint format = 0;
	eglGetConfigAttrib(display, config, EGL_NATIVE_VISUAL_ID, &format);
	ANativeWindow_setBuffersGeometry(window, 0, 0, format);

	g_surface = eglCreateWindowSurface(display, config, window, nullptr);
	if (g_surface == EGL_NO_SURFACE) {
		LOWER_LOG("Lower display: eglCreateWindowSurface failed 0x%x", eglGetError());
		return false;
	}
	return true;
}

} // End of anonymous namespace

void setSurface(JNIEnv *env, jobject self, jobject surface, jint width, jint height) {
	ANativeWindow *window = surface ? ANativeWindow_fromSurface(env, surface) : nullptr;

	pthread_mutex_lock(&g_mutex);
	if (g_pendingWindow)
		ANativeWindow_release(g_pendingWindow);
	g_pendingWindow = window;
	g_pendingWidth = window ? width : 0;
	g_pendingHeight = window ? height : 0;
	g_pending = true;

	// When the surface goes away, wait (briefly) until the ScummVM thread has
	// stopped drawing into it, as Android destroys it when this call returns
	if (!window) {
		struct timespec deadline;
		clock_gettime(CLOCK_REALTIME, &deadline);
		deadline.tv_nsec += 500 * 1000 * 1000;
		if (deadline.tv_nsec >= 1000 * 1000 * 1000) {
			deadline.tv_sec++;
			deadline.tv_nsec -= 1000 * 1000 * 1000;
		}
		while (g_pending) {
			if (pthread_cond_timedwait(&g_cond, &g_mutex, &deadline) != 0)
				break;
		}
	}
	pthread_mutex_unlock(&g_mutex);
}

bool update(int &width, int &height) {
	pthread_mutex_lock(&g_mutex);
	if (!g_pending) {
		pthread_mutex_unlock(&g_mutex);
		return false;
	}
	ANativeWindow *window = g_pendingWindow;
	const int w = g_pendingWidth, h = g_pendingHeight;
	g_pendingWindow = nullptr;
	g_pending = false;

	if (window != g_window || w != g_width || h != g_height) {
		destroySurface();
		if (window) {
			if (createSurface(window)) {
				g_window = window;
				g_width = w;
				g_height = h;
				LOWER_LOG("Lower display: %dx%d", w, h);
			} else {
				ANativeWindow_release(window);
			}
		}
	} else if (window) {
		// Same window again: drop the extra reference
		ANativeWindow_release(window);
	}

	pthread_cond_broadcast(&g_cond);
	pthread_mutex_unlock(&g_mutex);

	width = g_width;
	height = g_height;
	return true;
}

bool beginFrame() {
	if (g_surface == EGL_NO_SURFACE)
		return false;

	g_display = eglGetCurrentDisplay();
	g_context = eglGetCurrentContext();
	g_mainDraw = eglGetCurrentSurface(EGL_DRAW);
	g_mainRead = eglGetCurrentSurface(EGL_READ);
	if (!eglMakeCurrent(g_display, g_surface, g_surface, g_context)) {
		LOWER_LOG("Lower display: eglMakeCurrent failed 0x%x", eglGetError());
		return false;
	}
	// Do not wait for a second vertical sync in each frame
	eglSwapInterval(g_display, 0);
	return true;
}

void endFrame() {
	eglSwapBuffers(g_display, g_surface);
	eglMakeCurrent(g_display, g_mainDraw, g_mainRead, g_context);
}

void release() {
	pthread_mutex_lock(&g_mutex);
	destroySurface();
	pthread_cond_broadcast(&g_cond);
	pthread_mutex_unlock(&g_mutex);
}

} // End of namespace AndroidLowerDisplay
