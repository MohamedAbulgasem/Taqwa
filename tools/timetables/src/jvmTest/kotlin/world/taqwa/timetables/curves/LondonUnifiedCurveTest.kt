package world.taqwa.timetables.curves

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.offsetAt
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import world.taqwa.app.prayer.engine.astro.SolarMath
import world.taqwa.app.prayer.engine.astro.SunClock
import world.taqwa.app.prayer.engine.astro.SunModel
import world.taqwa.app.prayer.engine.method.CURVE_REFERENCE_YEAR
import world.taqwa.app.prayer.engine.registry.data.LondonUnifiedCurve
import java.io.File
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.fail

/**
 * Rulings R49 and R335: `LondonUnifiedCurve`'s curves are the rule its KDoc states, read again here on the held tables
 * (`-Pofficial`, as the gate reads them): the 2026 curves on LUPT 2026's gaps and this engine's sun at each moment
 * (R49), and the 2027 curves on LUPT 2026's gaps and 2027's outside Ramadan 1448's guarded days (the fit's own file,
 * which holds no guarded day), on the sun read at its transit ([SunModel.CLASSIC_NOON], R335). A hand edit to a curve,
 * or a held table that now reads otherwise, fails here. Skipped, and says so, where the archive is not held (CI).
 * Failures name slots and degrees only, never a printed time (R69).
 */
class LondonUnifiedCurveTest {

    private val official = File(System.getProperty("taqwa.official") ?: error("taqwa.official not set"))

    private fun held(): Boolean = official.resolve("archive").isDirectory.also { if (!it) println("London's curves skipped: no archive under $official") }

    @Test
    fun `the 2026 curves are ruling R49's on LUPT 2026's gaps and the sun at each moment`() {
        if (!held()) return
        val curves = LondonCurveRule.derive(official, SunModel.EXACT, listOf(LondonCurveRule.TABLE_2026))
        same("fajr", curves.fajr, LondonUnifiedCurve.fajr)
        same("isha", curves.isha, LondonUnifiedCurve.isha)
        same("endOfEating", curves.endOfEating, LondonUnifiedCurve.endOfEating)
    }

    @Test
    fun `the 2027 curves are ruling R335's on LUPT 2026's and 2027's fit gaps and the sun at its transit`() {
        if (!held()) return
        val curves = LondonCurveRule.derive(official, SunModel.CLASSIC_NOON, listOf(LondonCurveRule.TABLE_2026, LondonCurveRule.TABLE_2027_FIT))
        same("fajr2027", curves.fajr, LondonUnifiedCurve.fajr2027)
        same("isha2027", curves.isha, LondonUnifiedCurve.isha2027)
        same("endOfEating2027", curves.endOfEating, LondonUnifiedCurve.endOfEating2027)
    }

    @Test
    fun `the 2027 fit file holds no day of Ramadan 1448's guarded days`() {
        if (!held()) return
        val guarded = LondonCurveRule.dates(official, LondonCurveRule.TABLE_2027_FIT)
            .filter { it >= LocalDate(2027, 2, 7) && it <= LocalDate(2027, 3, 10) }
        if (guarded.isNotEmpty()) fail("${LondonCurveRule.TABLE_2027_FIT} holds guarded days: ${guarded.joinToString()}")
    }

    private fun same(name: String, derived: DoubleArray, committed: DoubleArray) {
        val off = derived.indices.filter { abs(derived[it] - committed[it]) > 0.0005 }
        if (off.isNotEmpty()) {
            fail(
                "LondonUnifiedCurve.$name is not its rule on ${off.size} of 366 slots: " +
                    off.take(8).joinToString { "slot $it ${"%.3f".format(committed[it])}° for ${"%.3f".format(derived[it])}°" },
            )
        }
    }
}

/**
 * The curves' rule (`LondonUnifiedCurve`'s KDoc): for each of ruling R28's 366 slots (the month and day of
 * 2028-01-01 + i), the gaps every table given holds for the date and, from 1 March, for the next date too (29 February
 * takes 28 February's and 1 March's): the Fajr gap is the printed sunrise less the printed Fajr, the Isha gap the printed
 * Isha less the printed Maghrib, in minutes. Then the sun's depression at sunrise less (3 + gap) minutes and at sunset
 * plus (3 + gap) minutes, at the curve's point, in every year from 2025 to 2040 (29 February in the leap years alone):
 * the Fajr start the smallest at the smallest Fajr gap, rounded down to a thousandth of a degree; the Isha start the
 * largest at the largest Isha gap, and the end of eating the largest at the largest Fajr gap, both rounded up. [model]
 * says how the sun is read: [SunModel.EXACT] at each moment, [SunModel.CLASSIC_NOON] at the day's transit, its hour
 * angle counted from that transit, as the engine's crossings read it.
 */
internal object LondonCurveRule {
    const val TABLE_2026 = "archive/tables/moral-auth-world/ukfr/elm2026_std.txt"
    const val TABLE_2027_FIT = "archive/tables/pinned/gb-london-lupt/2026-12-07/elm-2027.fit-r335.txt"
    private const val HORIZON = -0.8333
    private val ZONE = TimeZone.of("Europe/London")
    private val YEARS = 2025..2040

