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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import org.scummvm.scummvm.SAFFSTree
import org.scummvm.scummvm.ScummVMActivity

private val Purple = Color(0xFF2B2140)
private val Tile = Color(0xFF3D3058)
private val Accent = Color(0xFFFFB648)

/** The box covers are about 4:5. */
private const val COVER_ASPECT = 500f / 628f

/**
 * The library: the games ScummVM knows, with their covers, started with a tap
 * or the A button. Adding a folder has ScummVM's own detection look through it.
 */
class LibraryActivity : ComponentActivity() {
	private var games by mutableStateOf(emptyList<Game>())
	private var recent by mutableStateOf(emptyList<String>())
	private var resumes by mutableStateOf(0)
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
		setContent {
			MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Purple, surface = Purple)) {
				Surface(modifier = Modifier.fillMaxSize(), color = Purple) {
					Library(
						games = games,
						recent = recent.mapNotNull { t -> games.find { it.target == t } },
						resumes = resumes,
						covers = coverBitmaps,
						onPlay = ::play,
						onAddFolder = { pickFolder.launch(null) },
						onAdvanced = ::openScummVM,
					)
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
		games = ScummVMIni.readGames(this)
		recent = Recent.load(this)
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

	private fun play(game: Game) {
		Recent.add(this, game.target)
		startActivity(Intent(this, ScummVMActivity::class.java).setData(Uri.parse("scummvm:" + game.target)))
	}

	private fun openScummVM() {
		startActivity(Intent(this, ScummVMActivity::class.java))
	}

	private fun addFolder(uri: Uri) {
		// Kept across restarts; ScummVM sees the folder as /saf/<tree id>
		contentResolver.takePersistableUriPermission(uri,
			Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
		val treeId = SAFFSTree.newTree(this, uri).treeId
		startActivity(Intent(this, ScummVMActivity::class.java)
			.putExtra(ScummVMActivity.EXTRA_ARGS, arrayOf("--add", "--recursive", "--path=/saf/$treeId")))
	}
}

/** The games played last, newest first. */
private object Recent {
	private const val KEY = "recent"
	private const val MAX = 10

	fun load(context: android.content.Context): List<String> =
		context.getSharedPreferences("library", 0).getString(KEY, "")!!
			.split('\n').filter { it.isNotEmpty() }

	fun add(context: android.content.Context, target: String) {
		val list = (listOf(target) + load(context).filter { it != target }).take(MAX)
		context.getSharedPreferences("library", 0).edit().putString(KEY, list.joinToString("\n")).apply()
	}
}

@Composable
private fun Library(
	games: List<Game>,
	recent: List<Game>,
	resumes: Int,
	covers: Map<String, Bitmap>,
	onPlay: (Game) -> Unit,
	onAddFolder: () -> Unit,
	onAdvanced: () -> Unit,
) {
	var query by remember { mutableStateOf("") }
	val shown = if (query.isBlank()) games else games.filter { it.description.contains(query.trim(), ignoreCase = true) }
	val firstTile = remember { FocusRequester() }
	val focusManager = LocalFocusManager.current
	val keyboard = LocalSoftwareKeyboardController.current
	// Back from a game, the library starts at the top again, with the recent games
	val gridState = remember(resumes) { LazyGridState() }
	val showRecent = query.isBlank() && recent.isNotEmpty()

	// The first game has the focus, so the D-pad works without touching the screen
	LaunchedEffect(resumes, games.isNotEmpty()) {
		if (games.isNotEmpty())
			runCatching { firstTile.requestFocus() }
	}

	Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Text("ScummVM Duo", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
			Spacer(Modifier.width(24.dp))
			OutlinedTextField(
				value = query,
				onValueChange = { query = it },
				placeholder = { Text("Search") },
				singleLine = true,
				keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
				keyboardActions = KeyboardActions(onSearch = {
					keyboard?.hide()
					focusManager.moveFocus(FocusDirection.Down)
				}),
				// With a controller the field is a stop on the way, not a trap: A opens
				// the on-screen keyboard (Android hides it while a controller is in use),
				// D-pad down and B go back to the games, left and right leave an empty field
				modifier = Modifier.weight(1f).onPreviewKeyEvent { event ->
					if (event.type != KeyEventType.KeyDown)
						return@onPreviewKeyEvent false
					when (event.key) {
						Key.DirectionDown, Key.Back, Key.Escape -> {
							keyboard?.hide()
							focusManager.moveFocus(FocusDirection.Down)
						}
						Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
							keyboard?.show()
							true
						}
						Key.DirectionLeft -> query.isEmpty() && focusManager.moveFocus(FocusDirection.Left)
						Key.DirectionRight -> query.isEmpty() && focusManager.moveFocus(FocusDirection.Right)
						else -> false
					}
				},
			)
			Spacer(Modifier.width(24.dp))
			Button(onClick = onAddFolder) { Text("Add folder") }
			Spacer(Modifier.width(12.dp))
			OutlinedButton(onClick = onAdvanced) { Text("Advanced") }
		}
		Spacer(Modifier.height(16.dp))
		if (games.isEmpty()) {
			Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
				Text("No games yet. Add the folder your games are in.", color = Color.White, fontSize = 18.sp)
			}
			return@Column
		}
		LazyVerticalGrid(
			state = gridState,
			columns = GridCells.Fixed(COLUMNS),
			contentPadding = PaddingValues(bottom = 24.dp),
			horizontalArrangement = Arrangement.spacedBy(14.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			// The last games played, then all of them
			if (showRecent) {
				item(span = { GridItemSpan(maxLineSpan) }) { Heading("Recently played") }
				items(recent.take(COLUMNS), key = { "recent:" + it.target }) { game ->
					GameTile(game, covers[game.target], onPlay,
						if (game == recent.first()) Modifier.focusRequester(firstTile) else Modifier)
				}
				item(span = { GridItemSpan(maxLineSpan) }) { Heading("All games") }
			}
			items(shown, key = { it.target }) { game ->
				val first = !showRecent && game == shown.first()
				GameTile(game, covers[game.target], onPlay,
					if (first) Modifier.focusRequester(firstTile) else Modifier)
			}
		}
	}
}

/** Tiles in a row: the recent games are one row of them. */
private const val COLUMNS = 6

@Composable
private fun Heading(text: String) {
	Text(text, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
		modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun GameTile(game: Game, cover: Bitmap?, onPlay: (Game) -> Unit, modifier: Modifier = Modifier) {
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
				.clickable(interactionSource = interaction, indication = null) { onPlay(game) },
			contentAlignment = Alignment.Center,
		) {
			if (cover != null) {
				Image(cover.asImageBitmap(), contentDescription = game.description,
					contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
			} else {
				Text(game.description, color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center,
					modifier = Modifier.padding(10.dp))
			}
		}
		Text(game.description, color = if (focused) Accent else Color.White, fontSize = 12.sp,
			maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
	}
}
