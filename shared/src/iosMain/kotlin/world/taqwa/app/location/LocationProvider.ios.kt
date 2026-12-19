package world.taqwa.app.location

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreLocation.CLAuthorizationStatus
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLAuthorizationStatusRestricted
import platform.Foundation.NSError
import platform.Foundation.timeIntervalSinceNow
import platform.darwin.NSObject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalForeignApi::class)
internal class IosLocationProvider(
    /** The app's grant, as iOS holds it. A parameter so the tests can play the person answering. */
    private val authorizationStatus: () -> CLAuthorizationStatus = { CLLocationManager.authorizationStatus() },
    /** Raises the system's dialog. A parameter so the tests can count the dialogs raised. */
    private val askWhenInUse: (CLLocationManager) -> Unit = { it.requestWhenInUseAuthorization() },
    /** Asks iOS for one fix, which the delegate is given. A parameter so the tests can count the fixes asked for. */
    private val requestLocation: (CLLocationManager) -> Unit = { it.requestLocation() },
    /** The last fix iOS holds for the app, with its time. A parameter so the tests can serve an old one. */
    private val cachedLocation: (CLLocationManager) -> CLLocation? = { it.location },
    /** How long ago a fix was asked for ([requestFix]). A parameter so the tests can run on virtual time. */
    private val clock: TimeSource = TimeSource.Monotonic,
) : LocationProvider {

    private var managerOrNull: CLLocationManager? = null

    /**
     * CoreLocation delivers delegate callbacks on the run loop of the thread that created the
     * manager. Constructing it in the class initialiser put it on whatever thread first touched
     * `appContainer` — a `by lazy` reached from a coroutine, so typically a background worker
     * with no active run loop — and the callbacks then never arrived at all. Building it (and
     * driving it) on the main dispatcher is what makes the delegate fire; it also keeps the
     * `pending*` fields below single-threaded, as their KDoc claims.
     */
    private suspend fun manager(): CLLocationManager =
        managerOrNull ?: withContext(Dispatchers.Main) {
            managerOrNull ?: CLLocationManager().also {
                it.delegate = delegate
                managerOrNull = it
            }
        }

    /**
     * The requests in flight, if any. Only ever touched on the main thread. An ask while the dialog shows joins it,
     * and the answer reaches every caller once ([OnePromptAtATime]).
     */
    private val pendingPermission = OnePromptAtATime<LocationPermission>()

    /**
     * The fix asked of iOS and not answered yet, which every ask while it is coming shares ([requestFix]). Only ever
     * touched on the main thread, where the delegate answers it.
     */
    private var pendingFix: FixAsk? = null

    /**
     * `CLLocationManager.delegate` is a **weak** reference in Objective-C. A delegate created as
     * a local object inside `requestPermission()` has no other strong reference, so ARC is free
     * to deallocate it before `locationManagerDidChangeAuthorization` fires — the callback never
     * arrives and the coroutine hangs forever. Holding the delegate as a property of the provider
     * keeps it alive for as long as the manager it serves, and lets one delegate complete
     * whichever request happens to be pending.
     */
    private val delegate = object : NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
            // iOS calls this once when the manager is created, before the user has seen the
            // dialog, with the status still "not determined". Taking that as the answer sent
            // onboarding on to the next screen with no location while the dialog was still on
            // screen, and the Allow the user then tapped reached nobody: the Prayer screen opened
            // saying location was off, and only its own button, asked with the permission already
            // granted, got a fix. The answer is the first status that is *not* undetermined.
            val status = map(authorizationStatus())
            if (status == LocationPermission.NOT_REQUESTED) return
            pendingPermission.settle(status)
        }

        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            val fix = didUpdateLocations.lastOrNull() as? CLLocation
            resumeFix(fix?.let { location ->
                var lat = 0.0
                var lon = 0.0
                location.coordinate.useContents { lat = latitude; lon = longitude }
                lat to lon
            })
        }

        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
            resumeFix(null)
        }
    }

    /** iOS answered the fix asked for: every caller still waiting gets [value], and the next ask asks again. */
    private fun resumeFix(value: Pair<Double, Double>?) {
        val asked = pendingFix ?: return
        pendingFix = null
        asked.answer.complete(value)
    }

    private fun map(status: CLAuthorizationStatus): LocationPermission = when (status) {
        kCLAuthorizationStatusAuthorizedWhenInUse,
        kCLAuthorizationStatusAuthorizedAlways -> LocationPermission.GRANTED
        kCLAuthorizationStatusDenied,
        kCLAuthorizationStatusRestricted -> LocationPermission.DENIED
        kCLAuthorizationStatusNotDetermined -> LocationPermission.NOT_REQUESTED
        else -> LocationPermission.NOT_REQUESTED
    }

    override suspend fun permission(): LocationPermission = map(authorizationStatus())

    override suspend fun requestPermission(): LocationPermission {
        // iOS only shows the dialog — and only re-fires the delegate callback — while the status
        // is still undetermined. Asking again after the user has answered would otherwise wait on
        // a callback that never comes.
        val existing = permission()
        if (existing != LocationPermission.NOT_REQUESTED) return existing

        // The timeout is a wedge-breaker, not a UX deadline: without it a callback that never
        // arrives leaves onboarding's Continue button pending forever with no recourse
        // but killing the app. On expiry the status is simply re-read — still NOT_REQUESTED if
        // the user is genuinely still deciding, which leaves the button tappable again.
        // An ask while the dialog shows, such as a second quick tap on onboarding's Continue, joins it instead of
        // raising it again: the answer, or the first caller's minute, settles every caller once. Replacing the
        // waiting caller left the first to answer a minute late and move the flow a second time (hunt-onboarding-1).
        return withTimeoutOrNull(PERMISSION_TIMEOUT_MILLIS) {
            withContext(Dispatchers.Main) {
                val manager = manager()
                pendingPermission.askAndWait { askWhenInUse(manager) }
            }
        } ?: withContext(Dispatchers.Main) { permission().also(pendingPermission::settle) }
    }

    override suspend fun lastKnownCoordinates(): Pair<Double, Double>? {
        if (permission() != LocationPermission.GRANTED) return null
        // `CLLocationManager.location` is the cache and costs no fix; reading it is what a
        // background refresh task may do under "While Using" (spec §16.5). Nil when the system
        // has nothing cached for this app, which the caller treats as "no move seen".
        val cached = manager().location ?: return null
        var lat = 0.0
        var lon = 0.0
        cached.coordinate.useContents { lat = latitude; lon = longitude }
        return lat to lon
    }

    override suspend fun currentCoordinates(): Pair<Double, Double>? =
        currentFix()?.let { it.latitude to it.longitude }

    /**
     * The cached fix while it is fresh ([FixAge]), otherwise a new one, and the cache again, marked stale, only when
     * none came in time ([foregroundFix]). A process the system keeps alive in the background holds its last fix for
     * as long as it lives, so after a journey that fix was where the phone had been (H6-3); its timestamp says how old
     * it is.
     */
    override suspend fun currentFix(): LocationFix? {
        if (permission() != LocationPermission.GRANTED) return null
        val manager = manager()
        val cached = cachedLocation(manager)?.let { location ->
            var lat = 0.0
            var lon = 0.0
            location.coordinate.useContents { lat = latitude; lon = longitude }
            CachedPosition(lat, lon, ageMillis = (-location.timestamp.timeIntervalSinceNow * 1_000).toLong())
        }
        // `CLLocationManager.location` is only the last cached fix, and it is nil until this
        // process has actually asked for one. Without this a freshly granted permission would
        // report "no location" on the very screen that just requested it. The timeout keeps a
        // silent GPS from wedging the caller — the UI treats null as "no fix yet".
        return foregroundFix(cached) { requestFix(manager) }
    }

    /**
     * A new fix, or null when none came within this caller's [FIX_TIMEOUT_MILLIS].
     *
     * Every caller that asks while a fix is coming shares it (hunt-concurrency-1). Each ask used to take the one slot
     * for itself: after a journey, a second tap on Use my location took the fix, and the first tap waited out its 15 s
     * and stored the old cache as GPS over the new place; and the first tap's limit emptied the slot the second held,
     * so a fix that came after it reached nobody. Now each caller waits for the shared fix within its own limit, so a
     * limit or a cancellation ends only that caller's wait.
     */
    private suspend fun requestFix(manager: CLLocationManager): Pair<Double, Double>? =
        withTimeoutOrNull(FIX_TIMEOUT_MILLIS) {
            withContext(Dispatchers.Main) { askForFix(manager).await() }
        }

    /**
     * The fix already asked for, while it was asked for under [FIX_TIMEOUT_MILLIS] ago; otherwise iOS is asked now.
     * A fix asked for longer ago has gone unanswered past its first caller's limit, but a caller that joined it later
     * may still be waiting within its own: so iOS is asked again under the same answer, which that caller still gets.
     */
    private fun askForFix(manager: CLLocationManager): Deferred<Pair<Double, Double>?> {
        val asked = pendingFix
        if (asked != null && asked.askedAt.elapsedNow() < FIX_TIMEOUT_MILLIS.milliseconds) return asked.answer
        val now = clock.markNow()
        val ask = asked?.also { it.askedAt = now } ?: FixAsk(now).also { pendingFix = it }
        requestLocation(manager)
        return ask.answer
    }

    /** A fix asked of iOS: the [answer] its callers wait for, and when it was last asked for. */
    private class FixAsk(var askedAt: TimeMark) {
        val answer = CompletableDeferred<Pair<Double, Double>?>()
    }

    private companion object {
        const val FIX_TIMEOUT_MILLIS = 15_000L
        const val PERMISSION_TIMEOUT_MILLIS = 60_000L
    }
}

actual fun createLocationProvider(): LocationProvider = IosLocationProvider()
