package app.scummvmduo.frontend

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.scummvm.scummvm.BuildConfig
import org.scummvm.scummvm.R
import org.scummvm.scummvm.SAFFSTree
import org.scummvm.scummvm.ScummVMActivity

// The colours of the chosen theme (Themes.kt)
private val Purple: Color @Composable @ReadOnlyComposable get() = LocalLibraryTheme.current.background
private val Tile: Color @Composable @ReadOnlyComposable get() = LocalLibraryTheme.current.surface
private val TileHigh: Color @Composable @ReadOnlyComposable get() = LocalLibraryTheme.current.surfaceHigh
private val Outline: Color @Composable @ReadOnlyComposable get() = LocalLibraryTheme.current.outline
private val Accent: Color @Composable @ReadOnlyComposable get() = LocalLibraryTheme.current.accent
private val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalLibraryTheme.current.onAccent
private val Ink: Color @Composable @ReadOnlyComposable get() = LocalLibraryTheme.current.text
private val Muted: Color @Composable @ReadOnlyComposable get() = LocalLibraryTheme.current.muted

/** The base text style of a theme. */
private fun LibraryTheme.textStyle(base: TextStyle) = base.copy(color = text)

private val Geist = FontFamily(
	Font(R.font.geist_regular, FontWeight.Normal),
	Font(R.font.geist_medium, FontWeight.Medium),
	Font(R.font.geist_semibold, FontWeight.SemiBold),
	Font(R.font.geist_bold, FontWeight.Bold),
)

/** Geist Pixel's square cut, for the app's name. */
private val GeistPixel = FontFamily(Font(R.font.geist_pixel_square, FontWeight.Normal))

/** Material's type scale, all in Geist. */
private val GeistTypography = Typography().run {
	fun TextStyle.geist() = copy(fontFamily = Geist)
	Typography(
		displayLarge = displayLarge.geist(), displayMedium = displayMedium.geist(), displaySmall = displaySmall.geist(),
		headlineLarge = headlineLarge.geist(), headlineMedium = headlineMedium.geist(), headlineSmall = headlineSmall.geist(),
		titleLarge = titleLarge.geist(), titleMedium = titleMedium.geist(), titleSmall = titleSmall.geist(),
		bodyLarge = bodyLarge.geist(), bodyMedium = bodyMedium.geist(), bodySmall = bodySmall.geist(),
		labelLarge = labelLarge.geist(), labelMedium = labelMedium.geist(), labelSmall = labelSmall.geist(),
	)
}

/** The box covers are about 4:5. */
private const val COVER_ASPECT = 500f / 628f

/**
 * The library: the games ScummVM knows, with their covers, started with a tap
 * or the A button. Adding a folder has ScummVM's own detection look through it.
 */
class LibraryActivity : ComponentActivity() {
	private var games by mutableStateOf(emptyList<Game>())
	private var recent by mutableStateOf(emptyList<String>())
	private var favourites by mutableStateOf(emptySet<String>())
	/** The About section's update check: what it says, and the release page when there is a newer one. */
	private var updateStatus by mutableStateOf<String?>(null)
	private var updateUrl by mutableStateOf<String?>(null)
	private var resumes by mutableStateOf(0)
	private var editing by mutableStateOf<String?>(null)
	private var theme by mutableStateOf(THEMES.first())
	private var showSettings by mutableStateOf(false)
	/** What the last "Add folder" did, shown once back in the library. */
	private var addResult by mutableStateOf<String?>(null)
	/** A greyed-out game that was tapped: says why it doesn't start. */
	private var unsupported by mutableStateOf<Game?>(null)
	/** A game whose folder is gone, tapped; and the targets found so, kept between reloads. */
	private var notFound by mutableStateOf<Game?>(null)
	private var missingTargets = emptyMap<String, String>()
	private var folderJob: Job? = null
	/** The game asked for while another one is still running, and that one's title. */
	private var switching by mutableStateOf<Pair<Game, String>?>(null)
	private val coverBitmaps = mutableStateMapOf<String, Bitmap>()
	private lateinit var covers: Covers
	private var coverJob: Job? = null

