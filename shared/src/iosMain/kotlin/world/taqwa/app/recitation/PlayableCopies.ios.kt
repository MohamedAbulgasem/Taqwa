package world.taqwa.app.recitation

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/** `Library/Caches/recitation`, where the player writes its split copies. */
internal fun cachesRoot(): Path {
    val caches = NSSearchPathForDirectoriesInDomains(
        NSCachesDirectory,
        NSUserDomainMask,
        true,
    ).first() as String
    return caches.toPath() / "recitation"
}

actual fun forgetPlayableCopies(reciterId: String, surah: Int?) {
    forgetSplitCopies(cachesRoot(), FileSystem.SYSTEM, reciterId, surah)
}

/**
 * Deletes `<root>/<reciter>/<surah>`, or `<root>/<reciter>` when [surah] is null. Best effort: a
 * folder that cannot be removed is not a reason to fail the delete the reader asked for, and iOS
 * purges Caches under pressure anyway.
 */
internal fun forgetSplitCopies(root: Path, fs: FileSystem, reciterId: String, surah: Int?) {
    val reciterDir = root / reciterId
    val target = if (surah == null) reciterDir else reciterDir / surah.toString()
    runCatching { fs.deleteRecursively(target) }
}
