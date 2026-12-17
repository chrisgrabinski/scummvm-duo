package app.scummvmduo.frontend

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The library's colours. Besides the default, the themes follow the verb and
 * inventory panels of LucasArts' games, the part of the screen the Duo's bottom
 * display now shows.
 */
data class LibraryTheme(
	val id: String,
	val name: String,
	val inspiredBy: String,
	/** The page behind everything. */
	val background: Color,
	/** Tiles, buttons and fields at rest. */
	val surface: Color,
	/** The same, focused. */
	val surfaceHigh: Color,
	/** Edge of surfaces at rest (the bevel of the panels in Explorer). */
	val outline: Color,
	/** Focus frames, selected values, the main button. */
	val accent: Color,
	/** Text on the accent. */
	val onAccent: Color,
	/** Titles and labels. */
	val text: Color,
	/** Secondary text: platforms, hints. */
	val muted: Color,
	/** Section headings, like the sentence line above the verbs. */
	val heading: Color,
	/** A hard drop shadow under the text, as DOTT's verbs have; none when transparent. */
	val shadow: Color = Color.Transparent,
)

val THEMES = listOf(
	LibraryTheme(
		id = "default", name = "Default", inspiredBy = "ScummVM Duo",
		background = Color(0xFF221A33), surface = Color(0xFF342A4A), surfaceHigh = Color(0xFF43375E),
		outline = Color.Transparent, accent = Color(0xFFFFB648), onAccent = Color(0xFF221A33),
		text = Color.White, muted = Color.White.copy(alpha = 0.6f), heading = Color.White.copy(alpha = 0.6f),
	),
	// Indiana Jones and the Last Crusade, The Secret of Monkey Island: EGA green
	// verbs on black, the inventory in magenta, the sentence line in cyan
	LibraryTheme(
		id = "classic", name = "Classic", inspiredBy = "Last Crusade, Monkey Island",
		background = Color(0xFF000000), surface = Color(0xFF0E0E0E), surfaceHigh = Color(0xFF1A2A1A),
		outline = Color(0xFF1E1E1E), accent = Color(0xFF55FF55), onAccent = Color(0xFF000000),
		text = Color(0xFF55FF55), muted = Color(0xFFFF55FF), heading = Color(0xFF55FFFF),
	),
	// Fate of Atlantis, Monkey Island 2: brown bevelled buttons, beige letters
	LibraryTheme(
		id = "explorer", name = "Explorer", inspiredBy = "Fate of Atlantis, Monkey Island 2",
		background = Color(0xFF16110A), surface = Color(0xFF574A34), surfaceHigh = Color(0xFF6E5E43),
		outline = Color(0xFF2A2116), accent = Color(0xFFD9C79A), onAccent = Color(0xFF2A2116),
		text = Color(0xFFCDBD94), muted = Color(0xFF9C8C68), heading = Color(0xFF3FB5C8),
	),
	// Day of the Tentacle: blue letters with a purple shadow on dark plum
	LibraryTheme(
		id = "whacky", name = "Whacky", inspiredBy = "Day of the Tentacle",
		background = Color(0xFF0A0208), surface = Color(0xFF240A1E), surfaceHigh = Color(0xFF3A1032),
		outline = Color(0xFF3A0C34), accent = Color(0xFF2F6BE8), onAccent = Color(0xFFFFFFFF),
		text = Color(0xFF4C86FF), muted = Color(0xFF9A3FB0), heading = Color(0xFF2F6BE8),
		shadow = Color(0xFF7A1E8A),
	),
)

val LocalLibraryTheme = staticCompositionLocalOf { THEMES.first() }

object ThemePreference {
	private const val KEY = "theme"

	fun load(context: Context): LibraryTheme {
		val id = context.getSharedPreferences("library", 0).getString(KEY, null)
		return THEMES.firstOrNull { it.id == id } ?: THEMES.first()
	}

	fun save(context: Context, theme: LibraryTheme) {
		context.getSharedPreferences("library", 0).edit().putString(KEY, theme.id).apply()
	}
}
