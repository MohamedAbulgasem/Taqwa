package world.taqwa.app.quran

import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The step that puts the bundled quran.db in place on Android (hunt-storage-offline-1). On a phone
 * with less room than the file, the write stops part way: the partial temp file must not stay
 * behind, holding up to 29 MB on a phone that is already full, and the old file must be left whole.
 */
class QuranFileInstallTest {

    private val dir = createTempDirectory("quran-install").toFile()

    @AfterTest fun cleanUp() {
        dir.deleteRecursively()
    }

    private val old = ByteArray(4096) { (it % 251).toByte() }
    private val bundled = ByteArray(8192) { (it % 241).toByte() }

    /** A full phone: the write stops after half the bytes, as Android's does when the disk runs out. */
    private val fullPhone: (File, ByteArray) -> Unit = { target, bytes ->
        target.outputStream().use { it.write(bytes, 0, bytes.size / 2) }
        throw IOException("write failed: ENOSPC (No space left on device)")
    }

    private fun file(name: String) = File(dir, name)

    @Test fun aCopyThatStopsPartWayLeavesNoTempFileAndTheOldFileWhole() {
        file("quran.db").writeBytes(old)
        val failure = assertFailsWith<IOException> { installQuranFile(dir, bundled, fullPhone) }
        assertFalse(file("quran.db.tmp").exists(), "the partial copy was left behind")
        assertContentEquals(old, file("quran.db").readBytes())
        // Rethrown saying what could not be installed, with the cause's own words.
        assertTrue("quran.db" in failure.message.orEmpty(), failure.message)
        assertTrue("No space left on device" in failure.message.orEmpty(), failure.message)
    }

    @Test fun aCopyThatStopsPartWayOnAFreshInstallLeavesNothingBehind() {
        assertFailsWith<IOException> { installQuranFile(dir, bundled, fullPhone) }
        assertEquals(emptyList(), dir.list()!!.sorted())
    }

    // A folder where the file goes is one way to make the rename fail on any disk.
    @Test fun aRenameThatFailsLeavesNoTempFile() {
        file("quran.db").mkdir()
        file("quran.db/keep").writeBytes(old)
        val failure = assertFails { installQuranFile(dir, bundled) }
        assertFalse(file("quran.db.tmp").exists(), "the whole copy was left behind")
        assertContentEquals(old, file("quran.db/keep").readBytes())
        assertTrue("quran.db" in failure.message.orEmpty(), failure.message)
    }

    @Test fun aCopyWithRoomReplacesTheOldFileAndItsJournals() {
        file("quran.db").writeBytes(old)
        for (suffix in listOf("-wal", "-shm", "-journal")) file("quran.db$suffix").writeBytes(old)
        installQuranFile(dir, bundled)
        assertContentEquals(bundled, file("quran.db").readBytes())
        assertEquals(listOf("quran.db"), dir.list()!!.sorted())
    }
}
