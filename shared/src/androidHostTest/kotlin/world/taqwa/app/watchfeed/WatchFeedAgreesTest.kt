package world.taqwa.app.watchfeed

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.NotificationSettings
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.PrayerSettings
import world.taqwa.app.domain.PrayerStatus
import world.taqwa.app.domain.TodayState
import world.taqwa.app.i18n.AndroidPlatformFormat
import world.taqwa.app.i18n.ClockFormat
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.notifications.NotificationKind
import world.taqwa.app.notifications.NotificationPlanner
import world.taqwa.app.prayer.PrayerTimesEngine
import world.taqwa.app.prayer.TimelineBuilder
import world.taqwa.app.watch.WatchFeed
import world.taqwa.app.watch.WatchRules
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant

/**
 * The real engine against itself, at run time: a rule, never a figure. The feed's instants are the
 * engine's own, and the watch's rules over the feed give what the Prayer screen and the widgets
 * give over the same engine days, every ten minutes of the month the feed holds.
 */
class WatchFeedAgreesTest {

    private val engine = PrayerTimesEngine()
    private val prefs = PrayerSettings()

    private class Place(val name: String, val location: GeoLocation, val now: Instant, val tag: String, val language: UiLanguage)

    private val places = listOf(
        Place("Cape Town", GeoLocation(-33.9249, 18.4241, "Africa/Johannesburg"), Instant.parse("2026-10-18T06:00:00Z"), "en", UiLanguage.ENGLISH),
        // From 20 October, so the month crosses the clocks going back on the 25th.
        Place("London", GeoLocation(51.5074, -0.1278, "Europe/London"), Instant.parse("2026-10-20T07:00:00Z"), "en-GB", UiLanguage.ENGLISH),
        Place("Tromsø", GeoLocation(69.6492, 18.9553, "Europe/Oslo"), Instant.parse("2026-05-15T10:00:00Z"), "en", UiLanguage.ENGLISH),
        // Tatarstan, whose month from 30 April has a Fajr before its own date's midnight two nights
        // running: once with its iqama after midnight and once with it before.
        Place("Bavly", GeoLocation(54.39759, 53.25116, "Europe/Moscow"), Instant.parse("2026-05-01T06:00:00Z"), "en", UiLanguage.ENGLISH),
        // A Saudi phone set to Western digits: its tag keeps the numbering extension in the feed.
        Place("Makkah", GeoLocation(21.4225, 39.8262, "Asia/Riyadh"), Instant.parse("2026-10-18T06:00:00Z"), "ar-SA-u-nu-latn", UiLanguage.ARABIC),
    )

    private fun feedFor(place: Place, notifications: NotificationSettings = NotificationSettings()): WatchFeed = assertNotNull(
        WatchFeedBuilder.build(
            WatchFeedInputs(
                location = place.location,
                city = place.name,
                language = place.language,
                spoken = null,
                screens = BundledScreenStrings.words(place.language),
                prayerSettings = prefs,
                notifications = notifications,
                format = AndroidPlatformFormat(Locale.forLanguageTag(place.tag), ClockFormat.TWENTY_FOUR_HOUR),
                clockFormat = ClockFormat.TWENTY_FOUR_HOUR,
                phrases = emptyList(),
                now = place.now,
                timesFor = { engine.timesFor(place.location, it, prefs) },
            ),
        ),
        place.name,
    )

    @Test
    fun everyInstantIsTheEngines() {
        for (place in places) {
            val feed = feedFor(place)
            assertEquals(31, feed.days.size, place.name)
            for (day in feed.days) {
                val engineDay = engine.timesFor(place.location, LocalDate.parse(day.date), prefs)
                val label = "${place.name} ${day.date}"
                assertEquals(engineDay.time(Prayer.FAJR).epochSeconds, day.times.fajr, label)
                assertEquals(engineDay.time(Prayer.SUNRISE).epochSeconds, day.times.sunrise, label)
                assertEquals(engineDay.time(Prayer.DHUHR).epochSeconds, day.times.dhuhr, label)
                assertEquals(engineDay.time(Prayer.ASR).epochSeconds, day.times.asr, label)
                assertEquals(engineDay.time(Prayer.MAGHRIB).epochSeconds, day.times.maghrib, label)
                assertEquals(engineDay.time(Prayer.ISHA).epochSeconds, day.times.isha, label)
                assertEquals(engineDay.ends[Prayer.FAJR]?.epochSeconds, day.times.fajrEnd, label)
                assertEquals(engineDay.ends[Prayer.ASR]?.epochSeconds, day.times.asrEnd, label)
            }
            assertEquals(place.tag, feed.ui.language, place.name)
        }
    }

