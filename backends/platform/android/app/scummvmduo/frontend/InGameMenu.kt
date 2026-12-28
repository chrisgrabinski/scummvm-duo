package app.scummvmduo.frontend

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import org.scummvm.scummvm.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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
 * ScummVM Duo: the in-game menu on the lower screen, in the library's theme. What to
 * do is on the left (resume, save, ScummVM's own menu, quit), the saves are pictures
 * on the right, newest first. A press on a save loads it, Y or a long press offers
 * the rest; whatever loses progress asks first.
 *
 * The lower screen's window never has key focus, so the activity hands the
 * controller to [handleKey] and [handleMotion] while the menu is open.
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
		const val SAVE_AND_QUIT = 6

		private const val DESCRIPTION_FORMAT = "d MMM yyyy, HH:mm"
		private const val COLUMNS = 2
		private const val DANGER = 0xFFFF9B8C.toInt()

		private const val FADE_MS = 120L
		private const val TOAST_MS = 1600L
		private const val REPEAT_FIRST_MS = 380L
		private const val REPEAT_MS = 110L
	}

	/** Something the controller can select: a button or a save. */
	private class Target(val id: String, val view: View, val paint: (selected: Boolean) -> Unit, val press: () -> Unit)

	/** A choice in a panel. */
	private class Choice(val label: String, val danger: Boolean = false, val action: () -> Unit)

	private val theme = ThemePreference.load(context)
	private val regular = context.resources.getFont(R.font.geist_regular)
	private val medium = context.resources.getFont(R.font.geist_medium)
	private val semibold = context.resources.getFont(R.font.geist_semibold)
	private val pixel = context.resources.getFont(R.font.geist_pixel_square)
	private val density = resources.displayMetrics.density

	// Not the view's own postDelayed(), which waits until the view is attached
	private val timer = Handler(Looper.getMainLooper())

	private val page = FrameLayout(context)
	private val hints = LinearLayout(context).apply {
		orientation = LinearLayout.HORIZONTAL
		gravity = Gravity.CENTER_VERTICAL
	}
	private val toast = label("", medium, 15f, theme.background.toArgb()).apply {
		background = rounded(theme.text.toArgb(), 99)
		setPadding(dp(18), dp(9), dp(18), dp(9))
		visibility = GONE
	}
	private val hideToast = Runnable { toast.visibility = GONE }

	private var state: MenuState? = null
	private var saves = emptyList<SaveSlot>()

	// The menu keeps its own selection: in touch mode Android gives no focus to buttons
	// that should react to the first tap
	private var actions = emptyList<Target>()
	private var tiles = emptyList<Target>()
	private var choices = emptyList<Target>()
	private var selected: Target? = null
	private var selectedChoice: Target? = null
	private var lastAction: Target? = null
	private var lastTile: Target? = null

	private var scroll: ScrollView? = null
	private var panel: View? = null

	/** Keys pressed while the menu was open; their releases are the menu's too. */
	private val pressed = mutableSetOf<Int>()

	/** The direction the stick is held in, as a D-pad key; 0 for none. */
	private var stick = 0
	private val repeatStick = object : Runnable {
		override fun run() {
			if (!isOpen || stick == 0)
				return
			move(stick)
			timer.postDelayed(this, REPEAT_MS)
		}
	}

	var isOpen = false
		private set

	init {
		setBackgroundColor(theme.background.toArgb())
		addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
		addView(toast, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
			.apply { bottomMargin = dp(54) })
		visibility = GONE
		isClickable = true // the game under it gets no touches
	}

	// Opening and closing

	fun show(state: MenuState) {
		val wasOpen = isOpen
		this.state = state
		// The dates are "2026-12-18 00:48": they sort as text
		saves = state.saves.sortedWith(compareByDescending<SaveSlot> { it.date }.thenByDescending { it.slot })
		closePanel()
		build(state)
		// After a delete: the newest save; else Resume
		select(if (wasOpen) tiles.firstOrNull() ?: actions.first() else actions.first())

		isOpen = true
		visibility = VISIBLE
		animate().cancel()
		if (!wasOpen) {
			toast.visibility = GONE
			alpha = 0f
			animate().alpha(1f).setDuration(FADE_MS).start()
		} else
			alpha = 1f
		if (state.message.isNotEmpty())
			say(state.message)
	}

	fun hide() {
		if (!isOpen)
			return
		isOpen = false
		stick = 0
		timer.removeCallbacks(repeatStick)
		animate().cancel()
		animate().alpha(0f).setDuration(FADE_MS).withEndAction {
			if (!isOpen) {
				visibility = GONE
				closePanel()
				page.removeAllViews()
				state = null
				saves = emptyList()
				actions = emptyList()
				tiles = emptyList()
				selected = null
			}
		}.start()
	}

	private fun build(state: MenuState) {
		val column = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(20), dp(18), dp(20), 0)
		}
		column.addView(LinearLayout(context).apply {
			orientation = LinearLayout.HORIZONTAL
			gravity = Gravity.CENTER_VERTICAL
			setPadding(0, 0, 0, dp(14))
			addView(label("Paused", pixel, 22f, theme.heading.toArgb()))
			addView(label(state.title, semibold, 16f, theme.text.toArgb()).apply { setPadding(dp(12), 0, 0, 0) })
		})
		val panes = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
		panes.addView(actionsPane(state), LinearLayout.LayoutParams(dp(184), ViewGroup.LayoutParams.MATCH_PARENT))
		panes.addView(savesPane(state), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
			.apply { marginStart = dp(20) })
		column.addView(panes, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
		(hints.parent as? ViewGroup)?.removeView(hints)
		column.addView(hints, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
		page.removeAllViews()
		page.addView(column)
	}

	private fun actionsPane(state: MenuState): View {
		val pane = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
		val resume = button("resume", "Resume", primary = true) { command(RESUME) }
		val problem = saveProblem(state)
		val save = button("save", "Save", note = problem ?: "New save", enabled = problem == null) { saveNew() }
		val menu = button("menu", "ScummVM menu") { command(MAIN_MENU) }
		val quit = button("quit", "Quit") { askQuit() }
		actions = listOf(resume, save, menu, quit)
		for (target in listOf(resume, save, menu))
			pane.addView(target.view, buttonLayout())
		pane.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f)) // Quit stays apart, at the bottom
		pane.addView(quit.view, buttonLayout().apply { bottomMargin = 0 })
		return pane
	}

	private fun savesPane(state: MenuState): View {
		if (saves.isEmpty()) {
			tiles = emptyList()
			scroll = null
			return label("No saves yet", regular, 16f, theme.muted.toArgb()).apply { gravity = Gravity.CENTER }
		}
		val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
		tiles = saves.map { tile(it, state) }
		for (line in tiles.chunked(COLUMNS)) {
			val row = LinearLayout(context).apply {
				orientation = LinearLayout.HORIZONTAL
				isBaselineAligned = false
			}
			for (i in 0 until COLUMNS)
				// The gap beside a last, single save is MATCH_PARENT as well: with any other
				// height the row would take only the gap's, 0, and hide the save
				row.addView(line.getOrNull(i)?.view ?: Space(context),
					LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
						.apply { marginStart = if (i > 0) dp(12) else 0 })
			grid.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
				.apply { bottomMargin = dp(12) })
		}
		return ScrollView(context).apply {
			isVerticalScrollBarEnabled = false
			// Shows that there are more saves above or below
			isVerticalFadingEdgeEnabled = true
			setFadingEdgeLength(dp(40))
			addView(grid)
			scroll = this
		}
	}

	// What the menu does

	private fun command(command: Int, slot: Int = -1, description: String? = null) {
		if (isOpen)
			send(command, slot, description)
	}

	/** Why a new save can't be made; null when it can. */
	private fun saveProblem(state: MenuState): String? = when {
		!state.canSave -> "Can't save right now"
		state.newSlot < 0 -> "All slots are used"
		else -> null
	}

	private fun saveNew() {
		val state = state ?: return
		val problem = saveProblem(state)
		if (problem != null)
			say(problem)
		else
			command(SAVE, state.newSlot, newDescription())
	}

	private fun askLoad(save: SaveSlot) {
		if (state?.canLoad != true) {
			say("Can't load right now")
			return
		}
		openPanel("Load this save?", "${nameOf(save)}. Anything since your last save is lost.", save,
			listOf(Choice("Load") { command(LOAD, save.slot) }, cancel()))
	}

	private fun openOptions(save: SaveSlot) {
		val state = state ?: return
		val list = mutableListOf<Choice>()
		if (state.canLoad)
			list.add(Choice("Load") { askLoad(save) })
		if (state.canSave && !save.autosave)
			list.add(Choice("Overwrite") {
				openPanel("Overwrite this save?", "${nameOf(save)} is replaced by where you are now.", save,
					listOf(Choice("Overwrite", danger = true) { command(SAVE, save.slot, newDescription()) }, cancel()))
			})
		list.add(Choice("Delete", danger = true) {
			openPanel("Delete this save?", "${nameOf(save)}. This can't be undone.", save,
				listOf(Choice("Delete", danger = true) { command(DELETE, save.slot) }, cancel()))
		})
		list.add(cancel())
		openPanel(if (save.autosave) "Autosave" else "Save options", nameOf(save), save, list, first = 0)
	}

	private fun askQuit() {
		val state = state ?: return
		val problem = saveProblem(state)
		val list = mutableListOf<Choice>()
		if (problem == null)
			list.add(Choice("Save and quit") { command(SAVE_AND_QUIT, state.newSlot, newDescription()) })
		list.add(Choice("Quit without saving", danger = true) { command(LAUNCHER) })
		list.add(cancel())
		openPanel("Quit to the library?",
			if (problem == null) "Save first, or lose anything since your last save."
			else "$problem. Anything since your last save is lost.", null, list)
	}

	private fun cancel() = Choice("Cancel") { closePanel() }

	// The panel over the menu that asks

	private fun openPanel(title: String, text: String, save: SaveSlot?, list: List<Choice>, first: Int = list.size - 1) {
		closePanel()
		val box = LinearLayout(context).apply {
			orientation = LinearLayout.HORIZONTAL
			setPadding(dp(20), dp(20), dp(20), dp(20))
			background = rounded(theme.background.toArgb(), 20).apply { setStroke(dp(2), theme.surfaceHigh.toArgb()) }
			isClickable = true // only a tap beside it closes the panel
		}
		if (save != null)
			box.addView(picture(save), LinearLayout.LayoutParams(dp(180), ViewGroup.LayoutParams.WRAP_CONTENT)
				.apply { marginEnd = dp(18) })
		val side = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
		side.addView(label(title, semibold, 20f, theme.text.toArgb(), lines = 2))
		side.addView(label(text, regular, 15f, theme.text.toArgb(), lines = 4).apply { setPadding(0, dp(6), 0, dp(14)) })
		choices = list.mapIndexed { i, choice -> button("choice$i", choice.label, danger = choice.danger, action = choice.action) }
		choices.forEachIndexed { i, target ->
			side.addView(target.view, buttonLayout().apply { if (i == choices.size - 1) bottomMargin = 0 })
		}
		box.addView(side, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

		val veil = FrameLayout(context).apply {
			setBackgroundColor(0xAA000000.toInt())
			setOnClickListener { closePanel() }
			addView(ScrollView(context).apply { addView(box) },
				LayoutParams(dp(if (save != null) 500 else 380), LayoutParams.WRAP_CONTENT, Gravity.CENTER))
		}
		panel = veil
		addView(veil, indexOfChild(toast), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
		select(choices[first])
	}

	private fun closePanel() {
		panel?.let { removeView(it) }
		panel = null
		choices = emptyList()
		selectedChoice = null
		showHints()
	}

	// The selection and the controller

	private fun select(target: Target) {
		if (panel != null) {
			selectedChoice?.paint?.invoke(false)
			selectedChoice = target
		} else {
			selected?.paint?.invoke(false)
			selected = target
			if (target in tiles) {
				lastTile = target
				scroll?.let { it.post { it.requestChildRectangleOnScreen(it.getChildAt(0), rectOf(it, target.view), false) } }
			} else
				lastAction = target
		}
		target.paint(true)
		showHints()
	}

	// The position of a view inside the scrolled saves
	private fun rectOf(scroll: ScrollView, view: View): Rect {
		val rect = Rect(0, 0, view.width, view.height)
		(scroll.getChildAt(0) as ViewGroup).offsetDescendantRectToMyCoords(view, rect)
		return rect
	}

	private fun move(keyCode: Int) {
		if (panel != null) {
			val back = keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
			choices.getOrNull(choices.indexOf(selectedChoice) + if (back) -1 else 1)?.let { select(it) }
			return
		}
		val tile = tiles.indexOf(selected)
		val target = if (tile < 0) {
			val action = actions.indexOf(selected)
			when (keyCode) {
				KeyEvent.KEYCODE_DPAD_UP -> actions.getOrNull(action - 1)
				KeyEvent.KEYCODE_DPAD_DOWN -> actions.getOrNull(action + 1)
				KeyEvent.KEYCODE_DPAD_RIGHT -> lastTile?.takeIf { it in tiles } ?: tiles.firstOrNull()
				else -> null
			}
		} else when (keyCode) {
			KeyEvent.KEYCODE_DPAD_UP -> tiles.getOrNull(tile - COLUMNS)
			// Into a last row that is shorter, too
			KeyEvent.KEYCODE_DPAD_DOWN ->
				if (tile / COLUMNS < (tiles.size - 1) / COLUMNS) tiles[minOf(tile + COLUMNS, tiles.size - 1)] else null
			KeyEvent.KEYCODE_DPAD_LEFT ->
				if (tile % COLUMNS > 0) tiles[tile - 1] else lastAction?.takeIf { it in actions } ?: actions.firstOrNull()
			KeyEvent.KEYCODE_DPAD_RIGHT -> if (tile % COLUMNS < COLUMNS - 1) tiles.getOrNull(tile + 1) else null
			else -> null
		}
		target?.let { select(it) }
	}

	/** A controller key while the menu is open; true when the menu used it. */
	fun handleKey(event: KeyEvent): Boolean {
		val down = event.action == KeyEvent.ACTION_DOWN
		// A key released after the menu opened, pressed before (Start): the game gets the release
		if (!down && !pressed.remove(event.keyCode))
			return false
		if (!isOpen)
			return !down // pressed in the menu, released after it closed
		if (!down)
			return true
		pressed.add(event.keyCode)
		when (event.keyCode) {
			KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
				move(event.keyCode)
				return true
			}
		}
		if (event.repeatCount > 0)
			return true
		when (event.keyCode) {
			KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
				(if (panel != null) selectedChoice else selected)?.press?.invoke()
			KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_START,
			KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_ESCAPE ->
				if (panel != null) closePanel() else command(RESUME)
			KeyEvent.KEYCODE_BUTTON_X -> if (panel == null) saveNew()
			KeyEvent.KEYCODE_BUTTON_Y -> if (panel == null) selectedSave()?.let { openOptions(it) }
		}
		// Everything else stays away from the paused game
		return true
	}

	/** The stick (or a D-pad that is a hat) while the menu is open; true when the menu used it. */
	fun handleMotion(event: MotionEvent): Boolean {
		if (!isOpen || !event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.actionMasked != MotionEvent.ACTION_MOVE)
			return false
		fun axis(stick: Int, hat: Int) = event.getAxisValue(hat).takeIf { abs(it) > 0.5f } ?: event.getAxisValue(stick)
		val x = axis(MotionEvent.AXIS_X, MotionEvent.AXIS_HAT_X)
		val y = axis(MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_Y)
		val far = maxOf(abs(x), abs(y))
		// Let go of a little later than it was taken, so it doesn't flicker at the edge
		val direction = when {
			far < (if (stick != 0) 0.4f else 0.6f) -> 0
			abs(x) > abs(y) -> if (x < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
			else -> if (y < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
		}
		if (direction != stick) {
			stick = direction
			timer.removeCallbacks(repeatStick)
			if (direction != 0) {
				move(direction)
				timer.postDelayed(repeatStick, REPEAT_FIRST_MS)
			}
		}
		// The game hears of the stick at rest: it may have been held when the menu opened,
		// and the pointer would go on moving afterwards
		return far >= 0.2f
	}

	private fun selectedSave(): SaveSlot? = saves.getOrNull(tiles.indexOf(selected))

	private fun showHints() {
		hints.removeAllViews()
		val state = state ?: return
		val onSave = selectedSave() != null
		val list = if (panel != null)
			listOf("A" to "Select", "B" to "Cancel")
		else listOfNotNull(
			"A" to if (onSave) "Load" else "Select",
			"B" to "Resume",
			if (saveProblem(state) == null) "X" to "Save" else null,
			if (onSave) "Y" to "Options" else null)
		for ((key, text) in list) {
			hints.addView(label(key, semibold, 13f, theme.text.toArgb()).apply {
				gravity = Gravity.CENTER
				background = rounded(theme.surfaceHigh.toArgb(), 99)
			}, LinearLayout.LayoutParams(dp(22), dp(22)))
			hints.addView(label(text, medium, 14f, theme.text.toArgb()).apply { setPadding(dp(7), 0, dp(20), 0) })
		}
	}

	private fun say(message: String) {
		toast.text = message
		toast.visibility = VISIBLE
		timer.removeCallbacks(hideToast)
		timer.postDelayed(hideToast, TOAST_MS)
	}

	// Names

	private fun newDescription(): String = SimpleDateFormat(DESCRIPTION_FORMAT, Locale.getDefault()).format(Date())

	private fun dateOf(save: SaveSlot): Date? =
		runCatching { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(save.date) }.getOrNull()

	/** "Today 14:32", "Yesterday 09:10", "18 Dec 00:48". */
	private fun whenOf(save: SaveSlot): String? {
		val date = dateOf(save) ?: return save.date.ifEmpty { null }
		val then = Calendar.getInstance().apply { time = date }
		val day = Calendar.getInstance()
		fun same() = then.get(Calendar.YEAR) == day.get(Calendar.YEAR) && then.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR)
		val thisYear = then.get(Calendar.YEAR) == day.get(Calendar.YEAR)
		val name = if (same()) "Today" else {
			day.add(Calendar.DAY_OF_YEAR, -1)
			if (same()) "Yesterday" else SimpleDateFormat(if (thisYear) "d MMM" else "d MMM yyyy", Locale.getDefault()).format(date)
		}
		return "$name ${SimpleDateFormat("HH:mm", Locale.US).format(date)}"
	}

	/** The name the player gave the save; null for the autosave and saves named after their date. */
	private fun ownName(save: SaveSlot): String? = save.description.takeUnless {
		it.isBlank() || save.autosave || isDateName(it)
	}

	// Saves made here are called "18 Dec 2026, 00:48"; the save itself can be a minute later
	private fun isDateName(name: String): Boolean =
		runCatching { SimpleDateFormat(DESCRIPTION_FORMAT, Locale.getDefault()).parse(name) }.getOrNull() != null

	private fun nameOf(save: SaveSlot): String =
		listOfNotNull(ownName(save), whenOf(save)).joinToString(", ").ifEmpty { "Slot ${save.slot}" }

	// The views

	private fun tile(save: SaveSlot, state: MenuState): Target {
		val own = ownName(save)
		val time = whenOf(save)
		val name = label(own ?: time ?: "Slot ${save.slot}", medium, 15f, theme.text.toArgb())
		val second = if (own != null && time != null) label(time, regular, 13f, theme.text.toArgb()) else null
		val auto = if (save.autosave) label("Auto", semibold, 13f, theme.text.toArgb()).apply { setPadding(dp(6), dp(1), dp(6), dp(1)) } else null
		val shape = rounded(theme.surface.toArgb(), 12)
		val view = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(6), dp(6), dp(6), dp(6))
			background = shape
			contentDescription = nameOf(save) + if (save.autosave) ", autosave" else ""
			addView(picture(save), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
			addView(LinearLayout(context).apply {
				orientation = LinearLayout.HORIZONTAL
				gravity = Gravity.CENTER_VERTICAL
				setPadding(dp(4), dp(6), dp(4), if (second == null) dp(2) else 0)
				addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
				auto?.let { addView(it) }
			})
			second?.let { addView(it.apply { setPadding(dp(4), 0, dp(4), dp(2)) }) }
		}
		val target = Target("slot${save.slot}", view, { on ->
			val ink = (if (on) theme.onAccent else theme.text).toArgb()
			shape.setColor((if (on) theme.accent else theme.surface).toArgb())
			name.setTextColor(ink)
			second?.setTextColor(ink)
			auto?.setTextColor((if (on) theme.accent else theme.text).toArgb())
			auto?.background = rounded((if (on) theme.onAccent else theme.surfaceHigh).toArgb(), 6)
		}, { askLoad(save) })
		target.paint(false)
		touchable(target)
		view.setOnLongClickListener {
			if (isOpen && panel == null) {
				select(target)
				openOptions(save)
			}
			true
		}
		return target
	}

	private fun button(id: String, text: String, note: String? = null, primary: Boolean = false, danger: Boolean = false,
			enabled: Boolean = true, action: () -> Unit): Target {
		val shape = rounded(0, 14)
		val name = label(text, if (primary) semibold else medium, if (primary) 20f else 16f, 0)
		val small = note?.let { label(it, regular, 13f, 0) }
		val view = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			gravity = Gravity.CENTER_VERTICAL
			minimumHeight = dp(if (primary) 64 else 48)
			setPadding(dp(16), dp(4), dp(16), dp(4))
			background = shape
			contentDescription = listOfNotNull(text, note).joinToString(", ")
			addView(name)
			small?.let { addView(it) }
		}
		val target = Target(id, view, { on ->
			val ink = when {
				!enabled -> theme.text.copy(alpha = 0.8f * theme.text.alpha).toArgb()
				on -> theme.onAccent.toArgb()
				danger -> DANGER
				else -> theme.text.toArgb()
			}
			shape.setColor((when {
				!enabled -> if (on) theme.surfaceHigh else theme.background
				on -> theme.accent
				else -> theme.surface
			}).toArgb())
			when {
				!enabled -> shape.setStroke(dp(1), theme.surfaceHigh.toArgb())
				primary -> shape.setStroke(dp(2), theme.accent.toArgb())
			}
			name.setTextColor(ink)
			small?.setTextColor(ink)
		}, action)
		target.paint(false)
		touchable(target)
		return target
	}

	/** A tap selects and presses; the view gives way a little while a finger is on it. */
	private fun touchable(target: Target) {
		target.view.setOnClickListener {
			if (isOpen) {
				select(target)
				target.press()
			}
		}
		target.view.setOnTouchListener { view, event ->
			val scale = when (event.actionMasked) {
				MotionEvent.ACTION_DOWN -> 0.97f
				MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> 1f
				else -> null
			}
			if (scale != null)
				view.animate().scaleX(scale).scaleY(scale).setDuration(80).start()
			false
		}
	}

	private fun picture(save: SaveSlot): View = Picture(context).apply {
		setImageBitmap(save.thumbnail)
		scaleType = ImageView.ScaleType.FIT_CENTER
		background = rounded(0xFF000000.toInt(), 7)
		clipToOutline = true
	}

	/** A save's picture: as wide as there is room, 8:5 like the games' screens. */
	private class Picture(context: Context) : ImageView(context) {
		override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
			val width = MeasureSpec.getSize(widthMeasureSpec)
			setMeasuredDimension(width, width * 5 / 8)
		}
	}

	private fun label(text: String, face: Typeface, size: Float, color: Int, lines: Int = 1) = TextView(context).apply {
		this.text = text
		typeface = face
		textSize = size
		setTextColor(color)
		maxLines = lines
		ellipsize = TextUtils.TruncateAt.END
		includeFontPadding = false
	}

	private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
		setColor(color)
		cornerRadius = dp(radius).toFloat()
	}

	private fun buttonLayout() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
		.apply { bottomMargin = dp(8) }

	private fun dp(value: Int) = (value * density).toInt()

	/** For the tests: what is selected. */
	internal val selectedId: String? get() = (if (panel != null) selectedChoice else selected)?.id
}
