package world.taqwa.timetables

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import java.io.File
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlin.system.exitProcess
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * `--cities site/cities.tsv --app shared/src/commonMain/composeResources --out _data/timetables.json
 * [--official tools/timetables/official] [--not-out site/not-out.tsv]
 * [--first-days site/ramadan-first-day.tsv] [--now 2026-09-25T00:07:00Z]`. Exits non-zero, listing
 * every problem, when the curated list does not hold up against the app's own city data.
 * `--official` is the folder holding the stamps, the gate rows and the surveys the proven rule
 * and the checks page read (spec §2, §5); relative to the working directory, the repository root
 * under `generate`. `--not-out` is the list kept by hand of what an authority's website did not have
 * yet ([NotOut]), and `--first-days` that of the days Ramadan began ([FirstDay]).
 */
fun main(args: Array<String>) {
    val options = parse(args)
    val cities = File(options["--cities"] ?: usage("--cities is required"))
    val app = File(options["--app"] ?: usage("--app is required"))
    val out = File(options["--out"] ?: usage("--out is required"))
    val official = File(options["--official"] ?: "tools/timetables/official")
    val notOutFile = File(options["--not-out"] ?: "site/not-out.tsv")
    val firstDaysFile = File(options["--first-days"] ?: "site/ramadan-first-day.tsv")
    val now = options["--now"]?.let(Instant::parse) ?: Clock.System.now()

    val catalog = try {
        Catalog.load(cities, app.resolve("files"))
    } catch (error: CatalogError) {
        System.err.println(error.message)
        exitProcess(1)
    }
    val stamps = Stamp.load(official.resolve("stamps"))
    val notOut = try {
        NotOut.load(notOutFile)
    } catch (error: NotOutError) {
        System.err.println(error.message)
        exitProcess(1)
    }
    val firstDays = try {
        FirstDay.load(firstDaysFile)
    } catch (error: FirstDayError) {
        System.err.println(error.message)
        exitProcess(1)
    }
    val document = try {
        Document(AppStrings(app), stamps, official, notOut = notOut, firstDays = firstDays).build(catalog, now)
    } catch (error: IllegalStateException) {
        System.err.println(error.message)
        exitProcess(1)
    }
    out.absoluteFile.parentFile.mkdirs()
    out.writeText(Json.write(document))
    (notices(document) + ramadanNotices(document) + firstDayNotices(firstDays, document, now) + NotOut.stale(notOut, stamps, now.toLocalDateTime(TimeZone.UTC).date)).forEach(::println)
    println("${summary(document)} for $now to ${out.path}")
    println(ramadanSummary(document))
    refusal(document, System.getenv("GITHUB_EVENT_NAME"))?.let { refusal ->
        System.err.println(refusal)
        exitProcess(1)
    }
}

/**
 * The run's annotations (spec §2, ruling R116): `::notice::` per city the proven rule held, with
 * its reason, and per city shown with its current month alone, naming the timetable that leaves a
 * day of the next month unchecked and that day. The second is also the month's notice to run the
 * gate on the authority's new table: unless it is checked by the first of next month, the city is
 * held then. A city that waits for its month's check (ruling R341) is named with the timetables it
 * waits for, their last day checked and the first that is not. Two are warnings, since an address
 * goes with them: a page that stands with no day on record, first of all, and a city held for
 * another reason whose page has stood. And per member table excused on days a page shows (ruling R117): how many, and why.
 */
@Suppress("UNCHECKED_CAST")
internal fun notices(document: Map<String, Any?>): List<String> {
    fun day(value: Any?) = Proven.day(LocalDate.parse(value as String))
    val unrecorded = (document["unrecorded"] as List<String>).map {
        "::warning::$it: its page stands and site/cities.tsv has no day for it: put today's date in its last column, " +
            "or its address goes when its checked days end"
    }
    val held = (document["held"] as List<Map<String, Any?>>).map {
        if ("stood" in it) "::warning::${it["slug"]}: held — ${it["reason"]}; its address now answers not found"
        else "::notice::${it["slug"]}: held — ${it["reason"]}"
    }
    val waiting = (document["waiting"] as List<Map<String, Any?>>).map { city ->
        val gap = city["gap"] as Map<String, Any?>
        val timetables = gap["timetables"] as List<String>
        val members = when {
            timetables == listOf(city["method"]) -> ""
            timetables.size == 1 -> " (a member of ${city["method"]})"
            else -> " (members of ${city["method"]})"
        }
        val last = gap["last"]?.let { "last day checked ${day(it)}, " }.orEmpty()
        "::notice::${city["slug"]}: waiting — ${timetables.joinToString()}$members: ${last}this month's first day not checked ${day(gap["first"])}"
    }
    val alone = (document["cities"] as List<Map<String, Any?>>).mapNotNull { city ->
        val next = city["nextUnchecked"] as Map<String, Any?>? ?: return@mapNotNull null
        val shown = (city["months"] as List<Map<String, Any?>>).single()
        val month = Month.of(shown["month"] as Int).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        "::notice::${city["slug"]}: showing $month alone — the next month is not yet checked: ${next["timetable"]}, first unchecked day ${day(next["day"])}"
    }
    val excused = (document["cities"] as List<Map<String, Any?>>).flatMap { city ->
        (city["excused"] as List<Map<String, Any?>>?).orEmpty().map {
            "::notice::${city["slug"]}: ${it["days"]} days excused: ${it["timetable"]} ${it["why"]}"
        }
    }
    return unrecorded + held + waiting + alone + excused
}

