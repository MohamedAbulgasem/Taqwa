package world.taqwa.timetables

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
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
 * [--official tools/timetables/official] [--not-out site/not-out.tsv] [--now 2026-09-25T00:07:00Z]`. Exits non-zero, listing
 * every problem, when the curated list does not hold up against the app's own city data.
 * `--official` is the folder holding the stamps, the gate rows and the surveys the proven rule
 * and the checks page read (spec §2, §5); relative to the working directory, the repository root
 * under `generate`. `--not-out` is the list kept by hand of what an authority's website did not have
 * yet ([NotOut]).
 */
fun main(args: Array<String>) {
    val options = parse(args)
    val cities = File(options["--cities"] ?: usage("--cities is required"))
    val app = File(options["--app"] ?: usage("--app is required"))
    val out = File(options["--out"] ?: usage("--out is required"))
    val official = File(options["--official"] ?: "tools/timetables/official")
    val notOutFile = File(options["--not-out"] ?: "site/not-out.tsv")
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
    val document = try {
        Document(AppStrings(app), stamps, official, notOut = notOut).build(catalog, now)
    } catch (error: IllegalStateException) {
        System.err.println(error.message)
        exitProcess(1)
    }
    out.absoluteFile.parentFile.mkdirs()
    out.writeText(Json.write(document))
    (notices(document) + NotOut.stale(notOut, stamps, now.toLocalDateTime(TimeZone.UTC).date)).forEach(::println)
    println("${summary(document)} for $now to ${out.path}")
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
        if (key !in setOf("--cities", "--app", "--out", "--official", "--not-out", "--now")) usage("unknown option $key")
        key to value
    }
}

private fun usage(problem: String): Nothing {
    System.err.println("timetables: $problem")
    System.err.println("usage: --cities <tsv> --app <composeResources> --out <json> [--official <dir>] [--not-out <tsv>] [--now <ISO instant>]")
    exitProcess(2)
}
