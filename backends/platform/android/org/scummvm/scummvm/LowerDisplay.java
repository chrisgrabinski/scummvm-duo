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
	private volatile boolean _showing;
	private boolean _started;
	// The in-game menu while it is open; shown again when the presentation is recreated
	private app.scummvmduo.frontend.MenuState _menuState;
	// The game's interface drawn in its own style, and its items; shown again when the presentation is recreated
	private app.scummvmduo.frontend.LowerInterfaceState _interfaceState;
	private java.util.List<android.graphics.Bitmap> _interfaceItems = java.util.Collections.emptyList();
	private java.util.List<android.graphics.Bitmap> _interfaceSideItems = java.util.Collections.emptyList();
	private java.util.List<android.graphics.Bitmap> _interfaceTexts = java.util.Collections.emptyList();
	private int[] _interfaceTextIds = new int[0];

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
		_handler.removeCallbacks(_lookAgain);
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
		// Android closes a presentation by itself when its display's size changes: then a new one is needed
		if (_presentation != null && _presentation.isShowing() && display != null
		    && _presentation.getDisplay().getDisplayId() == display.getDisplayId())
			return;
		dismiss();
		if (display == null)
			return;
		Log.i(ScummVM.LOG_TAG, "Lower display: using display " + display.getDisplayId() + " (" + display.getName() + ")");
		try {
			_presentation = new LowerPresentation(_activity, display);
			_presentation.show();
			_showing = true;
			_presentation.lowerInterface().setItems(_interfaceItems);
			_presentation.lowerInterface().setSideItems(_interfaceSideItems);
			_presentation.lowerInterface().setTexts(_interfaceTexts, _interfaceTextIds);
			_presentation.lowerInterface().setState(_interfaceState);
			if (_menuState != null)
				_presentation.menu().show(_menuState);
		} catch (WindowManager.InvalidDisplayException e) {
			Log.w(ScummVM.LOG_TAG, "Lower display: cannot show the presentation", e);
			_presentation = null;
		}
	}

	private void dismiss() {
		_showing = false;
		if (_presentation != null) {
			_presentation.dismiss();
			_presentation = null;
		}
	}

	/** Whether the lower screen is there; any thread. */
	boolean isShowing() {
		return _showing;
	}

	void showMenu(app.scummvmduo.frontend.MenuState state) {
		_menuState = state;
		if (_presentation != null)
			_presentation.menu().show(state);
	}

	void hideMenu() {
		_menuState = null;
		if (_presentation != null)
			_presentation.menu().hide();
	}

	void setInterface(app.scummvmduo.frontend.LowerInterfaceState state) {
		_interfaceState = state;
		if (_presentation != null)
			_presentation.lowerInterface().setState(state);
	}

	void setInterfaceItems(java.util.List<android.graphics.Bitmap> items) {
		_interfaceItems = items;
		if (_presentation != null)
			_presentation.lowerInterface().setItems(items);
	}

	void setInterfaceTexts(java.util.List<android.graphics.Bitmap> rows, int[] verbIds) {
		_interfaceTexts = rows;
		_interfaceTextIds = verbIds;
		if (_presentation != null)
			_presentation.lowerInterface().setTexts(rows, verbIds);
	}

	void setInterfaceSideItems(java.util.List<android.graphics.Bitmap> items) {
		_interfaceSideItems = items;
		if (_presentation != null)
			_presentation.lowerInterface().setSideItems(items);
	}

	/** A key event while the menu is open: true when the menu took it. */
	boolean menuKey(android.view.KeyEvent event) {
		return _presentation != null && _presentation.menu().handleKey(event);
	}

	/** A stick or hat movement: true when the menu took it. */
	boolean menuMotion(android.view.MotionEvent event) {
		return _presentation != null && _presentation.menu().handleMotion(event);
	}

	@Override
	public void onDisplayAdded(int displayId) {
		if (_started)
			show();
	}

	@Override
	public void onDisplayRemoved(int displayId) {
		if (_presentation != null && _presentation.getDisplay().getDisplayId() == displayId) {
			lost();
		}
		if (_started)
			show();
	}

	// The lower screen is gone during the game
	private void lost() {
		dismiss();
		// The in-game menu was on it: ScummVM's own menu takes over on the top screen,
		// so the paused game can still be resumed
		if (_menuState != null) {
			_menuState = null;
			_scummvm.duoMenuCommand(app.scummvmduo.frontend.InGameMenu.MAIN_MENU, -1, null);
		}
	}

	// A display turned on or off, or changed its size. Changes come in bursts, and when the
	// device goes to sleep both screens turn off one after the other: look once they are done
	@Override
	public void onDisplayChanged(int displayId) {
		if (!_started)
			return;
		_handler.removeCallbacks(_lookAgain);
		_handler.postDelayed(_lookAgain, SETTLE_MS);
	}

	private static final long SETTLE_MS = 400;

	private final Runnable _lookAgain = this::lookAgain;

	private void lookAgain() {
		// Asleep: the activity stops, or finds the lower screen as it was
		if (!_started || _activity.getWindowManager().getDefaultDisplay().getState() != Display.STATE_ON)
			return;
		if (_presentation != null && findDisplay() == null)
			lost();
		else
			show();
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
			android.widget.FrameLayout root = new android.widget.FrameLayout(getContext());
			root.addView(view);
			// The game's interface in its own style covers the game's pixels; the menu covers both
			_interface = new app.scummvmduo.frontend.LowerInterfaceView(getContext(), (what, id) -> {
				_scummvm.duoInterfaceTap(what, id);
				return kotlin.Unit.INSTANCE;
			});
			root.addView(_interface);
			_menu = new app.scummvmduo.frontend.InGameMenu(getContext(), (command, slot, description) -> {
				_scummvm.duoMenuCommand(command, slot, description);
				return kotlin.Unit.INSTANCE;
			});
			root.addView(_menu);
			setContentView(root);
			// The whole screen, under the system bars too (a strip at the bottom stayed black).
			// Only after setContentView: before it the window has no decor view and
			// getInsetsController() throws.
			if (getWindow() != null) {
				getWindow().setDecorFitsSystemWindows(false);
				android.view.WindowInsetsController insets = getWindow().getDecorView().getWindowInsetsController();
				if (insets != null) {
					insets.hide(android.view.WindowInsets.Type.systemBars());
					insets.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
				}
			}
			// A touch here would otherwise move key focus to this display (Android 10+), and
			// the controller would no longer reach the game; touches still arrive
			if (getWindow() != null)
				getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
		}

		// Should a key arrive here anyway, it goes to the game's window (and the menu)
		@Override
		public boolean dispatchKeyEvent(@NonNull android.view.KeyEvent event) {
			return _activity.dispatchKeyEvent(event);
		}

		private app.scummvmduo.frontend.InGameMenu _menu;
		private app.scummvmduo.frontend.LowerInterfaceView _interface;

		app.scummvmduo.frontend.LowerInterfaceView lowerInterface() {
			if (_interface == null)
				create(); // onCreate has not run yet
			return _interface;
		}

		app.scummvmduo.frontend.InGameMenu menu() {
			if (_menu == null)
				create(); // onCreate has not run yet
			return _menu;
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
