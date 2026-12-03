package world.taqwa.app.widget

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import world.taqwa.app.domain.DayPrayerTimes
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.PrayerTime
import world.taqwa.app.i18n.PlatformFormat
import world.taqwa.app.prayer.TimelineBuilder
import world.taqwa.app.prayer.engine.registry.EntryClass
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Fixed inputs for the widget sunrise tests (D1, D3, D4): made-up days shaped like an ordinary day,
 * a summer night whose Isha falls after midnight, a far-north day whose Maghrib and Isha fall after
 * midnight and a polar day, so a golden taken from the build before Sunrise (926966f04) stays true
 * whatever the engine later says about any real place. This file compiles against that build as it
 * is, which is how the goldens in [WidgetMirrorSunriseGoldenTest] were taken.
 */
internal object SunriseSamples {

    /** A clock time of a sample day; [nextDay] for a start after the day's own midnight. */
    class Clock(val hour: Int, val minute: Int, val nextDay: Boolean = false)

    private fun c(hour: Int, minute: Int, nextDay: Boolean = false) = Clock(hour, minute, nextDay)

    /** The day before [date], [date] and the day after, each its six times in the engine's order. */
    class Sample(
        val name: String,
        val zone: TimeZone,
        val date: LocalDate,
        polar: Boolean,
        dayBefore: List<Clock>,
        theDay: List<Clock>,
        dayAfter: List<Clock>,
    ) {
        val yesterday = dayOf(date.plus(-1, DateTimeUnit.DAY), dayBefore, polar)
        val today = dayOf(date, theDay, polar)
        val tomorrow = dayOf(date.plus(1, DateTimeUnit.DAY), dayAfter, polar)
        val start: Instant = date.atStartOfDayIn(zone)
        val end: Instant = date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)