	private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
		if (uri != null)
			addFolder(uri)
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		covers = Covers(this)
		theme = ThemePreference.load(this)
		setContent {
			CompositionLocalProvider(LocalLibraryTheme provides theme) {
			MaterialTheme(
				colorScheme = darkColorScheme(primary = Accent, onPrimary = OnAccent, background = Purple, surface = Purple),
				typography = GeistTypography,
			) {
				Surface(modifier = Modifier.fillMaxSize(), color = Purple) {
					ProvideTextStyle(theme.textStyle(MaterialTheme.typography.bodyMedium)) {
					Library(
						games = games,
						recent = recent.mapNotNull { t -> games.find { it.target == t } },
						favourites = favourites,
						onFavourite = ::toggleFavourite,
						resumes = resumes,
						covers = coverBitmaps,
						onPlay = ::play,
						onSettings = { editing = it.target },
						onAppSettings = { showSettings = true },
					)
					addResult?.let { message ->
						MessageDialog("Add folder", message, onDismiss = { addResult = null })
					}
					switching?.let { (game, runningTitle) ->
						MessageDialog("$runningTitle is still running",
							"Starting ${game.title} ends it, and anything you haven't saved is lost.",
							dismissLabel = "Back to $runningTitle",
							onDismiss = {
								switching = null
								ScummVMActivity.runningTarget()?.let { target ->
									startActivity(Intent(this, ScummVMActivity::class.java).setData(Uri.parse("scummvm:$target")))
								}
							},
							other = "Start ${game.title}",
							onOther = { switching = null; play(game, replaceRunning = true) },
							onCancel = { switching = null })
					}
					notFound?.let { game ->
						MessageDialog(game.title, "ScummVM Duo can't find this game's files any more: its folder was moved or renamed, " +
							"or the SD card is out. Add the folder again (Settings → Add folder), or remove this entry: hold its tile, " +
							"or press Y, then \"Remove from library\". Your saves stay.\n\nFolder: ${game.path}\n${game.missingReason}",
							onDismiss = { notFound = null })
					}
					unsupported?.let { game ->
						MessageDialog(game.title, "This game runs on ScummVM's \"${game.engineId}\" engine, which ScummVM Duo doesn't include yet. " +
							"It may be one of ScummVM's unstable engines, which ScummVM leaves out of its Android builds. The game stays in your library.",
							onDismiss = { unsupported = null })
					}
					if (showSettings)
						AppSettingsDialog(theme, onTheme = { theme = it; ThemePreference.save(this, it) },
							onAddFolder = { showSettings = false; pickFolder.launch(null) },
							onAdvanced = { showSettings = false; openScummVM() },
							updateStatus = updateStatus, updateUrl = updateUrl,
							onCheckUpdates = ::checkForUpdates,
							onOpenUrl = { url -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
							onDismiss = { showSettings = false })
					games.find { it.target == editing }?.let { game ->
						SettingsDialog(game, covers = coverBitmaps[game.target],
							onChange = { key, value -> changeSetting(game, key, value) },
							onReset = { ScummVMIni.update(this, game.target, GAME_SETTINGS.associate { it.key to null }); reloadGames() },
							favourite = game.target in favourites,
							onFavourite = { toggleFavourite(game) },
							onRemove = {
								editing = null
								ScummVMIni.removeGame(this, game.target)
								Recent.remove(this, game.target)
								reloadGames()
								recent = Recent.load(this)
							},
							onDismiss = { editing = null })
					}
					}
				}
			}
			}
		}
	}

	override fun onWindowFocusChanged(hasFocus: Boolean) {
		super.onWindowFocusChanged(hasFocus)
		if (hasFocus)
			hideSystemBars()
	}

	// Full screen like the game; the bars come back for a moment with a swipe
	private fun hideSystemBars() {
		window.insetsController?.let {
			it.hide(WindowInsets.Type.systemBars())
			it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
		}
	}

	// A controller's A confirms and B goes back, as on the handhelds' own launchers
	override fun dispatchKeyEvent(event: KeyEvent): Boolean {
		val mapped = when (event.keyCode) {
			KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_DPAD_CENTER
			KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BACK
			else -> return super.dispatchKeyEvent(event)
		}
		return super.dispatchKeyEvent(KeyEvent(event.downTime, event.eventTime, event.action, mapped,
			event.repeatCount, event.metaState, event.deviceId, event.scanCode, event.flags, event.source))
	}

	override fun onResume() {
		super.onResume()
		hideSystemBars()
		// ScummVM may have added games, or the user changed them in its own launcher
		reloadGames()
		recent = Recent.load(this)
		favourites = Favourites.load(this)
		reportAddedGames()
		resumes++
		loadCovers()
	}

	// Shows the covers on the device, then fetches the missing ones one at a time
	private fun loadCovers() {
		coverJob?.cancel()
		val list = games
		coverJob = lifecycleScope.launch {
			for (game in list) {
				if (!coverBitmaps.containsKey(game.target))
					withContext(Dispatchers.IO) { covers.load(game) }?.let { coverBitmaps[game.target] = it }
			}
			if (!covers.enabled)
				return@launch
			for (game in list) {
				if (coverBitmaps.containsKey(game.target) || !covers.missing(game))
					continue
				if (covers.fetch(game))
					withContext(Dispatchers.IO) { covers.load(game) }?.let { coverBitmaps[game.target] = it }
			}
		}
	}

