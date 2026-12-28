package world.taqwa.app.prayer.engine.registry.authorities

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import world.taqwa.app.prayer.engine.astro.AsrModel
import world.taqwa.app.prayer.engine.astro.SunModel
import world.taqwa.app.prayer.engine.method.AsrSchool
import world.taqwa.app.prayer.engine.method.EndOfEating
import world.taqwa.app.prayer.engine.method.EventOffsets
import world.taqwa.app.prayer.engine.method.GeoPoint
import world.taqwa.app.prayer.engine.method.IshaRule
import world.taqwa.app.prayer.engine.method.Since
import world.taqwa.app.prayer.engine.method.TimetableMethod
import world.taqwa.app.prayer.engine.registry.AuthorityUnit
import world.taqwa.app.prayer.engine.registry.EntryClass
import world.taqwa.app.prayer.engine.registry.LateLimit
import world.taqwa.app.prayer.engine.registry.RegistryEntry
import world.taqwa.app.prayer.engine.registry.SAFE_START
import world.taqwa.app.prayer.engine.registry.SAFE_SUNRISE
import world.taqwa.app.prayer.engine.registry.Scope
import world.taqwa.app.prayer.engine.registry.TimedEvent
import world.taqwa.app.prayer.engine.registry.UnitSet
import world.taqwa.app.prayer.engine.registry.atEdge
import world.taqwa.app.prayer.engine.registry.cautious
import world.taqwa.app.prayer.engine.registry.convention
import world.taqwa.app.prayer.engine.registry.data.JamiatTowns
import world.taqwa.app.prayer.engine.registry.pointTable
import world.taqwa.app.prayer.engine.registry.margins
import world.taqwa.app.prayer.engine.registry.single
import world.taqwa.app.prayer.engine.registry.widened

/** South Africa (research South Africa sections; profiles-tested.md data-wide-band). */
object SouthAfrica {

    /** Jamiat's own Cape Town point (33°56′ S, 18°28′ E, as its table prints it). */
    private val jamiatCapeTown = GeoPoint(-(33 + 56 / 60.0), 18 + 28 / 60.0)

    /**
     * Jamiatul Ulama's perpetual salaah times (Jamiat SA, Darul Ihsan and Jamiat KZN publish the same
     * system; HIGH): the sun's declination and equation of time once per date at 0h UT in a year of
     * 2026's solar phase, Fajr 18°, Isha 18° (Hanafi) or 15° (Shafi'i), Zuhr = noon + 5 and Maghrib =
     * sunset + 3 (documented), no elevation, nearest rounding, Suhoor ends = Fajr − 5 (a printed
     * column), counted back from the dawn. The Hanafi Isha is taken: the later, and Hanafi leads in
     * Gauteng and KwaZulu-Natal (spec §3.7). Margins fitted by Task 7g on Johannesburg, Cape Town and
     * Durban over 2025–28 (their printed Suhoor column included) and held out on the other five towns,
     * 2029, Darul Ihsan's Pretoria and Jamiat KZN's relay: 0 early over 14,973 place-days, every time
     * within 1 min but Maghrib and Isha on 3 days (2). Units are Jamiat's 379 South African towns at its
     * own points; the eight analysed and Pretoria (Darul Ihsan's) are measured. Class B there.
     */
    val method = TimetableMethod(
        id = "za.jamiat",
        fajrAngle = 18.0,
        isha = IshaRule.Angle(18.0),
        sunModel = SunModel.DAILY_0H_UT,
        phaseYear = 2026,
        asrModel = AsrModel.DAILY_0H_UT,
        authorityMinutes = EventOffsets(dhuhr = 5, maghrib = 3),
        margins = margins(start = -19, sunrise = 20, fajr = -18, isha = -17),
        endOfEating = EndOfEating.MinutesBeforeFajr(5),
        endOfEatingMarginSeconds = 20,
    )

    private val measuredTowns = setOf(
        "Johannesburg", "Pietersburg/Polokwane", "Durban", "Cape Town", "Springbok Ncape", "Port Elizabeth",
        "Bloemfontein", "Upington", "Pretoria",
    )

