package world.taqwa.app.watch

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import world.taqwa.app.watch.Fixtures.at
import world.taqwa.app.watch.Fixtures.atTromso
import java.io.File
import kotlin.test.Test
import kotlin.test.fail

/**
 * Keeps the two files under `watchcore/vectors/` in step with the rules and the fixtures:
 *
 * - `watch-rules-vectors.json` is what [WatchRules] answers for a set of feeds and times. The
 *   watchOS app ports the rules to Swift (spec 1.4), and its tests run this file: the same feeds,
 *   the same times, the same answers. A change to a rule changes the file, so the port cannot
 *   drift from the Kotlin without a test failing there.
 * - `sample-feed-capetown.json` is `Fixtures.capeTownSample()` as the phone would send it, from
 *   yesterday. The Wear app's debug build starts from it. `sample-feed-capetown-<name>.json` are
 *   `Fixtures.capeTownSamples()`, the same days in Arabic and on a twelve-hour clock, which the
 *   debug build stores when it is asked for them by name.
 *
 * The test fails when a file is missing or differs. After a change that is meant, rewrite the
 * files with `./gradlew :watchcore:testAndroidHostTest -Ptaqwa.updateVectors` (the build file
 * passes the flag on), read the diff, and commit it. Neither file holds anything that varies from
 * run to run, so the same rules write the same bytes.
 */
class VectorsTest {

    @Test
    fun vectorsAreUpToDate() {
        val directory = if (File("src/androidHostTest").isDirectory) File("vectors") else File("watchcore/vectors")
        val files = linkedMapOf(
            "watch-rules-vectors.json" to rulesVectors(),
            "sample-feed-capetown.json" to WatchFeedJson.encode(Fixtures.capeTownSample()) + "\n",
        )
        Fixtures.capeTownSamples().forEach { (name, feed) ->
            files["sample-feed-capetown-$name.json"] = WatchFeedJson.encode(feed) + "\n"
        }

        if (System.getProperty("taqwa.updateVectors") != null) {
            directory.mkdirs()
            files.forEach { (name, text) -> File(directory, name).writeText(text) }
            return
        }

        val problems = files.mapNotNull { (name, text) -> problemWith(File(directory, name), text) }
        if (problems.isNotEmpty()) {
            fail(
                problems.joinToString("\n") + "\nTo write them again: " +
                    "./gradlew :watchcore:testAndroidHostTest -Ptaqwa.updateVectors. Read the diff before you commit it.",
            )
        }
    }

    private fun problemWith(file: File, expected: String): String? {
        if (!file.exists()) return "${file.path} is missing."
        val actual = file.readText()
        if (actual == expected) return null
        val actualLines = actual.lines()
        val expectedLines = expected.lines()
        val line = (0 until maxOf(actualLines.size, expectedLines.size))
            .firstOrNull { actualLines.getOrNull(it) != expectedLines.getOrNull(it) }
            // The same lines, so they differ in how they end (CRLF for LF, say).
            ?: return "${file.path} has the lines the rules and fixtures produce, but ends them differently " +
                "(CRLF for LF, say): ${actual.length} characters where ${expected.length} are wanted."
        val found = actualLines.getOrNull(line)
        val wanted = expectedLines.getOrNull(line)
        val column = if (found == null || wanted == null) 0 else found.commonPrefixWith(wanted).length
        return "${file.path} is not what the rules and fixtures produce. First difference at line ${line + 1}:\n" +
            "    file:  ${excerpt(found, column)}\n" +
            "    rules: ${excerpt(wanted, column)}"
    }

    /** A line is a whole feed, so only the stretch around the first difference is shown. */
    private fun excerpt(line: String?, column: Int): String {
        if (line == null) return "(no such line)"
        val from = (column - 40).coerceAtLeast(0)
        return (if (from > 0) "..." else "") + line.substring(from, minOf(line.length, column + 80))
    }

    // ---- The rules' vectors

    /** One case: the feed it runs on by name, and a time. */
    private class Case(val name: String, val feed: String, val now: Long)