	private fun toggleFavourite(game: Game) {
		favourites = Favourites.toggle(this, game.target)
	}

	// Asks GitHub for the latest release of the app and compares it with this build
	private fun checkForUpdates() {
		updateStatus = "Checking\u2026"
		updateUrl = null
		lifecycleScope.launch {
			val (status, url) = withContext(Dispatchers.IO) { Updates.check() }
			updateStatus = status
			updateUrl = url
		}
	}

	private fun changeSetting(game: Game, key: String, value: String?) {
		ScummVMIni.update(this, game.target, mapOf(key to value))
		reloadGames()
	}

	/** Reads the games again; their folders are looked for in the background (SAF is slow). */
	private fun reloadGames() {
		games = ScummVMIni.readGames(this).map { it.copy(missingReason = missingTargets[it.target]) }
		folderJob?.cancel()
		val list = games
		folderJob = lifecycleScope.launch {
			val missing = withContext(Dispatchers.IO) {
				list.mapNotNull { g -> missingFolder(this@LibraryActivity, g.path)?.let { g.target to it } }.toMap()
			}
			if (missing != missingTargets) {
				missingTargets = missing
				games = games.map { it.copy(missingReason = missing[it.target]) }
			}
		}
	}

	private fun play(game: Game, replaceRunning: Boolean = false) {
		if (game.missing) {
			addResult = null
			notFound = game
			return
		}
		if (!game.supported) {
			addResult = null
			unsupported = game
			return
		}
		// Another game still runs in the background: starting this one ends it
		val running = ScummVMActivity.runningTarget()
		if (!replaceRunning && running != null && running != game.target) {
			switching = game to (games.find { it.target == running }?.title ?: running)
			return
		}
		Recent.add(this, game.target)
		startActivity(Intent(this, ScummVMActivity::class.java).setData(Uri.parse("scummvm:" + game.target)))
	}

	private fun openScummVM() {
		startActivity(Intent(this, ScummVMActivity::class.java))
	}

	// Compares the games with those before "Add folder"; ScummVM itself says nothing
	private fun reportAddedGames() {
		val prefs = getSharedPreferences("library", 0)
		val before = prefs.getStringSet(KEY_BEFORE_ADD, null) ?: return
		prefs.edit().remove(KEY_BEFORE_ADD).apply()
		val added = games.filter { it.target !in before }
		fun name(g: Game) = g.title + if (g.subtitle.isNotEmpty()) " (${g.subtitle})" else ""
		val playable = added.filter { it.supported }
		val later = added.filterNot { it.supported }
		addResult = buildString {
			if (added.isEmpty())
				append("No new games found. Games already in the library are skipped.")
			else
				append("Added ${added.size} game${if (added.size == 1) "" else "s"}: " + (playable + later).joinToString(", ") { name(it) } + ".")
			if (later.isNotEmpty())
				append("\n\n${later.size} of them need${if (later.size == 1) "s" else ""} a ScummVM engine that ScummVM Duo doesn't include yet. They are greyed out in the library until it does.")
		}
	}

	private fun addFolder(uri: Uri) {
		getSharedPreferences("library", 0).edit()
			.putStringSet(KEY_BEFORE_ADD, games.map { it.target }.toSet()).apply()
		// Kept across restarts; ScummVM sees the folder as /saf/<tree id>
		contentResolver.takePersistableUriPermission(uri,
			Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
		val treeId = SAFFSTree.newTree(this, uri).treeId
		startActivity(Intent(this, ScummVMActivity::class.java)
			.putExtra(ScummVMActivity.EXTRA_ARGS, arrayOf("--add", "--recursive", "--path=/saf/$treeId")))
	}
}

private const val KEY_BEFORE_ADD = "before_add"

/** The games marked as favourites, shown first in the library. */
private object Favourites {
	private const val KEY = "favourites"

	fun load(context: android.content.Context): Set<String> =
		context.getSharedPreferences("library", 0).getStringSet(KEY, emptySet())!!.toSet()

	fun toggle(context: android.content.Context, target: String): Set<String> {
		val now = load(context).let { if (target in it) it - target else it + target }
		context.getSharedPreferences("library", 0).edit().putStringSet(KEY, now).apply()
		return now
	}
}

/** The update check: the newest release on GitHub against this build's version. */
internal object Updates {
	const val REPO = "chrisgrabinski/scummvm-duo"

