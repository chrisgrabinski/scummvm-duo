package app.scummvmduo.frontend

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.ColorMatrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import org.scummvm.scummvm.R
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** What the game's interface offers (OSystem::LowerInterface in common/system.h). */
class LowerInterfaceState(
	val mode: Int,
	val game: String,
	val sentence: String,
	val verbIds: IntArray,
	val verbNames: Array<String>,
	val verbActive: BooleanArray,
	val items: Int,
	/** The actor played (VAR_EGO): a layout may have a style per character. */
	val character: Int = 0,
	/** The items' object numbers, in the order of [items]. */
	val itemObjects: IntArray = IntArray(0),
	/** A fist fight's facing, health and power (OSystem::LowerInterface::kModeFight); else empty. */
	val gauges: IntArray = IntArray(0),
) {
	/** The same, without the verbs [hidden] names. */
	fun withoutVerbs(hidden: Set<Int>): LowerInterfaceState {
		if (mode != MODE_PLAY || hidden.isEmpty() || verbIds.none { it in hidden })
			return this
		val keep = verbIds.indices.filter { verbIds[it] !in hidden }
		return LowerInterfaceState(mode, game, sentence, keep.map { verbIds[it] }.toIntArray(),
			keep.map { verbNames[it] }.toTypedArray(), keep.map { verbActive[it] }.toBooleanArray(), items, character, itemObjects, gauges)
	}

	companion object {
		// Keep in step with OSystem::LowerInterface::Mode
		const val MODE_NONE = 0
		const val MODE_BLANK = 1
		const val MODE_PLAY = 2
		/** A conversation: the verbs are the answer lines, then the game's arrows (empty names, up and down; active: shown). */
		const val MODE_TALK = 3
		/** A fist fight: the moves, then four texts (the fighters' names, Health, Power). */
		const val MODE_FIGHT = 4
	}
}

/**
 * A game's interface style, from res/raw/duo_layout_<game>.json. Lengths are in the
 * CSS px of the design's reference screen (800 x 600).
 */
class LowerInterfaceStyle(json: JSONObject) {
	val refWidth = json.getJSONObject("reference").getDouble("width").toFloat()
	val refHeight = json.getJSONObject("reference").getDouble("height").toFloat()
	val spaceSm = json.getDouble("space-sm").toFloat()
	val spaceMd = json.getDouble("space-md").toFloat()
	val fontSize = json.getDouble("font-size").toFloat()
	val tileMinWidth = json.getDouble("tile-min-width").toFloat()
	val iconSize = json.getDouble("icon-size").toFloat()
	val surface = color(json, "surface")!!
	val sectionBorderWidth = json.getDouble("section-border-width").toFloat()
	val sectionBorderColor = color(json, "section-border-color")!!
	val actionColor = color(json, "action-color")!!
	val actionFontSize = json.getDouble("action-font-size").toFloat()
	val tileBorderWidth = json.getDouble("tile-border-width").toFloat()
	val tileBg = color(json, "tile-bg")!!
	val tileBorderLight = color(json, "tile-border-light")!!
	val tileBorderShadow = color(json, "tile-border-shadow")!!
	val tileColor = color(json, "tile-color")!!
	val tileColorActive = color(json, "tile-color-active")!!
	/** Pressed: the design's hover colour, by default halfway between the two. */
	val tileColorPressed = color(json, "tile-color-hover") ?: mix(tileColor, tileColorActive)
	/** Text and icon shadows, 2 px down and right; transparent (or missing): none. */
	val tileShadow = color(json, "tile-shadow-color") ?: Color.TRANSPARENT
	val tileShadowPressed = color(json, "tile-shadow-color-hover") ?: tileShadow
	val tileShadowActive = color(json, "tile-shadow-color-active") ?: tileShadow
	val verbColumns = json.getJSONObject("verbs").getInt("columns")
	/** "game": the verbs in the game's own font (pixels scaled in whole multiples), else Roboto. */
	val verbGameFont = json.getJSONObject("verbs").optString("font") == "game"
	/** The game font's size against font-size (rounded to whole multiples of its pixels). */
	val gameFontScale = json.getJSONObject("verbs").optDouble("font-scale", 1.0).toFloat()
	/** "game": the sentence line in the game's own font. */
	val actionGameFont = json.optString("action-font") == "game"
	/** The sentence in the game's font at this whole multiple of its pixels (0: from action-font-size). */
	val actionFontPixel = json.optInt("action-font-pixel", 0)
	/** Conversation answers in the game's font: whole steps of its pixels added to the verbs' size. */
	val talkFontStep = json.optInt("talk-font-step", 0)
	val verbWeight = json.getJSONObject("verbs").getDouble("weight").toFloat()
	/** Verb numbers the design leaves out (Walk to, which the game keeps but never draws). */
	val hiddenVerbs: Set<Int> = json.getJSONObject("verbs").optJSONArray("hide")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() } ?: emptySet()
	val inventoryWeight = json.getJSONObject("inventory").getDouble("weight").toFloat()
	val tileAspect = json.getJSONObject("inventory").getJSONArray("tile-aspect").let {
		it.getDouble(0).toFloat() / it.getDouble(1).toFloat()
	}
	/** A fixed number of item columns; 0: as many of at least tile-min-width as fit. */
	val inventoryColumns = json.getJSONObject("inventory").optInt("columns", 0)
	/**
	 * Items shown apart, in a column of tiles between the grid and the arrows (the kids' faces
	 * in Day of the Tentacle): their object numbers, and how many tiles the column has.
	 */
	val sideObjects: List<Int> = json.getJSONObject("inventory").optJSONObject("side")?.optJSONArray("objects")
		?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList()
	val sideSlots = json.getJSONObject("inventory").optJSONObject("side")?.optInt("slots", 2) ?: 0
	/**
	 * Games without item pictures (Indiana Jones and the Last Crusade, Monkey Island's floppy
	 * versions): the verb numbers [first, last] of the slots that show items as texts. The engine
	 * sends them as verbs after the others, then the game's two scroll arrows with empty names.
	 */
	val textItems: IntRange? = json.getJSONObject("inventory").optJSONArray("text-items")?.let { it.getInt(0)..it.getInt(1) }
	/** The items' text colour, when it differs from the verbs' (the games show them apart). */
	val itemColor = color(json, "item-color") ?: tileColor
	/** A fist fight's gauges: health (more than 40 %, up to 40 %, up to 20 %, as the game colours it), power, the empty part. */
	val fightHealth = color(json.getJSONObject("fight"), "health")!!
	val fightHealthLow = color(json.getJSONObject("fight"), "health-low")!!
	val fightHealthCritical = color(json.getJSONObject("fight"), "health-critical")!!
	/** The part of the health that comes back, for games that have it (Indiana Jones and the Last Crusade). */
	val fightStamina = color(json.getJSONObject("fight"), "stamina")!!
	val fightPower = color(json.getJSONObject("fight"), "power")!!
	val fightGaugeBg = color(json.getJSONObject("fight"), "gauge-bg")!!

	companion object {
		// The games with a style of their own, by game id. A layout may name a "base" layout
		// and give only what differs from it (as a CSS override of the base's tokens).
		internal val layouts = mapOf(
			"atlantis" to R.raw.duo_layout_atlantis,
			"monkey" to R.raw.duo_layout_monkey,
			"monkey-floppy" to R.raw.duo_layout_monkey_floppy,
			"indy3" to R.raw.duo_layout_indy3,
			"zak-towns" to R.raw.duo_layout_zak_towns,
			"zak" to R.raw.duo_layout_zak,
			"zak-c64" to R.raw.duo_layout_zak_c64,
			"maniac" to R.raw.duo_layout_maniac,
			"monkey2" to R.raw.duo_layout_monkey2,
			"tentacle" to R.raw.duo_layout_tentacle,
		)

		/** The style of [game]; with "characters", the one for [character] (an actor number) over it. */
		fun load(context: Context, game: String, character: Int = 0): LowerInterfaceStyle? {
			return try {
				readLayout(context, game, 0)?.let { json ->
					json.optJSONObject("characters")?.optJSONObject(character.toString())?.let { merge(json, it) }
					LowerInterfaceStyle(json)
				}
			} catch (e: Exception) {
				android.util.Log.w("ScummVMDuo", "Layout of $game: $e")
				null
			}
		}

		private fun readLayout(context: Context, game: String, depth: Int): JSONObject? {
			val id = layouts[game] ?: return null
			val json = JSONObject(context.resources.openRawResource(id).bufferedReader().use { it.readText() })
			val base = json.optString("base").takeIf { it.isNotEmpty() && depth < 4 }?.let { readLayout(context, it, depth + 1) }
				?: return json
			merge(base, json)
			return base
		}

		/** Puts [over]'s values into [into], objects key by key. */
		private fun merge(into: JSONObject, over: JSONObject) {
			for (key in over.keys()) {
				val value = over.get(key)
				val old = into.opt(key)
				if (value is JSONObject && old is JSONObject)
					merge(old, value)
				else
					into.put(key, value)
			}
		}

		private fun color(json: JSONObject, key: String): Int? {
			val value = json.optString(key).trim()
			if (value.isEmpty())
				return null
			return if (value == "transparent") Color.TRANSPARENT else Color.parseColor(value)
		}

		private fun mix(a: Int, b: Int) = Color.rgb(
			(Color.red(a) + Color.red(b)) / 2, (Color.green(a) + Color.green(b)) / 2, (Color.blue(a) + Color.blue(b)) / 2)
	}
}

