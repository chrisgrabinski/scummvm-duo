package org.scummvm.scummvm;

import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;

/**
 * ScummVM Duo: shows the lower area of the split game screen on a second
 * display (the lower screen of a dual-screen handheld such as the Retroid
 * Pocket Duo), in a Presentation.
 *
 * The native side draws into the Presentation's surface with the main GL
 * context (backends/graphics/android/lower-display.cpp). It lays the lower area
 * out below the main window, scaled to the main window's width; taps here are
 * sent as mouse clicks at the same place in those coordinates.
 */
class LowerDisplay implements DisplayManager.DisplayListener {

	interface MainSurfaceSize {
		int getMainWidth();
		int getMainHeight();
	}

	private final Activity _activity;
	private final ScummVM _scummvm;
	private final MainSurfaceSize _mainSize;
	private final DisplayManager _displayManager;
	private final Handler _handler = new Handler(Looper.getMainLooper());
	private LowerPresentation _presentation;
	private boolean _started;

	LowerDisplay(Activity activity, ScummVM scummvm, MainSurfaceSize mainSize) {
		_activity = activity;
		_scummvm = scummvm;
		_mainSize = mainSize;
		_displayManager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
	}

	void start() {
		if (_started || _displayManager == null)
			return;
		_started = true;
		_displayManager.registerDisplayListener(this, _handler);
		show();
	}

	void stop() {
		if (!_started)
			return;
		_started = false;
		_displayManager.unregisterDisplayListener(this);
		dismiss();
	}

	private Display findDisplay() {
		final int ownId = _activity.getWindowManager().getDefaultDisplay().getDisplayId();
		for (Display d : _displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
			if (d.getDisplayId() != ownId && d.getState() != Display.STATE_OFF)
				return d;
		}
		return null;
	}

	private void show() {
		final Display display = findDisplay();
		if (_presentation != null && display != null && _presentation.getDisplay().getDisplayId() == display.getDisplayId())
			return;
		dismiss();
		if (display == null)
			return;
		Log.i(ScummVM.LOG_TAG, "Lower display: using display " + display.getDisplayId() + " (" + display.getName() + ")");
		try {
			_presentation = new LowerPresentation(_activity, display);
			_presentation.show();
		} catch (WindowManager.InvalidDisplayException e) {
			Log.w(ScummVM.LOG_TAG, "Lower display: cannot show the presentation", e);
			_presentation = null;
		}
	}

	private void dismiss() {
		if (_presentation != null) {
			_presentation.dismiss();
			_presentation = null;
		}
	}

	@Override
	public void onDisplayAdded(int displayId) {
		if (_started)
			show();
	}

	@Override
	public void onDisplayRemoved(int displayId) {
		if (_presentation != null && _presentation.getDisplay().getDisplayId() == displayId)
			dismiss();
		if (_started)
			show();
	}

	@Override
	public void onDisplayChanged(int displayId) {
	}

	private class LowerPresentation extends Presentation implements SurfaceHolder.Callback, View.OnTouchListener {
		private int _width, _height;

		LowerPresentation(Context context, Display display) {
			super(context, display);
		}

		@Override
		protected void onCreate(Bundle savedInstanceState) {
			super.onCreate(savedInstanceState);
			SurfaceView view = new SurfaceView(getContext());
			view.getHolder().addCallback(this);
			view.setOnTouchListener(this);
			setContentView(view);
		}

		@Override
		public void surfaceCreated(@NonNull SurfaceHolder holder) {
		}

		@Override
		public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
			_width = width;
			_height = height;
			_scummvm.setLowerSurface(holder.getSurface(), width, height);
		}

		@Override
		public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
			_width = _height = 0;
			_scummvm.setLowerSurface(null, 0, 0);
		}

		// A touch is held back until it is clear what it is: a tap (left click), a drag
		// (left button held), or a long press, which is the right click, as in the games'
		// verb coins and default actions
		private final long LONG_PRESS_MS = 450;
		private final android.os.Handler _handler = new android.os.Handler(android.os.Looper.getMainLooper());
		private float _downX, _downY;
		private int _lastX, _lastY;
		private boolean _pressSent, _rightPress;
		private View _touchView;

		private final Runnable _longPress = new Runnable() {
			@Override
			public void run() {
				_pressSent = true;
				_rightPress = true;
				if (_touchView != null)
					_touchView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
				_scummvm.pushEvent(ScummVMEvents.JE_RMB_DOWN, _lastX, _lastY, 0, 0, 0, 0);
			}
		};

		@Override
		public boolean onTouch(View v, MotionEvent e) {
			final int mainWidth = _mainSize.getMainWidth(), mainHeight = _mainSize.getMainHeight();
			if (_width <= 0 || mainWidth <= 0)
				return true;
			// The lower area is laid out below the main window, scaled to its width
			final int x = (int) (e.getX() * mainWidth / _width);
			final int y = mainHeight + (int) (e.getY() * mainWidth / _width);
			_lastX = x;
			_lastY = y;
			final float slop = 12 * v.getResources().getDisplayMetrics().density;
			switch (e.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
				_touchView = v;
				_downX = e.getX();
				_downY = e.getY();
				_pressSent = false;
				_rightPress = false;
				_scummvm.pushEvent(ScummVMEvents.JE_MOUSE_MOVE, x, y, 0, 0, 0, 0);
				_handler.postDelayed(_longPress, LONG_PRESS_MS);
				break;
			case MotionEvent.ACTION_MOVE:
				_scummvm.pushEvent(ScummVMEvents.JE_MOUSE_MOVE, x, y, 0, 0, 0, 0);
				if (!_pressSent && Math.hypot(e.getX() - _downX, e.getY() - _downY) > slop) {
					// A drag: the left button goes down where it started
					_handler.removeCallbacks(_longPress);
					_pressSent = true;
					_scummvm.pushEvent(ScummVMEvents.JE_LMB_DOWN, x, y, 0, 0, 0, 0);
				}
				break;
			case MotionEvent.ACTION_UP:
				_handler.removeCallbacks(_longPress);
				if (!_pressSent) {
					_scummvm.pushEvent(ScummVMEvents.JE_LMB_DOWN, x, y, 0, 0, 0, 0);
					_scummvm.pushEvent(ScummVMEvents.JE_LMB_UP, x, y, 0, 0, 0, 0);
				} else {
					_scummvm.pushEvent(_rightPress ? ScummVMEvents.JE_RMB_UP : ScummVMEvents.JE_LMB_UP, x, y, 0, 0, 0, 0);
				}
				_pressSent = false;
				break;
			case MotionEvent.ACTION_CANCEL:
				_handler.removeCallbacks(_longPress);
				if (_pressSent)
					_scummvm.pushEvent(_rightPress ? ScummVMEvents.JE_RMB_UP : ScummVMEvents.JE_LMB_UP, x, y, 0, 0, 0, 0);
				_pressSent = false;
				break;
			default:
				break;
			}
			return true;
		}
	}
}