    /**
     * The cases are the ones that tell the rules apart: both sides of each boundary, each form of
     * the countdown, the nights, the turn of the day, the ends of the feed and the feeds the
     * engine makes awkward.
     */
    private fun rulesVectors(): String {
        val polar = Fixtures.capeTown(days = 3).let { feed ->
            feed.copy(days = feed.days.map { it.copy(times = it.times.copy(fajrEnd = null, asrEnd = null)) })
        }
        // Day 0 without Fajr's end and day 1 without Asr's: each day missing only one.
        val oneEndMissing = Fixtures.capeTown(days = 3).let { feed ->
            feed.copy(
                days = feed.days.mapIndexed { index, day ->
                    when (index) {
                        0 -> day.copy(times = day.times.copy(fajrEnd = null))
                        1 -> day.copy(times = day.times.copy(asrEnd = null))
                        else -> day
                    }
                },
            )
        }
        // Day 1's times ten minutes later, as Dhuhr drifts, and no midnight to say where the date begins.
        val unknownMidnights = Fixtures.withoutMidnights(
            Fixtures.capeTown(days = 3).let { feed ->
                feed.copy(days = feed.days.mapIndexed { index, day -> if (index == 1) Fixtures.shifted(day, 600) else day })
            },
        )
        // The clocks went back at the end of day 0: the next date begins 25 hours after it did, and
        // everything on the dates after it sits an hour later.
        val fallBack = Fixtures.capeTown(days = 3).let { feed ->
            feed.copy(days = feed.days.mapIndexed { index, day -> if (index == 0) day else Fixtures.shifted(day, 3_600) })
        }
        // Ruling 11, on a shape engine data never has: day 1's times moved two days back, so at
        // 23:00 on day 0 no start of either day is ahead. The phone would answer day 1's Fajr, a
        // time already gone; the watch answers no moment, and its surfaces their empty form.
        val tomorrowPassed = Fixtures.capeTown(days = 2).let { feed ->
            val earlier = Fixtures.shifted(feed.days[1], -2 * 86_400L).copy(midnight = feed.days[1].midnight)
            feed.copy(days = listOf(feed.days[0], earlier))
        }
        // The iqama countdown (its design of 22 December 2026): a week from a phone with the Iqama
        // reminder on, day 5 a Friday, and the same week with an Asr on each day whose iqama opens no
        // window: at the Maghrib, past it, at its own adhan, before it, its minutes Off, and a day with
        // no iqamas at all.
        val iqamaWeek = Fixtures.withIqama(Fixtures.capeTown(days = 7))
        val oddIqamas = iqamaWeek.copy(
            days = iqamaWeek.days.mapIndexed { index, day ->
                val asrs = when (index) {
                    0 -> day.times.maghrib
                    1 -> day.times.maghrib + 600
                    2 -> day.times.asr
                    3 -> day.times.asr - 300
                    else -> null
                }
                day.copy(iqama = day.iqama?.copy(asr = asrs).takeIf { index != 5 })
            },
        )
        // Isha at 23:55 on day 0 and its iqama at 00:05 on day 1.
        val lateIsha = Fixtures.withIqama(Fixtures.capeTown(days = 2)).let { feed ->
            val first = feed.days[0]
            val late = first.copy(times = first.times.copy(isha = at(0, 23, 55)), iqama = first.iqama?.copy(isha = at(1, 0, 5)))
            feed.copy(days = listOf(late, feed.days[1]))
        }
        // The night no engine makes, in which nothing has begun when the date turns and the last start
        // is taken to be an Isha two days ahead, here with an iqama half an hour from then.
        val ishaAhead = Fixtures.withIqama(Fixtures.capeTown(days = 2)).let { feed ->
            val later = Fixtures.shifted(feed.days[0], 2 * 86_400L)
            feed.copy(days = listOf(later.copy(midnight = feed.days[0].midnight, iqama = WatchIqama(isha = at(1, 1, 30))), feed.days[1]))
        }
        // An adhan near the start of time and its iqama near the end, with day 1's times past it: the
        // window's length is more than a Long holds, and wraps to a negative number.
        val endOfTime = Fixtures.withIqama(Fixtures.capeTown(days = 2)).let { feed ->
            fun every(at: Long) = WatchTimes(fajr = at, sunrise = at, dhuhr = at, asr = at, maghrib = at, isha = at)
            val eve = feed.days[0].copy(
                midnight = Long.MIN_VALUE + 1_000,
                times = every(Long.MIN_VALUE + 2_000),
                iqama = WatchIqama(isha = Long.MAX_VALUE - 5_000),
            )
            feed.copy(days = listOf(eve, feed.days[1].copy(midnight = -100L, times = every(Long.MAX_VALUE - 1_000), iqama = null)))
        }
        fun withoutSpoken(feed: WatchFeed) = feed.copy(ui = feed.ui.copy(spoken = null))
        val feeds = linkedMapOf(
            "capetown-en-24" to Fixtures.capeTown(),
            "capetown-en-24-5d" to Fixtures.capeTown(days = 5),
            "capetown-en-24-from-yesterday" to Fixtures.capeTown(days = 4, firstDay = -1),
            "capetown-ar-ly" to Fixtures.capeTown(days = 3, ui = Fixtures.arabicLibya()),
            "capetown-ar-sa" to Fixtures.capeTown(days = 3, ui = Fixtures.arabicSaudi()),
            "capetown-bn" to Fixtures.capeTown(days = 1, ui = Fixtures.bengali()),
            "capetown-ur" to Fixtures.capeTown(days = 1, ui = Fixtures.urdu()),
            "capetown-no-ends" to polar,
            "capetown-one-end-missing" to oneEndMissing,
            "capetown-combined-maghrib-isha" to Fixtures.combinedMaghribIsha(),
            "capetown-odd-night" to Fixtures.oddNight(),
            "capetown-no-midnights" to unknownMidnights,
            "capetown-fall-back" to fallBack,
            "tromso-may" to Fixtures.tromsoMay(),
            "tromso-late-maghrib" to Fixtures.lateMaghribNight(),
            "capetown-tomorrow-passed" to tomorrowPassed,
            "capetown-iqama" to iqamaWeek,
            "capetown-iqama-ar-ly" to Fixtures.withIqama(Fixtures.capeTown(days = 2, ui = Fixtures.arabicLibya())),
            "capetown-iqama-ar-sa" to Fixtures.withIqama(Fixtures.capeTown(days = 2, ui = Fixtures.arabicSaudi())),
            "capetown-iqama-odd" to oddIqamas,
            "capetown-iqama-late-isha" to lateIsha,
            "capetown-iqama-early-fajr" to Fixtures.earlyFajr(),
            "capetown-iqama-combined" to Fixtures.withIqama(Fixtures.combinedMaghribIsha()),
            "capetown-iqama-isha-ahead" to ishaAhead,
            "capetown-iqama-end-of-time" to endOfTime,
            "capetown-iqama-no-words" to Fixtures.withIqama(Fixtures.capeTown(days = 2)).let { it.copy(ui = it.ui.copy(iqama = null)) },
            "capetown-iqama-no-spoken" to withoutSpoken(Fixtures.withIqama(Fixtures.capeTown(days = 2))),
            "capetown-iqama-ar-no-spoken" to withoutSpoken(Fixtures.withIqama(Fixtures.capeTown(days = 2, ui = Fixtures.arabicSaudi()))),
        )

        val cases = listOf(
            Case("14:58: Asr is next in 1 h 12 min", "capetown-en-24", at(0, 14, 58)),
            Case("a second later the minute floors down", "capetown-en-24", at(0, 14, 58, 1)),
            Case("an hour left to the minute", "capetown-en-24", at(0, 15, 10)),
            Case("twelve minutes left", "capetown-en-24", at(0, 15, 58)),
            Case("59 seconds left", "capetown-en-24", at(0, 16, 9, 1)),
            Case("Asr has just begun", "capetown-en-24", at(0, 16, 10)),
            Case("before the feed's first start there is no moment", "capetown-en-24", at(0, 4, 10)),
            Case("Fajr has just begun, the feed's first start", "capetown-en-24", at(0, 4, 33)),
            Case("a second before sunrise, Fajr is lit on the list", "capetown-en-24", at(0, 6, 0, 59)),
            Case("sunrise ends Fajr on the list and not on the glance", "capetown-en-24", at(0, 6, 1)),
            Case("06:40, after sunrise", "capetown-en-24", at(0, 6, 40)),
            Case("a minute before sunset, Asr is lit", "capetown-en-24", at(0, 19, 1)),
            Case("sunset has ended Asr on the list, a minute before Maghrib", "capetown-en-24", at(0, 19, 3)),
            Case("Maghrib has just begun", "capetown-en-24", at(0, 19, 4)),
            Case("after Isha the period runs to tomorrow's Fajr", "capetown-en-24", at(0, 22, 30)),
            Case("the next morning, before Fajr, the period starts at yesterday's Isha", "capetown-en-24", at(1, 4, 10)),
            Case("a second before local midnight, Isha is lit", "capetown-en-24", at(0, 23, 59, 59)),
            Case("the instant of local midnight begins the next day, and nothing is lit", "capetown-en-24", at(1, 0, 0)),
            Case("00:10: the day has turned, and yesterday's Isha lights no row", "capetown-en-24", at(1, 0, 10)),
            Case("a Friday afternoon", "capetown-en-24", at(5, 14, 58)),
            Case("a second before the feed's last start", "capetown-en-24", at(29, 20, 23, 59)),
            Case("the feed's last start has arrived, and nothing is left to count to", "capetown-en-24", at(29, 20, 24)),
            Case("after the feed's last start", "capetown-en-24", at(29, 22, 0)),
            Case("Libya at 14:58: Arabic words, Western digits", "capetown-ar-ly", at(0, 14, 58)),
            Case("Libya, twelve minutes left", "capetown-ar-ly", at(0, 15, 58)),
            Case("Saudi Arabia at 14:58: Arabic words, Arabic-Indic digits", "capetown-ar-sa", at(0, 14, 58)),
            Case("Saudi Arabia, under a minute", "capetown-ar-sa", at(0, 16, 9, 1)),
            Case("Bengali digits at 14:58, with the English phrases", "capetown-bn", at(0, 14, 58)),
            Case("Urdu digits at 14:58, with the English phrases", "capetown-ur", at(0, 14, 58)),
            Case("the phone's feed begins at yesterday: at 04:10 the period starts at yesterday's Isha", "capetown-en-24-from-yesterday", at(0, 4, 10)),
            Case("the same feed just after midnight", "capetown-en-24-from-yesterday", at(0, 0, 10)),
            Case("without midnights the day turns over at solar midnight: 00:20 is still the evening's", "capetown-no-midnights", at(1, 0, 20)),
            Case("without midnights, halfway between the Dhuhrs: day 1's is ten minutes late, so 00:36 is still the evening's", "capetown-no-midnights", at(1, 0, 36)),
            Case("without midnights, 00:40 is the new day's", "capetown-no-midnights", at(1, 0, 40)),
            Case("a date of 25 hours: half past twenty-four hours on, it is still the first date", "capetown-fall-back", at(1, 0, 30)),
            Case("a date of 25 hours: the next date begins at its own midnight", "capetown-fall-back", at(1, 1, 0)),
            Case("a polar day without ends keeps Fajr lit after sunrise", "capetown-no-ends", at(0, 6, 40)),
            Case("a polar day without ends keeps Asr lit after sunset", "capetown-no-ends", at(0, 19, 3)),
            Case("Tromso 23:50: Maghrib at 00:13 is next", "tromso-may", atTromso(0, 23, 50)),
            Case("Tromso 00:20: Fajr is next, and the Isha at 00:41 is not a start", "tromso-may", atTromso(1, 0, 20)),
            Case("Tromso 00:40: after Fajr, the dropped Isha is not next, Dhuhr is", "tromso-may", atTromso(1, 0, 40)),
            Case("Tromso 00:50: the dropped Isha at 00:41 has begun, and is not the previous start", "tromso-may", atTromso(1, 0, 50)),
            Case("Tromso 01:30: after sunrise has ended Fajr", "tromso-may", atTromso(1, 1, 30)),
            Case("a late Maghrib (00:45 on the 19th, after the 19th's Fajr at 00:38): from Asr the phone counts to it", "tromso-late-maghrib", atTromso(1, 20, 0)),
            Case("the same, a second before midnight", "tromso-late-maghrib", atTromso(1, 23, 59, 59)),
            Case("the same, at midnight: the 19th has begun, the Maghrib is dropped and Fajr is next", "tromso-late-maghrib", atTromso(2, 0, 0)),
            Case("the same, at 00:50: the dropped Maghrib has begun, and the previous start is Fajr", "tromso-late-maghrib", atTromso(2, 0, 50)),
            Case("a day missing only Fajr's end keeps Fajr lit after sunrise", "capetown-one-end-missing", at(0, 6, 40)),
            Case("the same day still ends Asr at sunset", "capetown-one-end-missing", at(0, 19, 3)),
            Case("a day missing only Asr's end still ends Fajr at sunrise", "capetown-one-end-missing", at(1, 6, 40)),
            Case("the same day keeps Asr lit after sunset", "capetown-one-end-missing", at(1, 19, 3)),
            Case("a combined Maghrib and Isha (one instant): before it the next start is the Maghrib", "capetown-combined-maghrib-isha", at(1, 19, 0)),
            Case("the same, as it arrives: the list lights the Maghrib, the glance the Isha, and the previous start is the Isha", "capetown-combined-maghrib-isha", at(1, 19, 4)),
            Case("the same, later that evening", "capetown-combined-maghrib-isha", at(1, 22, 0)),
            Case("the guard: an Asr at 00:10 has begun, and yesterday's Isha at 00:20 is still ahead", "capetown-odd-night", at(1, 0, 15)),
            Case("the guard: yesterday's Isha began after today's latest prayer, so the list lights nothing and the glance the Asr", "capetown-odd-night", at(1, 0, 40)),
            Case("Ruling 11: no start of today or tomorrow is ahead, and the phone's answer would be a time already gone, so there is no moment", "capetown-tomorrow-passed", at(0, 23, 0)),
            Case("between Asr's adhan and its iqama Maghrib is next and the period runs from the adhan, as with no iqama", "capetown-iqama", at(0, 16, 13)),
            Case("the same at the iqama", "capetown-iqama", at(0, 16, 20)),
        )

        val countdowns = listOf("capetown-en-24", "capetown-ar-ly", "capetown-ar-sa", "capetown-bn", "capetown-ur").flatMap { feed ->
            listOf(0L, 59L, 60L, 119L, 120L, 719L, 720L, 3599L, 3600L, 3660L, 4319L, 4320L, 86_399L, 90_060L)
                .map { seconds ->
                    buildJsonObject {
                        put("feed", feed)
                        put("secondsLeft", seconds)
                        put("countdown", WatchRules.countdown(feeds.getValue(feed), seconds))
                    }.toString()
                }
        }

        val iqamas = listOf(
            Case("a second before Asr's adhan there is no window", "capetown-iqama", at(0, 16, 9, 59)),
            Case("Asr's adhan: all of its ten minutes are left", "capetown-iqama", at(0, 16, 10)),
            Case("a second later the minute floors down", "capetown-iqama", at(0, 16, 10, 1)),
            Case("seven of the ten minutes left", "capetown-iqama", at(0, 16, 13)),
            Case("a minute left", "capetown-iqama", at(0, 16, 19)),
            Case("59 seconds left", "capetown-iqama", at(0, 16, 19, 1)),
            Case("the last second", "capetown-iqama", at(0, 16, 19, 59)),
            Case("the iqama's own second is past the window", "capetown-iqama", at(0, 16, 20)),
            Case("Fajr's window, of 15 minutes", "capetown-iqama", at(0, 4, 40)),
            Case("Dhuhr's, of 10", "capetown-iqama", at(0, 12, 40)),
            Case("Maghrib's, of 5", "capetown-iqama", at(0, 19, 6)),
            Case("Isha's, of 10", "capetown-iqama", at(0, 20, 30)),
            Case("a second before the next day's Fajr, long after Isha's iqama", "capetown-iqama", at(1, 4, 32, 59)),
            Case("a Friday's Dhuhr has no iqama", "capetown-iqama", at(5, 12, 38)),
            Case("a Friday's Asr has its own", "capetown-iqama", at(5, 16, 15)),
            Case("the feed's last start opens no window, with no next prayer to go back to", "capetown-iqama", at(6, 20, 24)),
            Case("an iqama exactly at the next prayer", "capetown-iqama-odd", at(0, 16, 13)),
            Case("an iqama past the next prayer", "capetown-iqama-odd", at(1, 16, 13)),
            Case("an iqama at its own adhan", "capetown-iqama-odd", at(2, 16, 10)),
            Case("an iqama before its adhan, a minute before that iqama", "capetown-iqama-odd", at(3, 16, 4)),
            Case("the same, at the adhan", "capetown-iqama-odd", at(3, 16, 10)),
            Case("a prayer whose minutes are Off", "capetown-iqama-odd", at(4, 16, 13)),
            Case("a day with no iqamas", "capetown-iqama-odd", at(5, 16, 13)),
            Case("the reminder off: a feed with no iqama and no words for one", "capetown-en-24", at(0, 16, 13)),
            Case("iqamas without the words to count to them in", "capetown-iqama-no-words", at(0, 16, 13)),
            Case("a second before an Isha at 23:55", "capetown-iqama-late-isha", at(0, 23, 54, 59)),
            Case("that Isha's adhan", "capetown-iqama-late-isha", at(0, 23, 55)),
            Case("the last second of its date", "capetown-iqama-late-isha", at(0, 23, 59, 59)),
            Case("midnight inside its window: the same prayer, adhan and iqama", "capetown-iqama-late-isha", at(1, 0, 0)),
            Case("the window's last second, on the next date", "capetown-iqama-late-isha", at(1, 0, 4, 59)),
            Case("its iqama, at 00:05", "capetown-iqama-late-isha", at(1, 0, 5)),
            Case("a second before a Fajr at 23:50, the night before its date", "capetown-iqama-early-fajr", at(0, 23, 49, 59)),
            Case("that Fajr's adhan", "capetown-iqama-early-fajr", at(0, 23, 50)),
            Case("the last second of the date before it", "capetown-iqama-early-fajr", at(0, 23, 59, 59)),
            Case("midnight, the date it belongs to", "capetown-iqama-early-fajr", at(1, 0, 0)),
            Case("its iqama, at 00:05", "capetown-iqama-early-fajr", at(1, 0, 5)),
            Case("a Fajr whose iqama too comes before its date", "capetown-iqama-early-fajr", at(1, 23, 40)),
            Case("that iqama, at 23:50", "capetown-iqama-early-fajr", at(1, 23, 50)),
            Case("a combined Maghrib and Isha: the Isha has begun, and the window is its own", "capetown-iqama-combined", at(1, 19, 7)),
            Case("nothing has begun, and the Isha taken for the last start is still ahead: an iqama before it is none", "capetown-iqama-isha-ahead", at(1, 1, 0)),
            Case("Libya: Arabic words, Western digits", "capetown-iqama-ar-ly", at(0, 16, 13)),
            Case("Saudi Arabia: Arabic words, Arabic-Indic digits", "capetown-iqama-ar-sa", at(0, 16, 13)),
            Case("no spoken words: the phrase and the screen's countdown", "capetown-iqama-no-spoken", at(0, 16, 13)),
            Case("a window longer than a Long holds, whose length wraps to a negative number", "capetown-iqama-end-of-time", 0L),
        )

        val iqamaCounts = listOf(
            "capetown-iqama", "capetown-iqama-ar-ly", "capetown-iqama-ar-sa", "capetown-iqama-no-spoken", "capetown-iqama-ar-no-spoken", "capetown-en-24",
        ).flatMap { feed ->
            listOf(-30L, 0L, 59L, 60L, 119L, 120L, 180L, 420L, 479L, 660L, 900L, 1800L, 3600L, 5400L).map { seconds ->
                buildJsonObject {
                    put("feed", feed)
                    put("prayer", WatchPrayer.MAGHRIB.name)
                    put("secondsLeft", seconds)
                    put("minutes", WatchRules.iqamaMinutes(feeds.getValue(feed), seconds))
                    put("spoken", WatchRules.spokenIqama(feeds.getValue(feed), WatchPrayer.MAGHRIB, seconds))
                }.toString()
            }
        }

        val refreshes = listOf(
            Triple("written a moment ago", "capetown-en-24", at(0, 8, 0)),
            Triple("a minute before it was written", "capetown-en-24", at(0, 7, 59)),
            Triple("exactly a week old", "capetown-en-24", at(7, 8, 0)),
            Triple("a second over a week old", "capetown-en-24", at(7, 8, 0, 1)),
            Triple("the last start is a second over three days away", "capetown-en-24-5d", at(1, 20, 23, 59)),
            Triple("the last start is exactly three days away", "capetown-en-24-5d", at(1, 20, 24)),
            Triple("the last start is a second under three days away", "capetown-en-24-5d", at(1, 20, 24, 1)),
            Triple("the feed has run out", "capetown-en-24-5d", at(4, 21, 0)),
        ).map { (name, feed, now) ->
            buildJsonObject {
                put("name", name)
                put("feed", feed)
                put("now", now)
                put("needsRefresh", WatchRules.needsRefresh(feeds.getValue(feed), now))
            }.toString()
        }

        return buildString {
            appendLine("{")
            appendLine("  \"about\": ${JsonPrimitive(ABOUT)},")
            appendLine("  \"tolerance\": {\"progress\": 0.0001},")
            append(section("feeds", '{', '}', feeds.map { (name, feed) -> "${JsonPrimitive(name)}: ${WatchFeedJson.encode(feed)}" }))
            append(section("cases", '[', ']', cases.map { caseJson(it, feeds) }))
            append(section("countdowns", '[', ']', countdowns))
            append(section("iqamas", '[', ']', iqamas.map { iqamaJson(it, feeds) }))
            append(section("iqamaCounts", '[', ']', iqamaCounts))
            append(section("refreshes", '[', ']', refreshes, last = true))
            appendLine("}")
        }
    }

