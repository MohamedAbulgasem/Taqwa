package world.taqwa.app.widget

import world.taqwa.app.i18n.PrayerNaming

/**
 * The one sentence a prayer widget gives a screen reader (accessibility round 2, spec §6), the twin
 * of [AyahWidgetSpeech]: "Dhuhr in 1 hour, 5 minutes, at 13:42", "Dhuhr in under a minute, at
 * 13:42", or, with no honest countdown ([WidgetCountdown.remainingMinutesAt] is null), "Dhuhr,
 * 13:42". The words are the Prayer screen ring's own (`prayer_a11y_countdown` and `_soon`), which
 * each platform copies into its widget resources and hands in as templates; the duration is the
 * platform's own formatter's, in the widget's language, from [parts]. Before round 2 the cards read
 * as fragments: "Dhuhr in", "1:05" read as a clock time, "13:42".
 *
 * Here in `:widgetcore`, so Glance and WidgetKit say the same sentence. The name is the interface
 * language's own ([PrayerNaming.name], the widget's [WidgetContent.nextPrayerShortName]), as the
 * ring speaks it, never the drawn pair: "Maghrib · المغرب" would be read with its dot and its
 * Arabic by a Latin-script voice.
 */
object PrayerWidgetSpeech {

    /** Whole hours and the minutes past them, the two pieces a platform's duration formatter takes. */
    data class Parts(val hours: Long, val minutes: Long)

    fun parts(remainingMinutes: Long): Parts = Parts(remainingMinutes / 60L, remainingMinutes % 60L)

    /**
     * [template] with its places written in: each `%n$s` (Android's and the Compose resources') and
     * each `%n$@` (an iPhone table's) becomes the nth of [values], wherever it stands, so a language
     * may put the duration before the name (Turkish, Bengali, Urdu). A value goes in as it is and is
     * never filled in turn; a place with no value stays as it is.
     */
    fun fill(template: String, vararg values: String): String =
        PLACE.replace(template) { place ->
            place.groupValues[1].toIntOrNull()?.let { values.getOrNull(it - 1) } ?: place.value
        }

    /**
     * The sentence for the next prayer [name] at [clock]: with [remainingMinutes] null, the name and
     * the time alone, the way the card shows the name without a number; under a minute,
     * [soonTemplate]; otherwise [countdownTemplate], with the caller's [duration] of [parts], asked
     * only then.
     */
    fun sentence(
        name: String,
        clock: String,
        remainingMinutes: Long?,
        countdownTemplate: String,
        soonTemplate: String,
        duration: (Parts) -> String,
    ): String {
        val time = spokenClock(clock)
        return when {
            remainingMinutes == null -> row(name, clock)
            remainingMinutes < 1L -> fill(soonTemplate, name, time)
            else -> fill(countdownTemplate, name, duration(parts(remainingMinutes)), time)
        }
    }

    /**
     * [sentence] followed by the day's [rows] as the medium cards draw them, each "Fajr, 5:10" by
     * its spoken name in [languageTag]'s interface, joined with ". ".
     */
    fun withRows(sentence: String, rows: List<WidgetPrayerRow>, languageTag: String): String =
        (listOf(sentence) + rows.map { row(PrayerNaming.name(it.prayer, languageTag), it.clockTime) }).joinToString(". ")

    /**
     * [withRows] for the list a card draws ([WidgetContent.listRows]): Sunrise after Fajr where
     * [drawsSunrise] says the card draws it, by its spoken name as every row is (widget sunrise,
     * D7); with it not drawn, or none to draw, [withRows] of the rows, word for word.
     */
    fun withList(sentence: String, content: WidgetContent, languageTag: String, drawsSunrise: Boolean): String =
        withRows(sentence, content.listRows(drawsSunrise), languageTag)

    /** [sentence] followed by one more line of a card, "[line], [clock]": the iPhone Lock Screen's "then Isha". */
    fun withLine(sentence: String, line: String, clock: String): String = "$sentence. ${row(line, clock)}"

    private fun row(name: String, clock: String) = "$name, ${spokenClock(clock)}"

    /**
     * The Prayer screen's `isolatedClock` rule: a time that holds anything but digits and a colon (a
     * 12-hour "1:42 PM") goes between a first-strong isolate and its pop, so the sentence around it
     * cannot reorder its pieces and an Urdu sentence never says "PM 1:42". A 24-hour time, in any
     * digits, comes back as it is.
     */
    private fun spokenClock(clock: String): String =
        if (clock.all { it.isDigit() || it == ':' }) clock else "$FIRST_STRONG_ISOLATE$clock$POP_DIRECTIONAL_ISOLATE"

    private val PLACE = Regex("%(\\d+)\\$[s@]")
    private const val FIRST_STRONG_ISOLATE = '\u2068'
    private const val POP_DIRECTIONAL_ISOLATE = '\u2069'
}
