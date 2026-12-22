package world.taqwa.app.wear.complication

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import world.taqwa.app.watch.WatchDay
import world.taqwa.app.watch.WatchFeed
import world.taqwa.app.wear.TestFeeds
import world.taqwa.app.wear.TestFeeds.at

/**
 * The timelines the sources serve, as the plain lists they are planned in. The library checks a
 * timeline only on the watch, inside its update path, where a timeline that breaks its rules ends
 * the app's process (the spike's report, evidence 4): so every rule it enforces, and the ones this
 * app adds to them, is held here, on a list, before any complication data is built.
 */
class ComplicationTimelinesTest {

    private val feed = TestFeeds.sample
    private val now = at(0, 14, 58)

    private val thirtyDays = 30L * 86_400L

    /** The rules every plan holds, whichever source it is for. */
    private fun <F : Any> assertRulesHold(plan: List<Step<F>>, from: Long, what: String) {
        assertTrue(plan.isNotEmpty(), "$what: a plan is never empty")
        assertEquals(from, plan.first().from, "$what: it begins where it was asked from")
        plan.forEachIndexed { index, step ->
            assertTrue(step.from < step.until, "$what, step $index: a step ends after it begins")
            if (index > 0) {
                // No overlap and no gap: the library picks the shortest of overlapping entries, and
                // a gap shows the default, which is a stale period.
                assertEquals(plan[index - 1].until, step.from, "$what, step $index: it follows the one before")
            }
        }
        // The runtime ignores validTimeRange, so what follows the last start is an entry that says
        // no data, and only that one; a default that says it would be refused with the others.
        assertEquals(listOf(plan.lastIndex), plan.indices.filter { plan[it].fields == null }, "$what: only the last step is empty")
        assertEquals(thirtyDays, plan.last().until - plan.last().from, "$what: and it lasts a month")
    }

    private fun <F : Any> stepAt(plan: List<Step<F>>, t: Long): Step<F> =
        plan.first { t >= it.from && t < it.until }

    // ---- The next prayer

    @Test
    fun nextPrayerHoldsTenPeriodsAndEndsEmpty() {
        val plan = ComplicationTimelines.nextPrayer(feed, now)

        assertRulesHold(plan, now, "next prayer")
        // Ten periods, the two nights each split at their midnight (the Sun's dial turns to the new
        // date there), then the empty entry.
        assertEquals(13, plan.size, "ten periods, two midnights, then the empty entry")
        assertEquals(
            listOf("ASR", "MAGHRIB", "ISHA", "FAJR", "FAJR", "DHUHR", "ASR", "MAGHRIB", "ISHA", "FAJR", "FAJR", "DHUHR"),
            plan.dropLast(1).map { it.fields!!.label },
        )
        assertEquals(10, plan.dropLast(1).count { it.fields!!.endAt == it.until }, "and ten of them end a period")
        assertEquals(at(0, 16, 10), plan.first().until, "the first period ends at Asr")
        assertEquals(at(2, 12, 33), plan.last().from, "and the tenth, two days on, at Dhuhr")
    }

    @Test
    fun eachPeriodIsTheOneTheRulesHaveAtItsFirstSecondAndLastSecond() {
        val plan = ComplicationTimelines.nextPrayer(feed, now)

        for (step in plan.dropLast(1)) {
            val fields = step.fields!!
            assertEquals(ComplicationFields.nextPrayer(feed, step.from), fields, "at ${step.from}")
            assertEquals(ComplicationFields.nextPrayer(feed, step.until - 1)?.stable(), fields.stable(), "at ${step.until - 1}")
            assertTrue(fields.startAt <= step.from && step.until <= fields.endAt, "a step never outlives its period")
        }
    }

    @Test
    fun nextPrayerTimelineSaysWhatTheRulesSayAtEveryInstant() {
        val plan = ComplicationTimelines.nextPrayer(feed, now)

        var t = now
        while (t < plan.last().from) {
            assertEquals(ComplicationFields.nextPrayer(feed, t)?.stable(), stepAt(plan, t).fields?.stable(), "at $t")
            t += 61
        }
        for (step in plan) {
            for (edge in listOf(step.from - 1, step.from).filter { it >= now && it < plan.last().from }) {
                assertEquals(ComplicationFields.nextPrayer(feed, edge)?.stable(), stepAt(plan, edge).fields?.stable(), "at the edge $edge")
            }
        }
    }

    @Test
    fun theTimelineBeginsWhereItIsAskedFromAndRunsOnFromThere() {
        for (from in listOf(at(0, 3, 0), at(0, 4, 33), at(1, 0, 0), at(3, 20, 24), at(5, 12, 0, 1))) {
            val plan = ComplicationTimelines.nextPrayer(feed, from)

            assertRulesHold(plan, from, "from $from")
            assertEquals(ComplicationFields.nextPrayer(feed, from), plan.first().fields, "from $from")
            assertEquals(10, plan.dropLast(1).count { it.fields!!.endAt == it.until }, "from $from")
        }
    }

    @Test
    fun aLaterRequestReachesFurther() {
        // The system asks again every few hours, and each answer reaches ten periods on from where
        // it was asked: that is what keeps the timeline ahead of the clock.
        val first = ComplicationTimelines.nextPrayer(feed, now)
        val later = ComplicationTimelines.nextPrayer(feed, now + 6 * 3_600)

        assertTrue(later.last().from > first.last().from)
    }

    @Test
    fun aFeedThatEndsSoonEndsTheTimelineAtItsLastStart() {
        // 22:00 on 15 November; the sample's last start is Isha on the 16th at 20:24.
        val from = at(28, 22, 0)
        val plan = ComplicationTimelines.nextPrayer(feed, from)

        assertRulesHold(plan, from, "near the end")
        assertEquals(listOf("FAJR", "FAJR", "DHUHR", "ASR", "MAGHRIB", "ISHA"), plan.dropLast(1).map { it.fields!!.label })
        assertEquals(at(29, 20, 24), plan.last().from, "the empty entry begins at the last start")
    }

    @Test
    fun aSpentFeedIsOnlyTheEmptyEntry() {
        for (spent in listOf(at(29, 20, 24), at(29, 21, 0), at(31, 12, 0))) {
            for (plan in listOf(
                ComplicationTimelines.nextPrayer(feed, spent),
                ComplicationTimelines.day(feed, spent),
                ComplicationTimelines.dial(feed, spent),
                ComplicationTimelines.dates(feed, spent),
            )) {
                assertEquals(1, plan.size)
                assertRulesHold(plan, spent, "spent at $spent")
                assertNull(plan.single().fields)
            }
        }
        // And a feed with nothing in it.
        val nothing = feed.copy(days = emptyList())
        assertEquals(1, ComplicationTimelines.nextPrayer(nothing, now).size)
        assertEquals(1, ComplicationTimelines.day(nothing, now).size)
        assertEquals(1, ComplicationTimelines.dial(nothing, now).size)
        assertEquals(1, ComplicationTimelines.dates(nothing, now).size)
    }

    // ---- A high-latitude night

    @Test
    fun aDateTurningOverInsideAPeriodSplitsItWhereTheAnswerChanges() {
        // Tuesday 20 October's Maghrib falls at 00:45 on the 21st, after that day's Fajr (00:38):
        // the phone counts to it until midnight and drops it once the date has turned, so from
        // 00:00 the next prayer is Fajr, not Maghrib. One period, two answers.
        val night = TestFeeds.lateMaghribNight()
        val from = at(2, 12, 0)
        val plan = ComplicationTimelines.nextPrayer(night, from)
        val midnight = at(3, 0, 0)

        assertRulesHold(plan, from, "a late Maghrib")
        assertEquals("MAGHRIB", ComplicationFields.nextPrayer(night, midnight - 1)!!.label)
        assertEquals("FAJR", ComplicationFields.nextPrayer(night, midnight)!!.label)
        assertEquals("MAGHRIB", stepAt(plan, midnight - 1).fields!!.label)
        assertEquals("FAJR", stepAt(plan, midnight).fields!!.label)
        assertTrue(plan.any { it.from == midnight }, "a step begins at the turn of the date")

        // Everywhere in between the plan says what the rules say, and it still holds ten periods.
        var t = from
        while (t < plan.last().from) {
            assertEquals(ComplicationFields.nextPrayer(night, t)?.stable(), stepAt(plan, t).fields?.stable(), "at $t")
            t += 53
        }
        assertEquals(10, plan.dropLast(1).count { it.fields!!.endAt == it.until }, "the split is not a period of its own")
    }

    @Test
    fun everyMidnightSplitsTheNightForTheDial() {
        val plan = ComplicationTimelines.nextPrayer(feed, now)

        // The period from Isha to Fajr is one period in two steps: the ring and the countdown run on
        // unchanged, and the Sun's dial turns to the new date's Dhuhr at midnight.
        val before = plan.single { it.from == at(0, 20, 24) }
        val after = plan.single { it.from == at(1, 0, 0) }
        assertEquals(at(1, 0, 0), before.until)
        assertEquals(at(1, 4, 33), after.until)
        assertEquals(before.fields!!.copy(dhuhrAt = 0L).stable(), after.fields!!.copy(dhuhrAt = 0L).stable(), "the same period")
        assertEquals(at(0, 12, 33), before.fields.dhuhrAt)
        assertEquals(at(1, 12, 33), after.fields.dhuhrAt)
    }

    // ---- From an adhan to its iqama

    /** The sample from a phone whose Iqama reminder is on: Fajr's 15 minutes, Maghrib's 5, the others' 10. */
    private val reminded = TestFeeds.withIqama(feed)

    /** The sample with Sunday's Isha at 23:55, so that its iqama, ten minutes on, is Monday's. */
    private val lateIsha = TestFeeds.withIqama(
        TestFeeds.withDay(feed, 1) { it.copy(times = it.times.copy(isha = it.midnight + 23 * 3_600L + 55 * 60L)) },
    )

    /** Where plans are asked from here: before Fajr, at an adhan, inside a window, at an iqama and a second after it, and the night. */
    private val asked = listOf(
        at(0, 0, 30), at(0, 4, 33), now, at(0, 16, 10), at(0, 16, 13), at(0, 16, 20), at(0, 16, 20, 1),
        at(0, 20, 30), at(1, 0, 0), at(3, 20, 24), at(4, 19, 6), at(28, 22, 0),
    )

    @Test
    fun aWindowIsAStepOfItsOwnFromTheAdhanToTheIqama() {
        val plan = ComplicationTimelines.nextPrayer(reminded, now)

        assertRulesHold(plan, now, "with iqamas")
        assertEquals(
            listOf(now to at(0, 16, 10), at(0, 16, 10) to at(0, 16, 20), at(0, 16, 20) to at(0, 19, 4), at(0, 19, 4) to at(0, 19, 9)),
            plan.take(4).map { it.from to it.until },
        )
        val (dhuhr, asrsIqama, asr, maghribsIqama) = plan.take(4).map { it.fields!! }
        // Every step still says which prayer is next; a window's says its iqama too.
        assertEquals(listOf("ASR", "MAGHRIB", "MAGHRIB", "ISHA"), listOf(dhuhr, asrsIqama, asr, maghribsIqama).map { it.label })
        assertEquals(listOf(null, "ASR IQAMA", null, "MAGHRIB IQAMA"), listOf(dhuhr, asrsIqama, asr, maghribsIqama).map { it.iqama?.title })
        assertEquals(ComplicationFields.iqama(reminded, at(0, 16, 10)), asrsIqama.iqama)
        assertEquals(at(0, 16, 20), asrsIqama.iqama?.iqamaAt)
    }

    @Test
    fun theStepAfterAnIqamaIsTheOneItWouldBeWithoutIt() {
        // The ring lights again where the period has really got to, measured from the adhan and not
        // from the iqama: ten of the 174 minutes from Asr to Maghrib have gone at 16:20.
        val plan = ComplicationTimelines.nextPrayer(reminded, now)
        val after = assertNotNull(plan.single { it.from == at(0, 16, 20) }.fields)

        assertEquals(ComplicationFields.nextPrayer(feed, at(0, 16, 20)), after)
        assertEquals(at(0, 16, 10), after.startAt)
        assertEquals(10f / 174f, after.progress, 1e-6f)
    }

    @Test
    fun aWindowIsNotAPeriodSoAPlanStillReachesTen() {
        for ((what, plain) in listOf("the sample" to feed, "a late Maghrib" to TestFeeds.lateMaghribNight())) {
            for (from in asked) {
                val today = ComplicationTimelines.nextPrayer(plain, from)
                val plan = ComplicationTimelines.nextPrayer(TestFeeds.withIqama(plain), from)

                assertRulesHold(plan, from, "$what from $from")
                assertEquals(today.last(), plan.last(), "$what from $from: it reaches as far")
                assertEquals(
                    today.dropLast(1).count { it.fields!!.endAt == it.until },
                    plan.dropLast(1).count { it.fields!!.endAt == it.until },
                    "$what from $from: and holds as many periods",
                )
                // It is today's plan with its steps split: every one of them still begins and ends a step.
                assertTrue(plan.map { it.from }.containsAll(today.map { it.from }), "$what from $from")
            }
        }
    }

    @Test
    fun aFridaysDhuhrHasNoWindow() {
        // The khutbah comes first. Jumuʿah to Asr is the one step it always was; Saturday's Dhuhr has
        // its window.
        val plan = ComplicationTimelines.nextPrayer(reminded, at(5, 10, 0))
        val jumuah = plan.single { it.from == at(5, 12, 33) }
        val saturday = plan.single { it.from == at(6, 12, 33) }

        assertNull(jumuah.fields!!.iqama)
        assertEquals(at(5, 16, 10), jumuah.until)
        assertEquals("DHUHR IQAMA", saturday.fields!!.iqama?.title)
        assertEquals(at(6, 12, 43), saturday.until)
    }

    @Test
    fun aDateTurningInsideAWindowIsTwoStepsWithOneIqama() {
        // Isha at 23:55 and its iqama at 00:05, as in a London June (Review Focus 1). The window ends
        // at its iqama and not at midnight, where only the dial's Dhuhr turns to the new date's, as it
        // does for the night.
        val plan = ComplicationTimelines.nextPrayer(lateIsha, at(0, 22, 0))
        val steps = plan.filter { it.from in at(0, 23, 55)..at(1, 0, 5) }

        assertRulesHold(plan, at(0, 22, 0), "a late Isha")
        assertEquals(
            listOf(at(0, 23, 55) to at(1, 0, 0), at(1, 0, 0) to at(1, 0, 5), at(1, 0, 5) to at(1, 4, 33)),
            steps.map { it.from to it.until },
        )
        val (before, after) = steps.take(2).map { assertNotNull(it.fields!!.iqama) }
        assertEquals(listOf("ISHA IQAMA", "ISHA IQAMA"), listOf(before.title, after.title))
        assertEquals(at(0, 23, 55) to at(1, 0, 5), before.adhanAt to before.iqamaAt)
        assertEquals(before.adhanAt to before.iqamaAt, after.adhanAt to after.iqamaAt, "one window")
        assertEquals(at(0, 12, 33) to at(1, 12, 33), before.dhuhrAt to after.dhuhrAt)
        assertNull(steps.last().fields!!.iqama)
    }

    @Test
    fun aFajrBeforeItsOwnDatesMidnightHasItsWholeWindow() {
        // Tatarstan in early May and August: Monday's Fajr at 23:50 on Sunday and its iqama at 00:05,
        // then Tuesday's at 23:35 on Monday and its iqama at 23:50, before its own date begins.
        fun WatchDay.fajrAt(fajr: Long) = copy(times = times.copy(fajr = fajr), iqama = iqama?.copy(fajr = fajr + 15 * 60))
        val early = TestFeeds.withDay(
            TestFeeds.withDay(reminded, 2) { it.fajrAt(at(0, 23, 50)) },
            3,
        ) { it.fajrAt(at(1, 23, 35)) }
        val plan = ComplicationTimelines.nextPrayer(early, at(0, 22, 0))

        assertRulesHold(plan, at(0, 22, 0), "an early Fajr")
        assertEquals(
            listOf(
                Triple(at(0, 23, 50), at(1, 0, 0), at(1, 0, 5)),
                Triple(at(1, 0, 0), at(1, 0, 5), at(1, 0, 5)),
                Triple(at(1, 23, 35), at(1, 23, 50), at(1, 23, 50)),
            ),
            plan.dropLast(1).filter { it.fields!!.iqama?.title == "FAJR IQAMA" && it.from < at(2, 0, 0) }
                .map { Triple(it.from, it.until, it.fields!!.iqama!!.iqamaAt) },
        )
        // Every second of both nights says what the rule says, windows and all.
        for (t in (at(0, 22, 0)..at(1, 1, 0)) + (at(1, 22, 0)..at(2, 1, 0))) {
            val step = stepAt(plan, t)
            assertEquals(ComplicationFields.iqama(early, t)?.iqamaAt, step.fields!!.iqama?.iqamaAt, "at $t")
        }
    }

    @Test
    fun askedInTheMiddleOfAWindowThePlanBeginsWithIt() {
        val from = at(0, 16, 13)
        val plan = ComplicationTimelines.nextPrayer(reminded, from)

        assertRulesHold(plan, from, "inside a window")
        assertEquals(at(0, 16, 20), plan.first().until)
        assertEquals("7 min", plan.first().fields!!.iqama?.minutes)
        assertEquals(ComplicationFields.iqama(reminded, from), plan.first().fields!!.iqama)
    }

    @Test
    fun aPlanWithoutTheIqamaIsTodaysStepForStep() {
        // Below Wear OS 4 the source asks for one: its words could not count, so it has no window.
        for (plain in listOf(feed, TestFeeds.lateMaghribNight())) {
            for (from in asked) {
                assertEquals(
                    ComplicationTimelines.nextPrayer(plain, from),
                    ComplicationTimelines.nextPrayer(TestFeeds.withIqama(plain), from, iqama = false),
                    "from $from",
                )
            }
        }
    }

    @Test
    fun aPlanWithIqamasSaysWhatTheRulesSayAtEveryInstant() {
        val tromso = TestFeeds.phone("tromso-may-en")
        for ((what, feed, from) in listOf(
            Triple("the sample", reminded, now),
            Triple("a late Isha", lateIsha, at(0, 12, 0)),
            Triple("a late Maghrib", TestFeeds.withIqama(TestFeeds.lateMaghribNight()), at(2, 12, 0)),
            Triple("Tromsø in May", TestFeeds.withIqama(tromso), tromso.days[1].midnight),
            // Half an hour after every prayer, the most the phone offers, does not fit Tromsø's nights.
            Triple("Tromsø in May, half an hour", TestFeeds.withIqama(tromso, everyPrayer = 30), tromso.days[1].midnight),
        )) {
            val plan = ComplicationTimelines.nextPrayer(feed, from)
            assertRulesHold(plan, from, what)
            val moments = (from until plan.last().from step 29) + plan.dropLast(1).flatMap { listOf(it.from, it.until - 1) }
            for (moment in moments) {
                val said = stepAt(plan, moment).fields
                assertEquals(ComplicationFields.nextPrayer(feed, moment)?.stable(), said?.stable(), "$what at $moment")
                assertEquals(ComplicationFields.iqama(feed, moment)?.stable(), said?.iqama?.stable(), "$what, its iqama at $moment")
            }
            assertTrue(plan.count { it.fields?.iqama != null } >= 6, "$what has windows")
        }
    }

    @Test
    fun theOtherSourcesPlansKnowNothingOfTheIqama() {
        for (from in asked) {
            assertEquals(ComplicationTimelines.day(feed, from), ComplicationTimelines.day(reminded, from), "day from $from")
            assertEquals(ComplicationTimelines.dial(feed, from), ComplicationTimelines.dial(reminded, from), "dial from $from")
            assertEquals(ComplicationTimelines.dates(feed, from), ComplicationTimelines.dates(reminded, from), "dates from $from")
        }
    }

    // ---- The day

    @Test
    fun dayTimelineSaysWhatTheRulesSayAtEveryInstant() {
        val plan = ComplicationTimelines.day(feed, now)

        assertRulesHold(plan, now, "day")
        var t = now
        while (t < plan.last().from) {
            assertEquals(ComplicationFields.day(feed, t), stepAt(plan, t).fields, "at $t")
            t += 67
        }
    }

    @Test
    fun dayTimelineBreaksAtEveryPrayerAndEveryMidnight() {
        val plan = ComplicationTimelines.day(feed, now)
        val breaks = plan.map { it.from }.toSet()

        // The lit stretches change with the period and the stretches themselves with the date.
        for (expected in listOf(
            at(0, 16, 10), at(0, 19, 4), at(0, 20, 24), at(1, 0, 0), at(1, 4, 33), at(1, 12, 33),
            at(1, 16, 10), at(1, 19, 4), at(1, 20, 24), at(2, 0, 0), at(2, 4, 33),
        )) {
            assertTrue(expected in breaks, "a step begins at $expected")
        }
    }

    @Test
    fun dayTimelineAcrossAPolarNightStillSaysWhatTheRulesSay() {
        val night = TestFeeds.lateMaghribNight()
        val from = at(2, 12, 0)
        val plan = ComplicationTimelines.day(night, from)

        assertRulesHold(plan, from, "day, late Maghrib")
        var t = from
        while (t < plan.last().from) {
            assertEquals(ComplicationFields.day(night, t), stepAt(plan, t).fields, "at $t")
            t += 59
        }
    }

    // ---- The day dial's geometry

    @Test
    fun dialTimelineSaysWhatTheRulesSayAtEveryInstant() {
        val plan = ComplicationTimelines.dial(feed, now)

        assertRulesHold(plan, now, "dial")
        var t = now
        while (t < plan.last().from) {
            assertEquals(ComplicationFields.dial(feed, t), stepAt(plan, t).fields, "at $t")
            t += 67
        }
        for (step in plan.dropLast(1)) {
            assertEquals(ComplicationFields.dial(feed, step.until - 1), step.fields, "at the end of the step from ${step.from}")
        }
    }

    @Test
    fun dialTimelineAcrossAPolarNightStillSaysWhatTheRulesSay() {
        val night = TestFeeds.lateMaghribNight()
        val from = at(2, 12, 0)
        val plan = ComplicationTimelines.dial(night, from)

        assertRulesHold(plan, from, "dial, late Maghrib")
        var t = from
        while (t < plan.last().from) {
            assertEquals(ComplicationFields.dial(night, t), stepAt(plan, t).fields, "at $t")
            t += 59
        }
    }

    // ---- The dates

    @Test
    fun datesTimelineChangesOnlyAtMidnight() {
        val plan = ComplicationTimelines.dates(feed, now)

        assertRulesHold(plan, now, "dates")
        assertEquals(listOf(now, at(1, 0, 0), at(2, 0, 0)), plan.dropLast(1).map { it.from })
        assertEquals(
            listOf("SUN 18 OCT", "MON 19 OCT", "TUE 20 OCT"),
            plan.dropLast(1).map { it.fields!!.gregorian },
        )
    }

    @Test
    fun datesTimelineSaysWhatTheRulesSayAtEveryInstant() {
        val plan = ComplicationTimelines.dates(feed, now)

        var t = now
        while (t < plan.last().from) {
            assertEquals(ComplicationFields.dates(feed, t), stepAt(plan, t).fields, "at $t")
            t += 71
        }
    }

    // ---- Together

    @Test
    fun theThreeTimelinesEndTogether() {
        // Whatever stops the answers stops all three at once: a face never shows a countdown
        // beside a date that is gone, or the other way about.
        val ends = listOf(
            ComplicationTimelines.nextPrayer(feed, now).last().from,
            ComplicationTimelines.day(feed, now).last().from,
            ComplicationTimelines.dial(feed, now).last().from,
            ComplicationTimelines.dates(feed, now).last().from,
        )
        assertEquals(1, ends.toSet().size, "$ends")

        val nearTheEnd = at(28, 22, 0)
        val endsAtTheEnd = listOf(
            ComplicationTimelines.nextPrayer(feed, nearTheEnd).last().from,
            ComplicationTimelines.day(feed, nearTheEnd).last().from,
            ComplicationTimelines.dial(feed, nearTheEnd).last().from,
            ComplicationTimelines.dates(feed, nearTheEnd).last().from,
        )
        assertEquals(setOf(at(29, 20, 24)), endsAtTheEnd.toSet())
    }

    @Test
    fun aTimelineIsAFewEntriesAndNotAMonthsWorth() {
        // Ten periods, their midnights and the empty entry: a dozen or so, never a month's worth
        // (each entry carries its own copy of the countdown, a few kilobytes).
        for (plan in listOf(
            ComplicationTimelines.nextPrayer(feed, now),
            ComplicationTimelines.day(feed, now),
            ComplicationTimelines.dial(feed, now),
            ComplicationTimelines.dates(feed, now),
        )) {
            assertTrue(plan.size in 2..16, "${plan.size} entries")
        }
        // While the phone rings the iqama, the next prayer's plan has an entry more for each window:
        // 23 where a window opens every one of its ten periods, and 26 at the most.
        val tromso = TestFeeds.withIqama(TestFeeds.phone("tromso-may-en"))
        val sizes = listOf(reminded, lateIsha, TestFeeds.withIqama(TestFeeds.lateMaghribNight())).flatMap { feed ->
            (at(0, 0, 0)..at(4, 0, 0) step 780).map { ComplicationTimelines.nextPrayer(feed, it).size }
        } + (tromso.days[1].midnight..tromso.days[2].midnight step 780).map { ComplicationTimelines.nextPrayer(tromso, it).size }
        assertTrue(sizes.all { it in 2..26 }, "${sizes.max()} entries")
        assertEquals(23, ComplicationTimelines.nextPrayer(reminded, at(0, 16, 13)).size)
    }

    /** The parts of a period's fields that the system moves on its own, the ring and the countdown; and no iqama, which is held apart. */
    private fun NextPrayerFields.stable(): NextPrayerFields = copy(countdown = "", progress = 0f, iqama = null)

    /** The same parts of a window's: the drain, and the time left in its three forms. */
    private fun IqamaFields.stable(): IqamaFields = copy(minutes = "", countdown = "", spoken = "", left = 0f)
}