/**
 * ScummVM Duo: a game's interface drawn on the lower screen in a style made for it, in
 * place of the game's own pixels: the sentence line, the verbs and all the items. A tap
 * sends the verb's number or the item's index ([send]: OSystem::kLowerInterfaceTapVerb or
 * kLowerInterfaceTapItem, +1 for a long press, which is the right button); the engine runs
 * the game's own scripts for it. Hidden while the game has no style, or in moments the
 * style doesn't cover (conversations): the lower screen is then shown as before.
 *
 * The layout follows the design's CSS: lengths scale with the screen, by
 * min(width / 800, height / 600), and the item grid fits as many columns as the width allows.
 */
class LowerInterfaceView(context: Context, private val send: (what: Int, id: Int) -> Unit) : View(context) {

	companion object {
		// Keep in step with OSystem::kLowerInterfaceTapVerb/kLowerInterfaceTapItem
		const val TAP_VERB = 16
		const val TAP_ITEM = 18
		private const val LONG_PRESS_MS = 450L
		/** In a fight: punch high, middle, low; block high, middle, low; step back; sucker punch. */
		private const val FIGHT_MOVES = 8
	}

	private var state: LowerInterfaceState? = null
	private var style: LowerInterfaceStyle? = null
	private var styleGame: String? = null
	/** The items' pictures; the first is the game's empty slot, which the style doesn't use. */
	private var pictures: List<Bitmap> = emptyList()

