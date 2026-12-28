package app.scummvmduo.frontend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The library's own logic: scummvm.ini, the recent games, the update check's versions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryLogicTest {
	private val context = RuntimeEnvironment.getApplication()

	private val ini = """
		|[scummvm]
		|versioninfo=2026.4.0
		|
		|# a comment
		|[zak]
		|description=Zak McKracken (V2/DOS/English)
		|gameid=zak
		|engineid=scumm
		|platform=pc
		|extra=V2
		|
		|[atlantis]
		|description=Fate of Atlantis (CD/DOS/English)
		|gameid=atlantis
		|engineid=scumm
		|path=/games/a=b
		|""".trimMargin()

	private fun write(text: String = ini) = ScummVMIni.file(context).writeText(text)
	private fun read() = ScummVMIni.file(context).readText()

	@Test
	fun readsTheGamesSortedByName() {
		write()
		val games = ScummVMIni.readGames(context)
		assertEquals(listOf("atlantis", "zak"), games.map { it.target })
		assertEquals("Zak McKracken", games[1].title)
		assertEquals("DOS · V2", games[1].subtitle)
		assertEquals("/games/a=b", games[0].path)
		assertTrue(ScummVMIni.hasTarget(context, "zak"))
		assertFalse(ScummVMIni.hasTarget(context, "monkey"))
	}

	@Test
	fun changesOnlyTheKeysOfOneGame() {
		write()
		ScummVMIni.update(context, "zak", mapOf("platform" to "amiga", "extra" to null, "dual_screen" to "false"))
		assertEquals(ini.replace("platform=pc\nextra=V2\n", "platform=amiga\ndual_screen=false\n"), read())
	}

	@Test
	fun removesOneGame() {
		write()
		ScummVMIni.removeGame(context, "zak")
		assertEquals(listOf("atlantis"), ScummVMIni.readGames(context).map { it.target })
		assertTrue(read().contains("# a comment"))
	}

	@Test
	fun aGameThatIsNotThereChangesNothing() {
		write()
		ScummVMIni.update(context, "monkey", mapOf("platform" to "pc"))
		ScummVMIni.removeGame(context, "monkey")
		assertEquals(ini, read())
	}

	@Test
	fun recentGamesNewestFirstAndOnce() {
		for (i in 1..12)
			Recent.add(context, "game$i")
		Recent.add(context, "game5")
		val recent = Recent.load(context)
		assertEquals(10, recent.size)
		assertEquals(listOf("game5", "game12", "game11"), recent.take(3))
		Recent.remove(context, "game5")
		assertEquals("game12", Recent.load(context)[0])
	}

	@Test
	fun comparesVersionsByNumber() {
		assertTrue(Updates.newer("0.2.1", "0.2.0"))
		assertTrue(Updates.newer("0.10.0", "0.9.9"))
		assertTrue(Updates.newer("1.0", "0.9.0"))
		assertFalse(Updates.newer("0.2.0", "0.2.0-debug"))
		assertFalse(Updates.newer("0.2.0", "0.2.1"))
	}

	@Test
	fun decodesFolderNames() {
		assertEquals("Monkey Island", punycodeDecodeFilename("Monkey Island"))
		assertEquals("bücher", punycodeDecodeFilename("xn--bcher-kva"))
	}
}
