package world.taqwa.app.prayer.engine.method

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.offsetAt
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import world.taqwa.app.domain.Prayer
import world.taqwa.app.prayer.engine.astro.AsrModel
import world.taqwa.app.prayer.engine.astro.SunClock
import world.taqwa.app.prayer.engine.astro.SunModel
import kotlin.math.floor
import kotlin.time.Instant

/** A point on the earth in degrees, north and east positive. */
data class GeoPoint(val lat: Double, val lon: Double)

/**
 * When Asr begins: the shadow of an object has grown by once its height (Standard: the Shafi'i,
 * Maliki and Hanbali schools) or twice (Hanafi) beyond its noon shadow.
 */
enum class AsrSchool {
    STANDARD, HANAFI;

    val shadowFactor: Double get() = if (this == HANAFI) 2.0 else 1.0

    /** The school whose time the day carries as `asrOther`. */
    val other: AsrSchool get() = if (this == HANAFI) STANDARD else HANAFI
}

/** How Isha is found. */
sealed interface IshaRule {
    /** When the sun is [degrees] below the horizon in the evening. */
    data class Angle(val degrees: Double) : IshaRule

    /** Minutes after the authority's Maghrib (before rounding); `ramadanMinutes` on Ramadan dates. */
    data class AfterMaghrib(val minutes: Int, val ramadanMinutes: Int = minutes) : IshaRule
}

/** Signed values per event; `authorityMinutes` in minutes, `margins` in seconds (see Conventions). */
data class EventOffsets(
    val fajr: Int = 0, val sunrise: Int = 0, val dhuhr: Int = 0, val asr: Int = 0,
    val maghrib: Int = 0, val isha: Int = 0,
) {
    operator fun get(prayer: Prayer): Int = when (prayer) {
        Prayer.FAJR -> fajr
        Prayer.SUNRISE -> sunrise
        Prayer.DHUHR -> dhuhr
        Prayer.ASR -> asr
        Prayer.MAGHRIB -> maghrib
        Prayer.ISHA -> isha
    }
}

/**
 * Which civil dates' astronomy a printed row holds.
 * - [SAME_DAY]: the row's own date.
 * - [NEIGHBOURS_MUIS]: MUIS prints one year's rows a day early and the next a day late, so starts
 *   take the later of the day before and the day after, and sunrise the earlier.
 * - [LAG_DATES_UQ]: on listed dates Umm al-Qura prints the previous day's astronomy, so starts take
 *   the later of the day and the day before, and sunrise the earlier; after the last date the list
 *   covers, every day (ruling R71).
 * - [LAG_EQUINOX_KEMENAG]: on 21 and 22 March Kemenag's tables hold a time where the day before put
 *   it (its step at the March equinox, on those dates in 2024, 2026 and 2027 and on 21 March alone in
 *   2028, never 20 March), so on those two dates starts take the later of the day and the day before,
 *   and the ends the earlier, as [LAG_DATES_UQ] does.
 */
enum class DayRule { SAME_DAY, NEIGHBOURS_MUIS, LAG_DATES_UQ, LAG_EQUINOX_KEMENAG }

/**
 * What a [TimetableMethod.fixedPoint] bounds (ruling R45): [BOTH] the starts (the later of it and the
 * user's point) and the ends (the earlier); [ENDS_ONLY] sunrise, sunset, the end of eating and imsak
 * alone, the starts staying at the user's point (beyond a point table's reach); [TABLE] every printed
 * time at the fixed point alone (ruling R118): where the authority itself defines a town's times as its
 * table point's plus a printed figure (the PA's al-Aqsa table and its town offsets), the user's own sun
 * is not the authority's construction, and on those times riding it only adds lateness; the sunset
 * Maghrib is held to moves with the town's figure for the ends (its sunrise minutes). The ends the
 * authority never prints (Asr's at the sunset, Maghrib's red twilight) stay bounded by the user's own
 * sky as well (spec §3.5, review r2 of R118).
 */
enum class FixedPointMode { BOTH, ENDS_ONLY, TABLE }

/** When the fast begins: the authority's printed column, never after the Fajr shown. */
sealed interface EndOfEating {
    /** The authority's Fajr dawn (its minutes, without our start margin), rounded down. */
    data object SameAsFajrDawn : EndOfEating

    /**
     * The sun [degrees] below the horizon in the morning, rounded down; with [bySlot], 366
     * depressions by month and day at [curveSlot] replacing [degrees] (ruling R39: an authority's
     * own end, never read from a late start curve).
     */
    data class DawnAngle(val degrees: Double, val bySlot: DoubleArray? = null) : EndOfEating {
        init {
            require(bySlot == null || bySlot.size == 366) { "an end-of-eating curve needs 366 values" }
        }

