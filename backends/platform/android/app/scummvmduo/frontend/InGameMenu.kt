package app.scummvmduo.frontend

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.FocusFinder
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import org.scummvm.scummvm.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A save as the in-game menu lists it. */
class SaveSlot(val slot: Int, val description: String, val date: String, val autosave: Boolean, val thumbnail: Bitmap?)

/** What the native side reports when the menu opens (see duo-menu.cpp). */
class MenuState(
	val title: String,
	val canSave: Boolean,
	val canLoad: Boolean,
	/** The slot a new save goes to; -1 when every slot is taken. */
	val newSlot: Int,
	val saves: List<SaveSlot>,
	/** The result of the last action ("Saved."), or empty. */
	val message: String,
)

/**
 * ScummVM Duo: the in-game menu on the lower screen. Resume, save, load,
 * ScummVM's own menu and back to the library, in the library's theme.
 *
 * The lower screen's window never has key focus, so the activity hands the
 * controller's keys to [handleKey] while the menu is open: the D-pad moves the
 * focus, A presses, B and Start resume.
 */
class InGameMenu(context: Context, private val send: (command: Int, slot: Int, description: String?) -> Unit) : FrameLayout(context) {

	companion object {
		// Keep in step with DuoMenu::Command in duo-menu.h
		const val RESUME = 0
		const val SAVE = 1
		const val LOAD = 2
		const val MAIN_MENU = 3
		const val LAUNCHER = 4
		const val DELETE = 5
	}

	private val theme = ThemePreference.load(context)
	private val regular = context.resources.getFont(R.font.geist_regular)
	private val medium = context.resources.getFont(R.font.geist_medium)
	private val semibold = context.resources.getFont(R.font.geist_semibold)
	private val pixel = context.resources.getFont(R.font.geist_pixel_square)
	private val density = resources.displayMetrics.density

	private val content = LinearLayout(context).apply {
		orientation = LinearLayout.VERTICAL
		setPadding(dp(28), dp(24), dp(28), dp(24))
	}
	private val scroll = ScrollView(context).apply {
		isFillViewport = true
		addView(content)
	}

	/** Keys pressed while the menu was open; their releases are the menu's too. */
	private val pressed = mutableSetOf<Int>()

	/** The button that asks to be pressed again before it acts (overwrite, delete). */
	private var armed: TextView? = null

	init {
		setBackgroundColor(theme.background.toArgb())
		addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
		visibility = GONE
		isClickable = true // the game under it gets no touches
	}

	val isOpen: Boolean get() = visibility == VISIBLE

	fun show(state: MenuState) {
		val wasOpen = isOpen
		val focusedTag = findFocus()?.tag
		armed = null
		content.removeAllViews()

		// Title
		content.addView(TextView(context).apply {
			text = "Paused"
			typeface = pixel
			textSize = 22f
			setTextColor(theme.heading.toArgb())
		})
		content.addView(TextView(context).apply {
			text = state.title
			typeface = semibold
			textSize = 20f
			setTextColor(theme.text.toArgb())
			maxLines = 1
			ellipsize = TextUtils.TruncateAt.END
			setPadding(0, dp(2), 0, dp(16))
		})

		// The main actions
		val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
		actions.addView(button("Resume", "resume", primary = true) { send(RESUME, -1, null) })
		if (state.canSave && state.newSlot >= 0)
			actions.addView(button("Save new", "new") { send(SAVE, state.newSlot, newDescription()) })
		actions.addView(button("ScummVM menu", "gmm") { send(MAIN_MENU, -1, null) })
		actions.addView(button("Quit to library", "quit", confirm = "Quit? Unsaved progress is lost") { send(LAUNCHER, -1, null) })
		content.addView(HorizontalRow(context, actions))

		if (state.message.isNotEmpty())
			content.addView(TextView(context).apply {
				text = state.message
				typeface = medium
				textSize = 15f
				setTextColor(theme.accent.toArgb())
				setPadding(0, dp(12), 0, 0)
			})

		// The saves, newest slot first
		content.addView(TextView(context).apply {
			text = if (state.saves.isEmpty()) "No saves yet." else "Saves"
			typeface = medium
			textSize = 15f
			setTextColor(theme.muted.toArgb())
			setPadding(0, dp(22), 0, dp(8))
		})
		for (save in state.saves.sortedByDescending { it.slot })
			content.addView(saveRow(save, state))

		visibility = VISIBLE
		// Focus: where it was before an action, else Resume
		val target = (if (wasOpen && focusedTag != null) findViewWithTag<View>(focusedTag) else null)
			?: findViewWithTag<View>("resume")
		target?.requestFocus()
	}

	fun hide() {
		visibility = GONE
		armed = null
		content.removeAllViews()
	}