	fun check(): Pair<String, String?> = try {
		val conn = java.net.URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as java.net.HttpURLConnection
		conn.connectTimeout = 10000
		conn.readTimeout = 15000
		conn.setRequestProperty("Accept", "application/vnd.github+json")
		conn.setRequestProperty("User-Agent", "ScummVM Duo")
		try {
			when (conn.responseCode) {
				200 -> {
					val release = org.json.JSONObject(conn.inputStream.bufferedReader().readText())
					val latest = release.optString("tag_name").removePrefix("v")
					val url = release.optString("html_url")
					if (newer(latest, BuildConfig.VERSION_NAME)) "Version $latest is available." to url
					else "You have the latest version." to null
				}
				404 -> "No release has been published yet." to null
				else -> "GitHub answered ${conn.responseCode}. Try again later." to null
			}
		} finally {
			conn.disconnect()
		}
	} catch (e: Exception) {
		"Couldn't reach GitHub. Check the connection." to null
	}

	// Compares versions like 0.1.2 number by number; anything after a "-" is ignored
	internal fun newer(a: String, b: String): Boolean {
		fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
		val x = parts(a)
		val y = parts(b)
		for (i in 0 until maxOf(x.size, y.size)) {
			val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
			if (d != 0)
				return d > 0
		}
		return false
	}
}

/** The games played last, newest first. */
internal object Recent {
	private const val KEY = "recent"
	private const val MAX = 10

	fun load(context: android.content.Context): List<String> =
		context.getSharedPreferences("library", 0).getString(KEY, "")!!
			.split('\n').filter { it.isNotEmpty() }

	fun remove(context: android.content.Context, target: String) {
		val list = load(context).filter { it != target }
		context.getSharedPreferences("library", 0).edit().putString(KEY, list.joinToString("\n")).apply()
	}

	fun add(context: android.content.Context, target: String) {
		val list = (listOf(target) + load(context).filter { it != target }).take(MAX)
		context.getSharedPreferences("library", 0).edit().putString(KEY, list.joinToString("\n")).apply()
	}
}

@Composable
private fun Library(
	games: List<Game>,
	recent: List<Game>,
	favourites: Set<String>,
	onFavourite: (Game) -> Unit,
	resumes: Int,
	covers: Map<String, Bitmap>,
	onPlay: (Game) -> Unit,
	onSettings: (Game) -> Unit,
	onAppSettings: () -> Unit,
) {
	var query by remember { mutableStateOf("") }
	val shown = if (query.isBlank()) games else games.filter {
		it.description.contains(query.trim(), ignoreCase = true) || it.subtitle.contains(query.trim(), ignoreCase = true)
	}
	val firstTile = remember { FocusRequester() }
	// Back from a game, the library starts at the top again, with the recent games
	val gridState = remember(resumes) { LazyGridState() }
	val showRecent = query.isBlank() && recent.isNotEmpty()
	val favouriteGames = if (query.isBlank()) games.filter { it.target in favourites } else emptyList()
	val sectioned = showRecent || favouriteGames.isNotEmpty()
	// The first tile of the first section has the focus
	val firstKey = when {
		favouriteGames.isNotEmpty() -> "fav:" + favouriteGames.first().target
		showRecent -> "recent:" + recent.first().target
		else -> shown.firstOrNull()?.target
	}
	@Composable
	fun tile(game: Game, key: String) = GameTile(game, covers[game.target], onPlay, onSettings,
		favourite = game.target in favourites, onFavourite = onFavourite,
		focus = if (key == firstKey) Modifier.focusRequester(firstTile) else Modifier)

	// The first game has the focus, so the D-pad works without touching the screen. The grid
	// lays its tiles out a frame or two later, so this tries until the tile is there.
	LaunchedEffect(resumes, games.isNotEmpty()) {
		if (games.isEmpty())
			return@LaunchedEffect
		repeat(30) {
			withFrameNanos { }
			if (runCatching { firstTile.requestFocus(FocusDirection.Enter) }.getOrDefault(false))
				return@LaunchedEffect
		}
	}

	Column(modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 18.dp)) {
		Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(HEADER_HEIGHT)) {
			Text("ScummVM Duo", fontFamily = GeistPixel, fontSize = 26.sp)
			Spacer(Modifier.width(28.dp))
			SearchField(query, { query = it }, Modifier.weight(1f))
			Spacer(Modifier.width(12.dp))
			PillButton("Settings", onAppSettings, icon = Lucide.Settings)
		}
		Spacer(Modifier.height(18.dp))
		if (games.isEmpty()) {
			Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
				Text("No games yet. Add the folder your games are in under Settings.", fontSize = 18.sp)
			}
		} else {
			LazyVerticalGrid(
				state = gridState,
				columns = GridCells.Fixed(COLUMNS),
				contentPadding = PaddingValues(bottom = 16.dp),
				horizontalArrangement = Arrangement.spacedBy(16.dp),
				verticalArrangement = Arrangement.spacedBy(18.dp),
				modifier = Modifier.weight(1f),
			) {
				// Favourites, the last games played, then all of them
				if (favouriteGames.isNotEmpty()) {
					item(span = { GridItemSpan(maxLineSpan) }) { Heading("Favourites") }
					items(favouriteGames, key = { "fav:" + it.target }) { game -> tile(game, "fav:" + game.target) }
				}
				if (showRecent) {
					item(span = { GridItemSpan(maxLineSpan) }) { Heading("Recently played") }
					items(recent.take(COLUMNS), key = { "recent:" + it.target }) { game -> tile(game, "recent:" + game.target) }
				}
				if (sectioned)
					item(span = { GridItemSpan(maxLineSpan) }) { Heading("All games") }
				items(shown, key = { it.target }) { game -> tile(game, game.target) }
			}
		}
		Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically,
				modifier = Modifier.padding(top = 8.dp).align(Alignment.End)) {
			ButtonHint("A", "Play")
			ButtonHint("X", "Favourite")
			ButtonHint("Y", "Game settings (or hold)")
			ButtonHint("B", "Back")
		}
	}
}

