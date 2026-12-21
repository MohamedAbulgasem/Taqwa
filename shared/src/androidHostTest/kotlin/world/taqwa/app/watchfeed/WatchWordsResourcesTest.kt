package world.taqwa.app.watchfeed

import org.w3c.dom.Element
import world.taqwa.app.domain.ObligatoryPrayers
import world.taqwa.app.i18n.PrayerNaming
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.watch.WatchPrayer
import world.taqwa.app.watch.of
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The watch's words against the phone's own strings, read straight from the Compose resources:
 * `WatchWords` is plain Kotlin, for a boot receiver with no composition, so it is kept in step with
 * the files here, as `PrayerNaming` is with the prayer names.
 */
class WatchWordsResourcesTest {

    /** Each `values*` directory of the Compose resources, with the interface language it holds. */
    private val directories: List<Pair<String, UiLanguage>> =
        listOf("", "-ar", "-fr", "-tr", "-id", "-in", "-ur", "-bn", "-fa", "-ms", "-hi").map { suffix ->
            "values$suffix" to UiLanguage.of(suffix.removePrefix("-").ifEmpty { "en" })
        }

    private fun resources(): File {
        val moduleRelative = File("src/commonMain/composeResources")
        return if (moduleRelative.exists()) moduleRelative else File("shared/src/commonMain/composeResources")
    }

    private fun strings(directory: String): Element {
        val file = File(resources(), "$directory/strings.xml")
        assertTrue(file.exists(), "no $file")
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
    }

