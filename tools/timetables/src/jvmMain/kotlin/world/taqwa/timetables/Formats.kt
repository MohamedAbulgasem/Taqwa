package world.taqwa.timetables

import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate
import world.taqwa.app.hijri.HijriMonthNames
import world.taqwa.app.i18n.DigitGrouping
import world.taqwa.app.i18n.UiLanguage
import java.text.NumberFormat
import java.time.YearMonth
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

/**
 * Every number and date on a city page, formatted the way the app's `AndroidPlatformFormat`
 * formats them for a reader whose phone is set to [language] in [country]: CLDR digits, a 24-hour
 * clock with the hour unpadded and the minute padded, and CLDR's long date with the day unpadded.
 * That is why a Libyan Arabic page reads 5:35 and an Egyptian one ٥:٣٥, as the app does.
 *
 * English is the one exception to "the country's own locale": where CLDR has no English for the
 * country (en-LY does not exist, and Java would quietly fall back to American), the page uses
 * British English, as the rest of the site and the app's `EnglishPlatformFormat` do.
 */
class Formats(val language: String, country: String) {

    val locale: Locale = localeFor(language, country)

    private val plain = NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false }
    private val twoDigits = NumberFormat.getIntegerInstance(locale).apply {
        minimumIntegerDigits = 2
        isGroupingUsed = false
    }
    private val decimalStyle = DecimalStyle.of(locale)

    private val longDateFormatter: DateTimeFormatter = DateTimeFormatter
        .ofPattern(
            DateTimeFormatterBuilder
                .getLocalizedDateTimePattern(FormatStyle.LONG, null, IsoChronology.INSTANCE, locale)
                .replace("dd", "d"),
            locale,
        )
        .withDecimalStyle(decimalStyle)
    private val fullDateFormatter: DateTimeFormatter = DateTimeFormatter
        .ofPattern(
            DateTimeFormatterBuilder
                .getLocalizedDateTimePattern(FormatStyle.FULL, null, IsoChronology.INSTANCE, locale)
                .replace("dd", "d"),
            locale,
        )
        .withDecimalStyle(decimalStyle)
    private val monthYearFormatter = DateTimeFormatter.ofLocalizedPattern("yMMMM")
        .withLocale(locale)
        .withDecimalStyle(decimalStyle)
    private val weekdayFormatter = DateTimeFormatter.ofPattern("EEEE", locale)
    private val weekdayShortFormatter = DateTimeFormatter.ofPattern("EEE", locale)

    private val shortDayFormatter = short("MMMEd") { pattern ->
        when {
            // "Mon 8 Feb" and "সোম, ৮ ফেব": as the sheets print them, and CLDR's older and newer forms part over the comma.
            language == "en" -> pattern.replace("E, d", "E d")
            language == "bn" -> pattern.replace("E d", "E, d")
            else -> pattern
        }
    }
    private val dayMonthFormatter = short("MMMd")
    private val dayMonthYearFormatter = short("yMMMd")

    /** CLDR's own order for [skeleton], with the day unpadded and the month in its short form. */
    private fun short(skeleton: String, change: (String) -> String = { it }): DateTimeFormatter {
        val pattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(skeleton, IsoChronology.INSTANCE, locale)
        return DateTimeFormatter.ofPattern(change(pattern.replace("dd", "d").replace("MMMM", "MMM")), locale).withDecimalStyle(decimalStyle)
    }

    private val uiLanguage = UiLanguage.of(language)

    fun digits(number: Int): String = plain.format(number)

    /** The page's ten digits, zero first: what the page script writes its live countdown in. */
    fun digitSet(): String = (0..9).joinToString("") { plain.format(it) }

    fun clock(hour: Int, minute: Int): String = "${plain.format(hour)}:${twoDigits.format(minute)}"

    /** A date with its day in it: in French the first of a month is "1er", as the app writes it. */
    private fun dated(text: String): String = if (language == "fr") withFrenchFirst(text) else text

    fun longDate(date: LocalDate): String = dated(longDateFormatter.format(date.toJavaLocalDate()))

    /** CLDR's FULL date, day unpadded: the weekday where the language puts it ("25 Eylül 2026 Cuma"). */
    fun fullDate(date: LocalDate): String = dated(fullDateFormatter.format(date.toJavaLocalDate()))

    /** A row's day, short: "Mon 8 Feb", "8 Şub Pzt". */
    fun shortDay(date: LocalDate): String = dated(shortDayFormatter.format(date.toJavaLocalDate()))

    /** From one day to another: "8 Feb – 9 Mar 2027", with both years where they differ. */
    fun dateRange(start: LocalDate, end: LocalDate): String {
        val from = (if (start.year == end.year) dayMonthFormatter else dayMonthYearFormatter).format(start.toJavaLocalDate())
        return dated(from) + (if (language == "fa") " تا " else " – ") + dated(dayMonthYearFormatter.format(end.toJavaLocalDate()))
    }

    fun monthYear(year: Int, month: Int): String = monthYearFormatter.format(YearMonth.of(year, month))

    fun weekday(date: LocalDate): String = weekdayFormatter.format(date.toJavaLocalDate())

    fun weekdayShort(date: LocalDate): String = weekdayShortFormatter.format(date.toJavaLocalDate())

    /**
     * The distance to Makkah exactly as the app writes it (`localizedGroupedKm`): whole kilometres,
     * truncated, each digit in the page's own, grouped by the app's own [DigitGrouping] for the
     * page's locale — so a Turkish page reads 2.916, a French one 2 916 (a narrow no-break space),
     * an Egyptian Arabic one ٢٬٩١٦, as the app does for the same reader.
     */
    fun distance(km: Double): String = DigitGrouping.group(km.toLong(), locale.toLanguageTag(), ::digits)

    /** The Qibla bearing as the app writes it: the degrees truncated, in the page's digits. */
    fun bearing(degrees: Double): String = "${plain.format(degrees.toInt())}°"

    /** "Rabi’ al-Awwal – Rabi’ al-Thani 1448", or with both years when a month spans two. */
    fun hijriSpan(months: List<Pair<Int, Int>>): String {
        val (firstYear, firstMonth) = months.first()
        val (lastYear, lastMonth) = months.last()
        return when {
            months.size == 1 -> "${hijriMonth(firstMonth)} ${plain.format(firstYear)}"
            firstYear == lastYear -> "${hijriMonth(firstMonth)} – ${hijriMonth(lastMonth)} ${plain.format(lastYear)}"
            else -> "${hijriMonth(firstMonth)} ${plain.format(firstYear)} – ${hijriMonth(lastMonth)} ${plain.format(lastYear)}"
        }
    }

    /** CLDR's name for the country in the page language, or CLDR's own short form where the long one is not what readers call it. */
    fun countryName(code: String): String =
        SHORT_COUNTRY_NAMES[code]?.get(language) ?: Locale.of("", code).getDisplayCountry(locale)

    /** The day, the app's own month name, the year: "12 Rabi’ al-Thani 1448", "1er Ramadan 1448". */
    fun hijri(year: Int, month: Int, day: Int): String =
        "${hijriDayMonth(month, day)} ${plain.format(year)}"

    fun hijriDayMonth(month: Int, day: Int): String = dated("${plain.format(day)} ${hijriMonth(month)}")

    fun hijriMonth(month: Int): String = HijriMonthNames.of(month, uiLanguage)

    /** "UTC+2", "UTC+5:30", "UTC−4" (a true minus sign), or just "UTC", in the page's digits. */
    fun utcOffset(totalSeconds: Int): String {
        if (totalSeconds == 0) return "UTC"
        val sign = if (totalSeconds > 0) "+" else "−"
        val hours = abs(totalSeconds) / 3600
        val minutes = abs(totalSeconds) % 3600 / 60
        val tail = if (minutes == 0) "" else ":${twoDigits.format(minutes)}"
        return "UTC$sign${plain.format(hours)}$tail"
    }

    companion object {
        /**
         * The language's own form, no country (ruling R114): the "How Taqwa checks" page belongs to
         * no country, so each language dates every row of its table one way — English in British
         * order, Arabic in Arabic-Indic digits — rather than as a phone in each entry's first city
         * would (Toronto's row read "December 31, 2026" beside London's "31 December 2026").
         */
        fun forLanguage(language: String): Formats = Formats(language, "")

        /** CLDR's long name for PS is "Palestinian Territories" and its equivalents; its short one is the name people use. */
        private val SHORT_COUNTRY_NAMES = mapOf(
            "PS" to mapOf(
                "en" to "Palestine", "ar" to "فلسطين", "fr" to "Palestine", "tr" to "Filistin",
                "id" to "Palestina", "ur" to "فلسطین", "bn" to "ফিলিস্তিন",
            ),
        )

        private val englishWithCountry: Set<Locale> =
            Locale.getAvailableLocales().filter { it.language == "en" && it.country.isNotEmpty() }.toSet()

        private fun localeFor(language: String, country: String): Locale {
            val candidate = Locale.Builder().setLanguage(language).setRegion(country).build()
            if (language == "en" && candidate !in englishWithCountry) return Locale.UK
            return candidate
        }
    }
}
