package app.scummvmduo.frontend

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.scummvm.scummvm.SAFFSTree
import org.scummvm.scummvm.ScummVMActivity

private val Purple = Color(0xFF2B2140)
private val Accent = Color(0xFFFFB648)

/**
 * The library: the games ScummVM knows, started with a tap or the A button.
 * Adding a folder has ScummVM's own detection look through it.
 */
class LibraryActivity : ComponentActivity() {
	private var games by mutableStateOf(emptyList<Game>())

	private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
		if (uri != null)
			addFolder(uri)
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContent {
			MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Purple, surface = Purple)) {
				Surface(modifier = Modifier.fillMaxSize(), color = Purple) {
					Library(
						games = games,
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

	override fun onResume() {
		super.onResume()
		hideSystemBars()
		// ScummVM may have added games, or the user changed them in its own launcher
		games = ScummVMIni.readGames(this)
	}

	private fun play(game: Game) {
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

@Composable
private fun Library(games: List<Game>, onPlay: (Game) -> Unit, onAddFolder: () -> Unit, onAdvanced: () -> Unit) {
	Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Text("ScummVM Duo", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
			Spacer(Modifier.weight(1f))
			Button(onClick = onAddFolder) { Text("Add folder") }
			Spacer(Modifier.width(12.dp))
			OutlinedButton(onClick = onAdvanced) { Text("Advanced") }
		}
		Spacer(Modifier.padding(8.dp))
		if (games.isEmpty()) {
			Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
				Text("No games yet. Add the folder your games are in.", color = Color.White, fontSize = 18.sp)
			}
		} else {
			LazyVerticalGrid(
				columns = GridCells.Adaptive(220.dp),
				contentPadding = PaddingValues(vertical = 8.dp),
				horizontalArrangement = Arrangement.spacedBy(16.dp),
				verticalArrangement = Arrangement.spacedBy(16.dp),
			) {
				items(games, key = { it.target }) { game -> GameTile(game, onPlay) }
			}
		}
	}
}

@Composable
private fun GameTile(game: Game, onPlay: (Game) -> Unit) {
	val interaction = remember { MutableInteractionSource() }
	val focused by interaction.collectIsFocusedAsState()
	val shape = RoundedCornerShape(12.dp)
	Box(
		modifier = Modifier
			.fillMaxWidth()
			.aspectRatio(4f / 3f)
			.background(Color(0xFF3D3058), shape)
			.border(if (focused) 3.dp else 0.dp, if (focused) Accent else Color.Transparent, shape)
			.clickable(interactionSource = interaction, indication = null) { onPlay(game) }
			.padding(12.dp),
		contentAlignment = Alignment.Center,
	) {
		Text(game.description, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
	}
}
