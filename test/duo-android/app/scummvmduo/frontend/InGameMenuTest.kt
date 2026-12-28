package app.scummvmduo.frontend

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The in-game menu: what the controller and taps select, and what goes back to the engine. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w640dp-h480dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InGameMenuTest {
	private val sent = mutableListOf<Pair<Int, Int>>()

	private fun date(hoursAgo: Int): String =
		SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(System.currentTimeMillis() - hoursAgo * 3600_000L))

	private fun save(slot: Int, hoursAgo: Int, autosave: Boolean = false, name: String = "") =
		SaveSlot(slot, name, date(hoursAgo), autosave, Bitmap.createBitmap(160, 100, Bitmap.Config.ARGB_8888).apply {
			eraseColor(0xFF000000.toInt() or (0x305070 * (slot + 1) and 0xFFFFFF))
		})

	// Newest first: 0 (autosave), 5, 2, 7, 1
	private val saves = listOf(save(0, 0, autosave = true), save(1, 300), save(2, 30, name = "Before the mansion"), save(5, 2), save(7, 50))

	private fun state(canSave: Boolean = true, canLoad: Boolean = true, newSlot: Int = 3, list: List<SaveSlot> = saves, message: String = "") =
		MenuState("Day of the Tentacle", canSave, canLoad, newSlot, list, message)

	private fun layout(menu: InGameMenu) {
		shadowOf(Looper.getMainLooper()).idleFor(200, TimeUnit.MILLISECONDS)
		menu.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY))
		menu.layout(0, 0, 1280, 960)
	}

	private fun open(state: MenuState = state()): InGameMenu =
		InGameMenu(RuntimeEnvironment.getApplication()) { command, slot, _ -> sent.add(command to slot) }.apply {
			show(state)
			layout(this)
		}

	private fun InGameMenu.press(vararg keys: Int) {
		for (key in keys) {
			assertTrue(handleKey(KeyEvent(KeyEvent.ACTION_DOWN, key)))
			assertTrue(handleKey(KeyEvent(KeyEvent.ACTION_UP, key)))
		}
	}

	private fun InGameMenu.stick(x: Float, y: Float): Boolean {
		val now = SystemClock.uptimeMillis()
		val pointer = MotionEvent.PointerProperties().apply { id = 0 }
		val coords = MotionEvent.PointerCoords().apply {
			setAxisValue(MotionEvent.AXIS_X, x)
			setAxisValue(MotionEvent.AXIS_Y, y)
		}
		return handleMotion(MotionEvent.obtain(now, now, MotionEvent.ACTION_MOVE, 1, arrayOf(pointer), arrayOf(coords),
			0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_JOYSTICK, 0))
	}

	private companion object {
		const val A = KeyEvent.KEYCODE_BUTTON_A
		const val B = KeyEvent.KEYCODE_BUTTON_B
		const val X = KeyEvent.KEYCODE_BUTTON_X
		const val Y = KeyEvent.KEYCODE_BUTTON_Y
		const val UP = KeyEvent.KEYCODE_DPAD_UP
		const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
		const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
		const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
	}

	@Test
	fun resumeIsSelectedFirst() {
		val menu = open()
		assertEquals("resume", menu.selectedId)
		menu.press(A)
		assertEquals(listOf(InGameMenu.RESUME to -1), sent)
	}

	@Test
	fun savesAreNewestFirst() {
		val menu = open()
		val seen = mutableListOf<String?>()
		menu.press(RIGHT); seen.add(menu.selectedId)
		menu.press(RIGHT); seen.add(menu.selectedId)
		menu.press(LEFT, DOWN); seen.add(menu.selectedId)
		menu.press(RIGHT); seen.add(menu.selectedId)
		menu.press(DOWN); seen.add(menu.selectedId) // the last row has one save
		assertEquals(listOf<String?>("slot0", "slot5", "slot2", "slot7", "slot1"), seen)
		menu.press(LEFT)
		assertEquals("resume", menu.selectedId)
		menu.press(RIGHT)
		assertEquals("slot1", menu.selectedId)
	}

	/** The saves' tiles: the only views that take a long press. */
	private fun tiles(view: View): List<View> =
		if (view.isLongClickable) listOf(view)
		else (view as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { tiles(g.getChildAt(it)) } } ?: emptyList()

	@Test
	fun everySaveIsVisibleInFullSize() {
		for (count in 1..5) {
			val tiles = tiles(open(state(list = saves.take(count))))
			assertEquals(count, tiles.size)
			for (tile in tiles) {
				assertTrue("$count saves: ${tile.width}x${tile.height}", tile.width > 300 && tile.height > 250)
				assertTrue("$count saves: the row hides its tile", (tile.parent as View).height >= tile.height)
			}
		}
	}

	@Test
	fun loadAsksFirst() {
		val menu = open()
		menu.press(RIGHT, RIGHT, A, A) // Cancel is selected
		assertEquals(emptyList<Pair<Int, Int>>(), sent)
		assertEquals("slot5", menu.selectedId)
		menu.press(A, UP, A)
		assertEquals(listOf(InGameMenu.LOAD to 5), sent)
	}

	@Test
	fun xSavesToTheFreeSlot() {
		open().press(X)
		assertEquals(listOf(InGameMenu.SAVE to 3), sent)
	}

	@Test
	fun noSaveWhenTheGameOrTheSlotsDontAllowIt() {
		for (state in listOf(state(canSave = false), state(newSlot = -1))) {
			val menu = open(state)
			menu.press(X, DOWN, A)
			assertEquals("save", menu.selectedId)
			assertEquals(emptyList<Pair<Int, Int>>(), sent)
			// Quit offers no save then: Quit without saving, Cancel
			menu.press(DOWN, DOWN, A, UP, A)
			assertEquals(listOf(InGameMenu.LAUNCHER to -1), sent)
			sent.clear()
		}
	}

	@Test
	fun noLoadWhenTheGameDoesntAllowIt() {
		val menu = open(state(canLoad = false))
		menu.press(RIGHT, A)
		assertEquals("slot0", menu.selectedId)
		assertEquals(emptyList<Pair<Int, Int>>(), sent)
	}

	@Test
	fun saveAndQuit() {
		open().press(DOWN, DOWN, DOWN, A, UP, UP, A)
		assertEquals(listOf(InGameMenu.SAVE_AND_QUIT to 3), sent)
	}

	@Test
	fun optionsOverwriteAndDeleteAskFirst() {
		val menu = open()
		menu.press(Y) // on Resume: nothing
		assertEquals("resume", menu.selectedId)
		menu.press(RIGHT, RIGHT, Y, DOWN, A)
		assertEquals(emptyList<Pair<Int, Int>>(), sent)
		menu.press(UP, A)
		assertEquals(listOf(InGameMenu.SAVE to 5), sent)
		menu.press(B, Y, DOWN, DOWN, A, UP, A)
		assertEquals(InGameMenu.DELETE to 5, sent.last())
	}

	@Test
	fun theAutosaveIsNotOverwritten() {
		// Load, Delete, Cancel
		open().press(RIGHT, Y, DOWN, A, UP, A)
		assertEquals(listOf(InGameMenu.DELETE to 0), sent)
	}

	@Test
	fun bClosesThePanelThenResumes() {
		val menu = open()
		menu.press(RIGHT, A, B)
		assertEquals(emptyList<Pair<Int, Int>>(), sent)
		menu.press(B)
		assertEquals(listOf(InGameMenu.RESUME to -1), sent)
	}

	@Test
	fun afterADeleteTheNewestSaveIsSelected() {
		val menu = open()
		menu.show(state(list = saves.filter { it.slot != 0 }, message = "Deleted."))
		layout(menu)
		assertEquals("slot5", menu.selectedId)
		menu.show(state(list = emptyList()))
		layout(menu)
		assertEquals("resume", menu.selectedId)
		menu.press(RIGHT, Y)
		assertEquals("resume", menu.selectedId)
	}

	@Test
	fun theStickMovesTheSelection() {
		val menu = open()
		assertTrue(menu.stick(0f, 1f))
		assertEquals("save", menu.selectedId)
		assertTrue(menu.stick(0f, 0.9f)) // still held: one step
		assertEquals("save", menu.selectedId)
		shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
		assertEquals("menu", menu.selectedId)
		// The game hears that the stick is at rest
		assertFalse(menu.stick(0f, 0f))
		shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
		assertEquals("menu", menu.selectedId)
	}

	@Test
	fun keysOutsideTheMenuGoToTheGame() {
		val menu = open()
		// Start was pressed before the menu opened
		assertFalse(menu.handleKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_START)))
		// B closes it: its release isn't the game's
		assertTrue(menu.handleKey(KeyEvent(KeyEvent.ACTION_DOWN, B)))
		menu.hide()
		assertTrue(menu.handleKey(KeyEvent(KeyEvent.ACTION_UP, B)))
		assertFalse(menu.handleKey(KeyEvent(KeyEvent.ACTION_DOWN, A)))
		assertFalse(menu.stick(1f, 0f))
		layout(menu)
		assertEquals(View.GONE, menu.visibility)
	}

	/** Not a check: pictures of the menu in every theme, uploaded with the report. */
	@Test
	fun pictures() {
		val out = File("build/reports/tests/menu").apply { mkdirs() }
		fun shoot(menu: InGameMenu, name: String) {
			layout(menu)
			val bitmap = Bitmap.createBitmap(1280, 960, Bitmap.Config.ARGB_8888)
			menu.draw(Canvas(bitmap))
			File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
		}
		for (theme in THEMES) {
			ThemePreference.save(RuntimeEnvironment.getApplication(), theme)
			shoot(open(), theme.id)
			shoot(open().apply { press(RIGHT, RIGHT, Y) }, "${theme.id}-options")
			shoot(open(state(canSave = false)).apply { press(RIGHT) }, "${theme.id}-nosave")
		}
		ThemePreference.save(RuntimeEnvironment.getApplication(), THEMES.first())
		shoot(open().apply { press(DOWN, DOWN, DOWN, A) }, "quit")
		shoot(open().apply { press(RIGHT, A) }, "load")
		shoot(open(state(list = emptyList())), "empty")
	}
}