    val units = UnitSet(
        "za.jamiat",
        JamiatTowns.towns.map { t ->
            AuthorityUnit(
                id = t.name.lowercase().replace(' ', '-'), name = t.name, point = t.point, radiusKm = 30.0,
                measured = t.name in measuredTowns,
            )
        }.distinctBy { it.id },
    ) { method.atEdge("za.jamiat.edge", method.margins.widened(60 + 22, sunrise = -60 - 23)) }

    val entry: RegistryEntry = single(
        id = "za.jamiat", nameKey = "authority_jamiat", entryClass = EntryClass.B, method = method,
        school = AsrSchool.HANAFI, scope = Scope.GLOBAL, countries = setOf("ZA"),
    )

    /**
     * za.mjc's change on 1 January 2027 (ruling R331, its margin the owner's of 2 Dec 2026): its Asr margin +20 s, every
     * other margin its own. Declared before the method, as an object's values are set in the order they are written.
     */
    private val mjcJanuary2027 = Since(
        LocalDate(2027, 1, 1),
        TimeZone.of("Africa/Johannesburg"),
        margins(start = -10, sunrise = 10, asr = 20),
        endOfEatingMarginSeconds = 0,
        twilightDipDeg = 0.0,
    )

    /**
     * The Muslim Judicial Council's website times: no method stated, behaving like MWL 18°/17° with no
     * Dhuhr + 1 (Radio 786 documents MWL with an 18° Fajr, Shafi'i Asr, Fajr the end of sehri), rounded
     * to the nearest minute, its Asr about a minute before the exact one. One month (September 2026) is
     * held, so the margins are nearest rounding's bounds rather than that month's tighter fit (Task 7g).
     * Its Asr margin is 0 s, the model's own Asr with no early margin, not −60 (ruling R161): the MJC's Asr moves
     * later against the exact one by about 1.0 s a day through October and November 2026 (the worst need of each
     * seven days −98..−81 s in September, −103..−87 in October, −73..−53 in November, about ±35 s of rounding
     * scatter), and projected forward the worst need is about −24 s by 15 December and −8 s by 31 December, so
     * 0 s with the Conventions' 5 s covers the trend through 31 December 2026; −48 would very likely leave
     * December's Asr a minute early. The cost: za.mjc's Asr up to 2 min after the MJC's (limit 3). The MJC's
     * December capture (~1 Dec) refits it on September–December and projects January; if January needs more
     * than 0, a patch ships before 1 January 2027.
     *
     * Ruling R331 (that refit, 2 Dec 2026; the margin is the owner's): from 1 January 2027 its Asr margin is +20 s
     * ([mjcJanuary2027]), 0 s before it, the registry's second change of method on a date after INM's (R330, given up
     * by R349). Only the Asr margin changes. The MJC's page computes its month when it is read, and only Asr moves
     * from one read to another, by a minute on some days and never by two: the held captures are a night read of
     * September, a midday read of October, a night read of November, and of December the Lead's night read at the
     * month's turn and the cloud's evening read of 1 December. Either December holds at 0 s. The basis: the worse of
     * the two December reads each day, carried on the October to December line of daily needs with R161's ±35 s of
     * scatter, asks +15 s by 31 January 2027 with the Fitter's 1 s and the Conventions' 5 s; the owner took +20, which
     * also clears a January read that runs about 22 s later, as October's night read ran against its midday read,
     * where +15 leaves 24 January a minute early. January at +20 is a projection; the MJC's January capture of 1
     * January 2027 is the check: if any of its days is before the MJC's Asr at +20, a patch ships at once. February
     * asks more on the same line (+22 by 8 February); the January capture refits it, and a second step ships before 1
     * February. The cost at +20: on a flat January za.cape is 2 min after its latest member on one day, against its
     * limit of 1, which only leaves that row out of a proof; never early. A flat margin would put za.cape over its
     * limit in 2026 (15 days of September to December at +20, 4 at +15, on the cloud's December), so the change is
     * dated and 2026 keeps 0 s exactly. The daily rate limit, which a change is not checked against, never runs for
     * it: its 18° and 17° are met with a degree to spare at any point within about 47° of the equator, South Africa's
     * Prince Edward Islands included, and Asr, the one margin that changes, is read neither by the limit nor by the
     * next day's reads (Isha's end, the night's last third).
     */
    val mjc: RegistryEntry = single(
        id = "za.mjc", nameKey = "authority_mjc", entryClass = EntryClass.D_AUTHORITY,
        method = TimetableMethod(
            id = "za.mjc", fajrAngle = 18.0, isha = IshaRule.Angle(17.0),
            margins = margins(start = -10, sunrise = 10, asr = 0),
            since = mjcJanuary2027,
        ),
        school = AsrSchool.STANDARD, scope = Scope.GLOBAL, countries = setOf("ZA"),
    )

