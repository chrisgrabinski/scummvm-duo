package app.scummvmduo.frontend

import android.content.Context
import java.io.File

/** A game added to ScummVM: a target (section) of scummvm.ini. */
data class Game(
	val target: String,
	val description: String,
	val engineId: String,
	val gameId: String,
	val path: String,
)

/**
 * Reads ScummVM's configuration file, which the engine writes: the frontend
 * shows what is in it, so both always agree on the games.
 */
object ScummVMIni {
	fun file(context: Context) = File(context.filesDir, "scummvm.ini")

	/** The sections of an ini file, with their keys, in file order. */
	fun parse(text: String): LinkedHashMap<String, LinkedHashMap<String, String>> {
		val sections = LinkedHashMap<String, LinkedHashMap<String, String>>()
		var current: LinkedHashMap<String, String>? = null
		for (raw in text.lineSequence()) {
			val line = raw.trim()
			if (line.isEmpty() || line.startsWith("#") || line.startsWith(";"))
				continue
			if (line.startsWith("[") && line.endsWith("]")) {
				current = sections.getOrPut(line.substring(1, line.length - 1)) { LinkedHashMap() }
				continue
			}
			val eq = line.indexOf('=')
			if (eq > 0 && current != null)
				current[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
		}
		return sections
	}

	/** The games, sorted by name; empty when ScummVM has not run yet. */
	fun readGames(context: Context): List<Game> {
		val f = file(context)
		if (!f.exists())
			return emptyList()
		return parse(f.readText())
			.filter { (_, keys) -> keys.containsKey("gameid") }
			.map { (target, keys) ->
				Game(
					target = target,
					description = keys["description"] ?: target,
					engineId = keys["engineid"] ?: "",
					gameId = keys["gameid"] ?: "",
					path = keys["path"] ?: "",
				)
			}
			.sortedBy { it.description.lowercase() }
	}
}