	/** A controller key while the menu is open; true when the menu used it. */
	fun handleKey(event: KeyEvent): Boolean {
		val down = event.action == KeyEvent.ACTION_DOWN
		// A key released after the menu opened, pressed before (Start): the game gets the release
		if (!down && !pressed.remove(event.keyCode))
			return false
		if (!isOpen)
			return false
		if (down)
			pressed.add(event.keyCode)
		val direction = when (event.keyCode) {
			KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
			KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
			KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
			KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT
			else -> 0
		}
		if (direction != 0) {
			if (down) {
				val focused = findFocus()
				val next = if (focused == null) findViewWithTag<View>("resume")
					else FocusFinder.getInstance().findNextFocus(this, focused, direction)
				next?.requestFocus()
				next?.let { scroll.requestChildRectangleOnScreen(content, rectOf(it), false) }
			}
			return true
		}
		when (event.keyCode) {
			KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
				if (down && event.repeatCount == 0)
					findFocus()?.performClick()
				return true
			}
			KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_START,
			KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_ESCAPE -> {
				if (down && event.repeatCount == 0)
					send(RESUME, -1, null)
				return true
			}
		}
		// Everything else stays away from the paused game
		return true
	}

	// The position of a view inside the scrolled content
	private fun rectOf(view: View): android.graphics.Rect {
		val rect = android.graphics.Rect(0, 0, view.width, view.height)
		content.offsetDescendantRectToMyCoords(view, rect)
		rect.inset(0, -dp(24))
		return rect
	}

	private fun saveRow(save: SaveSlot, state: MenuState): View {
		val row = LinearLayout(context).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER_VERTICAL
			setPadding(dp(12), dp(10), dp(12), dp(10))
			background = GradientDrawable().apply {
				setColor(theme.surface.toArgb())
				cornerRadius = dp(14).toFloat()
			}
		}
		row.addView(ImageView(context).apply {
			if (save.thumbnail != null)
				setImageBitmap(save.thumbnail)
			else
				setBackgroundColor(theme.background.toArgb())
			scaleType = ImageView.ScaleType.FIT_CENTER
			background = GradientDrawable().apply { setColor(0xFF000000.toInt()); cornerRadius = dp(6).toFloat() }
			clipToOutline = true
		}, LinearLayout.LayoutParams(dp(128), dp(80)))

		val text = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(14), 0, dp(8), 0)
		}
		text.addView(TextView(context).apply {
			this.text = save.description.ifEmpty { "Untitled" }
			typeface = medium
			textSize = 16f
			setTextColor(theme.text.toArgb())
			maxLines = 1
			ellipsize = TextUtils.TruncateAt.END
		})
		text.addView(TextView(context).apply {
			this.text = listOfNotNull(if (save.autosave) "Autosave" else "Slot ${save.slot}", save.date.ifEmpty { null }).joinToString(" · ")
			typeface = regular
			textSize = 13f
			setTextColor(theme.muted.toArgb())
		})
		row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

		if (state.canLoad)
			row.addView(button("Load", "load:${save.slot}", small = true) { send(LOAD, save.slot, null) })
		if (state.canSave && !save.autosave)
			row.addView(button("Save here", "save:${save.slot}", small = true, confirm = "Overwrite?") {
				send(SAVE, save.slot, newDescription())
			})
		row.addView(button("Delete", "delete:${save.slot}", small = true, confirm = "Delete?") { send(DELETE, save.slot, null) })

		return LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(0, 0, 0, dp(10))
			addView(row)
		}
	}

	private fun newDescription(): String = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date())

	// A pill button that shows its focus; with [confirm] it asks to be pressed again
	private fun button(label: String, tag: String, primary: Boolean = false, small: Boolean = false,
			confirm: String? = null, action: () -> Unit): TextView {
		val pill = GradientDrawable().apply { cornerRadius = dp(100).toFloat() }
		return TextView(context).apply {
			this.tag = tag
			text = label
			typeface = medium
			textSize = if (small) 14f else 16f
			gravity = Gravity.CENTER
			isFocusable = true
			isFocusableInTouchMode = false
			maxLines = 1
			setPadding(dp(if (small) 14 else 20), dp(if (small) 9 else 12), dp(if (small) 14 else 20), dp(if (small) 9 else 12))
			background = pill
			layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
				.apply { marginStart = dp(if (small) 8 else 0); marginEnd = dp(if (small) 0 else 10) }

			fun paint() {
				val focused = isFocused
				pill.setColor(when {
					primary || focused -> theme.accent.toArgb()
					else -> theme.surfaceHigh.toArgb()
				})
				pill.setStroke(dp(2), if (focused && primary) theme.text.toArgb() else 0)
				setTextColor(if (primary || focused) theme.onAccent.toArgb() else theme.text.toArgb())
			}
			paint()
			setOnFocusChangeListener { _, has ->
				if (!has && armed == this) {
					armed = null
					text = label
				}
				paint()
			}
			setOnClickListener {
				if (confirm != null && armed != this) {
					armed?.let { it.text = it.getTag(R.id.duo_menu_label) as? String ?: it.text }
					armed = this
					text = confirm
				} else {
					armed = null
					action()
				}
			}
			setTag(R.id.duo_menu_label, label)
		}
	}

	private fun dp(value: Int) = (value * density).toInt()

	// The main actions in one line that scrolls sideways when the screen is narrow
	private class HorizontalRow(context: Context, child: View) : android.widget.HorizontalScrollView(context) {
		init {
			isHorizontalScrollBarEnabled = false
			addView(child)
		}
	}
}