    /**
     * The community calendar (VOC, the Wembley calendar and masjids.co.za carry the same numbers but for
     * a minute here and there; fitted): Fajr ≈ 16.5°, Isha ≈ 15.3–15.4°, Dhuhr = noon + 3 (documented
     * column), Maghrib = sunset + 2 to 3, fixed town offsets; its Fajr up to 45 s before the dawn, hence
     * the end of eating 50 s before it. Margins fitted by Task 7g on Wembley's 2026 rows and widened by
     * its 2027 rows' excess; three Asr faults in Wembley's table (3–4 min after its neighbours and the
     * relay) are left out, not fitted.
     */
    val voc: RegistryEntry = single(
        id = "za.voc", nameKey = "authority_cape_calendar", entryClass = EntryClass.D_AUTHORITY,
        method = TimetableMethod(
            id = "za.voc", fajrAngle = 16.5, isha = IshaRule.Angle(15.4), asrModel = AsrModel.EXACT_MOMENT,
            authorityMinutes = EventOffsets(dhuhr = 3, maghrib = 3),
            margins = margins(start = -16, sunrise = -35, fajr = -23, asr = -7, maghrib = 5, isha = 37),
            endOfEatingMarginSeconds = -50,
        ),
        school = AsrSchool.STANDARD, scope = Scope.GLOBAL, countries = setOf("ZA"),
    )

    /** The MJC's website times and the community calendar are Cape Town's tables (ruling R30). */
    val capeTownTables: List<UnitSet> = GeoPoint(-33.92584, 18.42322).let { capeTown ->
        listOf(pointTable(mjc, "Cape Town", capeTown), pointTable(voc, "Cape Town", capeTown))
    }

    /**
     * Cape Town: no majority, three tables (research): the MJC's, the community calendar, and
     * Jamiat's Cape Town table with its Shafi'i Isha (15°). Standard Asr (the MJC, spec §3.7).
     * Jamiat's member is its Cape Town table, so that table's point rides as its fixed point
     * (ruling R30): across the metro its starts are never before the table's, its ends never after.
     * The MJC's member is the MJC's own entry: Task 7g had moved its Maghrib to the others' earliest
     * (a margin of 110 s) only so that the members stayed within the 26 September cap's 2-minute
     * agreement; with Maghrib the latest member's at any spread (ruling R155) it is the latest of the
     * three, never before any, as it was.
     */
    val cape = cautious(
        id = "za.cape",
        members = listOf(
            mjc.asMember(1),
            voc.asMember(2),
            convention(
                "za.jamiat.shafii", "authority_jamiat",
                method.copy(id = "za.jamiat.shafii", isha = IshaRule.Angle(15.0), fixedPoint = jamiatCapeTown),
                3,
                measuredAt = listOf(GeoPoint(-33.92584, 18.42322)),
            ),
        ),
        school = AsrSchool.STANDARD, schoolKnown = true, scope = Scope.CITY, countries = setOf("ZA"), measured = true,
        named = { it != "za.jamiat.shafii" },
        lateLimits = listOf(
            LateLimit(
                2,
                "The three tables print Maghrib from sunset to sunset + 3; Maghrib is the latest member's like every " +
                    "start (ruling R155), never before any, each member with its own margins: up to 2 min after the " +
                    "latest table's.",
                setOf(TimedEvent.MAGHRIB),
            ),
            LateLimit(
                2,
                "Sunrise is the earliest of the three members', each a little before its own table's: up to 2 min " +
                    "before the MJC's printed sunrise.",
                setOf(TimedEvent.SUNRISE),
            ),
        ),
    )

    val entries = listOf(entry, mjc, voc, cape)
}