        /** The depression on [date]. */
        fun degreesOn(date: LocalDate): Double = bySlot?.get(curveSlot(date)) ?: degrees

        /** The deepest depression it reads on any day. */
        val deepest: Double get() = bySlot?.max() ?: degrees
    }

    /**
     * [minutes] before the authority's Fajr (Jamiatul Ulama: 5): its dawn as an end, rounded down
     * without our start margin, less the minutes, like imsak.
     */
    data class MinutesBeforeFajr(val minutes: Int) : EndOfEating

    /**
     * The sun [degrees] below the horizon in the morning, rounded down; on a night where the sun
     * does not get that low, the middle of the night (last sunset to sunrise), whatever the method's
     * own high-latitude rule. The UK's 18° families print their summer Fajr, which is also when
     * their fast begins, at the middle of the night on the nights without 18° (research-uk, ruling
     * R75), while their Fajr start keeps its own rule. With [bySlot], 366 depressions by month and
     * day at [curveSlot] replacing [degrees], as [DawnAngle]'s (the Moonsighting Committee's own Fajr
     * read as an end, whose slots on the edge of the midnight sun the sun does not reach: there the
     * middle of the night, T3 round of 11 Oct 2026).
     */
    data class DawnOrMiddle(val degrees: Double, val bySlot: DoubleArray? = null) : EndOfEating {
        init {
            require(bySlot == null || bySlot.size == 366) { "an end-of-eating curve needs 366 values" }
        }

        /** The depression on [date]. */
        fun degreesOn(date: LocalDate): Double = bySlot?.get(curveSlot(date)) ?: degrees

        /** The deepest depression it reads on any day. */
        val deepest: Double get() = bySlot?.max() ?: degrees
    }

    /**
     * The later of the sun [degrees] below the horizon in the morning and [nightFraction] of the night before sunrise,
     * worked out on the date itself at each point the end is read at, rounded down: the end of an authority whose code
     * prints that very rule as its Fajr (adhan-js's TwilightAngle, the ICCI's), the night being the day's own sunset to
     * the next sunrise, as the code counts it. A curve by month and day ([DawnAngle.bySlot]) has to hold for every year of
     * a leap cycle, and in July and August, where the dawn moves by minutes a day, that ended the fast up to 4 min before
     * the ICCI's own Fajr of 2027.
     */
    data class DawnOrNightFraction(val degrees: Double, val nightFraction: Double) : EndOfEating {
        init {
            require(nightFraction > 0.0 && nightFraction < 1.0) { "a fraction of the night lies between 0 and 1" }
        }
    }
}

/**
 * What a printed imsak ([TimetableMethod.imsakMinutesBeforeFajr] minutes before it) is counted back from
 * (the JAKIM imsak round of 12 Nov 2026). Either way it is an end: never after the authority's printed imsak.
 */
sealed interface ImsakFrom {
    /**
     * The authority's dawn as an end, the dawn the end of eating hangs off: the earliest over the points an end is
     * read at, its Fajr minutes and [TimetableMethod.endOfEatingMarginSeconds], rounded down. Where the authority
     * prints its Fajr for the same point the end of eating is read at, this is its imsak to the minute.
     */
    data object Dawn : ImsakFrom

    /**
     * The authority's Fajr as it prints it: the dawn at the points the starts are read at, the latest (a unit's own
     * point and [TimetableMethod.startPoints]), with its Fajr minutes and [marginSeconds], rounded up as an authority
     * rounds its Fajr; then less the minutes. For an authority that prints its imsak as its own printed Fajr less the
     * minutes and its Fajr for a point later than the one its fast is read at (JAKIM: each zone's Subuh for its latest
     * point, its imsak that Subuh − 10), where [Dawn] would put the imsak minutes before the print.
     *
     * [marginSeconds] is the imsak's own, fitted as an end on the printed Fajr less the minutes (`Fitter`: never
     * after it), not the Fajr's start margin, which keeps the Fajr shown never early and so up to the class's
     * minutes after the print: an imsak hung off the Fajr shown would be as late. The end of eating keeps its own
     * dawn ([TimetableMethod.endOfEating]): this moves the precaution alone. A table's point riding beside the user's
     * still bounds it (DayComputer's point 7: never after the table's own imsak); at a unit's edge
     * ([world.taqwa.app.prayer.engine.registry.atEdge]), where the table's point is not known, it is [Dawn] again,
     * as the margin was fitted at the table's point alone; a polar day counts it back from the dawn as an end.
     */
    data class PrintedFajr(val marginSeconds: Int) : ImsakFrom
}