	private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
	private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
		textAlign = Paint.Align.CENTER
	}
	private val picturePaint = Paint().apply { isFilterBitmap = false } // sharp pixels
	private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		style = Paint.Style.STROKE
		strokeCap = Paint.Cap.ROUND
		strokeJoin = Paint.Join.ROUND
	}

	// The layout, in view pixels (computed in layout())
	private var scale = 1f
	private val actionRect = RectF()
	private val verbSection = RectF()
	private val inventorySection = RectF()
	// internal: the tests (test/duo-android) look for the tiles' texts there and tap them
	internal val verbRects = mutableListOf<RectF>()
	internal val listRect = RectF()
	internal val arrowRects = arrayOf(RectF(), RectF())
	private var columns = 1
	/** The items in the grid (indexes into the state's items) and in the side tiles (null: empty). */
	internal var gridItems: List<Int> = emptyList()
	private var sideItems: List<Int?> = emptyList()
	internal val sideRects = mutableListOf<RectF>()
	private var tileW = 0f
	private var tileH = 0f
	private var scroll = 0f
	/** The verbs in the grid, in its order (indexes into the state's verbs; text items are not). */
	internal var verbOrder: List<Int> = emptyList()
	/** Text items: their verbs, the game's arrows (up, down; empty names) and each row's height. */
	internal var textItemVerbs: List<Int> = emptyList()
	private var textArrows: List<Int> = emptyList()
	private var textRowHeights: List<Float> = emptyList()
	private var textMinH = 0f
	private val textMode get() = style?.textItems != null && state?.mode == LowerInterfaceState.MODE_PLAY

	init {
		visibility = GONE
	}

	val isActive: Boolean get() = visibility == VISIBLE

	/** Debug builds: the last play state, written to files/duo-interface.txt (readable over adb) for new layouts. */
	private fun dump(next: LowerInterfaceState) {
		try {
			val dir = context.getExternalFilesDir(null) ?: return
			val text = buildString {
				append("game ${next.game} character ${next.character} items ${next.items}: ${next.itemObjects.joinToString(" ")}\n")
				append("sentence ${next.sentence}\n")
				for (i in next.verbIds.indices) {
					val name = next.verbNames[i]
					append("verb ${next.verbIds[i]} \"$name\" ")
					append(name.map { "%04x".format(it.code) }.joinToString(" "))
					append(if (next.verbActive[i]) " active\n" else "\n")
				}
			}
			java.io.File(dir, "duo-interface.txt").writeText(text)
		} catch (e: Exception) {
		}
	}

	fun setState(next: LowerInterfaceState?) {
		if (org.scummvm.scummvm.BuildConfig.DEBUG && next != null && (next.mode == LowerInterfaceState.MODE_PLAY || next.mode == LowerInterfaceState.MODE_TALK))
			dump(next)
		val key = next?.let { "${it.game}#${it.character}" }
		if (next != null && next.game.isNotEmpty() && key != styleGame) {
			styleGame = key
			style = LowerInterfaceStyle.load(context, next.game, next.character)
		}
		if (next?.mode != state?.mode)
			cancelTouch() // What was pressed is gone
		state = style?.let { s -> next?.withoutVerbs(s.hiddenVerbs) } ?: next
		// Blank needs no style: the lower screen is black there (cutscenes, the map)
		visibility = when {
			next == null || next.mode == LowerInterfaceState.MODE_NONE -> GONE
			// A conversation without a style of its own: the lower screen as before
			next.mode == LowerInterfaceState.MODE_BLANK -> if (style != null) VISIBLE else GONE
			style != null -> VISIBLE
			else -> GONE
		}
		if (visibility != VISIBLE)
			cancelTouch()
		layoutParts()
		invalidate()
	}

	fun setItems(bitmaps: List<Bitmap>) {
		pictures = bitmaps
		invalidate()
	}

	/** The sentence and verbs in the game's font: white text, black for the font's own shadow; one bitmap per line. */
	private class FontText(val words: List<Bitmap>, val ownShadow: Boolean)
	private var sentenceText: FontText? = null
	private var verbTexts: Map<Int, FontText> = emptyMap()

	/** The verbs' line height in font pixels (the rows they draw in): one scale for all texts. */
	private var fontHeight = 0

	/** A space in the verbs' font, in its pixels (the engine sends it after the rows' ids). */
	private var fontSpace = 0

	fun setTexts(rows: List<Bitmap>, ids: IntArray) {
		fontSpace = ids.lastOrNull()?.takeIf { it < 0 }?.let { -it } ?: 0
		val verbIds = if (fontSpace > 0) ids.copyOf(ids.size - 1) else ids
		// One row per line (a verb's id once per line), as high as the tallest font: each line
		// keeps the rows with pixels, the verbs' all the same band (so that they share one
		// size), the sentence that band and its own
		class Ink(val right: Int, val top: Int, val bottom: Int, val shadow: Boolean)
		fun ink(b: Bitmap): Ink? {
			val px = IntArray(b.width * b.height)
			b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
			var right = 0
			var top = b.height
			var bottom = 0
			var shadow = false
			for (i in px.indices) {
				if (px[i] != 0) {
					right = max(right, i % b.width + 1)
					top = min(top, i / b.width)
					bottom = max(bottom, i / b.width + 1)
					if (px[i] and 0xFFFFFF == 0)
						shadow = true
				}
			}
			return if (right == 0) null else Ink(right, top, bottom, shadow)
		}
		fun crop(b: Bitmap, i: Ink?, top: Int, bottom: Int) = Bitmap.createBitmap(b, 0, top, max(1, i?.right ?: 1), bottom - top)
		val inks = rows.map { ink(it) }
		val verbInks = inks.drop(1).filterNotNull()
		var top = verbInks.minOfOrNull { it.top } ?: 0
		var bottom = verbInks.maxOfOrNull { it.bottom } ?: 0
		fontHeight = bottom - top
		val texts = mutableMapOf<Int, FontText>()
		var i = 0
		while (i < verbIds.size) {
			var j = i
			while (j + 1 < verbIds.size && verbIds[j + 1] == verbIds[i])
				j++
			val rowsOf = (i..j).map { it + 1 }.filter { it < rows.size }
			if (fontHeight > 0 && rowsOf.any { inks[it] != null })
				texts[verbIds[i]] = FontText(rowsOf.map { crop(rows[it], inks[it], top, bottom) }, rowsOf.any { inks[it]?.shadow == true })
			i = j + 1
		}
		verbTexts = texts
		sentenceText = inks.getOrNull(0)?.let { s ->
			if (fontHeight == 0) {
				top = s.top
				bottom = s.bottom
				fontHeight = bottom - top
			}
			val t = min(top, s.top)
			FontText(listOf(Bitmap.createBitmap(rows[0], 0, t, s.right, max(bottom, s.bottom) - t)), s.shadow)
		}
		layoutParts()
		invalidate()
	}

	private val fontPaint = Paint().apply { isFilterBitmap = false }

	/** Colours white to [color] and black to [shadow]. */
	private fun tint(color: Int, shadow: Int) = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
		(Color.red(color) - Color.red(shadow)) / 255f, 0f, 0f, 0f, Color.red(shadow).toFloat(),
		0f, (Color.green(color) - Color.green(shadow)) / 255f, 0f, 0f, Color.green(shadow).toFloat(),
		0f, 0f, (Color.blue(color) - Color.blue(shadow)) / 255f, 0f, Color.blue(shadow).toFloat(),
		0f, 0f, 0f, 1f, 0f)))

	/**
	 * A text in the game's font, centred in [r]: as near [size] high as whole multiples of its
	 * pixels allow, and no wider than the room. The font's own shadow, else a hard [shadow]
	 * 2 px down and right, as with Roboto.
	 */
	private fun drawFontText(canvas: Canvas, t: FontText, r: RectF, padding: Float, size: Float, color: Int, shadow: Int, pixel: Int = 0) {
		// On one line, centred, smaller pixels if it must (verbs, the sentence)
		val lineH = t.words.maxOf { it.height }
		val textW = t.words.sumOf { it.width } + (t.words.size - 1) * spaceWidth()
		val roomW = r.width() - 2 * padding
		val roomH = r.height() - 2 * padding
		var k = if (pixel > 0) pixel.toFloat() else fontScale(size).toFloat()
		k = if (pixel > 0) min(k, max(1f, floor(roomW / textW))) else min(k, max(1f, floor(min(roomW / textW, roomH / lineH))))
		drawWords(canvas, t, listOf(t.words), r.centerX() - textW * k / 2, r.centerY() - lineH * k / 2, k, color, shadow)
	}

	/**
	 * One size for all the verbs in the game's font: the largest whole multiple of its pixels,
	 * up to [size] high, at which each of them fits its tile (else only the long ones got smaller).
	 */
	private fun verbFontScale(s: LowerInterfaceStyle, st: LowerInterfaceState): Int {
		val padding = verbPadding(s)
		var k = fontScale(u(s.fontSize) * 0.8f * s.gameFontScale)
		for (n in verbRects.indices) {
			val i = verbOrder.getOrNull(n) ?: continue
			val t = verbTexts[st.verbIds[i]] ?: continue
			val textW = t.words.sumOf { it.width } + (t.words.size - 1) * spaceWidth()
			val roomW = verbRects[n].width() - 2 * padding
			val roomH = verbRects[n].height() - 2 * padding
			k = min(k, floor(min(roomW / max(1, textW), roomH / max(1, t.words.maxOf { it.height }))).toInt())
		}
		return max(1, k)
	}

	/** The room around a verb's text in its tile. */
	private fun verbPadding(s: LowerInterfaceStyle) = u(s.spaceMd) + u(s.tileBorderWidth)

	/** Text items in the game's font: sized as answers are, but never larger than the verbs. */
	private fun itemFontScale(s: LowerInterfaceStyle, st: LowerInterfaceState) = min(talkScale(s), verbFontScale(s, st))

	/** A text in the game's font flowing in [r] like any text: left-aligned, wrapped at its width. */
	private fun drawFontFlow(canvas: Canvas, t: FontText, r: RectF, padding: Float, k: Float, color: Int, shadow: Int) {
		val lines = wrapWords(t, (r.width() - 2 * padding) / k)
		val lineH = t.words.maxOf { it.height }
		val textH = (lines.size * lineH + (lines.size - 1) * lineGap()) * k
		drawWords(canvas, t, lines, r.left + padding, r.centerY() - textH / 2, k, color, shadow, lineGap())
	}

	/** The gap between words, in font pixels. */
	private fun spaceWidth() = if (fontSpace > 0) fontSpace else max(2, Math.round(fontHeight * 0.35f))

	/** Extra room between flowing lines, in font pixels. */
	private fun lineGap() = max(1, Math.round(fontHeight * 0.25f))

	/** [t]'s words in lines no wider than [width] font pixels. */
	private fun wrapWords(t: FontText, width: Float): List<List<Bitmap>> {
		val lines = mutableListOf<MutableList<Bitmap>>()
		var w = 0
		for (word in t.words) {
			val line = lines.lastOrNull()
			if (line != null && w + spaceWidth() + word.width <= width) {
				line.add(word)
				w += spaceWidth() + word.width
			} else {
				lines.add(mutableListOf(word))
				w = word.width
			}
		}
		return lines
	}

	private fun drawWords(canvas: Canvas, t: FontText, lines: List<List<Bitmap>>, left: Float, top: Float, k: Float, color: Int, shadow: Int, gap: Int = 0) {
		val lineH = t.words.maxOf { it.height }
		val shadowColor = if (Color.alpha(shadow) > 0) shadow else Color.BLACK
		for ((n, line) in lines.withIndex()) {
			var x = left
			val y = top + n * (lineH + gap) * k
			for (b in line) {
				val dst = RectF(x, y, x + b.width * k, y + b.height * k)
				val src = Rect(0, 0, b.width, b.height)
				if (!t.ownShadow && Color.alpha(shadow) > 0) {
					fontPaint.colorFilter = tint(shadow, shadow)
					canvas.drawBitmap(b, src, RectF(dst.left + u(2f), dst.top + u(2f), dst.right + u(2f), dst.bottom + u(2f)), fontPaint)
				}
				fontPaint.colorFilter = tint(color, shadowColor)
				canvas.drawBitmap(b, src, dst, fontPaint)
				x += (b.width + spaceWidth()) * k
			}
		}
	}

	/** Roboto flowing in [r]: left-aligned, wrapped at its width. */
	private fun flowLayout(s: String, width: Int): StaticLayout =
		StaticLayout.Builder.obtain(s, 0, s.length, flowPaint, max(1, width)).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()

	private val flowPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

	private fun drawFlow(canvas: Canvas, s: String, r: RectF, padding: Float, color: Int, shadow: Int) {
		flowPaint.set(text)
		flowPaint.textAlign = Paint.Align.LEFT
		val layout = flowLayout(s.replace('\n', ' '), (r.width() - 2 * padding).toInt())
		val top = r.centerY() - layout.height / 2f
		if (Color.alpha(shadow) > 0) {
			flowPaint.color = shadow
			canvas.save()
			canvas.translate(r.left + padding + u(2f), top + u(2f))
			layout.draw(canvas)
			canvas.restore()
		}
		flowPaint.color = color
		canvas.save()
		canvas.translate(r.left + padding, top)
		layout.draw(canvas)
		canvas.restore()
	}

	/** The game font's whole multiple for a text [size] high. */
	private fun fontScale(size: Float) = max(1, Math.round(size / max(1, fontHeight)))

	/** The pictures of the image verbs shown with the items (object -n), in their own size. */
	private var sidePictures: List<Bitmap> = emptyList()

	fun setSideItems(bitmaps: List<Bitmap>) {
		sidePictures = bitmaps
		invalidate()
	}

	/** Item [item]'s picture: an image verb's from the side pictures, by its place among them. */
	private fun pictureOf(item: Int): Bitmap? {
		val objects = state?.itemObjects ?: return pictures.getOrNull(item + 1)
		if ((objects.getOrNull(item) ?: 0) >= 0)
			return pictures.getOrNull(item + 1)
		return sidePictures.getOrNull((0 until item).count { objects[it] < 0 })
	}

	override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
		layoutParts()
	}

	private fun u(px: Float) = px * scale

	private fun layoutParts() {
		val s = style ?: return
		val st = state ?: return
		val w = width.toFloat()
		val h = height.toFloat()
		if (w <= 0 || h <= 0)
			return
		scale = min(w / s.refWidth, h / s.refHeight)
		if (fighting) {
			layoutFight(s, w, h)
			return
		}

		// The sentence line: as high as its text, then the verbs (40fr) and the items (60fr)
		text.textSize = u(s.actionFontSize)
		var lineHeight = text.fontSpacing
		if (s.actionGameFont && s.actionFontPixel > 0 && fontHeight > 0)
			lineHeight = max(lineHeight, (s.actionFontPixel * fontHeight).toFloat())
		actionRect.set(0f, 0f, w, lineHeight + 2 * u(s.sectionBorderWidth))
		val gap = u(s.spaceSm)
		val rest = h - actionRect.bottom - 2 * gap
		val verbH = rest * s.verbWeight / (s.verbWeight + s.inventoryWeight)
		verbSection.set(0f, actionRect.bottom + gap, w, actionRect.bottom + gap + verbH)
		inventorySection.set(0f, verbSection.bottom + gap, w, h)

		// Verbs: a grid of equal cells, inside the section's border and padding
		val inset = u(s.sectionBorderWidth) + u(s.spaceSm)
		val vx = verbSection.left + inset
		val vy = verbSection.top + inset
		val vw = verbSection.width() - 2 * inset
		val vh = verbSection.height() - 2 * inset
		val ti = s.textItems
		if (ti != null && st.mode == LowerInterfaceState.MODE_PLAY) {
			// The game's item slots, or the whole inventory (1001 and up), which the engine sends when
			// it knows every item the slots show
			fun isItem(id: Int) = id in ti || id > 1000
			verbOrder = st.verbIds.indices.filter { st.verbNames[it].isNotEmpty() && !isItem(st.verbIds[it]) }
			textItemVerbs = st.verbIds.indices.filter { st.verbNames[it].isNotEmpty() && isItem(st.verbIds[it]) }
			textArrows = st.verbIds.indices.filter { st.verbNames[it].isEmpty() }.take(2)
		} else {
			verbOrder = st.verbIds.indices.toList()
			textItemVerbs = emptyList()
			textArrows = emptyList()
		}
		val cols = max(1, s.verbColumns)
		val rows = max(1, ceil(verbOrder.size / cols.toFloat()).toInt())
		val cw = (vw - (cols - 1) * gap) / cols
		val ch = (vh - (rows - 1) * gap) / rows
		verbRects.clear()
		for (n in verbOrder.indices) {
			val c = n % cols
			val r = n / cols
			verbRects.add(RectF(vx + c * (cw + gap), vy + r * (ch + gap), vx + c * (cw + gap) + cw, vy + r * (ch + gap) + ch))
		}

		// Items: the arrows at the right, as wide as their icon with the tile's padding and
		// border; the grid fits as many columns of at least tile-min-width as it can
		val ix = inventorySection.left + inset
		val iy = inventorySection.top + inset
		val iw = inventorySection.width() - 2 * inset
		val ih = inventorySection.height() - 2 * inset
		val arrowW = u(s.iconSize) + 2 * u(s.spaceMd) + 2 * u(s.tileBorderWidth)
		val arrowH = (ih - gap) / 2
		arrowRects[0].set(ix + iw - arrowW, iy, ix + iw, iy + arrowH)
		arrowRects[1].set(ix + iw - arrowW, iy + arrowH + gap, ix + iw, iy + ih)
		// The items placed apart, and the rest in the grid
		val sideSet = s.sideObjects.toSet()
		gridItems = (0 until st.items).filter { i -> st.itemObjects.getOrNull(i)?.let { it in sideSet } != true }
		val apart = s.sideObjects.mapNotNull { obj -> st.itemObjects.indexOf(obj).takeIf { it >= 0 } }
		sideItems = (0 until s.sideSlots).map { apart.getOrNull(it) }

		// The grid, and the side column as wide as one of its tiles
		val room = iw - arrowW - gap
		val side = if (s.sideSlots > 0) 1 else 0
		columns = if (s.inventoryColumns > 0) s.inventoryColumns
			else max(1, floor((room + gap) / (u(s.tileMinWidth) + gap)).toInt() - side)
		tileW = (room - (columns + side - 1) * gap) / (columns + side)
		tileH = tileW / s.tileAspect
		listRect.set(ix, iy, ix + columns * tileW + (columns - 1) * gap, iy + ih)
		sideRects.clear()
		if (side > 0) {
			val sx = listRect.right + gap
			val sh = (ih - (s.sideSlots - 1) * gap) / s.sideSlots
			for (k in 0 until s.sideSlots)
				sideRects.add(RectF(sx, iy + k * (sh + gap), sx + tileW, iy + k * (sh + gap) + sh))
		}
		// Text items: columns of tiles (2 unless the style says), each row as high as a verb tile
		// of a 3-row grid, or as its longest text needs, flowing as in a conversation
		if (textMode) {
			columns = if (s.inventoryColumns > 0) s.inventoryColumns else 2
			tileW = (room - (columns - 1) * gap) / columns
			listRect.set(ix, iy, ix + room, iy + ih)
			textMinH = (vh - 2 * gap) / 3
			val pad = talkPadding(s)
			val k = itemFontScale(s, st)
			text.textSize = u(s.fontSize)
			textRowHeights = textItemVerbs.chunked(columns).map { row ->
				row.maxOf { v ->
					val font = if (s.verbGameFont && fontHeight > 0) verbTexts[st.verbIds[v]] else null
					val textH = if (font != null) wrapWords(font, (tileW - 2 * pad) / k).size.let { n -> (n * font.words.maxOf { it.height } + (n - 1) * lineGap()) * k.toFloat() }
						else { flowPaint.set(text); flowLayout(st.verbNames[v].replace('\n', ' '), (tileW - 2 * pad).toInt()).height.toFloat() }
					max(textMinH, textH + 2 * pad)
				}
			}
		}

		// A conversation: one section over the whole screen (no sentence line), a column of
		// answer tiles as high as a verb tile, and the arrows at the right
		talkSection.set(0f, 0f, w, h)
		val ty = talkSection.top + inset
		val th = talkSection.height() - 2 * inset
		val tArrowH = (th - gap) / 2
		talkArrowRects[0].set(talkSection.right - inset - arrowW, ty, talkSection.right - inset, ty + tArrowH)
		talkArrowRects[1].set(talkSection.right - inset - arrowW, ty + tArrowH + gap, talkSection.right - inset, ty + th)
		talkListRect.set(talkSection.left + inset, ty, talkArrowRects[0].left - gap, ty + th)
		talkTileH = (vh - 2 * gap) / 3 // A verb tile of the 3-row grid
		talkLines = st.verbNames.indices.filter { st.verbNames[it].isNotEmpty() }
		talkGameArrows = st.verbNames.indices.filter { st.verbNames[it].isEmpty() }
		// Each answer's tile is a verb tile and a line more for each line break
		val gameFont = s.verbGameFont && fontHeight > 0
		text.textSize = u(s.fontSize)
		// Each answer's tile is a verb tile, or taller for the lines its text flows to
		val pad = talkPadding(s)
		val flowW = talkListRect.width() - 2 * pad
		val k = talkScale(s)
		talkHeights = talkLines.map { v ->
			val font = if (gameFont) verbTexts[st.verbIds[v]] else null
			val textH = if (font != null) wrapWords(font, flowW / k).size.let { n -> (n * font.words.maxOf { it.height } + (n - 1) * lineGap()) * k.toFloat() }
				else { flowPaint.set(text); flowLayout(st.verbNames[v].replace('\n', ' '), flowW.toInt()).height.toFloat() }
			max(talkTileH, textH + 2 * pad)
		}

		scroll = scroll.coerceIn(0f, maxScroll())
	}

	// A fist fight: the two fighters above, each at the side where they stand, with their gauges;
	// below, the moves: a column to step back, one to block and one to punch, the punches toward
	// the opponent (the rows are high, middle and low), and the sucker punch apart, under them
	private val fighting get() = state?.let {
		it.mode == LowerInterfaceState.MODE_FIGHT && it.verbIds.size >= FIGHT_MOVES + 4 && it.gauges.size >= 7 } == true
	/** The player's tile and the opponent's. */
	internal val fighterRects = arrayOf(RectF(), RectF())

	private fun layoutFight(s: LowerInterfaceStyle, w: Float, h: Float) {
		val gap = u(s.spaceSm)
		val inset = u(s.sectionBorderWidth) + gap
		val opponentRight = state!!.gauges[0] != 0
		inventorySection.set(0f, 0f, w, h * 0.3f)
		verbSection.set(0f, inventorySection.bottom + gap, w, h)

		val half = (w - 2 * inset - gap) / 2
		val left = RectF(inset, inset, inset + half, inventorySection.bottom - inset)
		val right = RectF(left.right + gap, left.top, w - inset, left.bottom)
		fighterRects[0].set(if (opponentRight) left else right)
		fighterRects[1].set(if (opponentRight) right else left)

		val top = verbSection.top + inset
		val cw = (w - 2 * inset - 2 * gap) / 3
		// The last row only for games with a sucker punch
		val sucker = state!!.verbNames[FIGHT_MOVES - 1].isNotEmpty()
		val room = verbSection.bottom - inset - top
		val ch = if (sucker) (room - 3 * gap) / 3.7f else (room - 2 * gap) / 3
		fun cell(column: Int, row: Int, rows: Int = 1): RectF {
			val x = inset + (if (opponentRight) column else 2 - column) * (cw + gap)
			val y = top + row * (ch + gap)
			return RectF(x, y, x + cw, y + rows * ch + (rows - 1) * gap)
		}
		verbOrder = (0 until FIGHT_MOVES).toList()
		textItemVerbs = emptyList()
		textArrows = emptyList()
		verbRects.clear()
		for (row in 0..2)
			verbRects.add(cell(2, row))
		for (row in 0..2)
			verbRects.add(cell(1, row))
		verbRects.add(cell(0, 0, 3))
		if (sucker)
			verbRects.add(RectF(inset, top + 3 * (ch + gap), w - inset, verbSection.bottom - inset))
	}

	private fun drawFight(canvas: Canvas, s: LowerInterfaceStyle, st: LowerInterfaceState) {
		section(canvas, inventorySection, s)
		section(canvas, verbSection, s)
		for (fighter in 0..1)
			drawFighter(canvas, s, st, fighter)
		drawVerbs(canvas, s, st)
	}

	/** A fighter's name, health and power. */
	private fun drawFighter(canvas: Canvas, s: LowerInterfaceStyle, st: LowerInterfaceState, fighter: Int) {
		val r = fighterRects[fighter]
		tile(canvas, r, s)
		val pad = u(s.spaceMd) + u(s.tileBorderWidth)
		val rowH = (r.height() - 2 * pad) / 3
		val room = r.width() - 2 * pad
		// The labels as large as the verbs, if they fit; both fighters' the same
		var k = verbFontScale(s, st)
		for (v in FIGHT_MOVES until FIGHT_MOVES + 4) {
			val t = verbTexts[st.verbIds[v]] ?: continue
			val share = if (v < FIGHT_MOVES + 2) 1f else 0.5f // The gauge gets at least half the row
			k = min(k, floor(min(room * share / max(1, textWidth(t)), rowH / t.words.maxOf { it.height })).toInt())
		}
		k = max(1, k)
		text.textSize = min(u(s.fontSize) * 0.8f, rowH * 0.8f)
		val labels = (FIGHT_MOVES + 2..FIGHT_MOVES + 3).toList()
		val labelW = labels.maxOf { v ->
			fightFont(s, st, v)?.let { textWidth(it) * k.toFloat() } ?: text.measureText(st.verbNames[v])
		}
		drawLabel(canvas, s, st, FIGHT_MOVES + fighter, r.left + pad, r.top + pad + rowH / 2, k, s.tileColorActive)
		for ((n, v) in labels.withIndex()) {
			val y = r.top + pad + (n + 1.5f) * rowH
			drawLabel(canvas, s, st, v, r.left + pad, y, k, s.tileColor)
			val percent = st.gauges[1 + 2 * fighter + n].coerceIn(0, 100)
			val bar = gaugeRect(fighter, n, labelW)
			fill.color = s.fightGaugeBg
			canvas.drawRect(bar, fill)
			val stamina = if (n == 0) st.gauges[5 + fighter].coerceIn(0, 100 - percent) else 0
			if (stamina > 0) {
				fill.color = s.fightStamina
				canvas.drawRect(bar.left, bar.top, bar.left + bar.width() * (percent + stamina) / 100f, bar.bottom, fill)
			}
			fill.color = when {
				n == 1 -> s.fightPower
				percent <= 20 -> s.fightHealthCritical
				percent <= 40 -> s.fightHealthLow
				else -> s.fightHealth
			}
			canvas.drawRect(bar.left, bar.top, bar.left + bar.width() * percent / 100f, bar.bottom, fill)
		}
	}

	/** The gauge [n] (0 health, 1 power) of a fighter, right of labels [labelW] wide. */
	private fun gaugeRect(fighter: Int, n: Int, labelW: Float): RectF {
		val s = style!!
		val r = fighterRects[fighter]
		val pad = u(s.spaceMd) + u(s.tileBorderWidth)
		val rowH = (r.height() - 2 * pad) / 3
		val y = r.top + pad + (n + 1.5f) * rowH
		return RectF(r.left + pad + labelW + 2 * u(s.spaceMd), y - rowH * 0.3f, r.right - pad, y + rowH * 0.3f)
	}

	private fun fightFont(s: LowerInterfaceStyle, st: LowerInterfaceState, v: Int) =
		if (s.verbGameFont) verbTexts[st.verbIds[v]] else null

	private fun textWidth(t: FontText) = t.words.sumOf { it.width } + (t.words.size - 1) * spaceWidth()

	/** Verb [v]'s name from [left], centred on [y]. */
	private fun drawLabel(canvas: Canvas, s: LowerInterfaceStyle, st: LowerInterfaceState, v: Int, left: Float, y: Float, k: Int, color: Int) {
		val font = fightFont(s, st, v)
		if (font != null) {
			drawWords(canvas, font, listOf(font.words), left, y - font.words.maxOf { it.height } * k / 2f, k.toFloat(), color, s.tileShadow)
			return
		}
		text.textAlign = Paint.Align.LEFT
		text.color = color
		canvas.drawText(st.verbNames[v], left, y - (text.descent() + text.ascent()) / 2, text)
		text.textAlign = Paint.Align.CENTER
	}

	/** Touches in a fight: a move counts when the finger lands, with any finger (two thumbs). */
	private fun fightTouch(e: MotionEvent): Boolean {
		val st = state ?: return true
		when (e.actionMasked) {
			MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
				val x = e.getX(e.actionIndex)
				val y = e.getY(e.actionIndex)
				pressedVerb = verbRects.indexOfFirst { it.contains(x, y) }
				if (pressedVerb >= 0)
					send(TAP_VERB, st.verbIds[pressedVerb])
				invalidate()
			}
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
				cancelTouch()
				invalidate()
			}
		}
		return true
	}

	// A conversation's layout
	private val talkSection = RectF()
	internal val talkListRect = RectF()
	internal val talkArrowRects = arrayOf(RectF(), RectF())
	private var talkTileH = 0f
	private var talkHeights: List<Float> = emptyList()
	/** The answer lines and the game's own arrows (indexes into the state's verbs). */
	internal var talkLines: List<Int> = emptyList()
	private var talkGameArrows: List<Int> = emptyList()

	private val talking get() = state?.mode == LowerInterfaceState.MODE_TALK

	private fun talkMaxScroll(): Float {
		val gap = u(style?.spaceSm ?: return 0f)
		val content = talkHeights.sum() + max(0, talkHeights.size - 1) * gap
		return max(0f, content - talkListRect.height())
	}

	internal fun talkRect(index: Int, out: RectF): RectF {
		val gap = u(style!!.spaceSm)
		var y = talkListRect.top - scroll
		for (n in 0 until index)
			y += (talkHeights.getOrNull(n) ?: talkTileH) + gap
		val h = talkHeights.getOrNull(index) ?: talkTileH
		return out.apply { set(talkListRect.left, y, talkListRect.right, y + h) }
	}

	/** Can arrow [a] (0 up, 1 down) scroll: the list here, else the game's own arrow. */
	private fun talkCanScroll(a: Int): Boolean {
		val local = if (a == 0) scroll > 0.5f else scroll < talkMaxScroll() - 0.5f
		val st = state ?: return local
		return local || talkGameArrows.getOrNull(a)?.let { st.verbActive[it] } == true
	}

	/** The room around an answer's text in its tile: twice the larger spacing. */
	private fun talkPadding(s: LowerInterfaceStyle) = 2 * u(s.spaceMd) + u(s.tileBorderWidth)

	/** Answers in the game's font: the verbs' size plus talk-font-step whole multiples of its pixels. */
	private fun talkScale(s: LowerInterfaceStyle) = max(1, fontScale(u(s.fontSize) * 0.8f * s.gameFontScale) + s.talkFontStep)

	private fun drawTalk(canvas: Canvas, s: LowerInterfaceStyle, st: LowerInterfaceState) {
		section(canvas, talkSection, s)
		canvas.save()
		canvas.clipRect(talkListRect)
		val r = RectF()
		var i = 0
		while (talkTileH > 0f && i < 200) {
			talkRect(i, r)
			if (i >= talkLines.size && r.top > talkListRect.bottom)
				break // the lines, then empty tiles to fill the box
			i++
			if (r.bottom < talkListRect.top || r.top > talkListRect.bottom)
				continue
			tile(canvas, r, s)
			val v = talkLines.getOrNull(i - 1) ?: continue
			val (color, shadow) = if (pressedVerb == v) s.tileColorPressed to s.tileShadowPressed else s.tileColor to s.tileShadow
			text.textSize = u(s.fontSize)
			text.color = color
			val font = if (s.verbGameFont) verbTexts[st.verbIds[v]] else null
			if (font != null)
				drawFontFlow(canvas, font, r, talkPadding(s), talkScale(s).toFloat(), color, shadow)
			else
				drawFlow(canvas, st.verbNames[v], r, talkPadding(s), color, shadow)
		}
		canvas.restore()
		for (a in 0..1)
			drawArrowTile(canvas, s, talkArrowRects[a], a, talkCanScroll(a))
	}

	/** An arrow tile: [a] 0 up, 1 down; dimmed when it can't scroll. */
	private fun drawArrowTile(canvas: Canvas, s: LowerInterfaceStyle, rect: RectF, a: Int, canScroll: Boolean) {
		tile(canvas, rect, s)
		val alpha = if (canScroll) 255 else 90
		val shadow = if (pressedArrow == a) s.tileShadowPressed else s.tileShadow
		if (Color.alpha(shadow) > 0) {
			arrowPaint.color = shadow
			arrowPaint.alpha = Color.alpha(shadow) * alpha / 255
			canvas.save()
			canvas.translate(u(2f), u(2f))
			drawArrow(canvas, rect, u(s.iconSize), a == 1)
			canvas.restore()
		}
		arrowPaint.color = if (pressedArrow == a) s.tileColorPressed else s.tileColor
		arrowPaint.alpha = alpha
		drawArrow(canvas, rect, u(s.iconSize), a == 1)
	}

	/** Arrow [a] in a conversation: a row of the list here, else the game's own arrow. */
	private fun talkArrow(a: Int) {
		val local = if (a == 0) scroll > 0.5f else scroll < talkMaxScroll() - 0.5f
		val st = state ?: return
		if (local) {
			val gap = u(style!!.spaceSm)
			val target = (floor(scroll / (talkTileH + gap) + 0.5f) + (if (a == 0) -1 else 1)) * (talkTileH + gap)
			scroll = target.coerceIn(0f, talkMaxScroll())
			invalidate()
		} else {
			talkGameArrows.getOrNull(a)?.takeIf { st.verbActive[it] }?.let { send(TAP_VERB, st.verbIds[it]) }
		}
	}

	/** Rows of tiles: the items', and empty ones to fill the box. */
	private fun tileRows(): Int {
		val s = style ?: return 0
		val gap = u(s.spaceSm)
		val itemRows = ceil(gridItems.size / columns.toFloat()).toInt()
		val visibleRows = ceil((listRect.height() + gap) / (tileH + gap)).toInt()
		return max(itemRows, visibleRows)
	}

	private fun maxScroll(): Float {
		if (talking)
			return talkMaxScroll()
		val s = style ?: return 0f
		val gap = u(s.spaceSm)
		if (textMode)
			return max(0f, textRowHeights.sum() + max(0, textRowHeights.size - 1) * gap - listRect.height())
		val itemRows = ceil(gridItems.size / columns.toFloat()).toInt()
		val content = itemRows * tileH + max(0, itemRows - 1) * gap
		return max(0f, content - listRect.height())
	}

	internal fun tileRect(index: Int, out: RectF): RectF {
		val gap = u(style!!.spaceSm)
		val c = index % columns
		val r = index / columns
		val x = listRect.left + c * (tileW + gap)
		val y = listRect.top + r * (tileH + gap) - scroll
		return out.apply { set(x, y, x + tileW, y + tileH) }
	}

	/** Text item tile [index] (also the empty ones after the items). */
	internal fun textTileRect(index: Int, out: RectF): RectF {
		val gap = u(style!!.spaceSm)
		val r = index / columns
		var y = listRect.top - scroll
		for (n in 0 until r)
			y += (textRowHeights.getOrNull(n) ?: textMinH) + gap
		val x = listRect.left + (index % columns) * (tileW + gap)
		return out.apply { set(x, y, x + tileW, y + (textRowHeights.getOrNull(r) ?: textMinH)) }
	}

	/** Can arrow [a] (0 up, 1 down) scroll the text items: the list here, else the game's slots. */
	private fun textCanScroll(a: Int): Boolean {
		val local = if (a == 0) scroll > 0.5f else scroll < maxScroll() - 0.5f
		val st = state ?: return local
		return local || textArrows.getOrNull(a)?.let { st.verbActive[it] } == true
	}

	/** Arrow [a] with text items: a row of the list here, else the game's own arrow. */
	private fun textArrow(a: Int) {
		val st = state ?: return
		val local = if (a == 0) scroll > 0.5f else scroll < maxScroll() - 0.5f
		if (local) {
			val gap = u(style!!.spaceSm)
			scroll = (scroll + (if (a == 0) -1 else 1) * (textMinH + gap)).coerceIn(0f, maxScroll())
			invalidate()
		} else {
			textArrows.getOrNull(a)?.takeIf { st.verbActive[it] }?.let { send(TAP_VERB, st.verbIds[it]) }
		}
	}

	private fun drawTextItems(canvas: Canvas, s: LowerInterfaceStyle, st: LowerInterfaceState) {
		canvas.save()
		canvas.clipRect(listRect)
		val r = RectF()
		var i = 0
		while (textMinH > 0f && i < 400) {
			textTileRect(i, r)
			if (i >= textItemVerbs.size && i % columns == 0 && r.top > listRect.bottom)
				break // the items, then empty tiles to fill the box
			i++
			if (r.bottom < listRect.top || r.top > listRect.bottom)
				continue
			tile(canvas, r, s)
			val v = textItemVerbs.getOrNull(i - 1) ?: continue
			val (color, shadow) = if (pressedVerb == v) s.tileColorPressed to s.tileShadowPressed else s.itemColor to s.tileShadow
			text.textSize = u(s.fontSize)
			text.color = color
			val font = if (s.verbGameFont) verbTexts[st.verbIds[v]] else null
			if (font != null)
				drawFontFlow(canvas, font, r, talkPadding(s), itemFontScale(s, st).toFloat(), color, shadow)
			else
				drawFlow(canvas, st.verbNames[v], r, talkPadding(s), color, shadow)
		}
		canvas.restore()
		for (a in 0..1)
			drawArrowTile(canvas, s, arrowRects[a], a, textCanScroll(a))
	}

	override fun onDraw(canvas: Canvas) {
		val s = style ?: return
		canvas.drawColor(s.surface)
		val st = state ?: return
		if (fighting) {
			drawFight(canvas, s, st)
			return
		}
		if (st.mode != LowerInterfaceState.MODE_PLAY && st.mode != LowerInterfaceState.MODE_TALK)
			return

		// A conversation has no sentence line
		if (st.mode == LowerInterfaceState.MODE_TALK) {
			drawTalk(canvas, s, st)
			return
		}

		// The sentence line
		text.textSize = u(s.actionFontSize)
		text.color = s.actionColor
		val sentenceFont = sentenceText
		if (s.actionGameFont && sentenceFont != null && st.sentence.isNotEmpty())
			drawFontText(canvas, sentenceFont, actionRect, u(s.sectionBorderWidth), u(s.actionFontSize) * 0.8f * s.gameFontScale, s.actionColor, s.tileShadow, s.actionFontPixel)
		else
			drawFitted(canvas, st.sentence.replace('\n', ' '), actionRect, u(s.sectionBorderWidth), s.tileShadow)

		// No verbs: only the sentence line (Monkey Island 2's coffin boat: "Row to")
		if (st.verbIds.isEmpty())
			return

		section(canvas, verbSection, s)
		section(canvas, inventorySection, s)

		drawVerbs(canvas, s, st)

		if (textMode) {
			drawTextItems(canvas, s, st)
			return
		}

		// Items, clipped to their box
		canvas.save()
		canvas.clipRect(listRect)
		val r = RectF()
		val rows = tileRows()
		for (i in 0 until rows * columns) {
			tileRect(i, r)
			if (r.bottom < listRect.top || r.top > listRect.bottom)
				continue
			tile(canvas, r, s)
			val item = gridItems.getOrNull(i) ?: continue
			val picture = pictureOf(item) ?: continue
			drawPicture(canvas, picture, r, u(s.spaceSm) + u(s.tileBorderWidth), pressedItem == item)
		}
		canvas.restore()

		// The items placed apart
		for (k in sideRects.indices) {
			tile(canvas, sideRects[k], s)
			val item = sideItems.getOrNull(k) ?: continue
			val picture = pictureOf(item) ?: continue
			drawPicture(canvas, picture, sideRects[k], u(s.spaceSm) + u(s.tileBorderWidth), pressedItem == item)
		}

		// Arrows
		for (a in 0..1) {
			tile(canvas, arrowRects[a], s)
			val canScroll = if (a == 0) scroll > 0.5f else scroll < maxScroll() - 0.5f
			val alpha = if (canScroll) 255 else 90
			val shadow = if (pressedArrow == a) s.tileShadowPressed else s.tileShadow
			if (Color.alpha(shadow) > 0) {
				arrowPaint.color = shadow
				arrowPaint.alpha = Color.alpha(shadow) * alpha / 255
				canvas.save()
				canvas.translate(u(2f), u(2f))
				drawArrow(canvas, arrowRects[a], u(s.iconSize), a == 1)
				canvas.restore()
			}
			arrowPaint.color = if (pressedArrow == a) s.tileColorPressed else s.tileColor
			arrowPaint.alpha = alpha
			drawArrow(canvas, arrowRects[a], u(s.iconSize), a == 1)
		}
	}

	private fun drawVerbs(canvas: Canvas, s: LowerInterfaceStyle, st: LowerInterfaceState) {
		val verbPadding = verbPadding(s)
		val verbPixel = if (s.verbGameFont) verbFontScale(s, st) else 0
		for (n in verbRects.indices) {
			val i = verbOrder.getOrNull(n) ?: continue
			val (color, shadow) = when {
				pressedVerb == i -> s.tileColorPressed to s.tileShadowPressed
				st.verbActive[i] -> s.tileColorActive to s.tileShadowActive
				else -> s.tileColor to s.tileShadow
			}
			tile(canvas, verbRects[n], s)
			text.textSize = u(s.fontSize)
			text.color = color
			val font = if (s.verbGameFont) verbTexts[st.verbIds[i]] else null
			if (font != null)
				drawFontText(canvas, font, verbRects[n], verbPadding, 0f, color, shadow, verbPixel)
			else
				drawFitted(canvas, st.verbNames[i], verbRects[n], verbPadding, shadow)
		}
	}

	private fun section(canvas: Canvas, r: RectF, s: LowerInterfaceStyle) {
		val b = u(s.sectionBorderWidth)
		fill.style = Paint.Style.STROKE
		fill.strokeWidth = b
		fill.color = s.sectionBorderColor
		canvas.drawRect(r.left + b / 2, r.top + b / 2, r.right - b / 2, r.bottom - b / 2, fill)
		fill.style = Paint.Style.FILL
	}

	/** A tile: its background, the light edge top and left, the shadow bottom and right. */
	private fun tile(canvas: Canvas, r: RectF, s: LowerInterfaceStyle) {
		val b = u(s.tileBorderWidth)
		fill.style = Paint.Style.FILL
		fill.color = s.tileBg
		canvas.drawRect(r, fill)
		fill.color = s.tileBorderShadow
		canvas.drawRect(r.left, r.bottom - b, r.right, r.bottom, fill)
		canvas.drawRect(r.right - b, r.top, r.right, r.bottom, fill)
		fill.color = s.tileBorderLight
		canvas.drawRect(r.left, r.top, r.right, r.top + b, fill)
		canvas.drawRect(r.left, r.top, r.left + b, r.bottom, fill)
	}

	/** One line, centred, made smaller when it would not fit; with a hard shadow 2 px down and right. */
	private fun drawFitted(canvas: Canvas, s: String, r: RectF, padding: Float, shadow: Int = Color.TRANSPARENT) {
		if (s.isEmpty())
			return
		val lines = s.split('\n')
		val room = r.width() - 2 * padding
		val size = text.textSize
		val needed = lines.maxOf { text.measureText(it) }
		if (needed > room && room > 0)
			text.textSize = size * room / needed
		val lineH = text.fontSpacing
		val first = r.centerY() - lineH * (lines.size - 1) / 2 - (text.descent() + text.ascent()) / 2
		for ((n, line) in lines.withIndex()) {
			val y = first + n * lineH
			if (Color.alpha(shadow) > 0) {
				val color = text.color
				text.color = shadow
				canvas.drawText(line, r.centerX() + u(2f), y + u(2f), text)
				text.color = color
			}
			canvas.drawText(line, r.centerX(), y, text)
		}
		text.textSize = size
	}

	/** An item's picture, as large as fits in whole multiples of its pixels where it can. */
	private fun drawPicture(canvas: Canvas, picture: Bitmap, r: RectF, padding: Float, pressed: Boolean) {
		val room = RectF(r.left + padding, r.top + padding, r.right - padding, r.bottom - padding)
		var k = min(room.width() / picture.width, room.height() / picture.height)
		if (k >= 2)
			k = floor(k)
		val w = picture.width * k
		val h = picture.height * k
		val dst = RectF(room.centerX() - w / 2, room.centerY() - h / 2, room.centerX() + w / 2, room.centerY() + h / 2)
		picturePaint.alpha = if (pressed) 170 else 255
		canvas.drawBitmap(picture, Rect(0, 0, picture.width, picture.height), dst, picturePaint)
	}

	/** The design's arrow (lucide arrow-up, a 24 x 24 icon drawn with 2 wide strokes). */
	private fun drawArrow(canvas: Canvas, r: RectF, size: Float, down: Boolean) {
		val k = size / 24f
		val path = Path().apply {
			moveTo(5f, 12f); lineTo(12f, 5f); lineTo(19f, 12f)
			moveTo(12f, 19f); lineTo(12f, 5f)
		}
		canvas.save()
		canvas.translate(r.centerX() - size / 2, r.centerY() - size / 2)
		if (down)
			canvas.rotate(180f, size / 2, size / 2)
		canvas.scale(k, k)
		arrowPaint.strokeWidth = 2f
		canvas.drawPath(path, arrowPaint)
		canvas.restore()
	}

	// Touches: a tap is the left button, a long press the right one; a drag on the items scrolls them

	private val handler = Handler(Looper.getMainLooper())
	private var downX = 0f
	private var downY = 0f
	private var downScroll = 0f
	private var dragging = false
	private var longPressed = false
	private var pressedVerb = -1
	private var pressedItem = -1
	private var pressedArrow = -1

	private val longPress = Runnable {
		if (pressedVerb < 0 && pressedItem < 0)
			return@Runnable
		longPressed = true
		performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
		fire(right = true)
	}

	private fun cancelTouch() {
		handler.removeCallbacks(longPress)
		pressedVerb = -1
		pressedItem = -1
		pressedArrow = -1
		dragging = false
	}

	private fun fire(right: Boolean) {
		val st = state ?: return
		val button = if (right) 1 else 0
		if (pressedVerb >= 0)
			send(TAP_VERB + button, st.verbIds[pressedVerb])
		else if (pressedItem >= 0)
			send(TAP_ITEM + button, pressedItem)
	}

	private fun scrollBy(rows: Int) {
		val gap = u(style!!.spaceSm)
		val target = (floor(scroll / (tileH + gap) + 0.5f) + rows) * (tileH + gap)
		scroll = target.coerceIn(0f, maxScroll())
		invalidate()
	}

	/** Touches in a conversation: a tap on a line answers, a drag scrolls, the arrows scroll. */
	private fun talkTouch(e: MotionEvent): Boolean {
		val st = state ?: return true
		val slop = 12 * resources.displayMetrics.density
		when (e.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				cancelTouch()
				downX = e.x
				downY = e.y
				downScroll = scroll
				pressedArrow = talkArrowRects.indexOfFirst { it.contains(e.x, e.y) }
				if (talkListRect.contains(e.x, e.y)) {
					val r = RectF()
					pressedVerb = talkLines.indices.firstOrNull { talkRect(it, r).contains(e.x, e.y) }?.let { talkLines[it] } ?: -1
				}
				invalidate()
			}
			MotionEvent.ACTION_MOVE -> {
				if (!dragging && talkListRect.contains(downX, downY) && abs(e.y - downY) > slop) {
					dragging = true
					pressedVerb = -1
				}
				if (dragging) {
					scroll = (downScroll - (e.y - downY)).coerceIn(0f, talkMaxScroll())
					invalidate()
				} else if (abs(e.x - downX) > slop || abs(e.y - downY) > slop) {
					pressedVerb = -1
					pressedArrow = -1
					invalidate()
				}
			}
			MotionEvent.ACTION_UP -> {
				if (!dragging) {
					if (pressedArrow >= 0)
						talkArrow(pressedArrow)
					else if (pressedVerb >= 0)
						send(TAP_VERB, st.verbIds[pressedVerb])
				}
				cancelTouch()
				invalidate()
			}
			MotionEvent.ACTION_CANCEL -> {
				cancelTouch()
				invalidate()
			}
		}
		return true
	}

	override fun onTouchEvent(e: MotionEvent): Boolean {
		val st = state
		if (style != null && fighting)
			return fightTouch(e)
		if (style == null || st == null || st.verbIds.isEmpty() ||
				(st.mode != LowerInterfaceState.MODE_PLAY && st.mode != LowerInterfaceState.MODE_TALK))
			return true // black, or only the sentence line: touches go nowhere
		if (st.mode == LowerInterfaceState.MODE_TALK)
			return talkTouch(e)
		val slop = 12 * resources.displayMetrics.density
		when (e.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				cancelTouch()
				longPressed = false
				downX = e.x
				downY = e.y
				downScroll = scroll
				pressedVerb = verbRects.indexOfFirst { it.contains(e.x, e.y) }.let { verbOrder.getOrElse(it) { -1 } }
				pressedArrow = arrowRects.indexOfFirst { it.contains(e.x, e.y) }
				if (textMode && listRect.contains(e.x, e.y)) {
					val r = RectF()
					pressedVerb = textItemVerbs.indices.firstOrNull { textTileRect(it, r).contains(e.x, e.y) }?.let { textItemVerbs[it] } ?: -1
				} else if (listRect.contains(e.x, e.y)) {
					val r = RectF()
					pressedItem = gridItems.indices.firstOrNull { tileRect(it, r).contains(e.x, e.y) }?.let { gridItems[it] } ?: -1
				}
				sideRects.indexOfFirst { it.contains(e.x, e.y) }.takeIf { it >= 0 }?.let { k ->
					pressedItem = sideItems.getOrNull(k) ?: -1
				}
				if (pressedVerb >= 0 || pressedItem >= 0)
					handler.postDelayed(longPress, LONG_PRESS_MS)
				invalidate()
			}
			MotionEvent.ACTION_MOVE -> {
				if (!dragging && listRect.contains(downX, downY) && abs(e.y - downY) > slop && !longPressed) {
					dragging = true
					handler.removeCallbacks(longPress)
					pressedItem = -1
					pressedVerb = -1
				}
				if (dragging) {
					scroll = (downScroll - (e.y - downY)).coerceIn(0f, maxScroll())
					invalidate()
				} else if (abs(e.x - downX) > slop || abs(e.y - downY) > slop) {
					// Slid off: nothing is pressed
					handler.removeCallbacks(longPress)
					pressedVerb = -1
					pressedItem = -1
					pressedArrow = -1
					invalidate()
				}
			}
			MotionEvent.ACTION_UP -> {
				handler.removeCallbacks(longPress)
				if (!dragging && !longPressed) {
					if (pressedArrow >= 0 && textMode)
						textArrow(pressedArrow)
					else if (pressedArrow >= 0)
						scrollBy(if (pressedArrow == 0) -1 else 1)
					else
						fire(right = false)
				}
				cancelTouch()
				invalidate()
			}
			MotionEvent.ACTION_CANCEL -> {
				cancelTouch()
				invalidate()
			}
		}
		return true
	}
}
