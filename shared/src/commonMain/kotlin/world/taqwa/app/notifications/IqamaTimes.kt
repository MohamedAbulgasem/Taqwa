package world.taqwa.app.notifications

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import world.taqwa.app.domain.DayPrayerTimes
import world.taqwa.app.domain.NotificationSettings
import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.domain.Prayer
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * A day's iqamas for the watch feed (iqama countdown spec, "When there is a window"): the instants
 * the phone's Iqama reminder rings at, for every day the feed carries. The planner cannot be asked
 * for them itself: it plans the days its slots allow, from now on, and the feed holds a month that
 * begins yesterday.
 *
 * The rules are the planner's own, restated from the lines of [NotificationPlanner.plan] under "The
 * iqama some minutes after the adhan" (`gap`, `friday`, `next` and `iqamaAt`), and from its first
 * line, which plans nothing while Prayer notifications are off. Its `emptyWindow`, which skips a
 * Maghrib or an Isha at or after the next day's Fajr, needs no line here: such a prayer's iqama is
 * past that Fajr too, so past its end. `IqamaTimesTest` holds the two together; a rule changed in one
 * is changed in both.
 *
 * It is here and not in the `prayer` package because the website's generator (`tools/timetables`)
 * compiles all of that package, and has none of the reminders' settings this one reads.
 */
object IqamaTimes {

    /** Whether the phone rings iqamas at all: its Iqama reminder is on, and so are Prayer notifications. */
    fun rings(notifications: NotificationSettings): Boolean = notifications.enabled && notifications.iqama

    /**
     * Each prayer's iqama on [date], for the prayers that have one; empty when the reminder is off.
     * [times] are the date's own, and [nextFajr] the Fajr of the date after it.
     */
    fun of(times: DayPrayerTimes, date: LocalDate, nextFajr: Instant, notifications: NotificationSettings): Map<Prayer, Instant> {
        if (!rings(notifications)) return emptyMap()
        val iqamas = mutableMapOf<Prayer, Instant>()
        ObligatoryPrayers.forEachIndexed { index, prayer ->
            val gap = notifications.iqamaMinutesFor(prayer)
            // The khutbah comes first.
            val friday = prayer == Prayer.DHUHR && date.dayOfWeek == DayOfWeek.FRIDAY
            // Where the prayer's time ends: Fajr's at sunrise, the others' at the next obligatory
            // prayer or the next day's Fajr, whichever comes first on a far-north night.
            val end = if (prayer == Prayer.FAJR) {
                times.time(Prayer.SUNRISE)
            } else {
                val nextStart = ObligatoryPrayers.getOrNull(index + 1)?.let(times::time)
                if (nextStart == null) nextFajr else minOf(nextStart, nextFajr)
            }
            val iqama = times.time(prayer) + gap.minutes
            if (gap > 0 && !friday && iqama < end) iqamas[prayer] = iqama
        }
        return iqamas
    }
}