/** A controller button, its letter in a circle, and what it does. */
@Composable
private fun ButtonHint(button: String, action: String) {
	Row(verticalAlignment = Alignment.CenterVertically) {
		Box(Modifier.size(20.dp).border(1.5.dp, Muted, CircleShape), contentAlignment = Alignment.Center) {
			Text(button, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Muted)
		}
		Spacer(Modifier.width(6.dp))
		Text(action, fontSize = 12.sp, color = Muted)
	}
}

/** Tiles in a row: the recent games are one row of them. */
private const val COLUMNS = 6

private val HEADER_HEIGHT = 44.dp

/** The header's search: a pill like the buttons beside it. */
@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
	val focusManager = LocalFocusManager.current
	val keyboard = LocalSoftwareKeyboardController.current
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val shape = RoundedCornerShape(50)
	BasicTextField(
		value = query,
		onValueChange = onQuery,
		singleLine = true,
		interactionSource = interaction,
		textStyle = LocalLibraryTheme.current.textStyle(TextStyle(fontFamily = Geist, fontSize = 15.sp)),
		cursorBrush = SolidColor(Accent),
		keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
		keyboardActions = KeyboardActions(onSearch = {
			keyboard?.hide()
			focusManager.moveFocus(FocusDirection.Down)
		}),
		// With a controller the field is a stop on the way, not a trap: A opens
		// the on-screen keyboard (Android hides it while a controller is in use),
		// D-pad down and B go back to the games, left and right leave an empty field
		modifier = modifier
			.height(HEADER_HEIGHT)
			.clip(shape)
			.background(if (focused) TileHigh else Tile, shape)
			.border(2.dp, if (focused) Accent else Outline, shape)
			.onPreviewKeyEvent { event ->
				if (event.type != KeyEventType.KeyDown)
					return@onPreviewKeyEvent false
				when (event.key) {
					Key.DirectionDown, Key.Back, Key.Escape, Key.ButtonB -> {
						keyboard?.hide()
						focusManager.moveFocus(FocusDirection.Down)
					}
					Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA -> {
						keyboard?.show()
						true
					}
					Key.DirectionLeft -> query.isEmpty() && focusManager.moveFocus(FocusDirection.Left)
					Key.DirectionRight -> query.isEmpty() && focusManager.moveFocus(FocusDirection.Right)
					else -> false
				}
			},
		decorationBox = { inner ->
			Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
				Icon(Lucide.Search, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp))
				Spacer(Modifier.width(10.dp))
				Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
					if (query.isEmpty())
						Text("Search games", fontSize = 15.sp, color = Muted)
					inner()
				}
			}
		},
	)
}

/** A header button: filled in the accent colour for the main action, quiet otherwise. */
@Composable
private fun PillButton(text: String, onClick: () -> Unit, primary: Boolean = false, icon: ImageVector? = null,
		modifier: Modifier = Modifier) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val shape = RoundedCornerShape(50)
	val fill = when {
		primary -> Accent
		focused -> TileHigh
		else -> Tile
	}
	Box(
		modifier = modifier
			.height(HEADER_HEIGHT)
			.clip(shape)
			.background(fill, shape)
			.border(2.dp, if (focused) (if (primary) Ink else Accent) else Outline, shape)
			.clickable(interactionSource = interaction, indication = null, onClick = onClick)
			.padding(horizontal = if (icon != null) 18.dp else 22.dp),
		contentAlignment = Alignment.Center,
	) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			if (icon != null) {
				Icon(icon, contentDescription = null, tint = if (primary) OnAccent else Ink, modifier = Modifier.size(18.dp))
				Spacer(Modifier.width(8.dp))
			}
			Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (primary) OnAccent else Ink)
		}
	}
}