/**
 * What changes on the authority's Ramadan dates besides an [IshaRule.AfterMaghrib]'s own minutes.
 * [ishaFloorMinutesAfterMaghrib] is for an [IshaRule.Angle]: on the entry's Ramadan dates, Isha is
 * never earlier than the shown Maghrib plus these minutes — a floor added on top of the angle, not a
 * replacement, so the angle still wins where it falls later. Null (the default) for every method that
 * does not need one (Sudan: 90, ruling R74).
 */
data class RamadanRule(val maghribExtraSeconds: Int = 0, val ishaFloorMinutesAfterMaghrib: Int? = null)

/**
 * Another table's own day beside a method's (the owner's decision of 17 Oct 2026, question 1: past its bound the nearest
 * table printed for its own point still rides, out to about five of its reaches): [method] at [point] alone, read there
 * with its own curves, regional variants and margins, exactly as that table's own point shows it. The day shown is the
 * safe side of the method's own day at the user's point and each such day (DayComputer's alongside step): every start
 * the later, sunrise, sunset, the end of eating, imsak and every end the earlier. Unlike [TimetableMethod.envelopePoints],
 * which read the method's one set of curves at every point, each day keeps its own: the user's own day is exactly what
 * it was without the table, and the table's exactly its own, so nothing is later than the later of the two needs.
 *
 * [after], when set, is the last date the day does not ride: it is beside the method's own only on the dates after it
 * (ruling R231 as revised: Algeria's fitted seats after the last day of the calendar they were fitted on, each start
 * a whole minute later and each end a whole minute earlier until the next calendar is read). Null rides every date.
 */
data class Alongside(val point: GeoPoint, val method: TimetableMethod, val after: LocalDate? = null) {
    init {
        require(method.alongside.isEmpty()) { "${method.id}: a day alongside carries no day alongside of its own" }
    }

    /** Whether this day rides beside the method's own on [date] ([after]). */
    fun rides(date: LocalDate): Boolean = after == null || date > after
}

/**
 * Days an authority's own table prints minutes after the days around them, held as printed (ruling R228 as the review
 * round of 13 Nov 2026 left it: a later print is never left out of the proof, so a start is never before it). From
 * [from] to [to] each start shown is [starts] seconds later, on top of the method's margins. Only the starts move: the
 * sunrise, the end of eating and the imsak stay where the sun puts them, since an end is never moved later to meet a
 * print, so on these days they come before the print by about as much.
 */
data class PrintedLater(val from: LocalDate, val to: LocalDate, val starts: EventOffsets) {
    init {
        require(from <= to) { "a held run of days ends no earlier than it begins ($from..$to)" }
        require(starts.sunrise == 0) { "the sunrise is an end: it is never held later ($from..$to)" }
        require(listOf(starts.fajr, starts.dhuhr, starts.asr, starts.maghrib, starts.isha).all { it >= 0 }) {
            "a held day's starts are only ever later ($from..$to)"
        }
    }

    operator fun contains(date: LocalDate): Boolean = date >= from && date <= to
}

