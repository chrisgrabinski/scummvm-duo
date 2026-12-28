package app.scummvmduo.frontend

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The lower screen drawn by the app: each test gives it what the engine would send, draws it
 * into a bitmap and looks at the pixels, or taps it and looks at what goes back to the engine.
 * The game's font is stood in for by solid blocks, one per word, so a text's size can be measured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LowerInterfaceTest {
	private companion object {
		// The Retroid Pocket Duo's lower screen
		const val WIDTH = 1280
		const val HEIGHT = 960

		val ZAK = listOf("Push", "Pull", "Give", "Open", "Close", "Read", "Walk to", "Pick up", "What is", "Put on", "Take off", "Use", "Turn on", "Turn off")
		val MANIAC = listOf("Push", "Pull", "Give", "Open", "Close", "Read", "Walk to", "Pick up", "What is", "Unlock", "New kid", "Use", "Turn on", "Turn off", "Fix")
		val INDY3 = listOf("Push", "Pull", "Give", "Open", "Close", "Look", "Walk to", "Pick up", "What is", "Use", "Turn on", "Turn off", "Talk", "Travel")
		val FLOPPY = listOf("Open", "Close", "Push", "Pull", "Walk to", "Pick up", "Talk to", "Give", "Use", "Look at", "Turn on", "Turn off")
		val NINE = listOf("Give", "Pick up", "Use", "Open", "Look at", "Push", "Close", "Talk to", "Pull")
		val ITEMS = listOf("ticket", "Sushi in fish bowl", "phone bill", "yellow crayon", "torn wallpaper", "egg", "remote control", "small key", "kazoo")
	}

	/** A game's interface for the tests: its verbs, and the width of a letter in its font. */
	private class Game(val layout: String, val verbs: List<String>, val letter: Int, val textItems: Boolean, val characters: List<Int> = listOf(0))

	private val games = listOf(
		Game("atlantis", NINE, 6, false),
		Game("monkey", NINE, 6, false),
		Game("monkey2", NINE, 6, false),
		Game("tentacle", NINE, 6, false, listOf(1, 2, 3)),
		Game("monkey-floppy", FLOPPY, 6, true),
		Game("indy3", INDY3, 6, true),
		Game("zak-towns", ZAK, 6, true),
		// Versions 1 and 2: every letter is 8 pixels wide
		Game("zak", ZAK, 8, true),
		Game("zak-c64", ZAK, 8, true),
		Game("maniac", MANIAC, 8, true),
	)

	private val sent = mutableListOf<Pair<Int, Int>>()

	/** Numbers for the verbs that no layout hides or takes for an item. */
	private fun verbId(n: Int) = 50 + n

	private fun style(game: String, character: Int = 0) =
		LowerInterfaceStyle.load(RuntimeEnvironment.getApplication(), game, character)

	private fun view(): LowerInterfaceView {
		val view = LowerInterfaceView(RuntimeEnvironment.getApplication()) { what, id -> sent.add(what to id) }
		view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY))
		view.layout(0, 0, WIDTH, HEIGHT)
		return view
	}

	/** What the engine sends with setLowerInterfaceTexts(): the sentence's row, then one per word. */
	private fun sendTexts(view: LowerInterfaceView, sentence: String, ids: IntArray, names: Array<String>, letter: Int) {
		val texts = mutableListOf(sentence)
		val rowIds = mutableListOf<Int>()
		for (i in ids.indices) {
			for (word in names[i].split(' ', '\n')) {
				texts.add(word)
				rowIds.add(ids[i])
			}
		}
		val width = texts.maxOf { it.length } * letter + 8
		val rows = texts.map { t ->
			Bitmap.createBitmap(width, 8, Bitmap.Config.ARGB_8888).apply {
				for (y in 0 until 8)
					for (x in 0 until t.length * letter)
						setPixel(x, y, Color.WHITE)
			}
		}
		rowIds.add(-letter) // a space's width
		view.setTexts(rows, rowIds.toIntArray())
	}

	private fun play(game: Game, items: List<String> = emptyList(), pictures: Int = 0, character: Int = game.characters[0], active: Int = -1): LowerInterfaceView {
		val names = (game.verbs + items).toTypedArray()
		val ids = IntArray(names.size) { if (it < game.verbs.size) verbId(it) else 1001 + it - game.verbs.size }
		val view = view()
		view.setState(LowerInterfaceState(LowerInterfaceState.MODE_PLAY, game.layout, "Walk to", ids, names,
			BooleanArray(names.size) { it == active }, pictures, character, IntArray(pictures) { 300 + it }))
		sendTexts(view, "Walk to", ids, names, game.letter)
		return view
	}

	private fun talk(game: Game, answers: List<String>, arrows: Boolean = false): LowerInterfaceView {
		val names = (answers + if (arrows) listOf("", "") else emptyList()).toTypedArray()
		val ids = IntArray(names.size) { 120 + it }
		val view = view()
		view.setState(LowerInterfaceState(LowerInterfaceState.MODE_TALK, game.layout, "", ids, names,
			BooleanArray(names.size) { it == names.size - 1 && arrows }, 0, game.characters[0]))
		sendTexts(view, "", ids, names, game.letter)
		return view
	}

	private fun draw(view: LowerInterfaceView): Bitmap {
		val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
		view.draw(Canvas(bitmap))
		return bitmap
	}

	/** Where [color] is in [r] (the text itself, without its shadow); null: nowhere. */
	private fun ink(bitmap: Bitmap, r: RectF, color: Int): RectF? {
		var out: RectF? = null
		for (y in r.top.roundToInt().coerceAtLeast(0) until r.bottom.roundToInt().coerceAtMost(HEIGHT)) {
			for (x in r.left.roundToInt().coerceAtLeast(0) until r.right.roundToInt().coerceAtMost(WIDTH)) {
				if (bitmap.getPixel(x, y) == color)
					out = out?.apply { union(x.toFloat(), y.toFloat()) } ?: RectF(x.toFloat(), y.toFloat(), x.toFloat(), y.toFloat())
			}
		}
		return out?.apply { right += 1; bottom += 1 }
	}

	private fun touch(view: LowerInterfaceView, action: Int, x: Float, y: Float) {
		val now = SystemClock.uptimeMillis()
		val event = MotionEvent.obtain(now, now, action, x, y, 0)
		view.dispatchTouchEvent(event)
		event.recycle()
	}

	private fun tap(view: LowerInterfaceView, r: RectF) {
		touch(view, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY())
		touch(view, MotionEvent.ACTION_UP, r.centerX(), r.centerY())
	}

	// The layout files

	@Test
	fun everyLayoutLoads() {
		for (name in LowerInterfaceStyle.layouts.keys) {
			for (character in 0..3) {
				if (name == "tentacle" && character == 0)
					continue // its colours are per kid
				val s = style(name, character)
				assertNotNull("$name, character $character", s)
				s!!
				assertNotEquals("$name: verbs on their tiles", s.tileBg, s.tileColor)
				assertNotEquals("$name: items on their tiles", s.tileBg, s.itemColor)
				assertNotEquals("$name: the active verb", s.tileColor, s.tileColorActive)
				assertNotEquals("$name: the sentence", s.surface, s.actionColor)
			}
		}
	}

	@Test
	fun everyLayoutFileIsListed() {
		val files = File(System.getProperty("duo.srcdir"), "dists/android/res/raw").list()!!
			.filter { it.startsWith("duo_layout_") }
			.map { it.removePrefix("duo_layout_").removeSuffix(".json").replace('_', '-') }
		assertEquals(files.sorted(), LowerInterfaceStyle.layouts.keys.sorted())
	}

	/** The layouts games.cpp names for its text interfaces are the app's. */
	@Test
	fun everyLayoutTheEngineNamesExists() {
		val source = File(System.getProperty("duo.srcdir"), "engines/scumm/dualscreen/games.cpp").readText()
		val named = Regex("""TextInterface k\w+\s*=\s*\{\s*"([^"]+)"""").findAll(source).map { it.groupValues[1] }.toList()
		assertTrue("no TextInterface found in games.cpp", named.isNotEmpty())
		assertEquals(emptyList<String>(), named.filter { it !in LowerInterfaceStyle.layouts })
	}

	@Test
	fun everyLayoutIsTestedHere() {
		assertEquals(LowerInterfaceStyle.layouts.keys.sorted(), games.map { it.layout }.sorted())
	}

	// Sizes

	@Test
	fun verbsHaveOneSizeAndFitTheirTiles() {
		for (game in games) {
			for (character in game.characters) {
				val s = style(game.layout, character)!!
				val view = play(game, character = character)
				assertEquals(game.layout, game.verbs.size, view.verbRects.size)
				val bitmap = draw(view)
				val heights = game.verbs.indices.map { n ->
					val r = view.verbRects[n]
					val t = ink(bitmap, r, s.tileColor)
					assertNotNull("${game.layout}: ${game.verbs[n]} is not drawn", t)
					t!!
					assertTrue("${game.layout}: ${game.verbs[n]} $t fills its tile $r",
						t.left > r.left + 1 && t.right < r.right - 1 && t.top > r.top && t.bottom < r.bottom)
					t.height()
				}
				assertEquals("${game.layout}: verb heights $heights", 1, heights.map { it.roundToInt() }.distinct().size)
			}
		}
	}

	@Test
	fun itemTextsAreNoLargerThanTheVerbs() {
		for (game in games.filter { it.textItems }) {
			val s = style(game.layout)!!
			val view = play(game, items = listOf("ticket", "egg"))
			val bitmap = draw(view)
			val verb = ink(bitmap, view.verbRects[0], s.tileColor)!!
			for (n in 0..1) {
				val item = ink(bitmap, view.textTileRect(n, RectF()), s.itemColor)
				assertNotNull("${game.layout}: item $n is not drawn", item)
				assertTrue("${game.layout}: item ${item!!.height()} high, verbs ${verb.height()}", item.height() <= verb.height())
			}
		}
	}

	@Test
	fun longItemNamesWrapInsideTheirTiles() {
		for (game in games.filter { it.textItems }) {
			val s = style(game.layout)!!
			val view = play(game, items = listOf("broken bottles of ketchup", "egg"))
			val bitmap = draw(view)
			val r = view.textTileRect(0, RectF())
			val t = ink(bitmap, r, s.itemColor)!!
			assertTrue("${game.layout}: $t in $r", t.left > r.left && t.right < r.right - 1 && t.top > r.top && t.bottom < r.bottom)
		}
	}

	@Test
	fun answersFitTheirTiles() {
		for (game in games) {
			val s = style(game.layout, game.characters[0])!!
			val answers = listOf("Yes.", "I would like to know a lot more about this strange island before I go", "No.")
			val view = talk(game, answers)
			val bitmap = draw(view)
			for (n in answers.indices) {
				val r = view.talkRect(n, RectF())
				val t = ink(bitmap, r, s.tileColor)
				assertNotNull("${game.layout}: answer $n is not drawn", t)
				assertTrue("${game.layout}: answer $n $t in $r", t!!.left > r.left && t.right < r.right - 1 && t.top > r.top && t.bottom < r.bottom)
			}
		}
	}

	@Test
	fun theActiveVerbHasItsOwnColour() {
		for (game in games) {
			val s = style(game.layout, game.characters[0])!!
			val view = play(game, active = 1)
			val bitmap = draw(view)
			assertNotNull(game.layout, ink(bitmap, view.verbRects[1], s.tileColorActive))
			assertEquals(game.layout, null, ink(bitmap, view.verbRects[0], s.tileColorActive))
		}
	}

	// Taps

	@Test
	fun aTapOnAVerbSendsItsNumber() {
		for (game in games) {
			val view = play(game)
			for (n in game.verbs.indices) {
				sent.clear()
				tap(view, view.verbRects[n])
				assertEquals("${game.layout}: ${game.verbs[n]}", listOf(LowerInterfaceView.TAP_VERB to verbId(n)), sent)
			}
		}
	}

	@Test
	fun aLongPressIsTheRightButtonOnce() {
		val view = play(games.first { it.layout == "atlantis" })
		val r = view.verbRects[3]
		touch(view, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY())
		shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
		touch(view, MotionEvent.ACTION_UP, r.centerX(), r.centerY())
		assertEquals(listOf(LowerInterfaceView.TAP_VERB + 1 to verbId(3)), sent)
	}

	@Test
	fun aTapOnATextItemSendsItsNumber() {
		for (game in games.filter { it.textItems }) {
			val view = play(game, items = listOf("ticket", "egg", "kazoo"))
			for (n in 0..2) {
				sent.clear()
				tap(view, view.textTileRect(n, RectF()))
				assertEquals(game.layout, listOf(LowerInterfaceView.TAP_VERB to 1001 + n), sent)
			}
		}
	}

	@Test
	fun aTapOnAnItemPictureSendsItsIndex() {
		for (game in games.filter { !it.textItems }) {
			val view = play(game, pictures = 3)
			for (n in 0..2) {
				sent.clear()
				tap(view, view.tileRect(n, RectF()))
				assertEquals(game.layout, listOf(LowerInterfaceView.TAP_ITEM to n), sent)
			}
		}
	}

	@Test
	fun aTapOnAnAnswerSendsItsNumber() {
		for (game in games) {
			val view = talk(game, listOf("Yes.", "Maybe.", "No."))
			for (n in 0..2) {
				sent.clear()
				tap(view, view.talkRect(n, RectF()))
				assertEquals(game.layout, listOf(LowerInterfaceView.TAP_VERB to 120 + n), sent)
			}
		}
	}

	@Test
	fun theGamesOwnArrowScrollsAConversation() {
		// Few answers: nothing to scroll here, so the arrow the game shows is clicked (the second)
		val view = talk(games.first { it.layout == "monkey" }, listOf("Yes.", "No."), arrows = true)
		tap(view, view.talkArrowRects[0])
		assertEquals(emptyList<Pair<Int, Int>>(), sent)
		tap(view, view.talkArrowRects[1])
		assertEquals(listOf(LowerInterfaceView.TAP_VERB to 123), sent)
	}

	@Test
	fun manyItemsScroll() {
		for (game in games.filter { it.textItems }) {
			val items = ITEMS + ITEMS
			val view = play(game, items = items)
			val last = RectF()
			val before = view.textTileRect(items.size - 1, RectF()).bottom
			assertTrue("${game.layout}: the last item starts below the box", before > view.listRect.bottom)
			repeat(items.size) { tap(view, view.arrowRects[1]) }
			view.textTileRect(items.size - 1, last)
			assertEquals("${game.layout}: arrows scroll, nothing is sent", emptyList<Pair<Int, Int>>(), sent)
			assertTrue("${game.layout}: the last item $last is reached", last.bottom <= ceil(view.listRect.bottom) + 1)
			tap(view, last)
			assertEquals(game.layout, listOf(LowerInterfaceView.TAP_VERB to 1000 + items.size), sent)
			sent.clear()
		}
	}

	@Test
	fun aDragScrollsAndSendsNothing() {
		val view = play(games.first { it.layout == "zak" }, items = ITEMS + ITEMS)
		val before = view.textTileRect(0, RectF()).top
		val x = view.listRect.left + 50
		touch(view, MotionEvent.ACTION_DOWN, x, view.listRect.bottom - 40)
		touch(view, MotionEvent.ACTION_MOVE, x, view.listRect.bottom - 140)
		touch(view, MotionEvent.ACTION_UP, x, view.listRect.bottom - 140)
		assertEquals(emptyList<Pair<Int, Int>>(), sent)
		assertEquals(before - 100, view.textTileRect(0, RectF()).top, 1f)
	}

	// Fist fights

	private val moves = listOf("High punch", "Mid punch", "Low punch", "High block", "Mid block", "Low block", "Step back", "Sucker punch")

	/** Fate of Atlantis' fight: the keys as its script 46 sets them for each side. */
	private fun fight(opponentRight: Boolean = true, health: Int = 100, power: Int = 50, guard: Int = 1, opponent: String = "Biff"): LowerInterfaceView {
		val punches = if (opponentRight) intArrayOf(329, 333, 337) else intArrayOf(327, 331, 335)
		val back = if (opponentRight) 327 else 329
		val ids = punches + intArrayOf(328, 332, 336, back, 338, 1, 2, 3, 4)
		val names = (moves + listOf("Indy", opponent, "Health", "Power")).toTypedArray()
		val view = view()
		view.setState(LowerInterfaceState(LowerInterfaceState.MODE_FIGHT, "atlantis", "", ids, names,
			BooleanArray(ids.size) { it == 3 + guard }, 0, 1, IntArray(0), intArrayOf(if (opponentRight) 1 else 0, health, power, 75, 25, 0, 0)))
		sendTexts(view, "", ids, names, 6)
		return view
	}

	/** The Last Crusade's fight: digits as keys, no sucker punch, health and stamina in one gauge. */
	private fun crusadeFight(health: Int = 50, stamina: Int = 50): LowerInterfaceView {
		val ids = intArrayOf(57, 54, 51, 56, 53, 50, 55, 0, 1, 2, 3, 4)
		val names = (moves.dropLast(1) + listOf("", "Indy", "Boxing Coach", "Health", "Power")).toTypedArray()
		val view = view()
		view.setState(LowerInterfaceState(LowerInterfaceState.MODE_FIGHT, "indy3", "", ids, names,
			BooleanArray(ids.size) { it == 4 }, 0, 1, IntArray(0), intArrayOf(1, health, 100, 40, 25, stamina, 20)))
		sendTexts(view, "", ids, names, 6)
		return view
	}

	@Test
	fun aFightWithoutASuckerPunchHasSevenMoves() {
		val s = style("indy3")!!
		val view = crusadeFight()
		val bitmap = draw(view)
		assertEquals(7, view.verbRects.size)
		for ((n, key) in listOf(57, 54, 51, 56, 53, 50, 55).withIndex()) {
			val r = view.verbRects[n]
			val t = ink(bitmap, r, if (n == 4) s.tileColorActive else s.tileColor)
			assertNotNull("${moves[n]} is not drawn", t)
			assertTrue("${moves[n]} $t in $r", t!!.left > r.left + 1 && t.right < r.right - 1 && t.top > r.top && t.bottom < r.bottom)
			sent.clear()
			tap(view, r)
			assertEquals(moves[n], listOf(LowerInterfaceView.TAP_VERB to key), sent)
		}
		// Where the sucker punch would be: the last row of the three
		assertEquals(view.verbRects[2].bottom, view.verbRects[6].bottom, 1f)
		sent.clear()
		touch(view, MotionEvent.ACTION_DOWN, WIDTH / 2f, HEIGHT - 2f)
		assertEquals(emptyList<Pair<Int, Int>>(), sent)
	}

	@Test
	fun staminaAddsToTheHealthInItsGauge() {
		val s = style("indy3")!!
		// Below the name, which is in the stamina's yellow
		fun widths(health: Int, stamina: Int): Pair<Float, Float> {
			val view = crusadeFight(health, stamina)
			val r = view.fighterRects[0]
			val gauges = RectF(r.centerX(), r.top + r.height() / 3, r.right, r.bottom)
			val bitmap = draw(view)
			return (ink(bitmap, gauges, s.fightHealth)?.right ?: 0f) to (ink(bitmap, gauges, s.fightStamina)?.right ?: 0f)
		}
		val (health, full) = widths(50, 50)
		assertTrue("health $health, then stamina to $full", health in 1f..full - 50)
		val (same, less) = widths(50, 25)
		assertEquals(health, same, 1f)
		assertEquals((health + full) / 2, less, 2f)
		assertEquals(0f, widths(50, 0).second, 0f)
	}

	@Test
	fun aFightsMovesFitTheirTiles() {
		val s = style("atlantis")!!
		for (right in listOf(true, false)) {
			val view = fight(right)
			val bitmap = draw(view)
			assertEquals(moves.size, view.verbRects.size)
			val heights = moves.indices.map { n ->
				val r = view.verbRects[n]
				val t = ink(bitmap, r, if (n == 4) s.tileColorActive else s.tileColor)
				assertNotNull("${moves[n]} is not drawn", t)
				assertTrue("${moves[n]} $t in $r", t!!.left > r.left + 1 && t.right < r.right - 1 && t.top > r.top && t.bottom < r.bottom)
				t.height().roundToInt()
			}
			assertEquals("heights $heights", 1, heights.distinct().size)
			for (a in moves.indices)
				for (b in 0 until a)
					assertTrue("${moves[a]} and ${moves[b]} overlap", !RectF.intersects(view.verbRects[a], view.verbRects[b]))
		}
	}

	/** Punches are at the opponent's side, stepping back at the other; so are the two gauges. */
	@Test
	fun aFightFollowsWhereTheFightersStand() {
		val right = fight(opponentRight = true)
		assertTrue(right.verbRects[0].left > right.verbRects[3].left && right.verbRects[3].left > right.verbRects[6].left)
		assertTrue(right.fighterRects[0].left < right.fighterRects[1].left)
		val left = fight(opponentRight = false)
		assertTrue(left.verbRects[0].left < left.verbRects[3].left && left.verbRects[3].left < left.verbRects[6].left)
		assertTrue(left.fighterRects[0].left > left.fighterRects[1].left)
	}

	@Test
	fun aFightsMoveIsSentWhenTheFingerLands() {
		val view = fight()
		for ((n, key) in listOf(329, 333, 337, 328, 332, 336, 327, 338).withIndex()) {
			sent.clear()
			touch(view, MotionEvent.ACTION_DOWN, view.verbRects[n].centerX(), view.verbRects[n].centerY())
			assertEquals(moves[n], listOf(LowerInterfaceView.TAP_VERB to key), sent)
			shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
			touch(view, MotionEvent.ACTION_UP, view.verbRects[n].centerX(), view.verbRects[n].centerY())
			assertEquals("${moves[n]}: once", 1, sent.size)
		}
		// The gauges are no buttons
		sent.clear()
		tap(view, view.fighterRects[0])
		tap(view, view.fighterRects[1])
		assertEquals(emptyList<Pair<Int, Int>>(), sent)
	}

	@Test
	fun aSecondThumbCountsInAFight() {
		val view = fight()
		fun at(n: Int) = MotionEvent.PointerCoords().apply { x = view.verbRects[n].centerX(); y = view.verbRects[n].centerY(); pressure = 1f; size = 1f }
		fun finger(n: Int) = MotionEvent.PointerProperties().apply { id = n; toolType = MotionEvent.TOOL_TYPE_FINGER }
		touch(view, MotionEvent.ACTION_DOWN, view.verbRects[4].centerX(), view.verbRects[4].centerY())
		val now = SystemClock.uptimeMillis()
		val second = MotionEvent.obtain(now, now, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2,
			arrayOf(finger(0), finger(1)), arrayOf(at(4), at(0)), 0, 0, 1f, 1f, 0, 0, 0, 0)
		view.dispatchTouchEvent(second)
		second.recycle()
		assertEquals(listOf(LowerInterfaceView.TAP_VERB to 332, LowerInterfaceView.TAP_VERB to 329), sent)
	}

	@Test
	fun aFightsGaugesShowHowMuchIsLeft() {
		val s = style("atlantis")!!
		fun width(health: Int, color: Int): Float {
			val view = fight(health = health)
			return ink(draw(view), view.fighterRects[0], color)?.width() ?: 0f
		}
		val full = width(100, s.fightHealth)
		assertTrue("full: $full", full > 200)
		assertEquals(full / 2, width(50, s.fightHealth), 2f)
		assertEquals(full * 0.4f, width(40, s.fightHealthLow), 2f)
		assertEquals(full * 0.2f, width(20, s.fightHealthCritical), 2f)
		assertEquals(0f, width(0, s.fightHealthCritical), 0f)
		val view = fight(power = 50)
		assertEquals(full / 2, ink(draw(view), view.fighterRects[0], s.fightPower)!!.width(), 2f)
	}

	/** The answer that starts a fight goes away under the finger: its release presses nothing. */
	@Test
	fun whatIsPressedIsForgottenWhenTheScreenChanges() {
		val view = talk(games.first { it.layout == "atlantis" }, listOf("Yes.", "No."))
		val r = view.talkRect(1, RectF())
		touch(view, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY())
		view.setState(LowerInterfaceState(LowerInterfaceState.MODE_BLANK, "atlantis", "", IntArray(0), emptyArray(), BooleanArray(0), 0, 1))
		touch(view, MotionEvent.ACTION_UP, r.centerX(), r.centerY())
		assertEquals(emptyList<Pair<Int, Int>>(), sent)
	}

	/** Not a check: a picture of the fight, uploaded with the report. */
	@Test
	fun fightPictures() {
		val out = File("build/reports/tests/fight").apply { mkdirs() }
		for ((name, view) in listOf("crusade" to crusadeFight(stamina = 30), "opponent-right" to fight(), "opponent-left" to fight(opponentRight = false, health = 15, opponent = "Nazi guard")))
			File(out, "$name.png").outputStream().use { draw(view).compress(Bitmap.CompressFormat.PNG, 100, it) }
	}

	// What is shown when

	@Test
	fun hiddenVerbsAreLeftOut() {
		// Walk to in Monkey Island: the game keeps it, but never draws it
		val view = view()
		view.setState(LowerInterfaceState(LowerInterfaceState.MODE_PLAY, "monkey", "", intArrayOf(1, 11, 2), arrayOf("Open", "Walk to", "Close"), BooleanArray(3), 0))
		assertEquals(2, view.verbRects.size)
		tap(view, view.verbRects[1])
		assertEquals(listOf(LowerInterfaceView.TAP_VERB to 2), sent)
	}

	@Test
	fun cutscenesAreBlankAndTakeNoTaps() {
		for (game in games) {
			val view = play(game)
			view.setState(LowerInterfaceState(LowerInterfaceState.MODE_BLANK, game.layout, "", IntArray(0), emptyArray(), BooleanArray(0), 0, game.characters[0]))
			assertEquals(View.VISIBLE, view.visibility)
			val bitmap = draw(view)
			val surface = style(game.layout, game.characters[0])!!.surface
			val step = min(WIDTH, HEIGHT) / 60
			for (y in 0 until HEIGHT step step)
				for (x in 0 until WIDTH step step)
					assertEquals("${game.layout} at $x, $y", surface, bitmap.getPixel(x, y))
			tap(view, RectF(0f, 0f, WIDTH.toFloat(), HEIGHT / 2f))
			assertEquals(game.layout, emptyList<Pair<Int, Int>>(), sent)
		}
	}

	@Test
	fun gamesWithoutALayoutKeepTheOldScreen() {
		val view = view()
		view.setState(LowerInterfaceState(LowerInterfaceState.MODE_PLAY, "samnmax", "", intArrayOf(1), arrayOf("Open"), BooleanArray(1), 0))
		assertEquals(View.GONE, view.visibility)
	}
}