@Composable
private fun Heading(text: String) {
	Text(text, color = LocalLibraryTheme.current.heading, fontSize = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp,
		modifier = Modifier.padding(top = 2.dp))
}

@Composable
private fun GameTile(game: Game, cover: Bitmap?, onPlay: (Game) -> Unit, onSettings: (Game) -> Unit,
		favourite: Boolean = false, onFavourite: (Game) -> Unit = {}, modifier: Modifier = Modifier,
		focus: Modifier = Modifier) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val shape = RoundedCornerShape(10.dp)
	Column(modifier = modifier) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.aspectRatio(COVER_ASPECT)
				.clip(shape)
				.background(Tile, shape)
				.border(if (focused) 4.dp else 0.dp, if (focused) Accent else Color.Transparent, shape)
				.onPreviewKeyEvent { event ->
					when (event.key) {
						// On release, so the release doesn't reach what opens next
						Key.ButtonA, Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> {
							if (event.type == KeyEventType.KeyUp)
								onPlay(game)
							true
						}
						Key.ButtonY, Key.Menu -> { if (event.type == KeyEventType.KeyDown) onSettings(game); true }
						Key.ButtonX -> { if (event.type == KeyEventType.KeyDown) onFavourite(game); true }
						else -> false
					}
				}
				// Taps and long presses without clickable: clickable can't take the focus
				// before the first key press (touch mode), so the first tile had no focus at start
				.pointerInput(game) {
					detectTapGestures(onTap = { onPlay(game) }, onLongPress = { onSettings(game) })
				}
				.then(focus)
				.focusable(interactionSource = interaction),
			contentAlignment = Alignment.Center,
		) {
			if (cover != null) {
				// Games whose engine the app lacks are shown in grey
				Image(cover.asImageBitmap(), contentDescription = game.title,
					contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
					colorFilter = if (game.playable) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }),
					alpha = if (game.playable) 1f else 0.45f)
			} else {
				Text(game.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
					modifier = Modifier.padding(12.dp))
			}
			if (favourite)
				Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(30.dp).background(Purple.copy(alpha = 0.85f), CircleShape),
						contentAlignment = Alignment.Center) {
					Icon(Lucide.StarFilled, contentDescription = "Favourite", tint = Accent, modifier = Modifier.size(18.dp))
				}
		}
		Text(game.title, color = (if (focused) Accent else Ink).copy(alpha = if (game.playable) 1f else 0.5f),
			fontSize = 14.sp, fontWeight = FontWeight.Medium,
			lineHeight = 18.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
		val subtitle = when {
			game.missing -> listOf(game.subtitle, "files not found").filter { it.isNotEmpty() }.joinToString(" · ")
			!game.supported -> listOf(game.subtitle, "not supported").filter { it.isNotEmpty() }.joinToString(" · ")
			else -> game.subtitle
		}
		if (subtitle.isNotEmpty())
			Text(subtitle, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
				modifier = Modifier.padding(top = 2.dp))
	}
}

/**
 * A game's settings, written to its section of scummvm.ini as they change. A row
 * changes with a tap, A, or left and right; B or "Done" closes.
 */
@Composable
private fun SettingsDialog(game: Game, covers: Bitmap?, onChange: (String, String?) -> Unit,
		favourite: Boolean, onFavourite: () -> Unit,
		onReset: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
	// Removing asks once more: the first press turns the button into a confirmation
	var confirmRemove by remember { mutableStateOf(false) }
	val first = remember { FocusRequester() }
	LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
	Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
		Row(
			modifier = Modifier
				.width(860.dp)
				.clip(RoundedCornerShape(18.dp))
				.background(Purple)
				.border(1.dp, TileHigh, RoundedCornerShape(18.dp))
				.onPreviewKeyEvent { event ->
					if (event.type == KeyEventType.KeyDown && event.key == Key.ButtonB) {
						onDismiss()
						true
					} else false
				}
				.padding(24.dp),
		) {
			if (covers != null) {
				Image(covers.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
					modifier = Modifier.width(150.dp).aspectRatio(COVER_ASPECT).clip(RoundedCornerShape(10.dp)))
				Spacer(Modifier.width(24.dp))
			}
			Column(Modifier.weight(1f)) {
				ProvideTextStyle(LocalLibraryTheme.current.textStyle(MaterialTheme.typography.bodyMedium)) {
					DialogHeader(game.title, onDismiss)
					Text(listOf(game.subtitle, "applies from the next start").filter { it.isNotEmpty() }.joinToString(" · "),
						fontSize = 13.sp, color = Muted, modifier = Modifier.padding(start = 56.dp, top = 2.dp, bottom = 14.dp))
					Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
						if (game.supported) {
							GAME_SETTINGS.filter { it.appliesTo(game) }.forEachIndexed { i, setting ->
								SettingRow(game, setting, onChange, if (i == 0) Modifier.focusRequester(first) else Modifier)
							}
						} else {
							Text("Not supported yet: this game needs ScummVM's \"${game.engineId}\" engine, which ScummVM Duo doesn't include yet.",
								fontSize = 15.sp, lineHeight = 22.sp, color = Muted)
						}
					}
					Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
						PillButton(if (favourite) "Favourite" else "Add to favourites", onFavourite,
							icon = if (favourite) Lucide.StarFilled else Lucide.Star)
						PillButton(if (confirmRemove) "Remove it: the files stay" else "Remove from library",
							{ if (confirmRemove) onRemove() else confirmRemove = true },
							primary = confirmRemove, icon = Lucide.Trash,
							modifier = if (game.supported) Modifier else Modifier.focusRequester(first))
						Spacer(Modifier.weight(1f))
						if (game.supported)
							PillButton("Reset to defaults", onReset)
					}
				}
			}
		}
	}
}