/**
 * An authority's own change of method on a date (ruling R330, the owner's ruling of 27 Nov 2026): from [from] on, the
 * day is computed with [margins], [endOfEatingMarginSeconds] and [twilightDipDeg] in place of the method's own, every
 * other field the method's; before [from] the method is itself, exactly.
 *
 * [from] is a civil date of the authority's own [zone], the calendar its tables date their days in, and a day is on or
 * after it when its solar day is ([dayOf], the review of 27 Nov 2026): the date, in [zone], of that day's transit at
 * the point. A day is computed for a civil date of whatever zone the place carries (the plan's Conventions), and a GPS
 * fix carries the phone's own (`LocationRepository`). Under a zone far from the place's solar time that date is not the
 * one the authority gives the same sky: on Pacific/Auckland's summer time the day a phone in Tunisia labels 1 January
 * 2027 is Tunisia's last solar day of 2026, and on Etc/GMT+12 the label 31 December 2026 carries Tunisia's 1 January. A
 * change keyed on the label would compute such a day with the other year's method, and since INM's change moves times
 * both ways (Fajr and the end of eating later, Isha earlier), one day's slip either way can come before INM's print.
 * Keyed on the solar day, the change comes with the day INM's own tables date [from], whatever the label. At a place
 * the authority's tables serve, whose transit comes near noon in [zone], the solar day's date is the label's under
 * [zone] itself and under any zone within about twelve hours of the place's solar time, so there the change begins at
 * the place's own midnight, as before.
 *
 * INM's 2027 tables print Fajr later and Isha earlier than its 2026 ones, more where the delegation stands higher: the
 * 2026 fit stays the method's own, and the 2027 fit, with the elevated delegations' twilight dip dropped while their
 * horizon keeps its own, is its change on 1 January 2027 ([world.taqwa.app.prayer.engine.registry.authorities.Maghreb]).
 * A margin found for one side of the date is no margin for the other: each side is fitted on its own days (the gate's
 * fitter fits a method with a change side by side) and proved on its own tables.
 *
 * A change may also carry how the authority's new tables are computed (ruling R335, London Unified from 1 January 2027):
 * a [sunModel], an [asrModel], a day-of-year Fajr and Isha curve ([fajrAngleByDayOfYear], [ishaAngleByDayOfYear]) and an
 * [endOfEating], each in place of the method's own from [from] on where it is set, the method's own where it is null.
 * Each is a field the method has and reads on the day alone, never on another date, so the day computed from the method
 * as it stands reads no other year's (a curve by [curveSlot], the sun and the shadow on the day itself). The day's own
 * solar date is found on the method's own [TimetableMethod.sunModel] ([TimetableMethod.onDay]), the same before and
 * after the change.
 */
data class Since(
    val from: LocalDate,
    val zone: TimeZone,
    val margins: EventOffsets,
    val endOfEatingMarginSeconds: Int,
    val twilightDipDeg: Double,
    val sunModel: SunModel? = null,
    val asrModel: AsrModel? = null,
    val fajrAngleByDayOfYear: DoubleArray? = null,
    val ishaAngleByDayOfYear: DoubleArray? = null,
    val endOfEating: EndOfEating? = null,
) {
    /**
     * The date, in [zone], of the solar day that the civil [date] in [civil] carries at [point]: the date there of that
     * day's transit at [point], found as the day itself finds it ([SunClock] on the method's [sunModel], with [civil]'s
     * offset at local noon of [date]). At a point whose transit comes near noon in [zone] (any the authority's tables
     * serve) it is [date] under every [civil] zone within about twelve hours of the point's solar time, a day before it
     * under a zone further ahead and a day after it under one further behind.
     */
    fun dayOf(point: GeoPoint, date: LocalDate, civil: TimeZone, sunModel: SunModel): LocalDate {
        val offset = civil.offsetAt(date.atTime(12, 0).toInstant(civil)).totalSeconds
        val transit = SunClock(point.lat, point.lon, date, offset, sunModel).transit()
        return Instant.fromEpochSeconds(floor(transit).toLong()).toLocalDateTime(zone).date
    }
}

/**
 * [this] as it stands on the solar day that the civil [date] in [zone] carries at [point] (ruling R330, the review of
 * 27 Nov 2026): [on] that day's own date in its change's zone ([Since.dayOf]). The day (`DayComputer.compute`'s step 0)
 * and the gate's fitter read a method that changes through this alone. A method with no change is itself.
 */
fun TimetableMethod.onDay(point: GeoPoint, date: LocalDate, zone: TimeZone): TimetableMethod {
    val change = since ?: return this
    return on(change.dayOf(point, date, zone, sunModel))
}

/**
 * Whether the solar day that the civil [date] in [zone] carries at [point] is on or after this method's change, as
 * [onDay] reads it.
 */
fun TimetableMethod.changedOn(point: GeoPoint, date: LocalDate, zone: TimeZone): Boolean {
    val change = since ?: return false
    return change.dayOf(point, date, zone, sunModel) >= change.from
}

/**
 * [this] as it stands on [date], a civil date of its change's own zone ([Since.zone], ruling R330): its own fields
 * before its change's date ([TimetableMethod.since]), the change's from it, and no change left in either, so the day
 * computed from it reads this method alone, on any other date it reads too ([TimetableMethod.since] says where a change
 * is refused for that, and what is not checked). A method with no change is itself. A day computed for a civil date of
 * another zone reads it through [onDay].
 */
fun TimetableMethod.on(date: LocalDate): TimetableMethod {
    val change = since ?: return this
    return if (date < change.from) {
        copy(since = null)
    } else {
        copy(
            margins = change.margins, endOfEatingMarginSeconds = change.endOfEatingMarginSeconds,
            twilightDipDeg = change.twilightDipDeg,
            sunModel = change.sunModel ?: sunModel,
            asrModel = change.asrModel ?: asrModel,
            fajrAngleByDayOfYear = change.fajrAngleByDayOfYear ?: fajrAngleByDayOfYear,
            ishaAngleByDayOfYear = change.ishaAngleByDayOfYear ?: ishaAngleByDayOfYear,
            endOfEating = change.endOfEating ?: endOfEating,
            since = null,
        )
    }
}