        private fun dayOf(date: LocalDate, clocks: List<Clock>, polar: Boolean): DayPrayerTimes {
            val prayers = listOf(Prayer.FAJR, Prayer.SUNRISE, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA)
            val times = prayers.zip(clocks) { prayer, clock ->
                val on = if (clock.nextDay) date.plus(1, DateTimeUnit.DAY) else date
                PrayerTime(prayer, on.atTime(clock.hour, clock.minute).toInstant(zone))
            }
            fun at(p: Prayer) = times.first { it.prayer == p }.instant
            return DayPrayerTimes(
                date = date,
                times = times,
                highLatitudeRuleApplied = null,
                nearestLatitudeFallbackApplied = polar,
                asrOther = at(Prayer.ASR) + 1.hours,
                sunset = at(Prayer.MAGHRIB) - 1.minutes,
                endOfEating = at(Prayer.FAJR),
                polar = polar,
                sourceEntryId = "sample",
                entryClass = EntryClass.D_NONE,
            )
        }
    }

    val ordinary = Sample(
        "ordinary", TimeZone.of("Europe/London"), LocalDate(2026, 9, 6), polar = false,
        dayBefore = listOf(c(4, 57), c(6, 29), c(13, 0), c(16, 37), c(19, 31), c(20, 57)),
        theDay = listOf(c(4, 59), c(6, 31), c(13, 0), c(16, 36), c(19, 29), c(20, 55)),
        dayAfter = listOf(c(5, 1), c(6, 32), c(12, 59), c(16, 34), c(19, 26), c(20, 52)),
    )

    /** The day before's Isha falls after the day's midnight and before its Fajr, so it is next until it begins. */
    val ishaAfterMidnight = Sample(
        "isha-after-midnight", TimeZone.of("Europe/Helsinki"), LocalDate(2026, 6, 22), polar = false,
        dayBefore = listOf(c(1, 58), c(3, 54), c(13, 22), c(18, 2), c(22, 53), c(0, 41, nextDay = true)),
        theDay = listOf(c(2, 0), c(3, 54), c(13, 23), c(18, 2), c(22, 53), c(0, 42, nextDay = true)),
        dayAfter = listOf(c(2, 1), c(3, 55), c(13, 23), c(18, 2), c(22, 54), c(0, 42, nextDay = true)),
    )

    /**
     * Maghrib and Isha after midnight; the day before's Isha falls after the day's Fajr, so it no
     * longer counts, and the day's own Isha falls after the next day's Fajr.
     */
    val farNorth = Sample(
        "far-north", TimeZone.of("Europe/Oslo"), LocalDate(2026, 5, 18), polar = false,
        dayBefore = listOf(c(0, 36), c(1, 53), c(12, 47), c(17, 41), c(0, 13, nextDay = true), c(0, 41, nextDay = true)),
        theDay = listOf(c(0, 38), c(1, 48), c(12, 47), c(17, 42), c(0, 16, nextDay = true), c(0, 44, nextDay = true)),
        dayAfter = listOf(c(0, 40), c(1, 43), c(12, 47), c(17, 42), c(0, 19, nextDay = true), c(0, 47, nextDay = true)),
    )

    /** The sun does not rise: the nearest latitude's times, sunrise included, as the engine gives them. */
    val polar = Sample(
        "polar", TimeZone.of("Europe/Oslo"), LocalDate(2026, 12, 15), polar = true,
        dayBefore = listOf(c(6, 41), c(10, 58), c(11, 58), c(12, 43), c(12, 58), c(17, 12)),
        theDay = listOf(c(6, 42), c(10, 59), c(11, 59), c(12, 43), c(12, 58), c(17, 13)),
        dayAfter = listOf(c(6, 43), c(11, 0), c(11, 59), c(12, 44), c(12, 59), c(17, 13)),
    )

    val all = listOf(ordinary, ishaAfterMidnight, farNorth, polar)

    /**
     * A format as the platforms write a clock time: 24-hour zero-padded, or 12-hour with a no-break
     * space before the day period; in [digits], the language's own where it has them.
     */
    class Format(val name: String, private val tag: String, private val digits: String = WESTERN, private val twelveHour: Boolean = false) : PlatformFormat {
        override fun languageTag() = tag
        override fun localizedDigits(number: Int) = number.toString().map { digits[it - '0'] }.joinToString("")
        override fun clockTime(hour: Int, minute: Int): String {
            val h = if (twelveHour) (if (hour % 12 == 0) 12 else hour % 12).toString() else hour.toString().padStart(2, '0')
            val text = "$h:${minute.toString().padStart(2, '0')}".map { if (it.isDigit()) digits[it - '0'] else it }.joinToString("")
            return if (twelveHour) text + Char(0x00A0) + (if (hour < 12) "AM" else "PM") else text
        }
    }

    private const val WESTERN = "0123456789"
    private val ARABIC_INDIC = (0..9).map { Char(0x0660 + it) }.joinToString("")
    private val BENGALI = (0..9).map { Char(0x09E6 + it) }.joinToString("")

    val english = Format("en-24", "en-US")
    val englishTwelveHour = Format("en-12", "en-US", twelveHour = true)
    val arabic = Format("ar-indic", "ar-LY", ARABIC_INDIC)
    val french = Format("fr", "fr-FR")
    val urdu = Format("ur", "ur-PK")
    val bengali = Format("bn", "bn-BD", BENGALI)

    val formats = listOf(english, englishTwelveHour, arabic, french, urdu, bengali)

    /** Every minute of the sample's own day: the moments a mirror is written in [mirrorSweep]. */
    fun minutesOfDay(s: Sample): List<Instant> = generateSequence(s.start) { it + 1.minutes }.takeWhile { it < s.end }.toList()

    /** Every minute from the day's midnight to an hour past the end of the day after: the moments a widget draws. */
    fun drawMinutes(s: Sample): List<Instant> = generateSequence(s.start) { it + 1.minutes }.takeWhile { it < s.end + 25.hours }.toList()

    /** When the mirrors drawn in [contentSweep] were written: after midnight, around the day's starts, and at its end. */
    fun writeMoments(s: Sample): List<Instant> = listOf(
        s.start + 1.minutes,
        s.today.time(Prayer.FAJR) - 1.minutes,
        s.today.time(Prayer.SUNRISE) + 1.minutes,
        s.start + 10.hours,
        s.today.time(Prayer.DHUHR),
        s.today.time(Prayer.ASR) + 30.minutes,
        s.start + 22.hours,
        s.end - 1.minutes,
    ).filter { it >= s.start && it < s.end }

    fun timeline(s: Sample, at: Instant, showSunrise: Boolean) =
        TimelineBuilder.buildForWidgets(s.yesterday, s.today, s.tomorrow, at, showSunrise, s.zone)

    /** The mirror the app writes at [at] with Show sunrise off, exactly as both writers call the writer. */
    fun mirrorOff(s: Sample, at: Instant, format: PlatformFormat): String =
        WidgetMirrorWriter.serializedSnapshot(timeline(s, at, false), s.zone.id, format, listOf(s.today, s.tomorrow), s.yesterday)

    /** The mirrors of [mirrorOff] across the day: every minute in English 24-hour, every fifth in the other formats. */
    fun mirrorSweep(s: Sample, format: Format): List<String> {
        val step = if (format === english) 1 else 5
        return minutesOfDay(s).filterIndexed { i, _ -> i % step == 0 }.map { mirrorOff(s, it, format) }
    }

    /** Every field of the content the build before Sunrise had, the ring by its exact bits. */
    fun canonical(c: WidgetContent): String = listOf(
        c.nextPrayerDisplayName,
        c.countdownMinutes.toString(),
        c.nextClockTime,
        c.rows.joinToString(";") { "${it.prayer.name},${it.displayName},${it.clockTime},${it.isCurrent}" },
        c.ringProgress.toRawBits().toString(),
        c.countdownLabel,
        c.nextPrayerShortName,
    ).joinToString("|")

    /**
     * The content a widget draws from each of [writeMoments]' mirrors at each of [drawMinutes],
     * Show sunrise off: every minute in English 24-hour, every seventh in the other formats.
     */
    fun contentSweep(s: Sample, format: Format): List<String> {
        val step = if (format === english) 1 else 7
        val minutes = drawMinutes(s).filterIndexed { i, _ -> i % step == 0 }
        return writeMoments(s).flatMap { written ->
            val snapshot = WidgetInputsMirror.deserialize(mirrorOff(s, written, format))!!
            minutes.map { canonical(WidgetContentBuilder.build(snapshot, it.epochSeconds)) }
        }
    }

    /** FNV-1a, 64 bits, over each line and its newline: a golden of thousands of lines in one number. */
    fun digest(lines: List<String>): String {
        var hash = 0xcbf29ce484222325uL
        for (line in lines) {
            for (byte in (line + "\n").encodeToByteArray()) {
                hash = (hash xor byte.toUByte().toULong()) * 0x100000001b3uL
            }
        }
        return "${lines.size}:${hash.toString(16)}"
    }
}
