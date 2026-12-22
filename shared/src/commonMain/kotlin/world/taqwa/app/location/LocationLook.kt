package world.taqwa.app.location

/**
 * What the app is doing about the phone's position (WP75): whether a look for it
 * ([LocationRepository.resolveGpsLocation]) is under way, and how many have found nothing. A look takes up to 8 s on
 * Android and 15 s on the iPhone, and Settings › Location said neither that one was under way nor that it had failed.
 *
 * Held by the repository, not by the screen, so a person who leaves the screen and comes back while the app still
 * looks is told so. Looks that overlap are one to the person: it is over when the last of them ends, and it found the
 * place if any of them did.
 */
internal data class LocationLook(
    private val underWay: Int = 0,
    private val anyFound: Boolean = false,
    /**
     * Looks that ended with no position since the app started. A screen compares it with the count it knew, so it tells
     * of a miss it saw, once, and never of an old one.
     */
    val misses: Int = 0,
) {
    val looking: Boolean get() = underWay > 0

    /** The last look is over, and found the place. */
    val found: Boolean get() = !looking && anyFound

    /** One more look has begun: the first after a rest starts afresh, the others join it. */
    fun begun(): LocationLook = copy(underWay = underWay + 1, anyFound = looking && anyFound)

    /** One of them has ended. The last to end counts one miss, where none of them found the place. */
    fun ended(withPlace: Boolean): LocationLook {
        val left = underWay - 1
        val any = anyFound || withPlace
        return copy(underWay = left, anyFound = any, misses = if (left == 0 && !any) misses + 1 else misses)
    }
}