    private fun Element.string(name: String): String? {
        val nodes = getElementsByTagName("string")
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as Element
            if (e.getAttribute("name") == name) return e.textContent
        }
        return null
    }

    private fun Element.pluralItems(name: String): Map<String, String>? {
        val nodes = getElementsByTagName("plurals")
        for (i in 0 until nodes.length) {
            val e = nodes.item(i) as Element
            if (e.getAttribute("name") != name) continue
            val items = e.getElementsByTagName("item")
            return (0 until items.length).associate {
                val item = items.item(it) as Element
                item.getAttribute("quantity") to item.textContent
            }
        }
        return null
    }

    @Test
    fun jumuahIsThePrayerScreensWord() {
        for ((directory, language) in directories) {
            assertEquals(strings(directory).string("prayer_jumuah"), WatchWords.jumuah(language), directory)
        }
    }

    /**
     * Ruling 60 item 4, as the native review settled it (plan 5 Task 11): the two watches' hints
     * name the tap with the phone's own word, the one its tasbeeh hint (`tasbeeh_hint`) uses.
     * `WatchWordsTest.theTwoWatchesHintsNameTheTapAlike` holds the two hints alike; this holds
     * their word to the phone's, in each language.
     */
    @Test
    fun theWatchesTapIsThePhonesOwnWord() {
        val or = mapOf(
            UiLanguage.ENGLISH to " or ", UiLanguage.ARABIC to " أو ", UiLanguage.FRENCH to " ou ",
            UiLanguage.TURKISH to " veya ", UiLanguage.INDONESIAN to " atau ", UiLanguage.URDU to " یا ",
            UiLanguage.BENGALI to " বা ", UiLanguage.PERSIAN to " یا ", UiLanguage.MALAY to " atau ",
            UiLanguage.HINDI to " या ",
        )
        for ((directory, language) in directories) {
            val words = WatchWords.screens(language)
            val hint = assertNotNull(strings(directory).string("tasbeeh_hint"), "$directory tasbeeh_hint")
            for (watchHint in listOf(words.bezelHint, words.crownHint)) {
                val tap = watchHint.substringAfterLast(or.getValue(language), missingDelimiterValue = "")
                assertTrue(
                    tap.isNotEmpty() && hint.contains(tap, ignoreCase = true),
                    "$directory: '$watchHint' names the tap apart from the phone's '$hint'",
                )
            }
        }
    }

    /**
     * The tasbeeh's six spoken phrases (accessibility round 2, spec §1) are one set of words on the
     * phone and on both watches: the phone's resources hold what `WatchWords` has carried since the
     * watches' native review read them as drafts (plan 5 Task 11), so a watch counting beside the
     * phone says what the phone says, and the feed can read them from the resources without a word
     * changing.
     */
    @Test
    fun theTasbeehsSpokenPhrasesAreTheWatchesOwn() {
        for ((directory, language) in directories) {
            val xml = strings(directory)
            val words = WatchWords.screens(language)
            val phrases = mapOf(
                "tasbeeh_a11y_count" to words.countSpoken,
                "tasbeeh_a11y_next" to words.nextSpoken,
                "tasbeeh_a11y_set_complete" to words.setCompleteSpoken,
                "tasbeeh_a11y_round" to words.roundSpoken,
                "tasbeeh_a11y_name_round" to words.nameRoundSpoken,
                "tasbeeh_a11y_count_action" to words.countAction,
            )
            for ((name, watch) in phrases) {
                assertEquals(watch, xml.string(name), "$directory $name")
            }
        }
    }

    /**
     * The Qibla's turns (accessibility round 2, spec §2) are one set of words on the phone and on
     * both watches, as the tasbeeh's phrases are: at every 15-degree step a turn can take, the
     * phone's plural gives the phrase `WatchWords` carries for it since the watches' native review
     * (plan 5 Task 11), Arabic's few (105, درجات) and its other steps (درجة) included.
     */
    @Test
    fun theQiblasSpokenTurnsAreTheWatchesOwn() {
        for ((directory, language) in directories) {
            val xml = strings(directory)
            val words = WatchWords.screens(language)
            for ((name, runs) in listOf("qibla_a11y_turn_right" to words.turnRight, "qibla_a11y_turn_left" to words.turnLeft)) {
                val items = assertNotNull(xml.pluralItems(name), "$directory $name")
                for (degrees in 15..180 step 15) {
                    val watch = runs.first { degrees <= it.upTo }.phrase
                    val category = stepCategory(language, degrees)
                    assertEquals(watch, items[category], "$directory $name at $degrees degrees ($category)")
                }
            }
        }
    }

    /**
     * CLDR's cardinal category for a turn's [degrees], 15 to 180: Arabic's many for 11–99 (mod 100)
     * and few for 3–10, so 105 alone is few; Indonesian and Malay have only other; and every other
     * language the app ships says other for any number above 1.
     */
    private fun stepCategory(language: UiLanguage, degrees: Int): String = when (language) {
        UiLanguage.ARABIC -> when (degrees % 100) {
            in 3..10 -> "few"
            in 11..99 -> "many"
            else -> "other"
        }
        else -> "other"
    }

    @Test
    fun everyLanguageHasTheSpokenWords() {
        for ((directory, _) in directories) {
            val xml = strings(directory)
            val countdown = assertNotNull(xml.string("prayer_a11y_countdown"), "$directory prayer_a11y_countdown")
            for (place in listOf("%1\$s", "%2\$s", "%3\$s")) {
                assertTrue(countdown.contains(place), "$directory prayer_a11y_countdown: $countdown")
            }
            for (name in listOf("prayer_a11y_countdown_soon", "duration_hours_minutes")) {
                val text = assertNotNull(xml.string(name), "$directory $name")
                assertTrue(text.contains("%1\$s") && text.contains("%2\$s"), "$directory $name: $text")
            }
            for (name in listOf("a11y_hours", "a11y_minutes")) {
                val items = assertNotNull(xml.pluralItems(name), "$directory $name")
                val other = assertNotNull(items["other"], "$directory $name has no other item")
                assertTrue(other.contains("%1\$s"), "$directory $name other: $other")
            }
        }
    }

    /**
     * What a screen reader hears on the way to an iqama (the iqama countdown's design of
     * 22 December 2026) is the Prayer screen's own sentence for the next prayer, and its
     * under-a-minute form, up to the comma before the clock time: an iqama is some minutes after the
     * adhan and never a time of its own.
     */
    @Test
    fun theSpokenIqamaIsThePrayerScreensSentenceUpToItsClockTime() {
        fun upToTheClock(sentence: String, clock: String): String {
            val before = sentence.substringBefore(clock)
            return before.substring(0, before.indexOfLast { it == ',' || it == ARABIC_COMMA })
        }
        for ((directory, language) in directories) {
            val xml = strings(directory)
            val words = WatchWords.iqama(language)
            val countdown = assertNotNull(xml.string("prayer_a11y_countdown"), directory)
            val soon = assertNotNull(xml.string("prayer_a11y_countdown_soon"), directory)
            assertEquals(upToTheClock(countdown, clock = "%3\$s"), words.spokenIn, "$directory prayer_a11y_countdown")
            assertEquals(upToTheClock(soon, clock = "%2\$s"), words.spokenSoon, "$directory prayer_a11y_countdown_soon")
        }
    }

    /** The label is the word the phone's own Iqama reminder is named with (`notifications_iqama`), its capital apart. */
    @Test
    fun theIqamasLabelIsThePhonesOwnWord() {
        for ((directory, language) in directories) {
            val label = WatchWords.iqama(language).label
            val reminder = assertNotNull(strings(directory).string("notifications_iqama"), "$directory notifications_iqama")
            assertTrue(reminder.contains(label, ignoreCase = true), "$directory: '$label' is not in the reminder's name, '$reminder'")
        }
    }

    /**
     * Each prayer's phrase names its own prayer as every other line on the watch does
     * ([PrayerNaming]), Arabic's with its article, and Bengali's with the genitive after it; and it
     * names the iqama with the label's word, which in Arabic leaves its article to the prayer.
     */
    @Test
    fun everyIqamaPhraseNamesItsPrayer() {
        for (language in UiLanguage.entries) {
            val words = WatchWords.iqama(language)
            val iqama = if (language == UiLanguage.ARABIC) words.label.removePrefix("ال") else words.label
            for (prayer in ObligatoryPrayers) {
                val phrase = words.of(WatchPrayer.valueOf(prayer.name))
                val name = PrayerNaming.name(prayer, language.code)
                val named = if (language == UiLanguage.BENGALI) phrase.startsWith(name) else name in phrase
                assertTrue(named, "${language.code} $prayer: '$phrase' does not name '$name'")
                assertTrue(phrase.contains(iqama, ignoreCase = true), "${language.code} $prayer: '$phrase' has not '$iqama'")
            }
        }
    }

    /**
     * The minutes a small slot writes alone are the number and the unit out of the language's own
     * countdown, whole: what the countdown has before or after them stands apart, by a space.
     */
    @Test
    fun theIqamasMinutesAreTheCountdownsOwnUnit() {
        for (language in UiLanguage.entries) {
            val minutes = WatchWords.iqama(language).minutes
            val countdown = WatchWords.countdown(language).minutes
            assertTrue(minutes in countdown, "${language.code}: '$minutes' is not in '$countdown'")
            val rest = listOf(countdown.substringBefore(minutes).reversed(), countdown.substringAfter(minutes))
            assertTrue(rest.all { it.isEmpty() || it.startsWith(' ') }, "${language.code}: '$minutes' is a part of a word of '$countdown'")
        }
    }

    /**
     * Compose Multiplatform picks `values-<language>` for a phone in that language and `values`
     * when it has none, so a phone on [tag], whatever its digits' extension, shows the app in the
     * language `UiLanguage.of(tag)` names: the language Task 2's forms and Task 3's size test build
     * each tag in. The language is read both as the tag spells it and as Java's `Locale` does,
     * which still spells Indonesian `in` on some runtimes (hence the twins `values-id` and
     * `values-in`).
     */
    @Test
    fun everyNamedTagResolvesAsUiLanguageOfIt() {
        for (tag in PhoneTags.TAGS + PhoneTags.FALLBACK_TAGS) {
            val expected = UiLanguage.of(tag).code
            for (t in PhoneTags.numberingTags(tag)) {
                val spellings = setOf(
                    t.substringBefore('-').substringBefore('_').lowercase(),
                    Locale.forLanguageTag(t).language,
                )
                for (language in spellings) {
                    val directory = "values-$language".takeIf { File(resources(), it).isDirectory } ?: "values"
                    assertEquals(expected, strings(directory).string("ui_language"), "$t as $language: $directory")
                }
            }
        }
    }

    private companion object {
        val ARABIC_COMMA = Char(0x060C)
    }
}