@Composable
private fun SettingRow(game: Game, setting: Setting, onChange: (String, String?) -> Unit, modifier: Modifier) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val current = setting.current(game)
	val index = setting.choices.indexOf(current)
	fun step(by: Int) {
		val next = setting.choices[(index + by + setting.choices.size) % setting.choices.size]
		onChange(setting.key, next.value)
	}
	val shape = RoundedCornerShape(10.dp)
	Row(
		verticalAlignment = Alignment.CenterVertically,
		modifier = modifier
			.fillMaxWidth()
			.height(48.dp)
			.clip(shape)
			.background(if (focused) TileHigh else Color.Transparent, shape)
			.onPreviewKeyEvent { event ->
				if (event.type != KeyEventType.KeyDown)
					return@onPreviewKeyEvent false
				when (event.key) {
					Key.DirectionLeft -> { step(-1); true }
					Key.DirectionRight -> { step(1); true }
					else -> false
				}
			}
			.clickable(interactionSource = interaction, indication = null) { step(1) }
			.padding(horizontal = 14.dp),
	) {
		Text(setting.label, fontSize = 15.sp, modifier = Modifier.weight(1f))
		Text(if (focused) "‹  ${current.label}  ›" else current.label, fontSize = 15.sp, fontWeight = FontWeight.Medium,
			color = if (current.value == null) Muted else Accent)
	}
}

/** The library's own settings: for now the colour theme. */
@Composable
private fun AppSettingsDialog(current: LibraryTheme, onTheme: (LibraryTheme) -> Unit, onAddFolder: () -> Unit,
		onAdvanced: () -> Unit, updateStatus: String?, updateUrl: String?, onCheckUpdates: () -> Unit,
		onOpenUrl: (String) -> Unit, onDismiss: () -> Unit) {
	val first = remember { FocusRequester() }
	LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
	Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
		Column(
			modifier = Modifier
				.width(1040.dp)
				.clip(RoundedCornerShape(18.dp))
				.background(Purple)
				.border(1.dp, TileHigh, RoundedCornerShape(18.dp))
				.onPreviewKeyEvent { event ->
					if (event.type == KeyEventType.KeyDown && event.key == Key.ButtonB) {
						onDismiss()
						true
					} else false
				}
				.heightIn(max = 1000.dp)
				.verticalScroll(rememberScrollState())
				.padding(24.dp),
		) {
			ProvideTextStyle(current.textStyle(MaterialTheme.typography.bodyMedium)) {
				DialogHeader("Settings", onDismiss)
				Text("Games", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Muted,
					modifier = Modifier.padding(top = 18.dp, bottom = 10.dp))
				Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
					PillButton("Add folder", onAddFolder, primary = true, icon = Lucide.FolderPlus)
					PillButton("Advanced: ScummVM launcher", onAdvanced, icon = Lucide.SquareTerminal)
				}
				Text("Theme", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Muted,
					modifier = Modifier.padding(top = 14.dp, bottom = 10.dp))
				Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
					THEMES.forEachIndexed { i, theme ->
						ThemeCard(theme, theme.id == current.id, { onTheme(theme) },
							Modifier.weight(1f).then(if (theme.id == current.id || (i == 0 && THEMES.none { it.id == current.id }))
								Modifier.focusRequester(first) else Modifier))
					}
				}
				Text("About", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Muted,
					modifier = Modifier.padding(top = 22.dp, bottom = 10.dp))
				Text("ScummVM Duo ${BuildConfig.VERSION_NAME}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
				Text("An unofficial ScummVM for dual-screen handhelds, based on ScummVM 2026.4.0. GPL-3.0. " +
					"Box art from NeoAssets, icons from Lucide, type in Geist.", fontSize = 13.sp, color = Muted, lineHeight = 19.sp,
					modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
				Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
					PillButton("Check for updates", onCheckUpdates, icon = Lucide.RefreshCw)
					if (updateUrl != null)
						PillButton("Get it", { onOpenUrl(updateUrl) }, primary = true, icon = Lucide.ExternalLink)
					PillButton("Source code", { onOpenUrl("https://github.com/${Updates.REPO}") }, icon = Lucide.ExternalLink)
					if (updateStatus != null)
						Text(updateStatus, fontSize = 14.sp, color = if (updateUrl != null) Accent else Muted)
				}

			}
		}
	}
}

