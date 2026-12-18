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
	/** Why its folder can't be found (see [missingFolder]); null when it is there. */
	val missingReason: String? = null,
) {
	/** The name without ScummVM's "(variant/platform/language)" suffix. */
	val title: String get() = description.replace(Regex("""\s*\([^()]*\)\s*$"""), "").ifEmpty { description }

	/**
	 * Whether this build has the game's engine. ScummVM recognises the games of
	 * every engine (detection-full), but the app includes only some engines.
	 */
	val supported: Boolean get() = SUPPORTED_ENGINES?.contains(engineId) ?: true

	val missing: Boolean get() = missingReason != null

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
 * Returns why it is missing, or null.
 */
fun missingFolder(context: Context, path: String): String? {
	if (!path.startsWith("/saf/"))
		return null
	// scummvm.ini keeps names with characters such as '%' (all SAF tree ids) punycode-encoded
	val parts = path.removePrefix("/saf/").split('/').filter { it.isNotEmpty() && it != "." }.map { punycodeDecodeFilename(it) }
	if (parts.isEmpty())
		return null
	val resolver = context.contentResolver
	val trees = resolver.persistedUriPermissions.map { it.uri }.filter { DocumentsContract.isTreeUri(it) }
	val tree = trees.firstOrNull { Uri.encode(DocumentsContract.getTreeDocumentId(it)) == parts[0] }
		?: return "no access to ${Uri.decode(parts[0])} (the app has: " +
			trees.joinToString { DocumentsContract.getTreeDocumentId(it) }.ifEmpty { "none" } + ")"
	return try {
		var docId = DocumentsContract.getTreeDocumentId(tree)
		for (name in parts.drop(1)) {
			val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
			val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
			var found: String? = null
			var seen = 0
			resolver.query(children, cols, null, null, null)?.use { c ->
				while (found == null && c.moveToNext()) {
					seen++
					if (c.getString(1) == name)
						found = c.getString(0)
				}
			} ?: return null // the provider didn't answer: don't call it missing
			docId = found ?: return "no \"$name\" in $docId ($seen entries)"
		}
		null
	} catch (e: java.io.FileNotFoundException) {
		e.toString()
	} catch (e: SecurityException) {
		e.toString()
	} catch (e: Exception) {
		null
	}
}

/**
 * ScummVM's punycode_decodefilename() (common/punycode.cpp): "xn--" names are punycode
 * (RFC 3492), and in them 0x81 escapes characters a file name can't hold (0x81 c means
 * c - 0x80; 0x81 0x79 is 0x81 itself). Anything else, or anything malformed, stays as it is.
 */
fun punycodeDecodeFilename(src: String): String {
	if (!src.startsWith("xn--"))
		return src
	val s = src.substring(4)
	if (s.any { it.code >= 0x80 })
		return src
	// The insertions follow the last '-'; a tail that isn't punycode is kept as it is
	var start = s.lastIndexOf('-').let { if (it < 0) 0 else it + 1 }
	var tail = s.length
	while (true) {
		var p = start
		while (p < tail && (s[p] in '0'..'9' || s[p] in 'a'..'z'))
			p++
		if (p == tail)
			break
		if (s[p] == '.') {
			tail = p
			break
		}
		if (start == 0)
			return src
		start--
		tail = start
		while (start > 0 && s[start - 1] != '-')
			start--
	}
	val points = s.substring(0, if (start == 0) 0 else start - 1).map { it.code }.toMutableList()
	fun digit(c: Char): Long = when (c) {
		in '0'..'9' -> 26L + (c - '0')
		in 'a'..'z' -> (c - 'a').toLong()
		in 'A'..'Z' -> (c - 'A').toLong()
		else -> -1L
	}
	fun adapt(delta0: Long, numPoints: Int, first: Boolean): Long {
		var delta = if (first) delta0 / 700 else delta0 / 2
		delta += delta / numPoints
		var k = 0L
		while (delta > 455) {
			delta /= 35
			k += 36
		}
		return k + 36 * delta / (delta + 38)
	}
	var i = 0L
	var n = 128L
	var bias = 72L
	var si = start
	while (si < tail) {
		val orgI = i
		var w = 1L
		var k = 36L
		while (true) {
			if (si >= tail)
				return src
			val d = digit(s[si++])
			if (d < 0 || d > (Int.MAX_VALUE - i) / w)
				return src
			i += d * w
			val t = if (k <= bias) 1L else if (k >= bias + 26) 26L else k - bias
			if (d < t)
				break
			w *= 36 - t
			k += 36
		}
		bias = adapt(i - orgI, points.size + 1, orgI == 0L)
		n += i / (points.size + 1)
		if (n > 0x10FFFF)
			return src
		i %= (points.size + 1)
		points.add(i.toInt(), n.toInt())
		i++
	}
	val out = StringBuilder()
	var j = 0
	while (j < points.size) {
		val c = points[j]
		if (c == 0x81 && j + 1 < points.size) {
			val next = points[j + 1]
			out.appendCodePoint(if (next == 0x79) 0x81 else next - 0x80)
			j += 2
		} else {
			out.appendCodePoint(c)
			j++
		}
	}
	out.append(s.substring(tail))
	return out.toString()
}
