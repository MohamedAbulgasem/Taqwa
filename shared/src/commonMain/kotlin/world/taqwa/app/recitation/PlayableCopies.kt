package world.taqwa.app.recitation

/**
 * Forgets the second copy of a surah the player makes to play it, for [reciterId]'s [surah], or
 * for the whole reciter when [surah] is null. On the iPhone the player splits a surah's container
 * into ayah files under Caches, up to 58 MB for a long one, and those are not the library's
 * files: deleting the library's copy alone leaves them holding room until another surah is
 * played. Android plays the container directly and keeps no second copy, so there is nothing to
 * do there. Best effort, never throws.
 */
expect fun forgetPlayableCopies(reciterId: String, surah: Int?)