    private fun caseJson(case: Case, feeds: Map<String, WatchFeed>): String {
        val feed = feeds.getValue(case.feed)
        val moment = WatchRules.moment(feed, case.now)
        return buildJsonObject {
            put("name", case.name)
            put("feed", case.feed)
            put("now", case.now)
            put("next", moment?.let { startJson(it.next) } ?: JsonNull)
            put("previous", moment?.let { startJson(it.previous) } ?: JsonNull)
            put("secondsLeft", moment?.secondsLeft)
            put("progress", moment?.progress)
            put("countdown", moment?.let { WatchRules.countdown(feed, it.secondsLeft) })
            put("litOnList", WatchRules.litOnList(feed, case.now)?.name)
            put("litOnGlance", WatchRules.litOnGlance(feed, case.now)?.name)
        }.toString()
    }

    /** The window [case]'s time is in, as [WatchRules.iqama] has it, and its two forms in words. */
    private fun iqamaJson(case: Case, feeds: Map<String, WatchFeed>): String {
        val feed = feeds.getValue(case.feed)
        val window = WatchRules.iqama(feed, case.now)
        return buildJsonObject {
            put("name", case.name)
            put("feed", case.feed)
            put("now", case.now)
            put("prayer", window?.prayer?.name)
            put("from", window?.from)
            put("at", window?.at)
            put("secondsLeft", window?.secondsLeft)
            // The Float itself, widened to a Double, so that the port's Float is held exactly.
            put("left", window?.left?.toDouble())
            put("minutes", window?.let { WatchRules.iqamaMinutes(feed, it.secondsLeft) })
            put("spoken", window?.let { WatchRules.spokenIqama(feed, it.prayer, it.secondsLeft) })
        }.toString()
    }