/**
 * The authority's own rule where the twilight fails (applied by `HighLatitude` and `DayComputer`).
 * - [Standard]: the MWL Fiqh Council's proportion from 45°, only when the sign is missing.
 * - [DumRtSummer]: on the mornings whose Fajr dawn (18°) the sun does not reach at any of the
 *   place's points, the end of suhoor and the Fajr shown are sunrise −
 *   [DumRtSummer.sahurBeforeSunriseMinutes] (rounded down for the one, up for the other); on the
 *   evening before each such morning Isha is Maghrib + [DumRtSummer.ishaAfterMaghribMinutes]; the
 *   real signs elsewhere. DUM RT's 2026 table applies it on exactly those nights at each of its
 *   towns, so its dates move with latitude and year (Kazan 6 May–8 Aug in 2026). A night too close
 *   to call (ruling R61) takes each event's safe side of the two: the sun's lowest within
 *   [DumRtSummer.knifeEdgeDeg] of 18° at a table's own point (the method's fixed point), or within
 *   [DumRtSummer.bandDeg] at the user's own point, where the locality DUM RT would print for may lie
 *   that much latitude away. At the user's own point, on every night, Fajr and Isha are the latest
 *   and the end of suhoor the earliest of the tables across that band (ruling R65).
 * - [NightFraction]: Fajr the fraction of last night before sunrise, Isha of tonight after sunset,
 *   only when the sign is missing.
 */
sealed interface HighLatRule {
    data object Standard : HighLatRule
    data class DumRtSummer(
        val sahurBeforeSunriseMinutes: Int = 121,
        val ishaAfterMaghribMinutes: Int = 90,
        val knifeEdgeDeg: Double = 0.01,
        val bandDeg: Double = 0.2,
    ) : HighLatRule
    data class NightFraction(val fajrFraction: Double, val ishaFraction: Double) : HighLatRule

    /**
     * The Other methods' rules, only when the sign is missing: half the night ([MIDDLE]), a seventh
     * ([SEVENTH]) or the angle's sixtieth ([ANGLE]).
     */
    data class Legacy(val kind: String) : HighLatRule {
        init {
            require(kind in KINDS) { "unknown legacy high-latitude rule '$kind'" }
        }

        companion object {
            const val MIDDLE = "middle"
            const val SEVENTH = "seventh"
            const val ANGLE = "angle"
            private val KINDS = setOf(MIDDLE, SEVENTH, ANGLE)
        }
    }
}

