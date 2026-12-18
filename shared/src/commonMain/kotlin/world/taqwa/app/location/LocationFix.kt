package world.taqwa.app.location

/**
 * A position, and whether it can stand for where the phone is now.
 *
 * [fresh] is true for a new fix, and for a cached one no older than [FixAge.FRESH_MILLIS]. It is false for an older
 * cache, which the foreground falls back to only when no new fix came in time ([foregroundFix]): after a journey with
 * Taqwa closed, that cache is where the phone was, not where it is (H6-3).
 */
data class LocationFix(val latitude: Double, val longitude: Double, val fresh: Boolean)

/** A cached position and its age in milliseconds; null when the platform gave it no time. */
internal class CachedPosition(val latitude: Double, val longitude: Double, val ageMillis: Long?)

/** How old a cached position may be and still be used as the phone's position now (H6-3, H3-2). */
object FixAge {
    /**
     * Two minutes. At 130 km/h a phone covers 4.3 km in that time, under the 5 km after which the stored place moves
     * ([LocationRepository.shouldRecompute]), so a cache this young cannot hide a move the refresh would act on.
     */
    const val FRESH_MILLIS: Long = 2 * 60 * 1000L

    /**
     * Fresh when the age is known and from 0 to [FRESH_MILLIS]. A cache with no time, or stamped after "now" (the
     * clock moved back since, or it is from before a restart), has no age anyone can trust, so it is stale.
     */
    fun isFresh(ageMillis: Long?): Boolean = ageMillis != null && ageMillis in 0..FRESH_MILLIS
}

/**
 * The foreground's position: [cached] while it is fresh, with no fix asked for; otherwise [newFix] (which keeps its
 * own time limit); and only when that gives nothing, [cached] again, marked stale. Null when there is neither.
 *
 * Each platform's provider reads its own cache and asks its own way ([LocationProvider.currentFix]); the choice is
 * made here once, so both make it alike and it is tested off the device.
 */
internal suspend fun foregroundFix(cached: CachedPosition?, newFix: suspend () -> Pair<Double, Double>?): LocationFix? {
    if (cached != null && FixAge.isFresh(cached.ageMillis)) return LocationFix(cached.latitude, cached.longitude, fresh = true)
    newFix()?.let { (latitude, longitude) -> return LocationFix(latitude, longitude, fresh = true) }
    return cached?.let { LocationFix(it.latitude, it.longitude, fresh = false) }
}
