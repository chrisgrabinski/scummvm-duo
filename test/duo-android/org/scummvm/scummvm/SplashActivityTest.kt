package org.scummvm.scummvm

import android.content.Intent
import android.net.Uri
import app.scummvmduo.frontend.LibraryActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The one activity other apps can open: what it passes on to the game's activity. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SplashActivityTest {
	private val context = RuntimeEnvironment.getApplication()

	private fun next(from: Intent) = SplashActivity.nextIntent(context, from)

	@Test
	fun opensTheLibraryWithoutAGame() {
		assertEquals(LibraryActivity::class.java.name, next(Intent(Intent.ACTION_MAIN)).component!!.className)
	}

	@Test
	fun aLinkStartsItsGame() {
		val link = Uri.parse("scummvm:monkey2#slot=3")
		val intent = next(Intent(Intent.ACTION_VIEW, link))
		assertEquals(ScummVMActivity::class.java.name, intent.component!!.className)
		assertEquals(link, intent.data)
		assertEquals(Intent.ACTION_VIEW, intent.action)
	}

	@Test
	fun otherAppsCannotPassArguments() {
		val from = Intent(Intent.ACTION_VIEW, Uri.parse("scummvm:monkey2"))
			.putExtra(ScummVMActivity.EXTRA_ARGS, arrayOf("--add", "--path=/sdcard"))
		assertNull(next(from).extras)
		assertNull(next(Intent(from).setData(null)).extras)
	}
}