/** Per city with a page and no Ramadan page, the first of the month's days that keeps it away (spec §13.1). */
@Suppress("UNCHECKED_CAST")
internal fun ramadanNotices(document: Map<String, Any?>): List<String> =
    ((document["ramadan"] as Map<String, Any?>)["without"] as List<Map<String, Any?>>)
        .map { "::notice::${it["slug"]}: no Ramadan ${it["year"]} page — ${it["reason"]}" }

/**
 * What there is to say of the list of first days (spec §13.3). A line whose country has no city with a page, published or
 * waiting, counts for nothing, a warning. Where the country has city pages and none for that Ramadan the line is in use all
 * the same: the Hijri dates on those pages count from it ([HijriDates]), so a notice says that it stays. Neither is said once
 * its Ramadan is over, since the evening it is written on is the one it is for. A line dated later than the day is anywhere on
 * earth is a slip of the pen that the page would repeat, a warning; it counts all the same: the build must not stop on that
 * evening.
 */
@Suppress("UNCHECKED_CAST")
internal fun firstDayNotices(firstDays: List<FirstDay>, document: Map<String, Any?>, now: Instant): List<String> {
    val used = ((document["ramadan"] as Map<String, Any?>)["cities"] as List<Map<String, Any?>>).mapNotNull { city ->
        (city["announced"] as Map<String, Any?>?)?.let { Triple(city["country"], city["year"], it["first"]) }
    }.toSet()
    val withPages = listOf("cities", "waiting").flatMap { document[it] as List<Map<String, Any?>> }.map { it["country"] }.toSet()
    val latest = now.toLocalDateTime(UtcOffset(hours = 14).asTimeZone()).date
    val list = "site/ramadan-first-day.tsv"
    return firstDays.flatMap { line ->
        val over = line.first.plus(RamadanPages.DAYS + RamadanPages.AFTER_EID, DateTimeUnit.DAY) <= latest
        listOfNotNull(
            when {
                over || Triple(line.country, line.year, line.first.toString()) in used -> null
                line.country in withPages -> "::notice::$list: no Ramadan ${line.year} page counts from ${line.country}'s line (${line.first}), " +
                    "but the Hijri dates on its cities' own pages do: leave it in the list"
                else -> "::warning::$list: ${line.country}'s line (${line.first}) counts for nothing: no city of ${line.country} has a page"
            },
            "::warning::$list: ${line.country}'s line is noted on ${line.noted}, a day that has not come anywhere yet".takeIf { line.noted > latest },
        )
    }
}

/** "Ramadan 1448: P pages for N cities", a clause a year, and the pages that say they wait for theirs. */
@Suppress("UNCHECKED_CAST")
internal fun ramadanSummary(document: Map<String, Any?>): String {
    val ramadan = document["ramadan"] as Map<String, Any?>
    fun count(key: String, what: String) = (ramadan[key] as List<Map<String, Any?>>).groupBy { it["year"] }
        .map { (year, cities) -> "Ramadan $year: ${cities.sumOf { (it["languages"] as List<*>).size }} pages for ${cities.size} cities$what" }
    return (count("cities", "") + count("after", ", not checked yet")).joinToString("; ").ifEmpty { "No Ramadan page" }
}

/** "Wrote N cities (M held) and P pages", and the pages of the cities waiting for their check, where any waits. */
@Suppress("UNCHECKED_CAST")
internal fun summary(document: Map<String, Any?>): String {
    val cities = document["cities"] as List<Map<String, Any?>>
    val held = document["held"] as List<*>
    val pages = cities.sumOf { (it["languages"] as List<*>).size }
    val waiting = document["waiting"] as List<Map<String, Any?>>
    val keep = if (waiting.isEmpty()) "" else {
        ", and ${waiting.sumOf { (it["languages"] as List<*>).size }} pages for ${waiting.size} cities waiting for their check"
    }
    return "Wrote ${cities.size} cities (${held.size} held) and $pages pages$keep"
}

/**
 * Why this run must fail, or null (ruling R341): on a push, where somebody is there to write it, a city whose page
 * stands with no day on record, since the row's address would go unseen when its checked days end. The six-hourly run
 * only warns ([notices]): the times are right, and bookkeeping must not keep them from a reader.
 */
internal fun refusal(document: Map<String, Any?>, event: String?): String? {
    val unrecorded = document["unrecorded"] as List<*>
    if (event != "push" || unrecorded.isEmpty()) return null
    return "site/cities.tsv has no day in its last column for ${unrecorded.joinToString()}: put the day its page first stands"
}

private fun parse(args: Array<String>): Map<String, String> {
    if (args.size % 2 != 0) usage("every option takes a value")
    return args.toList().chunked(2).associate { (key, value) ->
        if (key !in setOf("--cities", "--app", "--out", "--official", "--not-out", "--first-days", "--now")) usage("unknown option $key")
        key to value
    }
}

private fun usage(problem: String): Nothing {
    System.err.println("timetables: $problem")
    System.err.println("usage: --cities <tsv> --app <composeResources> --out <json> [--official <dir>] [--not-out <tsv>] [--first-days <tsv>] [--now <ISO instant>]")
    exitProcess(2)
}
