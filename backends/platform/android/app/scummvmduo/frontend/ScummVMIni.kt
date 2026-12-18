package app.scummvmduo.frontend

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File

/** A game added to ScummVM: a target (section) of scummvm.ini. */
data class Game(
	val target: String,
	val description: String,
	val engineId: String,
	val gameId: String,
	val path: String,
	val platform: String = "",
	val extra: String = "",
	val settings: Map<String, String> = emptyMap(),
	/** Its folder is gone, or the app may no longer read it (see [missingFolder]). */
	val missing: Boolean = false,
) {
	/** The name without ScummVM's "(variant/platform/language)" suffix. */
	val title: String get() = description.replace(Regex("""\s*\([^()]*\)\s*$"""), "").ifEmpty { description }

	/**
	 * Whether this build has the game's engine. ScummVM recognises the games of
	 * every engine (detection-full), but the app includes only some engines.
	 */
	val supported: Boolean get() = SUPPORTED_ENGINES?.contains(engineId) ?: true

	/** Whether a tap starts it: its engine is in the app and its files are there. */
	val playable: Boolean get() = supported && !missing

	/** What the game runs as, e.g. "DOS · V2" or "FM Towns". */
	val subtitle: String get() = listOf(platformName(platform), extra).filter { it.isNotEmpty() }.joinToString(" · ")
}

/**
 * The engines built into the app, as configure reported them in CI. A build
 * without the list (a local one) treats every engine as built in.
 */
val SUPPORTED_ENGINES: Set<String>? =
	org.scummvm.scummvm.BuildConfig.ENGINES.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet().ifEmpty { null }

/** ScummVM's platform codes (common/platform.cpp) as people know them. */
fun platformName(code: String): String = when (code.lowercase()) {
	"" -> ""
	"pc" -> "DOS"
	"pc98" -> "PC-98"
	"windows" -> "Windows"
	"macintosh" -> "Macintosh"
	"amiga" -> "Amiga"
	"atari" -> "Atari ST"
	"fmtowns" -> "FM Towns"
	"segacd" -> "Sega CD"
	"pce" -> "PC Engine"
	"c64" -> "Commodore 64"
	"nes" -> "NES"
	"apple2gs" -> "Apple IIGS"
	"apple2" -> "Apple II"
	"3do" -> "3DO"
	"wii" -> "Wii"
	"linux" -> "Linux"
	"ios" -> "iOS"
	"android" -> "Android"
	else -> code.replaceFirstChar { it.uppercase() }
}

/**
 * Reads ScummVM's configuration file, which the engine writes: the frontend
 * shows what is in it, so both always agree on the games.
 */
object ScummVMIni {
	fun file(context: Context) = File(context.filesDir, "scummvm.ini")

	/** Whether the file has a section for this target (links name games by target). */
	@JvmStatic
	fun hasTarget(context: Context, target: String): Boolean {
		val f = file(context)
		return f.exists() && runCatching { parse(f.readText()).containsKey(target) }.getOrDefault(false)
	}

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

	/**
	 * Sets (or with null removes) keys of one game's section and writes the file
	 * back, keeping every other line as it was. ScummVM reads the file again at
	 * the start of each game, so the change applies from the next start.
	 */
	fun update(context: Context, target: String, changes: Map<String, String?>) {
		val f = file(context)
		if (!f.exists())
			return
		val lines = f.readLines().toMutableList()
		val header = lines.indexOfFirst { it.trim() == "[$target]" }
		if (header < 0)
			return
		var end = (header + 1 until lines.size).firstOrNull { lines[it].trim().startsWith("[") } ?: lines.size
		// Keep the blank line between sections after the last key
		while (end > header + 1 && lines[end - 1].isBlank())
			end--
		val pending = changes.toMutableMap()
		var i = header + 1
		while (i < end) {
			val eq = lines[i].indexOf('=')
			val key = if (eq > 0) lines[i].substring(0, eq).trim() else null
			if (key != null && pending.containsKey(key)) {
				val value = pending.remove(key)
				if (value == null) {
					lines.removeAt(i)
					end--
					continue
				}
				lines[i] = "$key=$value"
			}
			i++
		}
		for ((key, value) in pending)
			if (value != null)
				lines.add(end++, "$key=$value")
		val tmp = File(f.path + ".new")
		tmp.writeText(lines.joinToString("\n", postfix = "\n"))
		tmp.renameTo(f)
	}

	/** Removes a game from ScummVM's list: its whole section. The game's files stay. */
	fun removeGame(context: Context, target: String) {
		val f = file(context)
		if (!f.exists())
			return
		val lines = f.readLines().toMutableList()
		val header = lines.indexOfFirst { it.trim() == "[$target]" }
		if (header < 0)
			return
		val end = (header + 1 until lines.size).firstOrNull { lines[it].trim().startsWith("[") } ?: lines.size
		lines.subList(header, end).clear()
		val tmp = File(f.path + ".new")
		tmp.writeText(lines.joinToString("\n", postfix = "\n"))
		tmp.renameTo(f)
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
					platform = keys["platform"] ?: "",
					extra = keys["extra"] ?: "",
					settings = keys,
				)
			}
			.sortedBy { it.description.lowercase() }
	}
}

/**
 * Whether a game's folder can't be found: a folder picked with "Add folder" (/saf/<tree>/...)
 * that was moved, renamed or is on a removed SD card, or whose access was given up. Other
 * paths are not checked (the app may not be allowed to look), so they count as there.
 * Asks the documents provider directly, not SAFFSTree, whose caches the game thread uses.
 */
fun missingFolder(context: Context, path: String): Boolean {
	if (!path.startsWith("/saf/"))
		return false
	val parts = path.removePrefix("/saf/").split('/').filter { it.isNotEmpty() && it != "." }
	if (parts.isEmpty())
		return false
	val resolver = context.contentResolver
	val tree = resolver.persistedUriPermissions.map { it.uri }.firstOrNull {
		DocumentsContract.isTreeUri(it) && Uri.encode(DocumentsContract.getTreeDocumentId(it)) == parts[0]
	} ?: run {
		android.util.Log.w("ScummVMDuo", "missing $path: no access to tree ${parts[0]} (have: " +
			resolver.persistedUriPermissions.filter { DocumentsContract.isTreeUri(it.uri) }.joinToString { Uri.encode(DocumentsContract.getTreeDocumentId(it.uri)) } + ")")
		return true
	}
	return try {
		var docId = DocumentsContract.getTreeDocumentId(tree)
		for (name in parts.drop(1)) {
			val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
			val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
			var found: String? = null
			resolver.query(children, cols, null, null, null)?.use { c ->
				while (found == null && c.moveToNext()) {
					if (c.getString(1) == name)
						found = c.getString(0)
				}
			} ?: return false // the provider didn't answer: don't call it missing
			docId = found ?: run {
				android.util.Log.w("ScummVMDuo", "missing $path: no \"$name\" in $docId")
				return true
			}
		}
		false
	} catch (e: java.io.FileNotFoundException) {
		android.util.Log.w("ScummVMDuo", "missing $path: $e")
		true
	} catch (e: SecurityException) {
		android.util.Log.w("ScummVMDuo", "missing $path: $e")
		true
	} catch (e: Exception) {
		false
	}
}