/**
 * One authority's published method, as data. Angles are in degrees below the horizon (positive);
 * [horizonDeg] is the sun's altitude at sunrise and sunset (negative). Every time is computed at
 * the point given and, when set, at [fixedPoint] beside it (MUIS): starts take the later of the
 * two, sunrise, sunset and the end of eating the earlier (spec §3.5); with [fixedPointMode]
 * [FixedPointMode.ENDS_ONLY] the fixed point bounds the ends alone. Starts are also computed at
 * each of [startPoints] and the latest is taken; sunrise, sunset, the end of eating and imsak at each
 * of [endPoints] and the earliest is taken. [envelopePoints] are both: other tables' own points, each
 * printed for its point, whose reach holds the user beside the fixed point's (the city-point round of
 * 11 Oct 2026, the owner's rule "rather late, never early"): every start the latest and every end the
 * earliest over them too, and each end never after this method at that point alone (DayComputer's
 * point 7). [endsBoundAtUserPoint]: where the fixed point rides
 * for the starts too, the ends shown are also never after those this method shows at the user's
 * point alone (DayComputer's point 7); set only on a table printed for its own point riding beside a
 * method that is computed at the user's own point (`tablesAtTheirPoints`, the city-point audit of
 * 10–11 Oct 2026), never on an authority's own unit, whose ends follow its table (ruling R89); and, with
 * no fixed point, where a table's point rides beside the user's as a start and an end point (London Unified
 * chosen beyond R45's three reaches, round 2's fix of 11 Oct 2026), the ends never after those the method
 * shows at the user's point with no other point beside it. [alongside]: other tables' own days, each computed apart at
 * its own point ([Alongside]), whose safe side with this method's own day is the day shown (the nearest table's ride
 * past its bound, the owner's decision of 17 Oct 2026).
 *
 * - [twilightDipDeg] deepens the Fajr and Isha angles (INM, JAKIM highland zones).
 * - [fajrDeclinationBias] (degrees, by day of year) is added to the sun's declination for Fajr, and
 *   [asrBiasFactor] times it for Asr (Umm al-Qura).
 * - [authorityMinutes] are the authority's own offsets (Diyanet's temkin); [margins] are ours, in
 *   seconds, fitted to reproduce its minutes and rounding.
 * - [fixedDhuhrLocalMinutes]: Dhuhr is never before this local time (minutes after midnight).
 * - [fixedAsrLocalMinutes]: Asr, in either school, is never before this local time (minutes after midnight), as
 *   [fixedDhuhrLocalMinutes] is for Dhuhr: COSIM prints Côte d'Ivoire's Asr at a conventional 16:00 (the safe defaults
 *   lane, 12 Nov 2026). It holds a start only: Dhuhr still ends at the Standard Asr the sky gives (the trust audit's
 *   F2, 13 Nov 2026).
 * - [ishaFloorMinutesAfterMaghrib]: on every date, an [IshaRule.Angle]'s Isha is never earlier than the shown Maghrib
 *   plus these minutes, a floor on top of the angle as [RamadanRule.ishaFloorMinutesAfterMaghrib] is on the Ramadan
 *   dates (the later of the two where both are set): Tajikistan's Council of Ulama prints Khufton at Shom + 90 on
 *   every day held (the safe defaults lane, 12 Nov 2026).
 * - [fajrAfterDawnMinutes]: the Fajr shown begins this long after the dawn (Kosovo: imsak + 20).
 * - [imsakMinutesBeforeFajr]: the printed imsak, an end: what [imsakFrom] counts it back from less
 *   these minutes; by default ([ImsakFrom.Dawn]) the authority's dawn (its Fajr minutes and
 *   [endOfEatingMarginSeconds], rounded down), with [ImsakFrom.PrintedFajr] its Fajr as it prints it.
 * - [fajrAngleByDayOfYear] / [ishaAngleByDayOfYear]: 366 angles, one per month and day at
 *   [curveSlot] (29 February is slot 59 in every year), replacing [fajrAngle] / an
 *   [IshaRule.Angle]'s degrees (London Unified).
 * - [monthlyOffsets]: 12 values in seconds per prayer (index month − 1), added before rounding like
 *   [authorityMinutes] (Tunisia's monthly Asr).
 * - [clockRule]: the authority's own clock rule, applied last with these margins (IRN Tromsø's
 *   Makkah time, ruling R82); see [ClockTimes] for what the day shows.
 * - [dayAroundDhuhrMinutes]: the authority's day is never shorter than twice these minutes around
 *   its Dhuhr (the transit plus its Dhuhr minutes): its sunrise no later than Dhuhr − minutes, its
 *   Maghrib no earlier than Dhuhr + minutes, each with the event's own margin (Diyanet's winter
 *   takdir at Trondheim: a 5-hour day, 150; monitor round, brief D). An [IshaRule.AfterMaghrib]
 *   still counts from the sun's own sunset.
 * - [declaresIshaBeforeMaghrib]: the authority's own Isha can fall at or before the Maghrib shown
 *   (Diyanet's from Umeå north in June, counted from a Maghrib its nineteen-hour day puts before the
 *   sunset); such a day shows Isha the minute after Maghrib and declares it not followed
 *   (DayComputer's point 9). Off, an Isha at or before Maghrib stays out of order for
 *   [world.taqwa.app.prayer.engine.day.Invariants.repair] and the gate to flag (review D round 1).
 * - [fixedTableYear]: the authority prints one fixed table, the same month-day times every year,
 *   on a fixed clock (the Islamic Foundation of Ireland's, in GMT): every date is computed as the
 *   same month and day of this year, the table's own, and moved onto the date at the same instant
 *   of the UTC day, so that each year shows the table's times and not the year's own sun (a 29
 *   February the year lacks is both its 28 February and its 1 March, as ruling R29 reads a phase
 *   year: starts the later, ends the earlier). The date's own sun still bounds what the table's
 *   year cannot know: the sunrise shown never after the sun's own, Maghrib never before the minute
 *   after the sun's own sunset, the sunset, Asr's end and the red twilight the date's own
 *   (DayComputer). Only for a method whose rules read no other date: no Ramadan rule (nor an Isha
 *   counted otherwise in Ramadan), day rule, clock rule or phase year, and no table carried to a
 *   town by a printed figure ([FixedPointMode.TABLE]), whose sunset is the table's.
 * - [fixedTableOwnDawn]: under [fixedTableYear], the dawn is also the date's own: Fajr never before,
 *   and the end of eating and imsak never after, what the method gives on the date's own sun (IZ
 *   BiH's edge, where no table is held and Taqwa keeps the real dawn, spec §10.8).
 * - [printedLater]: days the authority's own table prints after the days around them, each start held to the print,
 *   never before it ([PrintedLater]; JAKIM's SBH09 on 28 to 31 March 2026). Only for a method whose starts are all
 *   the margins' own: no clock rule, no day held around its Dhuhr, no DUM RT summer rule and no fixed table year.
 * - [since]: the authority's own change of method on a date ([Since], ruling R330: INM from 1 January 2027): from that
 *   date of the authority's own zone the change's margins, end-of-eating margin and twilight dip, and the sun model, Asr
 *   model, curves and end of eating it carries (ruling R335: London Unified from 1 January 2027), before it the
 *   method's own, each day by the date of its own solar day there ([onDay]). A day takes the method as it stands on its
 *   own date and reads every other date it needs with that same method (`DayComputer`'s `Place`), so a change is
 *   refused where the method's own rules read another date: a day rule, a fixed table year or a phase year (another
 *   date's sky), a clock rule (ruling R292's short night reads the next day) and DUM RT's summer rule (the evening
 *   before a white morning reads that morning's dawn, with the twilight dip, and ruling R61's close call with it;
 *   ruling R65's band). A change is not checked against the daily rate limit (`DayComputer`'s point 5), which looks
 *   back up to 80 days and holds a limited Isha before the next day's end of eating (ruling R62), each read with the
 *   day's own method: whether the limit can run at all is the point's, not the method's (`DayComputer`'s
 *   `neverMissing`), so why it never runs for a method with a change is said beside that method (INM's at `Maghreb`'s
 *   `inm2027`). The next day every method reads besides, Isha's end at its end of eating (`DayPipeline`'s step 5) and
 *   the night's last third at its Fajr (`NotificationPlanner`), is that day computed as its own, on its own side of the
 *   change's date.
 *
 * The arrays compare by reference in [equals]; methods are registry singletons.
 */
