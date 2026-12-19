package world.taqwa.app.quran

import app.cash.sqldelight.db.SqlDriver

object QuranDb {
    /** Must equal the pipeline's USER_VERSION; a mismatch on disk triggers a fresh copy. */
    const val VERSION = 8
    const val FILE = "quran.db"
    const val RESOURCE = "files/quran.db"

    /**
     * The oldest quran.db that may stand in for the bundled one when copying it fails, on a phone
     * too full for the copy after an update ([quranFileToOpen]). 6 is the first version that
     * stores Tanzil's own marks: the silent letter's sign is U+06DF, which the drawing code turns
     * into the ring, where version 5 stored U+0652 and would draw every silent letter as sounded.
     * The notice table came at 4 (a02ec39f) and the schema has not changed since 5. A change in
     * the schema or in how marks are stored must raise this in the same commit.
     */
    const val OLDEST_STAND_IN = 6
}

/**
 * Opens the bundled database, copying it out of the app's resources into the platform's database
 * directory first if it is missing or carries a different `user_version`. Blocking; call it off
 * the main thread once, from [QuranRepository].
 */
expect fun createQuranDriver(): SqlDriver

/**
 * The `user_version` to open quran.db at, or null when no file there is fit to open.
 *
 * [existing] is the version of the file in place before any copy (-1 when there is none, or it is
 * too short to read), [bundled] the version this build carries, and [copied] whether the bundled
 * file was just put in place. When the copy failed, on a phone too full for it after an update,
 * an older file stands in, so the reader keeps the previous build's text instead of every Quran
 * read closing the app. It is opened at its own version: at [bundled] it would be stamped as the
 * bundled file and never replaced, while at its own the next launch tries the copy again. A file
 * older than [QuranDb.OLDEST_STAND_IN] does not stand in, nor does a newer one (left by a later
 * build, whose schema this one cannot know); then the copy's failure is thrown, as before.
 */
fun quranFileToOpen(existing: Int, bundled: Int, copied: Boolean): Int? = when {
    copied || existing == bundled -> bundled
    existing in QuranDb.OLDEST_STAND_IN until bundled -> existing
    else -> null
}
