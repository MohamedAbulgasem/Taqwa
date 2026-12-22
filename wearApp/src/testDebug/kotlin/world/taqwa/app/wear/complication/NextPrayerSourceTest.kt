package world.taqwa.app.wear.complication

import android.os.Parcel
import android.os.Parcelable
import android.support.wearable.complications.ComplicationData as WireComplicationData
import android.util.Log
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.DynamicComplicationText
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import world.taqwa.app.watch.WatchFeed
import world.taqwa.app.watch.WatchRules
import world.taqwa.app.wear.FeedWriteResult
import world.taqwa.app.wear.SampleFeed
import world.taqwa.app.wear.TaqwaWearApp
import world.taqwa.app.wear.TestFeeds
import world.taqwa.app.wear.tile.PhoneFeeds

/**
 * [NextPrayerSource] itself, run on Robolectric's Android at the two API levels it branches on:
 * Wear OS 3's 30, where the system evaluates no dynamic value, and Wear OS 4's 33, where it does
 * (Ruling 74 item 3). `ClockFormTest` holds the pure functions at both levels with the level
 * passed in; this holds the source's own reading of `Build.VERSION.SDK_INT`, in the request's
 * ring and long text and in the picker's preview, so a source that read any other level (33 always,
 * say) fails here and not only on an old watch. It holds the short text's request too, which takes
 * no level and answers alike at both (Ruling 76 item 3).
 *
 * The source answers from the app's feed store, which holds the debug build's sample for today
 * ([SampleFeed.install], the debug build's own), so the answer is a real timeline of ten periods
 * from the clock's now. Each entry is checked against the rules at its own start, the default
 * at the moment before the first entry begins, so no prayer passing during the test can move it.
 *
 * The windows from an adhan to its iqama are held here too. The source reads the clock for itself, so
 * their feeds are moved until the clock's now is inside one ([atAsr]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NextPrayerSourceTest.StoreOnlyApp::class)
class NextPrayerSourceTest {

    /**
     * The app with its store and none of its start's work (the daily nudge, the phone's handshake,
     * the face's refresh), which needs Play services and the watch's system.
     */
    class StoreOnlyApp : TaqwaWearApp() {
        override fun onCreate() {}
    }

    private val app: TaqwaWearApp get() = RuntimeEnvironment.getApplication() as TaqwaWearApp

    /** The source, with the sample called [sample] (`TestFeeds.other`; "" the first) for today. */
    private fun sourceWith(sample: String = ""): Pair<NextPrayerSource, WatchFeed> {
        val json = if (sample.isEmpty()) TestFeeds.sampleJson else TestFeeds.json(TestFeeds.other(sample))
        assertEquals(FeedWriteResult.ACCEPTED, SampleFeed.install(app.filesDir, app.feedStore, System.currentTimeMillis() / 1000, json))
        return Robolectric.buildService(NextPrayerSource::class.java).create().get() to assertNotNull(app.feedStore.changes.value)
    }

    private fun NextPrayerSource.ask(type: ComplicationType): ComplicationDataTimeline =
        assertNotNull(runBlocking { onComplicationRequest(ComplicationRequest(1, type, false)) }, "$type")

    /**
     * Each typed answer of [timeline] with the moment it is checked at: the default at the second
     * before the first entry, the entries at their starts. The empty step's no data is left out.
     */
    private fun answers(timeline: ComplicationDataTimeline): List<Pair<Long, ComplicationData>> {
        val entries = timeline.timelineEntries.toList()
        assertTrue(entries.size >= 10, "${entries.size} entries")
        val all = listOf(entries.first().validity.start.epochSecond - 1 to timeline.defaultComplicationData) +
            entries.map { it.validity.start.epochSecond to it.complicationData }
        return all.filter { (_, data) -> data.type != ComplicationType.NO_DATA }.also { assertTrue(it.size >= 10) }
    }

    /** What [text] shows before the system works it out: its words, or a dynamic one's fallback. */
    private fun words(text: ComplicationText?): String = when (text) {
        null -> error("no text")
        is DynamicComplicationText -> text.fallbackValue.toString()
        else -> text.getTextAt(app.resources, Instant.EPOCH).toString()
    }

    /** What [text] says at [moment] as the system works it out. */
    private fun shown(text: ComplicationText?, moment: Long): String =
        DynamicEvaluator(moment).string(assertIs<DynamicComplicationText>(text).dynamicValue.toDynamicStringProto())

    private fun fieldsAt(feed: WatchFeed, moment: Long): NextPrayerFields =
        assertNotNull(ComplicationFields.nextPrayer(feed, moment), "at $moment")

    // ---- Wear OS 3: the clock form

    @Test
    @Config(sdk = [30])
    fun onWearOsThreeTheRingAndTheLongTextSayThePrayerAndItsTime() {
        for (sample in listOf("", "ar-sa")) {
            val (source, feed) = sourceWith(sample)
            for ((moment, data) in answers(source.ask(ComplicationType.RANGED_VALUE))) {
                val fields = fieldsAt(feed, moment)
                val ring = assertIs<RangedValueComplicationData>(data)
                assertNull(ring.dynamicValue, "a ring below API 33 has no dynamic value, at $moment")
                assertEquals(fields.label, words(ring.title))
                assertEquals(fields.time, words(ring.text))
                assertFalse(ring.contentDescription is DynamicComplicationText, "at $moment")
                assertEquals(ComplicationFields.prayerSpoken(fields), words(ring.contentDescription), "${feed.ui.language} at $moment")
            }
            for ((moment, data) in answers(source.ask(ComplicationType.LONG_TEXT))) {
                val fields = fieldsAt(feed, moment)
                val long = assertIs<LongTextComplicationData>(data)
                assertEquals(fields.label, words(long.title))
                assertFalse(long.text is DynamicComplicationText, "at $moment")
                assertEquals(fields.time, words(long.text), "${feed.ui.language} at $moment")
                assertEquals(ComplicationFields.prayerSpoken(fields), words(long.contentDescription), "${feed.ui.language} at $moment")
            }
        }
    }

    @Test
    @Config(sdk = [30])
    fun onWearOsThreeThePickersPreviewShowsAndSaysTheClockForm() {
        val (source, _) = sourceWith()
        val ring = assertIs<RangedValueComplicationData>(source.getPreviewData(ComplicationType.RANGED_VALUE))
        assertEquals("Asr, 16:10", words(ring.contentDescription))
        val long = assertIs<LongTextComplicationData>(source.getPreviewData(ComplicationType.LONG_TEXT))
        assertEquals("16:10", words(long.text))
        assertEquals("Asr, 16:10", words(long.contentDescription))
        val short = assertIs<ShortTextComplicationData>(source.getPreviewData(ComplicationType.SHORT_TEXT))
        assertEquals("Asr, 16:10", words(short.contentDescription))
    }

    @Test
    @Config(sdk = [30], qualifiers = "ar")
    fun anArabicWatchsPreviewIsJoinedByTheArabicComma() {
        val (source, _) = sourceWith()
        val long = assertIs<LongTextComplicationData>(source.getPreviewData(ComplicationType.LONG_TEXT))
        assertEquals("العصر، 16:10", words(long.contentDescription))
        val short = assertIs<ShortTextComplicationData>(source.getPreviewData(ComplicationType.SHORT_TEXT))
        assertEquals("العصر، 16:10", words(short.contentDescription))
    }

    // ---- Wear OS 4: the countdown, as before

    @Test
    @Config(sdk = [33])
    fun onWearOsFourTheRingAndTheLongTextCountDown() {
        for (sample in listOf("", "ar-sa")) {
            val (source, feed) = sourceWith(sample)
            for ((moment, data) in answers(source.ask(ComplicationType.RANGED_VALUE))) {
                val fields = fieldsAt(feed, moment)
                val ring = assertIs<RangedValueComplicationData>(data)
                assertNotNull(ring.dynamicValue, "a ring from API 33 moves by itself, at $moment")
                assertEquals(fields.time, words(ring.text))
                assertEquals(
                    WatchRules.spokenCountdown(feed, fields.name, fields.spokenTime, fields.endAt - moment),
                    shown(ring.contentDescription, moment),
                    "${feed.ui.language} at $moment",
                )
            }
            for ((moment, data) in answers(source.ask(ComplicationType.LONG_TEXT))) {
                val fields = fieldsAt(feed, moment)
                val long = assertIs<LongTextComplicationData>(data)
                assertEquals(WatchRules.countdown(feed, fields.endAt - moment), shown(long.text, moment), "${feed.ui.language} at $moment")
                assertEquals(
                    WatchRules.spokenCountdown(feed, fields.name, fields.spokenTime, fields.endAt - moment),
                    shown(long.contentDescription, moment),
                )
            }
        }
    }

    @Test
    @Config(sdk = [33])
    fun onWearOsFourThePickersPreviewCountsDown() {
        val (source, _) = sourceWith()
        val ring = assertIs<RangedValueComplicationData>(source.getPreviewData(ComplicationType.RANGED_VALUE))
        assertEquals("Asr, 16:10, in 1 h 12 min", words(ring.contentDescription))
        val long = assertIs<LongTextComplicationData>(source.getPreviewData(ComplicationType.LONG_TEXT))
        assertEquals("in 1 h 12 min", words(long.text))
        assertEquals("Asr, 16:10, in 1 h 12 min", words(long.contentDescription))
        val short = assertIs<ShortTextComplicationData>(source.getPreviewData(ComplicationType.SHORT_TEXT))
        assertEquals("Asr, 16:10", words(short.contentDescription))
    }

    // ---- The short text, the same two words and the same line at both levels (Ruling 76 item 3)

    @Test
    @Config(sdk = [30])
    fun onWearOsThreeTheShortTextSaysThePrayerAndItsTime() = assertShortTextSaysThePrayerAndItsTime()

    @Test
    @Config(sdk = [33])
    fun onWearOsFourTheShortTextSaysThePrayerAndItsTime() = assertShortTextSaysThePrayerAndItsTime()

    private fun assertShortTextSaysThePrayerAndItsTime() {
        for (sample in listOf("", "ar-sa")) {
            val (source, feed) = sourceWith(sample)
            for ((moment, data) in answers(source.ask(ComplicationType.SHORT_TEXT))) {
                val fields = fieldsAt(feed, moment)
                val short = assertIs<ShortTextComplicationData>(data)
                assertEquals(fields.label, words(short.title))
                assertEquals(fields.time, words(short.text))
                assertFalse(short.contentDescription is DynamicComplicationText, "at $moment")
                assertEquals(ComplicationFields.prayerSpoken(fields), words(short.contentDescription), "${feed.ui.language} at $moment")
            }
        }
    }

    // ---- From an adhan to its iqama, while the phone rings it (the iqama countdown design of 22 December 2026)

    private val types = listOf(ComplicationType.RANGED_VALUE, ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT)

    /** [feed] moved so that [now] is [into] seconds after the adhan of its Sunday's Asr, whose iqama is ten minutes on. */
    private fun atAsr(feed: WatchFeed, into: Long, now: Long = System.currentTimeMillis() / 1000): WatchFeed =
        TestFeeds.moved(feed, now - into - TestFeeds.at(0, 16, 10))

    private fun store(feed: WatchFeed) = assertEquals(FeedWriteResult.ACCEPTED, app.feedStore.write(TestFeeds.json(feed)))

    /** The source with the sample called [sample] stored as a phone that rings the iqama sends it, three minutes into Asr's window. */
    private fun sourceInAWindow(sample: String = ""): Pair<NextPrayerSource, WatchFeed> {
        val feed = atAsr(TestFeeds.withIqama(if (sample.isEmpty()) TestFeeds.sample else TestFeeds.other(sample)), into = 180)
        store(feed)
        return Robolectric.buildService(NextPrayerSource::class.java).create().get() to feed
    }

    /**
     * The bytes the library sends the system of this timeline, after its own check of it, both as its
     * update path has them: on a watch a timeline that fails the check ends the app's process there
     * (`ComplicationTimelines`). They are internal to the library, so they are called by the names it
     * compiles them to, through method handles: listing the class's methods would load a class of the
     * watch's own system, which a computer has not got.
     */
    private fun ComplicationDataTimeline.sentBytes(): Int {
        fun library(name: String, returns: Class<*>): Any? = MethodHandles.publicLookup()
            .findVirtual(javaClass, "$name\$watchface_complications_data_source", MethodType.methodType(returns))
            .invokeWithArguments(this)
        library("validate", Void.TYPE)
        val parcel = Parcel.obtain()
        return try {
            (library("asWireComplicationData", WireComplicationData::class.java) as Parcelable).writeToParcel(parcel, 0)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }

    /** What [data], an entry of a window, shows and says at [moment] in it: the iqama's row of the design's table. */
    private fun assertCountsToTheIqama(data: ComplicationData, feed: WatchFeed, moment: Long) {
        val window = assertNotNull(ComplicationFields.iqama(feed, moment), "at $moment")
        val rule = assertNotNull(WatchRules.iqama(feed, moment))
        val at = "${feed.ui.language}, ${data.type} at $moment"
        val said = when (data) {
            is RangedValueComplicationData -> {
                assertEquals(window.label, words(data.title), at)
                assertEquals(WatchRules.iqamaMinutes(feed, rule.secondsLeft), shown(data.text, moment), at)
                assertEquals(window.rangeStart to window.rangeEnd, data.min to data.max, at)
                val value = DynamicEvaluator(moment).float(assertNotNull(data.dynamicValue, at).toDynamicFloatProto())
                assertEquals(window.rangeNow, value, 2e-3f, at)
                assertTrue(data.value in data.min..data.max, "$at: ${data.value} before the system has worked it out")
                data.contentDescription
            }
            is ShortTextComplicationData -> {
                assertEquals(window.label, words(data.title), at)
                assertEquals(WatchRules.iqamaMinutes(feed, rule.secondsLeft), shown(data.text, moment), at)
                data.contentDescription
            }
            is LongTextComplicationData -> {
                assertEquals(window.title, words(data.title), at)
                assertEquals(WatchRules.countdown(feed, rule.secondsLeft), shown(data.text, moment), at)
                data.contentDescription
            }
            else -> error("$at is $data")
        }
        assertEquals(WatchRules.spokenIqama(feed, rule.prayer, rule.secondsLeft), shown(said, moment), at)
    }

    /** What [data], any other entry, shows and says at [moment]: the prayer's row, as in every timeline of a phone that rings none. */
    private fun assertCountsToThePrayer(data: ComplicationData, feed: WatchFeed, moment: Long) {
        val fields = fieldsAt(feed, moment)
        val at = "${feed.ui.language}, ${data.type} at $moment"
        val spoken = WatchRules.spokenCountdown(feed, fields.name, fields.spokenTime, fields.endAt - moment)
        when (data) {
            is RangedValueComplicationData -> {
                assertEquals(fields.label to fields.time, words(data.title) to words(data.text), at)
                assertEquals(fields.dialStart to fields.dialEnd, data.min to data.max, at)
                val value = DynamicEvaluator(moment).float(assertNotNull(data.dynamicValue, at).toDynamicFloatProto())
                assertEquals(fields.dialNow, value, 1e-3f, at)
                assertEquals(spoken, shown(data.contentDescription, moment), at)
            }
            is ShortTextComplicationData -> {
                assertEquals(fields.label to fields.time, words(data.title) to words(data.text), at)
                assertEquals(ComplicationFields.prayerSpoken(fields), words(data.contentDescription), at)
            }
            is LongTextComplicationData -> {
                assertEquals(fields.label, words(data.title), at)
                assertEquals(WatchRules.countdown(feed, fields.endAt - moment), shown(data.text, moment), at)
                assertEquals(spoken, shown(data.contentDescription, moment), at)
            }
            else -> error("$at is $data")
        }
    }

    @Test
    @Config(sdk = [33])
    fun fromAnAdhanToItsIqamaTheThreeTypesCountToTheIqama() {
        val (source, feed) = sourceInAWindow()
        // Asr's window as the design's table has it, seven minutes before the iqama and in the last
        // minute, out of the one entry the face keeps for all ten.
        val iqama = assertNotNull(ComplicationFields.iqama(feed, System.currentTimeMillis() / 1000)).iqamaAt
        val ring = assertIs<RangedValueComplicationData>(source.ask(ComplicationType.RANGED_VALUE).defaultComplicationData)
        assertEquals(listOf("IQAMA", "7 min", "1 min"), listOf(words(ring.title), shown(ring.text, iqama - 420), shown(ring.text, iqama - 30)))
        assertEquals(10_217f to 10_227f, ring.min to ring.max)
        val value = assertNotNull(ring.dynamicValue).toDynamicFloatProto()
        assertEquals(10_224f, DynamicEvaluator(iqama - 420).float(value), 1e-3f)
        assertEquals(10_217f, DynamicEvaluator(iqama).float(value), 0f)
        assertEquals("Asr iqama in 7 minutes", shown(ring.contentDescription, iqama - 420))
        val short = assertIs<ShortTextComplicationData>(source.ask(ComplicationType.SHORT_TEXT).defaultComplicationData)
        assertEquals(listOf("IQAMA", "7 min", "1 min"), listOf(words(short.title), shown(short.text, iqama - 420), shown(short.text, iqama - 30)))
        assertEquals("Asr iqama in 7 minutes", shown(short.contentDescription, iqama - 420))
        val long = assertIs<LongTextComplicationData>(source.ask(ComplicationType.LONG_TEXT).defaultComplicationData)
        assertEquals(listOf("ASR IQAMA", "in 7 min", "in under a minute"), listOf(words(long.title), shown(long.text, iqama - 420), shown(long.text, iqama - 30)))
        assertEquals("Asr iqama in under a minute", shown(long.contentDescription, iqama - 30))
        // Before the system has worked them out, the slot shows and says the same words as they stood
        // when the source was asked, some seconds after the third minute.
        assertTrue(words(ring.text) in setOf("7 min", "6 min"), words(ring.text))
        assertTrue(words(long.text) in setOf("in 7 min", "in 6 min"), words(long.text))
        assertTrue(words(short.contentDescription) in setOf("Asr iqama in 7 minutes", "Asr iqama in 6 minutes"), words(short.contentDescription))
    }

    @Test
    @Config(sdk = [33])
    fun everyWindowIsAnEntryOfItsOwnAndEveryOtherEntryIsThePrayers() {
        for (sample in listOf("", "ar-sa", "ar-ly12")) {
            val (source, feed) = sourceInAWindow(sample)
            for (type in types) {
                val timeline = source.ask(type)
                timeline.sentBytes()
                var windows = 0
                val entries = timeline.timelineEntries.toList()
                val spans = listOf(entries.first().validity.start.epochSecond - 60 to entries.first().validity.start.epochSecond) +
                    entries.map { it.validity.start.epochSecond to it.validity.end.epochSecond }
                val all = listOf(timeline.defaultComplicationData) + entries.map { it.complicationData }
                assertEquals(23, all.size, "$type")
                for ((data, span) in all.dropLast(1).zip(spans)) {
                    val (from, until) = span
                    val window = ComplicationFields.iqama(feed, from) != null
                    if (window) windows++
                    for (moment in listOf(from, from + 59, (from + until) / 2, until - 1)) {
                        if (window) assertCountsToTheIqama(data, feed, moment) else assertCountsToThePrayer(data, feed, moment)
                    }
                }
                assertEquals(10, windows, "$type")
            }
        }
    }

    @Test
    @Config(sdk = [33])
    fun aWindowAskedAMinuteBeforeItBeginsSaysTheMinutesItBeginsWith() {
        // As the system asks it for the first minute of a watch with the wrist down: held to the minutes the
        // entry begins with (CountdownExpressionTest), out of the seconds the source counts. They are the
        // words the slot has before the system works any out. The first window is under way when the source
        // is asked, and begins with the 7 minutes left and not with its 10.
        for (sample in listOf("", "ar-sa")) {
            val (source, feed) = sourceInAWindow(sample)
            for (type in types) {
                val asked = System.currentTimeMillis() / 1000
                val timeline = source.ask(type)
                // The last entry is the empty one, which begins at an adhan too.
                val windows = listOf(asked to timeline.defaultComplicationData) +
                    timeline.timelineEntries.toList().dropLast(1).map { it.validity.start.epochSecond to it.complicationData }
                        .filter { (from, _) -> ComplicationFields.iqama(feed, from) != null }
                assertEquals(10, windows.size, "$type")
                for ((from, data) in windows) {
                    val texts = when (data) {
                        is RangedValueComplicationData -> listOf(data.text, data.contentDescription)
                        is ShortTextComplicationData -> listOf(data.text, data.contentDescription)
                        is LongTextComplicationData -> listOf(data.text, data.contentDescription)
                        else -> error("$data")
                    }
                    assertEquals(texts.map { words(it) }, texts.map { shown(it, from - 60) }, "${feed.ui.language}, $type at $from")
                }
            }
        }
    }

    @Test
    @Config(sdk = [30])
    fun onWearOsThreeThereIsNoWindow() {
        // Its system could not count to an iqama, so the clock form stays at every instant of a day:
        // each answer is, entry for entry, the one of the same feed from a phone that rings none.
        val plain = TestFeeds.sample
        val source = Robolectric.buildService(NextPrayerSource::class.java).create().get()
        for (into in listOf(-60L, 0L, 180L, 599L, 600L) + (3_600L..86_400L step 3_400L)) {
            for (type in types) {
                val now = System.currentTimeMillis() / 1000
                store(atAsr(plain, into, now))
                val before = source.ask(type)
                store(atAsr(TestFeeds.withIqama(plain), into, now))
                val after = source.ask(type)

                assertEquals(before.timelineEntries.toList(), after.timelineEntries.toList(), "$type, $into s after Asr's adhan")
                assertEquals(shownAndSaid(before.defaultComplicationData), shownAndSaid(after.defaultComplicationData), "$type, $into s after Asr's adhan")
            }
        }
    }

    /** All that [data] shows and says as it stands, apart from the ring's own place, which moves with the second it was asked in. */
    private fun shownAndSaid(data: ComplicationData): List<Any?> = when (data) {
        is RangedValueComplicationData -> {
            assertNull(data.dynamicValue)
            listOf(words(data.title), words(data.text), data.min, data.max, words(data.contentDescription))
        }
        is ShortTextComplicationData -> listOf(words(data.title), words(data.text), words(data.contentDescription))
        is LongTextComplicationData -> listOf(words(data.title), words(data.text), words(data.contentDescription))
        else -> error("$data")
    }

    @Test
    @Config(sdk = [33])
    fun theNextFeedEndsOrMovesTheWindowUnderWayAtOnce() {
        // The reminder is turned off, or its minutes changed, while a window is on the wrist (Review
        // Focus 3). The feed the phone then sends is all the source goes by.
        val (source, feed) = sourceInAWindow()
        for (type in types) assertCountsToTheIqama(source.ask(type).defaultComplicationData, feed, System.currentTimeMillis() / 1000)

        // Off: neither the words nor the times. No entry of any type is a window any more.
        val off = feed.copy(ui = feed.ui.copy(iqama = null), days = feed.days.map { it.copy(iqama = null) })
        store(off)
        for (type in types) {
            val timeline = source.ask(type)
            assertEquals(13, timeline.timelineEntries.size + 1, "$type")
            for ((moment, data) in answers(timeline)) assertCountsToThePrayer(data, off, moment)
        }
        // Later: the window runs on to the new iqama.
        val later = atAsr(TestFeeds.withIqama(TestFeeds.sample, everyPrayer = 20), into = 200)
        store(later)
        for (type in types) {
            val timeline = source.ask(type)
            assertEquals(later.days[1].times.asr + 1_200, timeline.timelineEntries.first().validity.start.epochSecond, "$type")
            assertCountsToTheIqama(timeline.defaultComplicationData, later, System.currentTimeMillis() / 1000)
        }
        // Sooner than now: it is over, and the ring is the prayer's again.
        val sooner = atAsr(TestFeeds.withIqama(TestFeeds.sample, everyPrayer = 2), into = 220)
        store(sooner)
        for (type in types) {
            val timeline = source.ask(type)
            assertCountsToThePrayer(timeline.defaultComplicationData, sooner, timeline.timelineEntries.first().validity.start.epochSecond - 1)
        }
    }

    @Test
    @Config(sdk = [33])
    fun theLongestTimelineIsSmallEnoughToSendInEveryLanguage() {
        // The system is sent a timeline whole, and every type of every slot its own. The longest is
        // asked for inside a window, 23 steps, and its longest words are the long text's.
        for (phone in PhoneFeeds.ALL) {
            for (gap in listOf(null, 30)) {
                store(atAsr(PhoneFeeds.localised(TestFeeds.withIqama(TestFeeds.sample, gap), phone), into = 60))
                val source = Robolectric.buildService(NextPrayerSource::class.java).create().get()
                for (type in types) {
                    val bytes = source.ask(type).sentBytes()
                    assertTrue(bytes in 10_000 until 200_000, "$phone, $type: $bytes bytes")
                }
            }
        }
    }

    // ---- The sources' log line, at the source's own call (Ruling 72 item 2)

    @Test
    @Config(sdk = [30])
    fun theSourceLogsWhereItsTimelineEndsOnlyWhileItsTagIsEnabled() {
        val (source, _) = sourceWith()
        fun lines() = ShadowLog.getLogsForTag(COMPLICATION_TAG).filter { "last until" in it.msg }
        // As on a watch where nothing was set: Log.isLoggable(tag, DEBUG) is false.
        assertFalse(Log.isLoggable(COMPLICATION_TAG, Log.DEBUG))
        source.ask(ComplicationType.RANGED_VALUE)
        assertEquals(emptyList(), lines().map { it.msg })
        // setprop log.tag.TaqwaComplications DEBUG: the next answer writes its line, at Log.d.
        ShadowLog.setLoggable(COMPLICATION_TAG, Log.DEBUG)
        source.ask(ComplicationType.RANGED_VALUE)
        val line = lines().single()
        assertEquals(Log.DEBUG, line.type)
        assertTrue(line.msg.startsWith("next prayer, RANGED_VALUE: "), line.msg)
    }
}
