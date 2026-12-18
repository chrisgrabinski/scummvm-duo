package app.scummvmduo.frontend

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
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

		private const val DESCRIPTION_FORMAT = "d MMM yyyy, HH:mm"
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
		val selectedTag = selected?.tag
		armed = null
		selected = null
		rows.clear()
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
		rows.add(mutableListOf())
		actions.addView(button("Resume", "resume") { send(RESUME, -1, null) })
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
		// The selection: where it was before an action, else Resume
		val target = (if (wasOpen && selectedTag != null) findViewWithTag<TextView>(selectedTag) else null)
			?: findViewWithTag<TextView>("resume")
		select(target)
	}

	// The buttons by line (the main actions, then one line per save) and the one the
	// controller has selected. The menu keeps its own selection: in touch mode Android
	// gives no focus to buttons that should react to the first tap
	private val rows = mutableListOf<MutableList<TextView>>()
	private var selected: TextView? = null

	private fun select(button: TextView?) {
		val old = selected
		selected = button
		if (old != null && old != button && armed == old) {
			armed = null
			old.text = old.getTag(R.id.duo_menu_label) as? String ?: old.text
		}
		(old?.getTag(R.id.duo_menu_paint) as? () -> Unit)?.invoke()
		(button?.getTag(R.id.duo_menu_paint) as? () -> Unit)?.invoke()
		button?.post { scroll.requestChildRectangleOnScreen(content, rectOf(button), false) }
	}

	private fun move(keyCode: Int) {
		val current = selected
		val row = rows.indexOfFirst { current in it }
		if (current == null || row < 0) {
			select(rows.firstOrNull()?.firstOrNull())
			return
		}
		val col = rows[row].indexOf(current)
		when (keyCode) {
			KeyEvent.KEYCODE_DPAD_LEFT -> rows[row].getOrNull(col - 1)?.let { select(it) }
			KeyEvent.KEYCODE_DPAD_RIGHT -> rows[row].getOrNull(col + 1)?.let { select(it) }
			KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
				val target = rows.getOrNull(if (keyCode == KeyEvent.KEYCODE_DPAD_UP) row - 1 else row + 1) ?: return
				// Into a save's line: its first button (Load); between saves: the same column
				val sameKind = (row == 0) == (rows.indexOf(target) == 0)
				select(target.getOrNull(if (sameKind) minOf(col, target.size - 1) else 0) ?: return)
			}
		}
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
		when (event.keyCode) {
			KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
				if (down)
					move(event.keyCode)
				return true
			}
			KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
				if (down && event.repeatCount == 0)
					selected?.performClick()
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
			// Saves made here are named after their date already
			val date = save.date.ifEmpty { null }?.takeUnless { save.description == newDescriptionOf(it) }
			this.text = listOfNotNull(if (save.autosave) "Autosave" else "Slot ${save.slot}", date).joinToString(" · ")
			typeface = regular
			textSize = 13f
			setTextColor(theme.muted.toArgb())
		})
		row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

		rows.add(mutableListOf())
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

	private fun newDescription(): String = SimpleDateFormat(DESCRIPTION_FORMAT, Locale.getDefault()).format(Date())

	// The name a save made here at the date ScummVM reports ("2026-12-18 00:48") would have
	private fun newDescriptionOf(date: String): String? = runCatching {
		SimpleDateFormat(DESCRIPTION_FORMAT, Locale.getDefault())
			.format(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(date)!!)
	}.getOrNull()

	// A pill button that shows when it is selected; with [confirm] it asks to be pressed
	// again. It joins the last line of [rows]
	private fun button(label: String, tag: String, small: Boolean = false,
			confirm: String? = null, action: () -> Unit): TextView {
		val pill = GradientDrawable().apply { cornerRadius = dp(100).toFloat() }
		return TextView(context).apply {
			this.tag = tag
			text = label
			typeface = medium
			textSize = if (small) 14f else 16f
			gravity = Gravity.CENTER
			maxLines = 1
			setPadding(dp(if (small) 14 else 20), dp(if (small) 9 else 12), dp(if (small) 14 else 20), dp(if (small) 9 else 12))
			background = pill
			layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
				.apply { marginStart = dp(if (small) 8 else 0); marginEnd = dp(if (small) 0 else 10) }

			val paint = {
				val on = selected == this
				pill.setColor(if (on) theme.accent.toArgb() else theme.surfaceHigh.toArgb())
				setTextColor(if (on) theme.onAccent.toArgb() else theme.text.toArgb())
			}
			setTag(R.id.duo_menu_paint, paint)
			paint()
			rows.lastOrNull()?.add(this)
			setOnClickListener {
				// A tap selects too, so a confirmation stays on the button tapped
				if (selected != this)
					select(this)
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