    private fun startJson(start: WatchStart): JsonObject = buildJsonObject {
        put("prayer", start.prayer.name)
        put("at", start.at)
        put("dayIndex", start.dayIndex)
    }

    /** `"key": [`, a line for each item, `],`: the file reads one case to a line. */
    private fun section(key: String, open: Char, close: Char, items: List<String>, last: Boolean = false): String =
        buildString {
            appendLine("  ${JsonPrimitive(key)}: $open")
            items.forEachIndexed { index, item -> appendLine("    $item" + if (index < items.lastIndex) "," else "") }
            appendLine("  $close" + if (last) "" else ",")
        }

    private companion object {
        val ABOUT = "Test vectors for the watch rules in WatchRules.kt, run by the Kotlin tests and by the Swift port. " +
            "A case runs on a feed (named in feeds) at a time now, in epoch seconds, and gives what each rule answers there: " +
            "next and previous as prayer, at and dayIndex; secondsLeft; progress, held to within tolerance.progress; " +
            "countdown; and the row lit on the Prayer screen's rule (litOnList) and on the widgets' (litOnGlance). " +
            "Where the rules have no moment, next, previous, secondsLeft, progress and countdown are null: " +
            "before the feed's first start, and at and after its last. " +
            "next and previous are the phone's own: for the day now is on, yesterday's starts that come before today's Fajr " +
            "and all five of today's, so that a start falling after the next day's Fajr is counted to until midnight and dropped once " +
            "the date has turned (tromso-late-maghrib); of two starts on one instant the earlier prayer is next and the later previous " +
            "(capetown-combined-maghrib-isha). " +
            "The row lit is today's. A day runs from its own midnight (the midnight field of the day, in epoch seconds) to the next day's, " +
            "and a day whose midnight is 0 begins at solar midnight instead, halfway between its Dhuhr and the day before's " +
            "(todayIndex in WatchRules.kt; capetown-no-midnights). " +
            "Numbers the watch writes use the nine digits that follow ui.digitZero (capetown-ar-sa, capetown-bn, capetown-ur). " +
            "countdowns are countdown on its own, and refreshes are needsRefresh. " +
            "iqamas (the iqama countdown, 22 December 2026) are WatchRules.iqama at a time now on a feed whose days carry their iqamas: " +
            "the prayer whose window it is, from (its adhan), at (its iqama), secondsLeft to the iqama, left (the share of the window " +
            "still to come, 1 at the adhan: the Float itself widened to a Double, so exact), and what is written and said then: " +
            "minutes (iqamaMinutes) and spoken (spokenIqama); all null where there is no window. The window is of the prayer that " +
            "began last, as the rules above have it, or of the next day's Fajr where that has already come " +
            "(capetown-iqama-early-fajr), open from its adhan's second to its iqama's, and there is none for an iqama at or past the next start, or at " +
            "or before its own adhan (capetown-iqama-odd, capetown-iqama-isha-ahead), nor in a feed without ui.iqama. capetown-iqama-end-of-time has a window " +
            "longer than a Long holds, whose length wraps to a negative number as Kotlin's Long does, so left is 0. " +
            "iqamaCounts are iqamaMinutes and spokenIqama on their own, for Maghrib: whole minutes, floored and never 0, in the " +
            "feed's digits, a number alone and nothing said in a feed without ui.iqama (capetown-en-24); and, in a feed without " +
            "ui.spoken, the prayer's phrase and countdown joined by a comma, the Arabic one right to left. " +
            "VectorsTest.kt writes this file and checks it, and nobody edits it: change the rules, then rewrite it with " +
            "./gradlew :watchcore:testAndroidHostTest -Ptaqwa.updateVectors and commit the result."
    }
}