    class Curves(val fajr: DoubleArray, val isha: DoubleArray, val endOfEating: DoubleArray)

    /** The day lines of [path]: the date and each printed time in minutes of the day, in the file's column order. */
    private fun days(official: File, path: String): Map<LocalDate, List<Int>> {
        val file = official.resolve(path)
        if (!file.isFile) fail("$path is not in the archive")
        return file.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.associate { line ->
            val parts = line.trim().split(Regex("\\s+"))
            LocalDate.parse(parts[0]) to parts.drop(1).map { it.substring(0, 2).toInt() * 60 + it.substring(3, 5).toInt() }
        }
    }

    fun dates(official: File, path: String): Set<LocalDate> = days(official, path).keys

    fun derive(official: File, model: SunModel, tables: List<String>): Curves {
        // By month and day, every gap the tables print: Fajr (sunrise less Fajr) and Isha (Isha less Maghrib).
        val fajrGaps = HashMap<String, MutableList<Int>>()
        val ishaGaps = HashMap<String, MutableList<Int>>()
        for (path in tables) {
            for ((date, times) in days(official, path)) {
                fajrGaps.getOrPut(monthDay(date)) { mutableListOf() } += times[1] - times[0]
                ishaGaps.getOrPut(monthDay(date)) { mutableListOf() } += times[5] - times[4]
            }
        }
        fun set(gaps: Map<String, List<Int>>, slotDay: String): List<Int> = when {
            slotDay == "02-29" -> gaps.getValue("02-28") + gaps.getValue("03-01")
            slotDay >= "03-01" -> gaps.getValue(slotDay) + gaps.getValue(next(slotDay))
            else -> gaps.getValue(slotDay)
        }
        val fajr = DoubleArray(366)
        val isha = DoubleArray(366)
        val eating = DoubleArray(366)
        for (slot in 0 until 366) {
            val slotDay = monthDay(LocalDate(CURVE_REFERENCE_YEAR, 1, 1).plus(slot, DateTimeUnit.DAY))
            val f = set(fajrGaps, slotDay)
            val i = set(ishaGaps, slotDay)
            var fajrLeast = Double.MAX_VALUE
            var ishaMost = -Double.MAX_VALUE
            var eatingMost = -Double.MAX_VALUE
            for (year in YEARS) {
                if (slotDay == "02-29" && !leap(year)) continue
                val date = LocalDate(year, slotDay.substring(0, 2).toInt(), slotDay.substring(3).toInt())
                val offset = ZONE.offsetAt(date.atTime(12, 0).toInstant(ZONE)).totalSeconds
                val clock = SunClock(LondonUnifiedCurve.LAT, LondonUnifiedCurve.LON, date, offset, model)
                val rise = clock.crossing(HORIZON, morning = true)?.exact ?: fail("$date: no sunrise")
                val sunset = clock.crossing(HORIZON, morning = false)?.exact ?: fail("$date: no sunset")
                val transit = clock.transit()
                fun depression(t: Double) = -altitude(t, model, transit)
                fajrLeast = minOf(fajrLeast, depression(rise - (3 + f.min()) * 60.0))
                eatingMost = maxOf(eatingMost, depression(rise - (3 + f.max()) * 60.0))
                ishaMost = maxOf(ishaMost, depression(sunset + (3 + i.max()) * 60.0))
            }
            fajr[slot] = floor(fajrLeast * 1000) / 1000
            isha[slot] = ceil(ishaMost * 1000) / 1000
            eating[slot] = ceil(eatingMost * 1000) / 1000
        }
        return Curves(fajr, isha, eating)
    }

    /** The sun's altitude at [t]: on [SunModel.EXACT] the sun at [t] from its own noon, on the others the sun at [transit] from it. */
    private fun altitude(t: Double, model: SunModel, transit: Double): Double {
        val phi = SolarMath.rad(LondonUnifiedCurve.LAT)
        if (model == SunModel.EXACT) {
            val sun = SolarMath.sun(SolarMath.julianDay(t))
            var noon = floor(t / 86_400.0) * 86_400.0 + (12.0 - LondonUnifiedCurve.LON / 15.0) * 3_600.0 - sun.equationOfTimeMinutes * 60.0
            while (t - noon > 43_200) noon += 86_400
            while (noon - t > 43_200) noon -= 86_400
            val h = SolarMath.rad((t - noon) / 240.0)
            val d = SolarMath.rad(sun.declinationDeg)
            return SolarMath.deg(asin(sin(phi) * sin(d) + cos(phi) * cos(d) * cos(h)))
        }
        val sun = SolarMath.sun(SolarMath.julianDay(transit))
        val h = SolarMath.rad((t - transit) / 240.0)
        val d = SolarMath.rad(sun.declinationDeg)
        return SolarMath.deg(asin(sin(phi) * sin(d) + cos(phi) * cos(d) * cos(h)))
    }

    private fun monthDay(date: LocalDate) = "%02d-%02d".format(date.month.ordinal + 1, date.day)

    private fun next(monthDay: String): String =
        monthDay(LocalDate(2027, monthDay.substring(0, 2).toInt(), monthDay.substring(3).toInt()).plus(1, DateTimeUnit.DAY))

    private fun leap(year: Int) = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
}