/** A theme as a small verb panel in its own colours. */
@Composable
private fun ThemeCard(theme: LibraryTheme, selected: Boolean, onPick: () -> Unit, modifier: Modifier) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val shape = RoundedCornerShape(12.dp)
	val frame = when {
		focused -> LocalLibraryTheme.current.accent
		selected -> LocalLibraryTheme.current.muted
		else -> Color.Transparent
	}
	Column(modifier = modifier) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.clip(shape)
				.background(theme.background, shape)
				.border(3.dp, frame, shape)
				.clickable(interactionSource = interaction, indication = null, onClick = onPick)
				.padding(14.dp),
		) {
			ProvideTextStyle(theme.textStyle(TextStyle(fontFamily = Geist, fontSize = 14.sp))) {
				Text("Walk to", color = theme.heading, fontSize = 13.sp)
				Spacer(Modifier.height(8.dp))
				for (row in listOf(listOf("Give", "Pick up"), listOf("Open", "Look at"))) {
					Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
						for (verb in row)
							Box(
								Modifier.weight(1f).height(30.dp)
									.background(theme.surface, RoundedCornerShape(4.dp))
									.border(1.dp, theme.outline, RoundedCornerShape(4.dp)),
								contentAlignment = Alignment.Center,
							) { Text(verb, fontWeight = FontWeight.Medium) }
					}
				}
				Text("whip · grail diary", color = theme.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
				Spacer(Modifier.height(10.dp))
				Box(Modifier.background(theme.accent, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp)) {
					Text("Play", color = theme.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
				}
			}
		}
		Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
			if (selected) {
				Icon(Lucide.Check, contentDescription = "Chosen", tint = if (focused) Accent else Ink, modifier = Modifier.size(18.dp))
				Spacer(Modifier.width(6.dp))
			}
			Text(theme.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (focused) Accent else Ink)
		}
		Text(theme.inspiredBy, fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
	}
}

/** A dialog's title with a back button before it, as B does with a controller. */
@Composable
private fun DialogHeader(title: String, onBack: () -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	Row(verticalAlignment = Alignment.CenterVertically) {
		Box(
			modifier = Modifier
				.size(HEADER_HEIGHT)
				.clip(CircleShape)
				.background(if (focused) TileHigh else Tile, CircleShape)
				.border(2.dp, if (focused) Accent else Outline, CircleShape)
				.clickable(interactionSource = interaction, indication = null, onClick = onBack),
			contentAlignment = Alignment.Center,
		) {
			Icon(Lucide.ArrowLeft, contentDescription = "Back", tint = Ink, modifier = Modifier.size(20.dp))
		}
		Spacer(Modifier.width(12.dp))
		Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
	}
}

/** A short message with an OK button, in the library's style. */
@Composable
private fun MessageDialog(title: String, message: String, onDismiss: () -> Unit,
		dismissLabel: String = "OK", other: String? = null, onOther: () -> Unit = {},
		/** B or a tap outside; the main button's action unless given. */
		onCancel: () -> Unit = onDismiss) {
	val ok = remember { FocusRequester() }
	LaunchedEffect(Unit) { runCatching { ok.requestFocus() } }
	Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
		Column(
			modifier = Modifier
				.width(640.dp)
				.clip(RoundedCornerShape(18.dp))
				.background(Purple)
				.border(1.dp, TileHigh, RoundedCornerShape(18.dp))
				.onPreviewKeyEvent { event ->
					if (event.type == KeyEventType.KeyDown && event.key == Key.ButtonB) {
						onCancel()
						true
					} else false
				}
				.padding(24.dp),
		) {
			ProvideTextStyle(LocalLibraryTheme.current.textStyle(MaterialTheme.typography.bodyMedium)) {
				Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
				Text(message, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 10.dp, bottom = 20.dp))
				Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
					Spacer(Modifier.weight(1f))
					if (other != null)
						PillButton(other, onOther)
					PillButton(dismissLabel, onDismiss, primary = true, modifier = Modifier.focusRequester(ok))
				}
			}
		}
	}
}
