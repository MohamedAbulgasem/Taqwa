package world.taqwa.app.i18n

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCountryCode
import platform.Foundation.NSLocaleLanguageCode
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.NSNumberFormatterPercentStyle
import platform.Foundation.currentLocale
import platform.Foundation.localizedStringForLanguageCode
import platform.Foundation.preferredLanguages

/**
 * `internal`, and taking the locale and the preferred language, so the simulator test can build it
 * for a given locale, as `AndroidPlatformFormatTest` does on Android; the app only ever reaches it
 * through [createPlatformFormat], with the device's own.
 */
internal class IosPlatformFormat(
    private val clockFormat: ClockFormat,
    private val currentLocale: NSLocale = NSLocale.currentLocale,
    preferredLanguage: String = (NSLocale.preferredLanguages.firstOrNull() as? String) ?: "en",
) : PlatformFormat {

    private val plainFormatter = NSNumberFormatter().apply {
        setLocale(currentLocale)
        setNumberStyle(NSNumberFormatterDecimalStyle)
        setUsesGroupingSeparator(false)
    }

    private val percentFormatter = NSNumberFormatter().apply {
        setLocale(currentLocale)
        setNumberStyle(NSNumberFormatterPercentStyle)
        setUsesGroupingSeparator(false)
        setMaximumFractionDigits(0u)
    }

    private val twoDigitFormatter = NSNumberFormatter().apply {
        setLocale(currentLocale)
        setNumberStyle(NSNumberFormatterDecimalStyle)
        setUsesGroupingSeparator(false)
        setMinimumIntegerDigits(2u)
    }

    /**
     * The UI language comes from `preferredLanguages` — that is what decides which `values-ar`
     * strings Compose loads and therefore whether the layout mirrors. But a user whose language
     * list is a bare "ar" still has a region, and the region is what decides the digit set, so
     * the region from `currentLocale` is folded in when the preferred tag carries none. Without
     * this, launching the simulator with `-AppleLanguages "(ar)" -AppleLocale "ar_EG"` would
     * report "ar" and miss the Arabic-Indic default that same device actually formats with.
     */
    private val tag: String = run {
        if (preferredLanguage.contains('-')) {
            preferredLanguage
        } else {
            val region = currentLocale.objectForKey(NSLocaleCountryCode) as? String
            if (region.isNullOrBlank()) preferredLanguage else "$preferredLanguage-$region"
        }
    }

    // The language the names of languages are written in: currentLocale's, the locale languageName
    // looks them up in.
    private val displayLanguage: String? = currentLocale.objectForKey(NSLocaleLanguageCode) as? String

    // The day-period symbols of the *language* locale, not `currentLocale`: the marker is a
    // language question ("pm" in British English, "PM" in American), while the digits above
    // are a region question (spec §1.2).
    private val amPm: Pair<String, String> = NSDateFormatter().run {
        setLocale(NSLocale(localeIdentifier = tag))
        AMSymbol to PMSymbol
    }
    private val markerFirst = TwelveHourClock.markerFirst(tag)

    // Explicitly Gregorian on both the components and the formatter: a user who has switched
    // their iPhone to the Umm al-Qura calendar would otherwise get a Hijri date here, next to the
    // Hijri date the app already prints.
    private val gregorian = NSCalendar.calendarWithIdentifier(NSCalendarIdentifierGregorian)
    private val longDateFormatter = NSDateFormatter().apply {
        setLocale(currentLocale)
        gregorian?.let { setCalendar(it) }
        setLocalizedDateFormatFromTemplate("dMMMMy")
    }

    override fun languageTag(): String = tag

    override fun longDate(date: LocalDate): String {
        val components = NSDateComponents().apply {
            setYear(date.year.toLong())
            setMonth(date.month.number.toLong())
            setDay(date.day.toLong())
        }
        val nsDate = gregorian?.dateFromComponents(components)
            ?: return EnglishPlatformFormat.longDate(date)
        return longDateFormatter.stringFromDate(nsDate)
    }

    override fun localizedDigits(number: Int): String =
        plainFormatter.stringFromNumber(NSNumber(int = number)) ?: number.toString()

    override fun percent(number: Int): String =
        percentFormatter.stringFromNumber(NSNumber(double = number / 100.0)) ?: "${localizedDigits(number)}%"

    // NSLocale returns the name exactly as that locale writes it — lower case in French ("anglais"),
    // for one — rather than titlecasing it for a list row the way Android's own lookup has to. A
    // code Foundation does not know returns null or the code itself, which hands the bundled
    // translations' languages to the English map rather than showing a bare "bn".
    override fun languageName(code: String): String {
        val name = currentLocale.localizedStringForLanguageCode(code)
        if (name.isNullOrBlank() || name.equals(code, ignoreCase = true)) {
            return EnglishPlatformFormat.languageName(code)
        }
        return name
    }

    // The list row's name, since NSLocale already writes each language's own case, with one fix-up:
    // under Malay, Foundation names Malay itself "Bahasa Melayu", the word for language before the
    // name, where Android's CLDR writes "Melayu". The Malay sentences say that word themselves before
    // the name ("dalam bahasa %2$s"), so a name Foundation writes as "Bahasa X" goes in as "X", and
    // the sentence reads "dalam bahasa Melayu", not "dalam bahasa Bahasa Melayu". The list row
    // (languageName) keeps Foundation's "Bahasa Melayu". Indonesian's sentences have the same shape,
    // and Foundation's Indonesian names ("Indonesia", "Melayu") carry no such word, so they pass as
    // they are, as every other language's do.
    override fun languageNameInSentence(code: String): String {
        val name = languageName(code)
        if (displayLanguage != "ms" || !name.startsWith(BAHASA, ignoreCase = true)) return name
        return name.substring(BAHASA.length).trim().ifEmpty { name }
    }

    override fun clockTime(hour: Int, minute: Int): String {
        val m = twoDigitFormatter.stringFromNumber(NSNumber(int = minute)) ?: minute.toString().padStart(2, '0')
        if (clockFormat == ClockFormat.TWENTY_FOUR_HOUR) {
            val h = plainFormatter.stringFromNumber(NSNumber(int = hour)) ?: hour.toString()
            return "$h:$m"
        }
        val (hour12, pm) = twelveHourParts(hour)
        val h = plainFormatter.stringFromNumber(NSNumber(int = hour12)) ?: hour12.toString()
        return TwelveHourClock.render(h, m, if (pm) amPm.second else amPm.first, markerFirst)
    }

    // The watch feed's words (plan 2, Task 1). clockTime above and longDate stay the app's own, in
    // this format's locales; these are in the words locale, which follows the interface language.

    override fun clockFigures(hour: Int, minute: Int): String {
        val h = if (clockFormat == ClockFormat.TWELVE_HOUR) twelveHourParts(hour).first else hour
        val hourText = plainFormatter.stringFromNumber(NSNumber(int = h)) ?: h.toString()
        val minuteText = twoDigitFormatter.stringFromNumber(NSNumber(int = minute)) ?: minute.toString().padStart(2, '0')
        return "$hourText:$minuteText"
    }

    override fun dayPeriods(language: UiLanguage): Pair<String, String> = NSDateFormatter().run {
        setLocale(wordsLocale(language))
        AMSymbol to PMSymbol
    }

    override fun shortWeekday(date: LocalDate, language: UiLanguage): String =
        words("EEE", date, language) ?: super.shortWeekday(date, language)

    override fun shortMonth(date: LocalDate, language: UiLanguage): String =
        words("MMM", date, language) ?: super.shortMonth(date, language)

    override fun longWeekday(date: LocalDate, language: UiLanguage): String =
        words("EEEE", date, language) ?: super.longWeekday(date, language)

    override fun longMonth(date: LocalDate, language: UiLanguage): String =
        words("MMMM", date, language) ?: super.longMonth(date, language)

    private fun wordsLocale(language: UiLanguage): NSLocale =
        NSLocale(localeIdentifier = wordsLocaleTag(tag, language))

    // The Gregorian calendar on both the components and the formatter, as longDate has it, and the
    // format forms (`MMM`, not the stand-alone `LLL`). The date is taken at noon, so a zone whose
    // clocks change at midnight cannot move it to the day before.
    private fun words(pattern: String, date: LocalDate, language: UiLanguage): String? {
        val calendar = gregorian ?: return null
        val components = NSDateComponents().apply {
            setYear(date.year.toLong())
            setMonth(date.month.number.toLong())
            setDay(date.day.toLong())
            setHour(12)
        }
        val nsDate = calendar.dateFromComponents(components) ?: return null
        val formatter = NSDateFormatter().apply {
            setLocale(wordsLocale(language))
            setCalendar(calendar)
            setTimeZone(calendar.timeZone)
            setDateFormat(pattern)
        }
        return formatter.stringFromDate(nsDate)
    }
}

/** Foundation's word for language before a name under Malay ("Bahasa Melayu"), with its space. */
private const val BAHASA = "Bahasa "

actual fun createPlatformFormat(clockFormat: ClockFormat): PlatformFormat = IosPlatformFormat(clockFormat)
