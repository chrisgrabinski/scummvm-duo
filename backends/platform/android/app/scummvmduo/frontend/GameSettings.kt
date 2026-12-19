package app.scummvmduo.frontend

/** One choice of a setting: what the user sees, and the ini value (null = ScummVM's default). */
data class Choice(val label: String, val value: String?)

/** A per-game setting: a key in the game's scummvm.ini section. */
data class Setting(val key: String, val label: String, val choices: List<Choice>,
		/** The engines it applies to; null for all. */
		val engines: Set<String>? = null) {
	fun appliesTo(game: Game) = engines == null || game.engineId in engines

	/** The choice the game has now; an unknown value shows as the first, the default. */
	fun current(game: Game): Choice {
		val value = game.settings[key]
		return choices.firstOrNull { it.value == value } ?: choices.first()
	}
}

private fun volume(key: String, label: String) = Setting(key, label,
	listOf(Choice("Default", null)) + (0..8).map { step ->
		Choice("${step * 100 / 8} %", (step * 32).toString())
	})

/**
 * The settings the library offers per game. They are ScummVM's own keys, so its
 * launcher under "Advanced" shows the same values.
 */
val GAME_SETTINGS = listOf(
	Setting("touch_mode_2d_games", "Touch control", listOf(
		Choice("Default (mouse)", null),
		Choice("Mouse: tap where you point", "mouse"),
		Choice("Touchpad: drag the cursor", "touchpad"),
		Choice("Gamepad", "gamepad"),
	)),
	Setting("dual_screen", "Bottom screen", listOf(
		Choice("Verbs and inventory", null),
		Choice("Off: whole game on top", "false"),
	), engines = setOf("scumm")), // only SCUMM games have the two-screen layout so far
	Setting("music_driver", "Music", listOf(
		Choice("Default", null),
		Choice("AdLib", "adlib"),
		Choice("General MIDI (FluidSynth)", "fluidsynth"),
		Choice("Roland MT-32 (needs its ROMs)", "mt32"),
		Choice("PC speaker", "pcspk"),
		Choice("Off", "null"),
	)),
	Setting("subtitles", "Subtitles", listOf(
		Choice("Default", null),
		Choice("On", "true"),
		Choice("Off", "false"),
	)),
	volume("music_volume", "Music volume"),
	volume("sfx_volume", "Effects volume"),
	volume("speech_volume", "Speech volume"),
)