    @Test
    fun theWatchAgreesWithThePrayerScreenAndTheWidgets() {
        for (place in places) {
            val feed = feedFor(place)
            val zone = TimeZone.of(place.location.timeZoneId)
            val today = place.now.toLocalDateTime(zone).date
            // After the last Isha the watch has no tomorrow, and answers no moment.
            val end = feed.days.last().times.isha
            var t = today.atStartOfDayIn(zone).epochSeconds
            var samples = 0
            while (t < end) {
                val now = Instant.fromEpochSeconds(t)
                val date = now.toLocalDateTime(zone).date
                val yesterday = engine.timesFor(place.location, date.plus(-1, DateTimeUnit.DAY), prefs)
                val day = engine.timesFor(place.location, date, prefs)
                val tomorrow = engine.timesFor(place.location, date.plus(1, DateTimeUnit.DAY), prefs)
                val widgets = TimelineBuilder.buildForWidgets(yesterday, day, tomorrow, now, false, zone)
                val screen = TimelineBuilder.build(yesterday, day, tomorrow, now, false, zone)
                val label = "${place.name} at $now"

                val moment = assertNotNull(WatchRules.moment(feed, t), label)
                assertEquals(widgets.next.prayer.name, moment.next.prayer.name, label)
                assertEquals(widgets.next.instant.epochSeconds, moment.next.at, label)
                assertEquals(widgets.countdown.inWholeSeconds, moment.secondsLeft, label)
                assertEquals(widgets.ringProgress, moment.progress, label)
                assertEquals(screen.current(), WatchRules.litOnList(feed, t)?.name, "$label, the list")
                assertEquals(widgets.current(), WatchRules.litOnGlance(feed, t)?.name, "$label, the glance")

                samples++
                t += 600
            }
            // A month of samples: the feed's 30 days from today, less the evening after the last Isha.
            check(samples > 29 * 144) { "${place.name}: only $samples samples" }
        }
    }

    /**
     * The iqama countdown (its design of 22 December 2026), end to end: from each adhan to the moment
     * the phone's Iqama reminder rings for it, and at no other minute of the month, the watch counts
     * to it. The plan is the phone's own ([NotificationPlanner.plan]), with room for every day the
     * feed holds; the feed and the watch's rule are the ones above. Only the feed's last Isha has no
     * window, since the watch has no next prayer to go back to after it.
     */
    @Test
    fun theWatchCountsToEveryIqamaThePhoneRingsAndToNoOther() {
        val reminderOn = NotificationSettings(iqama = true)
        for (place in places) {
            val feed = feedFor(place, reminderOn)
            val zone = TimeZone.of(place.location.timeZoneId)
            val first = LocalDate.parse(feed.days.first().date)
            val end = feed.days.last().times.isha
            // The reminders the phone rings in the feed's days: the prayer, its adhan and its iqama.
            val windows = NotificationPlanner.plan(
                place.location, prefs, reminderOn, engine,
                from = first.atStartOfDayIn(zone), windowDays = feed.days.size, capacity = Int.MAX_VALUE,
            ).filter { it.kind == NotificationKind.IQAMA }.mapNotNull { rung ->
                val date = LocalDate.parse(rung.id.substringAfter("-IQAMA-"))
                val adhan = engine.timesFor(place.location, date, prefs).time(rung.prayer).epochSeconds
                Triple(rung.prayer.name, adhan, rung.instant.epochSeconds).takeIf { date >= first && adhan < end }
            }
            check(windows.size > 30 * 4) { "${place.name}: the phone rings only ${windows.size} times" }

            var t = first.atStartOfDayIn(zone).epochSeconds
            while (t < end) {
                val rung = windows.singleOrNull { (_, adhan, iqama) -> t in adhan until iqama }
                val counted = WatchRules.iqama(feed, t)
                val label = "${place.name} at ${Instant.fromEpochSeconds(t)}"
                assertEquals(rung, counted?.let { Triple(it.prayer.name, it.from, it.at) }, label)
                if (counted != null) assertEquals(counted.at - t, counted.secondsLeft, label)
                t += 60
            }
        }
    }

    private fun TodayState.current(): String? = rows.firstOrNull { it.status == PrayerStatus.CURRENT }?.prayer?.name
}
