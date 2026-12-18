package world.taqwa.app.location

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import world.taqwa.app.settings.appContext
import kotlin.coroutines.resume

/** Matches the iOS provider's budget, so both platforms give up on a silent GPS at the same point. */
private const val FIX_TIMEOUT_MILLIS = 8_000L

private class AndroidLocationProvider : LocationProvider {

    override suspend fun permission(): LocationPermission {
        val granted = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return if (granted) LocationPermission.GRANTED else LocationPermission.NOT_REQUESTED
    }

    override suspend fun requestPermission(): LocationPermission {
        // The Activity-scoped request is driven from Compose via rememberLauncherForActivityResult
        // in OnboardingScreen; by the time this is called the result is already reflected here.
        return permission()
    }

    override suspend fun currentCoordinates(): Pair<Double, Double>? =
        currentFix()?.let { it.latitude to it.longitude }

    /**
     * The newest cached fix while it is fresh ([FixAge]), otherwise a new one, and the cache again, marked stale,
     * only when no new one came within the budget ([foregroundFix]).
     *
     * The cache alone was not enough: a fresh install on a phone that has been indoors, or any
     * emulator without a seeded location, has no last-known fix from either provider, so the user
     * who had just granted the permission was shown "No location yet" with no explanation. iOS
     * already requests a fix when its cache is empty; this matches it, and its 8 s budget.
     *
     * Nor was a cache of any age (H6-3): after a journey with Taqwa closed, the network provider still held where
     * the phone had been, and the place stayed there until some other app moved the cache.
     */
    override suspend fun currentFix(): LocationFix? {
        if (permission() != LocationPermission.GRANTED) return null
        val lm = appContext.getSystemService(LocationManager::class.java) ?: return null
        val cached = newestCached(lm)
        return foregroundFix(
            cached = cached?.let { CachedPosition(it.latitude, it.longitude, ageMillis(it)) },
            newFix = { withTimeoutOrNull(FIX_TIMEOUT_MILLIS) { requestFreshFix(lm) }?.let { it.latitude to it.longitude } },
        )
    }

    /**
     * The newer of the fused (API 31+) and network caches, the fused one on a tie: the fused cache is the better
     * answer where it exists, and the network one alone is empty on a phone whose last fix came from GPS.
     */
    private fun newestCached(lm: LocationManager): Location? = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
    }.mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
        .maxByOrNull { it.elapsedRealtimeNanos }

    /** A fix's age on the boot clock, which no change of the phone's time moves; null when it carries none. */
    private fun ageMillis(location: Location): Long? =
        location.elapsedRealtimeNanos.takeIf { it > 0 }?.let { (SystemClock.elapsedRealtimeNanos() - it) / 1_000_000 }

    override suspend fun lastKnownCoordinates(): Pair<Double, Double>? {
        if (permission() != LocationPermission.GRANTED) return null
        val lm = appContext.getSystemService(LocationManager::class.java) ?: return null
        // The fused cache first where it exists (API 31+; coarse permission reads it coarsened),
        // since the network provider alone is empty on a phone whose last fix came from GPS.
        val cached = coarseProviders(lm).firstNotNullOfOrNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        } ?: lastKnown(lm) ?: return null
        return cached.latitude to cached.longitude
    }

    /** `NETWORK_PROVIDER` alone, for the same reason [coarseProviders] avoids GPS below: asking
     * `GPS_PROVIDER` on the coarse permission throws on every call, and a swallowed
     * SecurityException is a wasted binder round trip that reads as if it might return something. */
    private fun lastKnown(lm: LocationManager): Location? =
        runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()

    /**
     * Only providers the *coarse* permission can legally read: `GPS_PROVIDER` requires
     * `ACCESS_FINE_LOCATION`, which this app deliberately does not declare, and asking for it
     * anyway throws `SecurityException`. `FUSED_PROVIDER` exists from API 31 and is the better
     * answer where it is available.
     */
    private fun coarseProviders(lm: LocationManager): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
    }.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }

    private suspend fun requestFreshFix(lm: LocationManager): Location? {
        val provider = coarseProviders(lm).firstOrNull() ?: return null
        return suspendCancellableCoroutine { cont ->
            // LocationManagerCompat routes to getCurrentLocation on API 30+ and to a one-shot
            // single-update listener below it, so one call covers minSdk 26 upwards.
            val signal = CancellationSignal()
            cont.invokeOnCancellation { runCatching { signal.cancel() } }
            val delivered = runCatching {
                LocationManagerCompat.getCurrentLocation(
                    lm,
                    provider,
                    signal,
                    { it.run() },
                ) { location -> if (cont.isActive) cont.resume(location) }
            }
            if (delivered.isFailure && cont.isActive) cont.resume(null)
        }
    }
}

actual fun createLocationProvider(): LocationProvider = AndroidLocationProvider()
