package world.taqwa.app.widget

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import world.taqwa.app.i18n.PlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.prayer.PrayerTimesEngine
import world.taqwa.app.prayer.TimelineBuilder
import world.taqwa.app.settings.SettingsRepository
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Rewrites the widget mirror from the stored location and settings, with no screen involved.
 *
 * `PrayerViewModel` writes the mirror while the Prayer screen is open, and the mirror's two-day
 * schedule lets a widget count across prayers on its own after that. This is what pushes the
 * horizon forward when the app has not been opened, called from:
 *  - Android's `PrayerAlarmReceiver`, as each prayer arrives;
 *  - Android's `SystemEventReceiver`, on boot and the other system events it listens for;
 *  - Android's `NotificationTopUpWorker`, twice a day: the one left when notifications are off;
 *  - iOS's `BackgroundRefreshBridge`, from its daily background refresh;
 *  - `refreshForNewTimes` (SettingsRoutes, through [refreshThenRedraw]), after a settings change,
 *    a new location and, on iOS, each time the app is in front (bug hunt B1).
 *
 * Cheap (three days of prayer times) and quiet: no location fix is requested. With no location
 * the mirror is emptied ([takeDown]), never left as it was.
 */
object WidgetMirrorRefresher {

    /**
     * [format] is the app's own, when a caller already holds one in the language it wants written.
     * Null builds one from the stored clock format, the device's default language and
     * [settings] - what a caller with no screen of its own passes, and what a caller that has
     * just changed the clock format passes so the mirror is not written with the format the
     * composition has yet to rebuild.
     */
    suspend fun refresh(
        settings: SettingsRepository,
        engine: PrayerTimesEngine,
        store: KeyValueStore = createWidgetKeyValueStore(),
        format: PlatformFormat? = null,
        now: Instant = Clock.System.now(),
    ): Boolean {
        val location = settings.location.first() ?: return takeDown(store)
        val prefs = settings.prayerSettings.first()
        val zone = TimeZone.of(location.timeZoneId)
        val localDate = now.toLocalDateTime(zone).date
        val yesterday = engine.timesFor(location, localDate.plus(-1, DateTimeUnit.DAY), prefs)
        val today = engine.timesFor(location, localDate, prefs)
        val tomorrow = engine.timesFor(location, localDate.plus(1, DateTimeUnit.DAY), prefs)
        // Today's highlight rule: the widgets change in the Ramadan release (ruling R8); the next
        // prayer looks across yesterday's, which the mirror carries past midnight (spec §3.3).
        val timeline = TimelineBuilder.buildForWidgets(yesterday, today, tomorrow, now, prefs.showSunrise, zone)
        val fmt = format ?: createPlatformFormat(settings.clockFormat.first())
        WidgetMirrorWriter.write(store, timeline, location.timeZoneId, fmt, listOf(today, tomorrow), yesterday, prefs.showSunrise)
        return true
    }

    /**
     * With no place, the widgets go back to what they show before a first one. There was a place if
     * the mirror holds times, and it is gone because the city row it was picked from was withdrawn
     * (`SettingsRepository.location`): the times are another town's, and left alone they would count
     * on for two days and then stand still. Whether there was anything to take down.
     */
    internal fun takeDown(store: KeyValueStore): Boolean {
        if (store.getString(WidgetInputsMirror.KEY).isNullOrEmpty()) return false
        store.putString(WidgetInputsMirror.KEY, "")
        return true
    }

    /**
     * The widgets' half of a settings change (`refreshForNewTimes`, ruling R53), Show sunrise's
     * among them (widget sunrise design, D8): the mirror rewritten from the stored settings in the
     * stored clock format, off the main thread (the engine's days are cold after a change), then
     * [redraw], whether or not there was a location to write. [redraw] is `refreshWidgets()`:
     * Android's `TaqwaWidgets.updateAll`, the iPhone's `WidgetCenter.reloadAllTimelines`.
     */
    suspend fun refreshThenRedraw(
        settings: SettingsRepository,
        engine: PrayerTimesEngine,
        store: () -> KeyValueStore = ::createWidgetKeyValueStore,
        redraw: () -> Unit = ::refreshWidgets,
    ) {
        withContext(Dispatchers.Default) {
            // Null, not the composition's format: that is rebuilt on a new clock format only a
            // frame after the write that just happened, so it can still be the old one. Null
            // builds the mirror's from the stored setting, which is always current.
            refresh(settings, engine, store = store(), format = null)
        }
        redraw()
    }
}
