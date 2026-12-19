package world.taqwa.app.quran

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import world.taqwa.app.quran.db.QuranDatabase
import world.taqwa.app.resources.Res
import world.taqwa.app.settings.appContext

actual fun createQuranDriver(): SqlDriver {
    val file = appContext.getDatabasePath(QuranDb.FILE)
    if (!file.exists() || userVersion(file) != QuranDb.VERSION) {
        installQuranFile(file.parentFile!!, runBlocking { Res.readBytes(QuranDb.RESOURCE) })
    }
    return AndroidSqliteDriver(
        schema = QuranDatabase.Schema,
        context = appContext,
        name = QuranDb.FILE,
        // Opened at the bundled file's own user_version, not SQLDelight's schema version (which
        // stays 1: the schema never changes, only the text inside it): the framework compares the
        // two and, with the file ahead, would call onDowngrade and throw. The bundled file already
        // has the schema, so create, upgrade and downgrade are all deliberately nothing.
        callback = object : SupportSQLiteOpenHelper.Callback(QuranDb.VERSION) {
            override fun onCreate(db: SupportSQLiteDatabase) = Unit
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        },
    )
}

/**
 * Puts [bytes] in [dir] as [QuranDb.FILE]: written to a temp file beside it, then renamed over
 * the old one. When the write or the rename fails (a full phone stops the write part way, with up
 * to the whole 29 MB in the temp file), the temp file is deleted, so the failure holds no room and
 * the old file stays as it was, and the failure is rethrown naming what could not be installed.
 * [write] is the step a full phone fails; the tests pass one that stops part way.
 */
internal fun installQuranFile(dir: File, bytes: ByteArray, write: (File, ByteArray) -> Unit = { target, data -> target.writeBytes(data) }) {
    dir.mkdirs()
    val file = File(dir, QuranDb.FILE)
    val temp = File(dir, "${QuranDb.FILE}.tmp")
    try {
        write(temp, bytes)
        // A stale -wal/-shm/-journal beside the old file would otherwise be replayed against the
        // freshly installed one on next open, applying leftover journalled changes from a
        // database that no longer exists.
        listOf("-wal", "-shm", "-journal").forEach { suffix -> File(dir, "${QuranDb.FILE}$suffix").delete() }
        // File.renameTo is atomic when the source and destination are on the same filesystem,
        // which they are here (both under the app's private databases directory).
        if (!temp.renameTo(file)) throw IOException("${temp.name} could not be renamed to ${file.name}")
    } catch (e: Exception) {
        temp.delete()
        throw IOException("Could not install ${QuranDb.FILE} (${bytes.size} bytes) in $dir: ${e.message}", e)
    }
}

/**
 * Reads `user_version` straight from the SQLite file header (bytes 60..63, big-endian) instead of
 * opening the database, so checking the version never requires two opens of the same file.
 * Returns -1 (never equal to a real version) for a missing or truncated file, which forces a copy.
 */
private fun userVersion(file: File): Int = runCatching {
    RandomAccessFile(file, "r").use { raf ->
        if (raf.length() < 64) return -1
        raf.seek(60)
        val bytes = ByteArray(4)
        raf.readFully(bytes)
        ((bytes[0].toInt() and 0xFF) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)
    }
}.getOrDefault(-1)

internal actual fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO
