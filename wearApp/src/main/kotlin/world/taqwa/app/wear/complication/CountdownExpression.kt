package world.taqwa.app.wear.complication

import androidx.wear.protolayout.expression.DynamicBuilders.DynamicFloat
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInt32
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicString
import java.time.Instant
import world.taqwa.app.watch.WatchCount
import world.taqwa.app.watch.WatchCountdownPhrases
import world.taqwa.app.watch.WatchIqamaWords
import world.taqwa.app.watch.WatchRules
import world.taqwa.app.watch.WatchSpoken

/**
 * The ring and the countdown as dynamic values, which the watch's system evaluates for itself every
 * minute while the app is not running (the spike's report, `docs/superpowers/reports/2026-10-19-wear-spike.md`).
 * A timeline entry carries these for its one period, so that nothing is asked of the app between
 * two starts, and the next entry takes over at the start without the app either.
 *
 * Both are written in the same terms the rules use: whole seconds between two instants, a countdown
 * floored to the minute, and the feed's own phrases and digits. `CountdownExpressionTest` evaluates
 * them at every edge of every minute, and at several milliseconds into each second because the
 * platform's clock has them (the emulator showed a countdown turn over a second early on an
 * expression that did not allow for it), and compares them with `WatchRules.countdown`, which is
 * where the wording is decided.
 */
internal object CountdownExpression {

    /**
     * The ring: where the platform's clock has got from [startAt] to [endAt] (epoch seconds), as
     * minutes from [dhuhrAt], the Sun style's twelve o'clock (`NextPrayerFields.dialStart` to
     * `dialEnd`, which are the complication's range). The whole seconds since the start are held to
     * the period on either side, so that an evaluation a little early or late draws an empty ring or
     * a full one and never a value outside the range, and are added to the start's minutes as
     * `NextPrayerFields.dialEnd` adds the period's, so that the value at the end is the range's end
     * to the bit.
     */
    fun ring(startAt: Long, endAt: Long, dhuhrAt: Long): DynamicFloat =
        elapsed(startAt, endAt).asFloat().div(60f).plus((startAt - dhuhrAt).toFloat() / 60f)

    /**
     * The ring from a prayer's adhan to its iqama: [ring] run backwards. Its range is the adhan to the
     * iqama in minutes from [dhuhrAt], each raised by `ComplicationFields.WINDOW_MARK`
     * (`IqamaFields.rangeStart` to `rangeEnd`), and its value where the light has drained to: the
     * range's end at the adhan, to the bit, and its start at the iqama. The share any face draws is
     * then the share of the window that is left. Held to the window on either side as [ring] is to its
     * period, so an evaluation that is a little late draws an empty ring.
     */
    fun drain(adhanAt: Long, iqamaAt: Long, dhuhrAt: Long): DynamicFloat {
        val left = DynamicInt32.constant(length(adhanAt, iqamaAt)).minus(elapsed(adhanAt, iqamaAt))
        return left.asFloat().div(60f).plus(ComplicationFields.WINDOW_MARK + (adhanAt - dhuhrAt).toFloat() / 60f)
    }

    /** The whole seconds the platform's clock has got from [startAt] towards [endAt], held to the stretch between them. */
    private fun elapsed(startAt: Long, endAt: Long): DynamicInt32 {
        val total = length(startAt, endAt)
        val elapsed = DynamicInstant.withSecondsPrecision(Instant.ofEpochSecond(startAt))
            .durationUntil(DynamicInstant.platformTimeWithSecondsPrecision())
            .toIntSeconds()
        return DynamicInt32.onCondition(elapsed.gt(total)).use(total)
            .elseUse(DynamicInt32.onCondition(elapsed.lt(0)).use(0).elseUse(elapsed))
    }

    private fun length(startAt: Long, endAt: Long): Int = (endAt - startAt).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()

    /**
     * The time left to [endAt] (epoch seconds) in the feed's [phrases] and in the digits that follow
     * [zero], the feed's `digitZero`. [longestSecondsLeft] is the most it will ever have to count
     * from, the seconds left when its entry begins, and bounds the hours it can be asked to write.
     * The hours are also held below 100 ([MOST]), as [number] needs: no period between two
     * starts is a day long, so only a broken feed could ask for more, and it is then told 99.
     *
     * The digits are mapped here and not left to `DynamicInt32.format()`, which writes the digits of
     * the language the watch's system runs in and never the feed's: under an Arabic feed on an
     * English watch it wrote `بعد 2 د`. A number is a chain of conditions, one for each value its
     * digit can take, and the expression has no way to share a part of itself, so every condition
     * carries its own copy of the time arithmetic; the chains are bounded by what the period can
     * need (the hours left never exceed its length, the minutes' tens never exceed 5, and a number
     * below ten has no tens) so that the longest period's countdown, 8 h 9 min, is 3.4 KB of
     * protobuf and not ten.
     */
    fun countdown(
        phrases: WatchCountdownPhrases,
        zero: Char,
        endAt: Long,
        longestSecondsLeft: Long,
    ): DynamicString = countdown(phrases, zero, TimeLeft(endAt, longestSecondsLeft))

    private fun countdown(phrases: WatchCountdownPhrases, zero: Char, left: TimeLeft): DynamicString {
        val hours = left.hours
        val minutes = left.minutes
        val maxHours = left.maxHours

        return DynamicString.onCondition(left.seconds.lt(60)).use(phrases.underAMinute)
            .elseUse(
                DynamicString.onCondition(hours.eq(0)).use(fill(phrases.minutes, number(minutes, 59, zero)))
                    .elseUse(
                        DynamicString.onCondition(minutes.eq(0)).use(fill(phrases.hours, number(hours, maxHours, zero)))
                            .elseUse(
                                fill(phrases.hoursMinutes, number(hours, maxHours, zero), number(minutes, 59, zero)),
                            ),
                    ),
            )
    }

    /**
     * The countdown to [name], whose clock time is [clock], as a screen reader is told it, in the
     * feed's [spoken] words: `Asr in 1 hour 12 minutes, at 16:10`, the time left moving as
     * [countdown]'s does and counted the same way, each number in the phrase the phone chose for it
     * (`WatchCount`) and in the digits that follow [zero]. `WatchRules.spokenCountdown` is where the
     * wording is decided, and `SpokenTest` holds the two together at every step of two days.
     *
     * A phrase is split about its number, and only the words before and after it are chosen by a
     * chain of conditions (`n <= upTo` for each run of numbers that differs from the next), so that
     * the number, the costly part, is written once for each form of the sentence, as in [countdown].
     * A list whose phrases do not each hold one number is chosen whole, phrase by phrase.
     */
    fun spoken(
        spoken: WatchSpoken,
        zero: Char,
        name: String,
        clock: String,
        endAt: Long,
        longestSecondsLeft: Long,
    ): DynamicString {
        val left = TimeLeft(endAt, longestSecondsLeft)
        val prayer = DynamicString.constant(name)
        val time = DynamicString.constant(clock)
        return DynamicString.onCondition(left.seconds.lt(60)).use(fill(spoken.countdownSoon, prayer, time))
            .elseUse(fill(spoken.countdown, prayer, duration(spoken, left, zero), time))
    }

    /**
     * The whole minutes left to an iqama at [endAt] alone, in [pattern] (`%1$s min`) and in the digits
     * that follow [zero]: what a small slot has room for (`WatchRules.iqamaMinutes`), counted and
     * bounded as [countdown]'s are. It never writes 0: the last minute says 1, because the slot has no
     * room for "in under a minute", and "0 min" would say that the iqama is here. The minutes are held
     * below 100 ([MOST]) as the hours are; the longest window the phone offers is 30. And they are held,
     * as [iqamaCountdown]'s and [iqamaSpoken]'s are, to those the entry begins with ([TimeLeft]).
     */
    fun minutes(pattern: String, zero: Char, endAt: Long, longestSecondsLeft: Long): DynamicString {
        val left = TimeLeft(endAt, longestSecondsLeft, window = true)
        val written = DynamicString.onCondition(left.seconds.lt(60)).use((zero + 1).toString())
            .elseUse(left.writtenMinutes(zero))
        return fill(pattern, written)
    }

    /**
     * The countdown to an iqama at [endAt], `in 7 min` and `in under a minute`: [countdown], less the
     * hours where the window never has one, as none that a phone sends today does. An expression holds
     * every form it could take, and the forms with hours in them are two thirds of it; a timeline has
     * a window for each of its ten periods, and with those forms the long text's would be 100 KB more.
     * [iqamaSpoken] leaves them out alike.
     */
    fun iqamaCountdown(phrases: WatchCountdownPhrases, zero: Char, endAt: Long, longestSecondsLeft: Long): DynamicString {
        val left = TimeLeft(endAt, longestSecondsLeft, window = true)
        if (left.reachesAnHour) return countdown(phrases, zero, left)
        return DynamicString.onCondition(left.seconds.lt(60)).use(phrases.underAMinute)
            .elseUse(fill(phrases.minutes, left.writtenMinutes(zero)))
    }

    /**
     * The countdown to [name], a prayer's iqama at [endAt], as a screen reader is told it in the feed's
     * [words]: `Maghrib iqama in 7 minutes`, and `Maghrib iqama in under a minute` below one
     * (`WatchRules.spokenIqama`), the time left moving and put as [spoken] puts it.
     */
    fun iqamaSpoken(
        words: WatchIqamaWords,
        spoken: WatchSpoken,
        zero: Char,
        name: String,
        endAt: Long,
        longestSecondsLeft: Long,
    ): DynamicString {
        val left = TimeLeft(endAt, longestSecondsLeft, window = true)
        val iqama = DynamicString.constant(name)
        val duration = when {
            left.reachesAnHour -> duration(spoken, left, zero)
            else -> counted(spoken.minutes, left.allMinutes, left.maxMinutes, zero, left.writtenMinutes(zero))
        }
        return DynamicString.onCondition(left.seconds.lt(60)).use(fill(words.spokenSoon, iqama))
            .elseUse(fill(words.spokenIn, iqama, duration))
    }

    /** [left], a minute or more of it, as [spoken] says it: hours and minutes, whole hours or minutes alone. */
    private fun duration(spoken: WatchSpoken, left: TimeLeft, zero: Char): DynamicString {
        // Past the first minute the hours and the minutes that are said are at least 1 where they
        // are said at all: the minutes alone below an hour, the hours alone on the hour.
        fun hours() = counted(spoken.hours, left.hours, left.maxHours, zero)
        fun minutes() = counted(spoken.minutes, left.minutes, 59, zero)
        return DynamicString.onCondition(left.hours.eq(0)).use(minutes())
            .elseUse(
                DynamicString.onCondition(left.minutes.eq(0)).use(hours())
                    .elseUse(fill(spoken.hoursMinutes, hours(), minutes())),
            )
    }

    /**
     * [n], a number from 1 to [max], in the phrase [counts] gives it and [written] in the digits that
     * follow [zero]. Only the runs of [counts] that reach from 1 to [max] are asked for, and any number
     * past [max] takes the phrase of [max].
     */
    private fun counted(
        counts: List<WatchCount>,
        n: DynamicInt32,
        max: Int,
        zero: Char,
        written: DynamicString = number(n, max, zero),
    ): DynamicString {
        // The phrase for every number that can be asked for, as runs: the last number of each run
        // and its phrase, in order. Past the list's last entry its phrase holds.
        val runs = mutableListOf<Pair<Int, String>>()
        for (k in 1..max) {
            val phrase = (counts.firstOrNull { k <= it.upTo } ?: counts.last()).phrase
            if (runs.isNotEmpty() && runs.last().second == phrase) runs[runs.lastIndex] = k to phrase else runs += k to phrase
        }
        if (runs.any { it.second.split(FIRST).size != 2 }) {
            return chosen(n, runs.map { (upTo, phrase) -> upTo to fill(phrase, written) })
        }
        val before = chosen(n, merged(runs.map { (upTo, phrase) -> upTo to phrase.substringBefore(FIRST) }).map { (upTo, words) -> upTo to DynamicString.constant(words) })
        val after = chosen(n, merged(runs.map { (upTo, phrase) -> upTo to phrase.substringAfter(FIRST) }).map { (upTo, words) -> upTo to DynamicString.constant(words) })
        return before.concat(written).concat(after)
    }

    /** [runs] with each run that has the same words as the next one joined to it. */
    private fun merged(runs: List<Pair<Int, String>>): List<Pair<Int, String>> {
        val joined = mutableListOf<Pair<Int, String>>()
        for ((upTo, words) in runs) {
            if (joined.isNotEmpty() && joined.last().second == words) joined[joined.lastIndex] = upTo to words else joined += upTo to words
        }
        return joined
    }

    /** The value of the first of [runs] whose last number is [n] or more, the last run's beyond them. */
    private fun chosen(n: DynamicInt32, runs: List<Pair<Int, DynamicString>>): DynamicString {
        var chosen = runs.last().second
        for (i in runs.lastIndex - 1 downTo 0) {
            chosen = DynamicString.onCondition(n.lte(runs[i].first)).use(runs[i].second).elseUse(chosen)
        }
        return chosen
    }

    /**
     * The time left to [endAt] (epoch seconds), as dynamic whole seconds, hours and minutes: the
     * arithmetic [countdown] and [spoken] share, which each condition that reads it carries a copy of.
     *
     * With the wrist down the system draws a minute with the words of the minute before, or of two
     * before where it missed an update (seen on the emulator, 22 December 2026). So in an entry's first
     * minute it shows what the entry said before it began. A period has a minute more to count for that
     * ([EARLY_SLACK]). A [window], from an adhan to its iqama, is held to the whole minutes its entry
     * begins with, at least one and however early it is asked: with the iqama set to 10 minutes, a dim
     * watch at the adhan says 10 and not 11.
     */
    private class TimeLeft(endAt: Long, longestSecondsLeft: Long, window: Boolean = false) {
        // The time left is read as how long ago the end was, negated. The platform's clock keeps its
        // milliseconds ("seconds precision" is how often it is read, and not that it is rounded),
        // so at 14:58:00.2 the time left to 16:10:00 is 71 min 59.8 s, and a countdown made of its
        // floor would read 1 h 11 min a second before the rules do. A negative duration keeps its
        // whole seconds as the floor (-71 min 59.8 s is -4320 s and 0.2 s over), and negated that is
        // the end less the whole second now is in: exactly what the rules count, at any millisecond.
        private val sinceEnd = DynamicInstant.withSecondsPrecision(Instant.ofEpochSecond(endAt))
            .durationUntil(DynamicInstant.platformTimeWithSecondsPrecision())
        val seconds: DynamicInt32 = sinceEnd.toIntSeconds().times(-1)

        /**
         * All of the time left in minutes, hours and all: toIntMinutes divides those whole seconds,
         * truncating toward zero, which is the floor once negated.
         */
        val allMinutes: DynamicInt32 = sinceEnd.toIntMinutes().times(-1)

        // The most seconds this entry counts: a period's with the early minute, a window's without it.
        private val reach = if (window) longestSecondsLeft else longestSecondsLeft + EARLY_SLACK

        /** The most hours, and the most minutes in all, this entry can be asked to write: at least 1 and below 100. */
        val maxHours: Int = (reach / 3_600L).coerceIn(1L, MOST.toLong()).toInt()
        val maxMinutes: Int = (reach / 60L).coerceIn(1L, MOST.toLong()).toInt()

        /** Whether this entry can be asked for an hour or more. */
        val reachesAnHour: Boolean = reach >= 3_600L

        // A window has hours only where it reaches one, which none that a phone sends does. The two numbers
        // are then held in what they are made of; any other window is held in [writtenMinutes].
        private val heldMinutes = if (window) atMost(allMinutes, (reach / 60L).toInt()) else allMinutes
        val hours: DynamicInt32 = held(heldMinutes.div(60), reach / 3_600L)
        val minutes: DynamicInt32 = heldMinutes.rem(60)

        /**
         * A window's [allMinutes] in the digits that follow [zero], never more of them than [maxMinutes].
         * One condition about the whole number holds it. [heldMinutes] would do the same in each of the
         * dozen conditions a number is made of, and the heaviest timeline would be 182 KB and not 163. A
         * number below ten needs none: its chain ends in the digit of [maxMinutes].
         */
        fun writtenMinutes(zero: Char): DynamicString {
            val number = number(allMinutes, maxMinutes, zero)
            if (maxMinutes < 10) return number
            return DynamicString.onCondition(allMinutes.gt(maxMinutes)).use(WatchRules.inDigits("$maxMinutes", zero)).elseUse(number)
        }

        /** [n], which gets no higher than [highest], held to what [number] can write. */
        private fun held(n: DynamicInt32, highest: Long): DynamicInt32 = if (highest <= MOST) n else atMost(n, MOST)

        private fun atMost(n: DynamicInt32, most: Int): DynamicInt32 = DynamicInt32.onCondition(n.gt(most)).use(most).elseUse(n)
    }

    /**
     * [n], a number from 0 to [max] (below 100), in the digit set that follows [zero] and with no
     * leading zero: the tens digit, or nothing below ten, then the ones digit.
     */
    private fun number(n: DynamicInt32, max: Int, zero: Char): DynamicString {
        if (max < 10) return digit(n, max, zero)
        val tens = DynamicString.onCondition(n.lt(10)).use("").elseUse(digit(n.div(10), max / 10, zero))
        return tens.concat(digit(n.rem(10), 9, zero))
    }

    /** One digit known to be from 0 to [max], as a chain of [max] conditions ending in [max]'s own character. */
    private fun digit(d: DynamicInt32, max: Int, zero: Char): DynamicString {
        var chosen = DynamicString.constant((zero + max).toString())
        for (k in max - 1 downTo 0) {
            chosen = DynamicString.onCondition(d.eq(k)).use((zero + k).toString()).elseUse(chosen)
        }
        return chosen
    }

    /**
     * [template] with `%1$s`, `%2$s` and `%3$s` replaced by [first], [second] and [third], the pieces
     * joined as one string.
     */
    private fun fill(
        template: String,
        first: DynamicString,
        second: DynamicString? = null,
        third: DynamicString? = null,
    ): DynamicString {
        var result: DynamicString? = null
        fun add(part: DynamicString) {
            result = result?.concat(part) ?: part
        }
        val parts = listOf(FIRST to first, SECOND to second, THIRD to third)
        var from = 0
        while (true) {
            val next = parts.map { (marker, part) -> Triple(template.indexOf(marker, from), marker, part) }
                .filter { it.first >= 0 }
                .minByOrNull { it.first } ?: break
            val (at, marker, part) = next
            if (at > from) add(DynamicString.constant(template.substring(from, at)))
            add(part ?: DynamicString.constant(""))
            from = at + marker.length
        }
        if (from < template.length) add(DynamicString.constant(template.substring(from)))
        return result ?: DynamicString.constant("")
    }

    /**
     * An entry shown a minute before its period begins, by a system that evaluates early, has that
     * minute more to count than the period is long; the hours must not run out a minute early.
     */
    private const val EARLY_SLACK = 60L

    /** The most hours, or minutes to an iqama, that are written: two digits, all [number] can make. */
    private const val MOST = 99

    private const val FIRST = "%1\$s"
    private const val SECOND = "%2\$s"
    private const val THIRD = "%3\$s"
}
