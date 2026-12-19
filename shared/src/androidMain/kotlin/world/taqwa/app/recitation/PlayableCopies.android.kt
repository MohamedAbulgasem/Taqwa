package world.taqwa.app.recitation

/** The Android player reads the container itself, so no second copy exists to forget. */
actual fun forgetPlayableCopies(reciterId: String, surah: Int?) = Unit