data class TimetableMethod(
    val id: String,
    val fajrAngle: Double,
    val isha: IshaRule,
    val sunModel: SunModel = SunModel.EXACT,
    val phaseYear: Int? = null,
    val horizonDeg: Double = -0.8333,
    val twilightDipDeg: Double = 0.0,
    val asrModel: AsrModel = AsrModel.EXACT_MOMENT,
    val fajrDeclinationBias: Harmonics? = null,
    val asrBiasFactor: Double = 0.0,
    val authorityMinutes: EventOffsets = EventOffsets(),
    val margins: EventOffsets = EventOffsets(),
    val dayRule: DayRule = DayRule.SAME_DAY,
    val ramadan: RamadanRule? = null,
    val fixedDhuhrLocalMinutes: Int? = null,
    val fixedAsrLocalMinutes: Int? = null,
    val ishaFloorMinutesAfterMaghrib: Int? = null,
    val endOfEating: EndOfEating = EndOfEating.SameAsFajrDawn,
    val endOfEatingMarginSeconds: Int = 0,
    val imsakMinutesBeforeFajr: Int? = null,
    val imsakFrom: ImsakFrom = ImsakFrom.Dawn,
    val fajrAfterDawnMinutes: Int = 0,
    val highLatitude: HighLatRule = HighLatRule.Standard,
    val startPoints: List<GeoPoint> = emptyList(),
    val endPoints: List<GeoPoint> = emptyList(),
    val envelopePoints: List<GeoPoint> = emptyList(),
    val fixedPoint: GeoPoint? = null,
    val fixedPointMode: FixedPointMode = FixedPointMode.BOTH,
    val endsBoundAtUserPoint: Boolean = false,
    val fajrAngleByDayOfYear: DoubleArray? = null,
    val ishaAngleByDayOfYear: DoubleArray? = null,
    val monthlyOffsets: Map<Prayer, IntArray>? = null,
    val clockRule: ClockRule? = null,
    val dayAroundDhuhrMinutes: Int? = null,
    val declaresIshaBeforeMaghrib: Boolean = false,
    val fixedTableYear: Int? = null,
    val fixedTableOwnDawn: Boolean = false,
    val alongside: List<Alongside> = emptyList(),
    val printedLater: List<PrintedLater> = emptyList(),
    val since: Since? = null,
) {
    init {
        require(
            since == null || (
                dayRule == DayRule.SAME_DAY && fixedTableYear == null && phaseYear == null && clockRule == null &&
                    highLatitude !is HighLatRule.DumRtSummer
                ),
        ) {
            "$id: a change of method on a date (since) is for a method whose own rules read no other date " +
                "(no day rule, fixed table year, phase year, clock rule or DUM RT summer rule)"
        }
        require(
            printedLater.isEmpty() || (clockRule == null && dayAroundDhuhrMinutes == null && fixedTableYear == null &&
                highLatitude !is HighLatRule.DumRtSummer),
        ) { "$id: printedLater holds the starts the margins alone set" }
        require(dayAroundDhuhrMinutes == null || dayAroundDhuhrMinutes in 1 until 12 * 60) {
            "$id: dayAroundDhuhrMinutes is half a day's minimum length, under 12 hours"
        }
        require(fajrAngleByDayOfYear == null || fajrAngleByDayOfYear.size == DAYS_IN_CURVE) {
            "$id: fajrAngleByDayOfYear needs $DAYS_IN_CURVE values"
        }
        require(since?.fajrAngleByDayOfYear == null || since.fajrAngleByDayOfYear.size == DAYS_IN_CURVE) {
            "$id: the change's fajrAngleByDayOfYear needs $DAYS_IN_CURVE values"
        }
        require(since?.ishaAngleByDayOfYear == null || (since.ishaAngleByDayOfYear.size == DAYS_IN_CURVE && isha is IshaRule.Angle)) {
            "$id: the change's ishaAngleByDayOfYear needs $DAYS_IN_CURVE values and replaces an IshaRule.Angle"
        }
        require(ishaAngleByDayOfYear == null || ishaAngleByDayOfYear.size == DAYS_IN_CURVE) {
            "$id: ishaAngleByDayOfYear needs $DAYS_IN_CURVE values"
        }
        require(ishaAngleByDayOfYear == null || isha is IshaRule.Angle) {
            "$id: ishaAngleByDayOfYear replaces an IshaRule.Angle"
        }
        require(monthlyOffsets == null || monthlyOffsets.values.all { it.size == 12 }) {
            "$id: monthlyOffsets need 12 values per prayer"
        }
        require(ishaFloorMinutesAfterMaghrib == null || (isha is IshaRule.Angle && ishaFloorMinutesAfterMaghrib > 0)) {
            "$id: ishaFloorMinutesAfterMaghrib is a floor on an angle Isha, in minutes after Maghrib"
        }
        require(fixedAsrLocalMinutes == null || fixedAsrLocalMinutes in 0 until 24 * 60) {
            "$id: fixedAsrLocalMinutes is a local time of day"
        }
        require(fixedDhuhrLocalMinutes == null || fixedDhuhrLocalMinutes in 0 until 24 * 60) {
            "$id: fixedDhuhrLocalMinutes is a local time of day"
        }
        require(
            fixedTableYear == null || (
                ramadan == null && dayRule == DayRule.SAME_DAY && clockRule == null && phaseYear == null &&
                    (isha !is IshaRule.AfterMaghrib || isha.ramadanMinutes == isha.minutes)
                ),
        ) {
            "$id: a fixed table's year reads no other date's rules (Ramadan, day, clock, phase year)"
        }
        require(imsakFrom == ImsakFrom.Dawn || imsakMinutesBeforeFajr != null) {
            "$id: imsakFrom says what an imsak is counted back from; the method shows none (imsakMinutesBeforeFajr)"
        }
        require(fixedTableYear == null || fixedPointMode != FixedPointMode.TABLE) {
            "$id: a fixed table's day is held to the date's own sunset, not a table point's carried by a printed figure"
        }
        require(!fixedTableOwnDawn || fixedTableYear != null) {
            "$id: fixedTableOwnDawn bounds a fixed table's dawn (fixedTableYear)"
        }
    }

    private companion object {
        const val DAYS_IN_CURVE = 366
    }
}

/** The leap year whose calendar numbers a day-of-year curve's 366 slots (ruling R28). */
const val CURVE_REFERENCE_YEAR = 2028

/**
 * [date]'s slot in a day-of-year curve (ruling R28): its month and day on the 366-day leap
 * reference year, so 29 February is slot 59 and 1 March slot 60 in every year and a curve's value
 * for a date does not move with the leap cycle.
 */
fun curveSlot(date: LocalDate): Int = LocalDate(CURVE_REFERENCE_YEAR, date.month, date.day).dayOfYear - 1
