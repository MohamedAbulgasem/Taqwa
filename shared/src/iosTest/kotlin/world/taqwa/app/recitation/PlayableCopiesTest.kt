package world.taqwa.app.recitation

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The iPhone's second copy of a surah, under Caches, goes with the surah and with the reciter
 * (WP43). Run in a folder of its own under the temporary directory, never in the real Caches.
 */
class PlayableCopiesTest {

    private val fs = FileSystem.SYSTEM
    private val root: Path = NSTemporaryDirectory().toPath() / "taqwa-copies-${NSUUID().UUIDString}" / "recitation"

    private fun split(reciterId: String, surah: Int) {
        val dir = root / reciterId / surah.toString()
        fs.createDirectories(dir)
        fs.write(dir / "1.mp3") { writeUtf8("ayah") }
    }

    @AfterTest
    fun clean() {
        runCatching { fs.deleteRecursively(root.parent!!) }
    }

    @Test
    fun forgettingASurahKeepsTheOthers() {
        split("ar.alafasy", 2)
        split("ar.alafasy", 3)
        split("ar.husary", 2)
        forgetSplitCopies(root, fs, "ar.alafasy", 2)
        assertFalse(fs.exists(root / "ar.alafasy" / "2"))
        assertTrue(fs.exists(root / "ar.alafasy" / "3" / "1.mp3"))
        assertTrue(fs.exists(root / "ar.husary" / "2" / "1.mp3"))
    }

    @Test
    fun forgettingAReciterTakesItsFolderAndNoOtherReciters() {
        split("ar.alafasy", 2)
        split("ar.alafasy", 3)
        split("ar.husary", 2)
        forgetSplitCopies(root, fs, "ar.alafasy", null)
        assertFalse(fs.exists(root / "ar.alafasy"))
        assertTrue(fs.exists(root / "ar.husary" / "2" / "1.mp3"))
    }

    @Test
    fun forgettingWhatWasNeverSplitIsQuiet() {
        forgetSplitCopies(root, fs, "ar.alafasy", 2)
        forgetSplitCopies(root, fs, "ar.alafasy", null)
    }
}
