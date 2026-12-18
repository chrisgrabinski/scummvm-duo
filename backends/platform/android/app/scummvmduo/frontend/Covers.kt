package app.scummvmduo.frontend

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.scummvm.scummvm.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Box covers from NeoAssets (https://neoassets.dev), kept on the device: each
 * game is looked up once, by its name in the ScummVM catalog. A game without a
 * match is remembered for a week, so it is not asked for on every start.
 *
 * The app's developer credentials come from the build (BuildConfig); without
 * them, as in builds of forks, the library simply shows no covers.
 */
/** What a miss marker holds; a new value makes every game look again. */
private const val MISS_VERSION = "3"

class Covers(context: Context) {
	private val dir = File(context.filesDir, "covers").apply { mkdirs() }

	val enabled = BuildConfig.NEOASSETS_CLIENT_ID.isNotEmpty() && BuildConfig.NEOASSETS_CLIENT_SECRET.isNotEmpty()

	private fun coverFile(game: Game) = File(dir, safeName(game.target) + ".webp")
	private fun missFile(game: Game) = File(dir, safeName(game.target) + ".none")

	private fun safeName(target: String) = target.replace(Regex("[^A-Za-z0-9_.-]"), "_")

	/** The cover on the device, scaled down to about [width] pixels wide, or null. */
	fun load(game: Game, width: Int = 360): Bitmap? {
		val f = coverFile(game)
		if (!f.exists())
			return null
		val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
		BitmapFactory.decodeFile(f.path, bounds)
		var sample = 1
		while (bounds.outWidth / (sample * 2) >= width)
			sample *= 2
		return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
	}

	/** Whether the game still has to be looked up. */
	fun missing(game: Game): Boolean {
		if (coverFile(game).exists())
			return false
		val miss = missFile(game)
		// A marker from an older lookup (fewer fallbacks) doesn't count
		return !miss.exists() || miss.readText() != MISS_VERSION ||
			System.currentTimeMillis() - miss.lastModified() > WEEK
	}

	/**
	 * Looks the game up and downloads its cover. Returns true when there is a
	 * cover now. Waits as long as the API asks when it is busy.
	 */
	suspend fun fetch(game: Game): Boolean = withContext(Dispatchers.IO) {
		if (!enabled)
			return@withContext false
		// NeoAssets' ScummVM list first, with ScummVM's full description ("3 Skulls of the
		// Toltecs (DOS/English)") and then the plain title; it has few games, so then the list of
		// the game's platform, and DOS for platforms NeoAssets has no list of
		val tries = listOf("scummvm" to game.description, "scummvm" to game.title,
			systemOf(game.platform) to game.title, "dos" to game.title).distinct()
		for ((system, name) in tries) {
			when (lookup(game, system, name)) {
				Lookup.FOUND -> return@withContext true
				Lookup.FAILED -> return@withContext false
				Lookup.MISSING -> {}
			}
		}
		missFile(game).writeText(MISS_VERSION)
		false
	}

	private enum class Lookup { FOUND, MISSING, FAILED }

	/** NeoAssets' system id for a ScummVM platform code, "dos" when it has no list of it. */
	private fun systemOf(platform: String): String = when (platform.lowercase()) {
		"pc98" -> "pc98"
		"atari" -> "ast"
		"c64" -> "c64"
		"apple2" -> "a2"
		"segacd" -> "scd"
		"pce" -> "tgcd"
		"nes" -> "nes"
		"3do" -> "3do"
		"wii" -> "wii"
		else -> "dos"
	}

	private suspend fun lookup(game: Game, system: String, name: String): Lookup {
		val query = Uri.Builder()
			.appendQueryParameter("system_id", system)
			.appendQueryParameter("name", name)
			.appendQueryParameter("media", "cover,boxfront")
			.appendQueryParameter("softname", "ScummVM Duo " + BuildConfig.VERSION_NAME)
			.build().encodedQuery
		val url = URL("$API/api/v1/scrape/games?$query")

		for (attempt in 0 until 6) {
			val conn = url.openConnection() as HttpURLConnection
			try {
				conn.connectTimeout = 15000
				conn.readTimeout = 30000
				conn.setRequestProperty("X-Client-Id", BuildConfig.NEOASSETS_CLIENT_ID)
				conn.setRequestProperty("X-Client-Secret", BuildConfig.NEOASSETS_CLIENT_SECRET)
				conn.setRequestProperty("Accept", "application/json")
				conn.setRequestProperty("User-Agent", "ScummVM Duo")
				when (val status = conn.responseCode) {
					200 -> {
						val body = JSONObject(conn.inputStream.bufferedReader().readText())
						val cover = pickCover(body)
						if (cover == null)
							return Lookup.MISSING
						download(cover, coverFile(game))
						missFile(game).delete()
						return Lookup.FOUND
					}
					429, 503 -> {
						val wait = conn.getHeaderField("Retry-After")?.trim()?.toIntOrNull() ?: (2 shl attempt)
						delay(wait.coerceIn(1, 120) * 1000L)
					}
					400, 404 -> return Lookup.MISSING
					else -> {
						// 401/403: the app's credentials are not accepted; nothing to retry
						android.util.Log.w("ScummVMDuo", "NeoAssets answered $status for ${game.target}")
						return Lookup.FAILED
					}
				}
			} catch (e: Exception) {
				android.util.Log.w("ScummVMDuo", "NeoAssets lookup of ${game.target} failed", e)
				return Lookup.FAILED
			} finally {
				conn.disconnect()
			}
		}
		return Lookup.FAILED
	}

	// The first box cover the game has, else the first front of its box
	private fun pickCover(body: JSONObject): String? {
		val game = body.optJSONObject("game") ?: return null
		val media = game.optJSONArray("media") ?: return null
		for (kind in listOf("cover", "boxfront")) {
			for (i in 0 until media.length()) {
				val m = media.getJSONObject(i)
				if (m.optString("kind") == kind && m.optString("url").isNotEmpty())
					return m.getString("url")
			}
		}
		return null
	}

	private fun download(url: String, to: File) {
		val tmp = File(to.path + ".part")
		val conn = URL(url).openConnection() as HttpURLConnection
		try {
			conn.connectTimeout = 15000
			conn.readTimeout = 60000
			conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
			tmp.renameTo(to)
		} finally {
			conn.disconnect()
			tmp.delete()
		}
	}

	companion object {
		private const val API = "https://api.neoassets.dev"
		private const val WEEK = 7L * 24 * 3600 * 1000
	}
}
