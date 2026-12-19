package world.taqwa.app.quran

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.posix.memcpy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse

/**
 * The iPhone's half of the stand-in (hunt-storage-offline-1): when the bundled quran.db cannot be
 * copied over an older one, the older file is opened at its own version instead of every Quran
 * read closing the app, and the next launch tries the copy again.
 */
@OptIn(ExperimentalForeignApi::class)
class QuranFileStandInIosTest {

    private val files = NSFileManager.defaultManager
    private val dir = NSTemporaryDirectory() + "quran-stand-in-" + NSUUID().UUIDString

    init {
        files.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
    }

    @AfterTest fun cleanUp() {
        files.removeItemAtPath(dir, error = null)
    }

    /** A file whose header carries [version] at bytes 60..63, as SQLite's does; nothing here opens it. */
    private fun fileOf(version: Int) = ByteArray(4096) { (it % 251).toByte() }.also { bytes ->
        for (i in 0..3) bytes[60 + i] = (version shr (24 - 8 * i)).toByte()
    }

    private fun write(name: String, bytes: ByteArray) {
        val data = bytes.usePinned { NSData.dataWithBytes(it.addressOf(0), bytes.size.toULong()) }
        files.createFileAtPath("$dir/$name", contents = data, attributes = null)
    }

    private fun read(name: String): ByteArray {
        val data = NSData.dataWithContentsOfFile("$dir/$name")!!
        val out = ByteArray(data.length.toInt())
        if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return out
    }

    // A folder where the temp file goes fails the copy before a byte is written, where a full
    // iPhone fails it part way; either way the copy throws, and writeAtomically has already
    // removed any partial temp file (adf613a2).
    private fun failTheCopy() {
        files.createDirectoryAtPath("$dir/quran.db.tmp", withIntermediateDirectories = false, attributes = null, error = null)
    }

    @Test fun anOlderFileStandsInAtItsOwnVersionWhenTheCopyFails() {
        val older = fileOf(QuranDb.VERSION - 1)
        write("quran.db", older)
        failTheCopy()
        assertEquals(QuranDb.VERSION - 1, prepareQuranFile(dir) { fileOf(QuranDb.VERSION) })
        assertContentEquals(older, read("quran.db"))
    }

    @Test fun aFileOlderThanTheOldestStandInFailsAsBefore() {
        write("quran.db", fileOf(QuranDb.OLDEST_STAND_IN - 1))
        failTheCopy()
        assertFails { prepareQuranFile(dir) { fileOf(QuranDb.VERSION) } }
    }

    @Test fun noFileAtAllFailsAsBefore() {
        failTheCopy()
        assertFails { prepareQuranFile(dir) { fileOf(QuranDb.VERSION) } }
    }

    @Test fun theBundledFileReplacesAnOlderOneWhenItCanBeWritten() {
        write("quran.db", fileOf(QuranDb.VERSION - 1))
        assertEquals(QuranDb.VERSION, prepareQuranFile(dir) { fileOf(QuranDb.VERSION) })
        assertContentEquals(fileOf(QuranDb.VERSION), read("quran.db"))
        assertFalse(files.fileExistsAtPath("$dir/quran.db.tmp"))
    }

    @Test fun aCurrentFileIsOpenedWithoutReadingTheBundledOne() {
        write("quran.db", fileOf(QuranDb.VERSION))
        assertEquals(QuranDb.VERSION, prepareQuranFile(dir) { error("the bundled file was read") })
    }
}
