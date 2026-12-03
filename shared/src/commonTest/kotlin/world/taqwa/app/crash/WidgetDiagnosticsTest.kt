package world.taqwa.app.crash

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest

class WidgetDiagnosticsTest {
    private val now = Instant.parse("2026-11-29T18:00:00Z")

    // Home screen apps as Android names them: Pixel's is the longest known, Samsung's the commonest.
    private val pixel = "com.google.android.apps.nexuslauncher"
    private val samsung = "com.sec.android.app.launcher"
    private val miui = "com.miui.home"

    private val prayer4x2 = PlacedWidget("prayer", 396, 252, WidgetCard.TWO_COLUMN)
    private val next2x2 = PlacedWidget("next", 190, 251, WidgetCard.STACKED)
    private val ayah4x2 = PlacedWidget("ayah", 396, 252)

    private fun line(state: WidgetState) = WidgetDiagnostics.line(state, now)

    /** A widget as the line names it: its name, its cell and its card, or its family. */
    private fun named(widget: PlacedWidget) = listOfNotNull(
        widget.name,
        if (widget.widthDp != null && widget.heightDp != null) "${widget.widthDp}x${widget.heightDp}" else null,
        widget.card?.word,
        widget.family,
    ).joinToString(" ")

    @Test
    fun eachWidgetIsItsNameItsPortraitCellAndItsCardThenTheHomeScreenApp() {
        assertEquals(
            "widgets: prayer 396x252 2col, next 190x251 stack, ayah 396x252, home: com.miui.home",
            line(WidgetState(listOf(prayer4x2, next2x2, ayah4x2), home = miui)),
        )
    }

    @Test
    fun eachCardHasItsWordAndTheRowsAreNotAmongThem() {
        assertEquals("widgets: prayer 396x252 2col", line(WidgetState(listOf(prayer4x2))))
        assertEquals("widgets: next 190x251 stack", line(WidgetState(listOf(next2x2))))
        assertEquals("widgets: next 60x118 cell", line(WidgetState(listOf(PlacedWidget("next", 60, 118, WidgetCard.SINGLE_CELL)))))
        assertEquals("widgets: prayer 598x58 strip", line(WidgetState(listOf(PlacedWidget("prayer", 598, 58, WidgetCard.STRIP)))))
        // Six rows are drawn only with Show sunrise on, a setting of the person's own, so the
        // two-column card's word is the same with five rows or six.
        assertEquals(listOf("2col", "stack", "cell", "strip"), WidgetCard.entries.map { it.word })
    }

    @Test
    fun anIphoneWidgetIsItsNameAndItsFamily() {
        assertEquals(
            "widgets: prayer small, prayer medium, ayah large, lock rectangular",
            line(
                WidgetState(
                    listOf(
                        PlacedWidget("prayer", family = "small"),
                        PlacedWidget("prayer", family = "medium"),
                        PlacedWidget("ayah", family = "large"),
                        PlacedWidget("lock", family = "rectangular"),
                    ),
                ),
            ),
        )
    }

    @Test
    fun noWidgetPlacedIsNone() {
        assertEquals("widgets: none", line(WidgetState(emptyList())))
        assertEquals("widgets: none, home: com.sec.android.app.launcher", line(WidgetState(emptyList(), home = samsung)))
    }

    @Test
    fun moreWidgetsThanFitEndTheListWithTheirCountAndTheLineDoesNotGrow() {
        // Samsung's home app leaves room for both prayer widgets...
        assertEquals(
            "widgets: prayer 396x252 2col, next 190x251 stack, home: com.sec.android.app.launcher",
            line(WidgetState(listOf(prayer4x2, next2x2), home = samsung)),
        )
        // ...and with a third, the home app gives way first, cut from its front so its tail stays...
        assertEquals(
            "widgets: prayer 396x252 2col, next 190x251 stack, ayah 396x252, home: …d.app.launcher",
            line(WidgetState(listOf(prayer4x2, next2x2, ayah4x2), home = samsung)),
        )
        // ...down to its floor, Pixel's "…nexuslauncher", a dot after the ellipsis left out.
        assertEquals(
            "widgets: prayer 396x252 2col, next 190x251 stack, ayah 396x252, home: …nexuslauncher",
            line(WidgetState(listOf(prayer4x2, next2x2, ayah4x2), home = pixel)),
        )
        // Only then are the widgets after the first counted, and the home app takes the room they leave.
        assertEquals(
            "widgets: prayer 396x252 2col, next 190x251 stack, +2, home: …sec.android.app.launcher",
            line(WidgetState(listOf(prayer4x2, next2x2, ayah4x2, prayer4x2), home = samsung)),
        )
        // A widget is whole or counted, never cut.
        val many = List(9) { prayer4x2 }
        val text = line(WidgetState(many))
        assertEquals("widgets: prayer 396x252 2col, prayer 396x252 2col, prayer 396x252 2col, +6", text)
        assertTrue(text.length <= WidgetDiagnostics.MAX_LENGTH, "${text.length}")
    }

    @Test
    fun aGlanceErrorIsWhenItCameToTheHourThenItsClassWhereItFits() {
        val error = RecordedWidgetError(now - 2.days - 5.hours, "IllegalStateException")
        assertEquals(
            "widgets: ayah 396x252, home: com.miui.home, error: 2 d ago (IllegalStateException)",
            line(WidgetState(listOf(ayah4x2), home = miui, lastError = error)),
        )
        // The class is left out before a widget would be.
        assertEquals(
            "widgets: prayer 396x252 2col, home: com.miui.home, error: 2 d ago",
            line(WidgetState(listOf(prayer4x2), home = miui, lastError = error)),
        )
        // The moment stays, and the home app gives way before a widget would: on Pixel's it is cut from its
        // front, its tail kept, so the line still names the widget.
        assertEquals(
            "widgets: prayer 396x252 2col, home: …oogle.android.apps.nexuslauncher, error: 5 h ago",
            line(WidgetState(listOf(prayer4x2), home = pixel, lastError = RecordedWidgetError(now - 5.hours - 59.minutes, "IllegalStateException"))),
        )
        // No finer than the hour, as the notification lines, and ahead after a clock set back.
        assertEquals(
            "widgets: none, error: under 1 h ago",
            line(WidgetState(emptyList(), lastError = RecordedWidgetError(now - 47.minutes))),
        )
        assertEquals(
            "widgets: none, error: in 3 h",
            line(WidgetState(emptyList(), lastError = RecordedWidgetError(now + 3.hours))),
        )
    }

    @Test
    fun aFactThatIsAbsentPrintsNothing() {
        assertEquals("widgets: prayer", line(WidgetState(listOf(PlacedWidget("prayer")))))
        assertEquals("widgets: ayah 396x252", line(WidgetState(listOf(ayah4x2))))
        // A cell without a card: the card is worked out only where the launcher gave a cell.
        assertEquals("widgets: prayer 396x252", line(WidgetState(listOf(PlacedWidget("prayer", 396, 252)))))
        // Half a cell is no cell.
        assertEquals("widgets: prayer", line(WidgetState(listOf(PlacedWidget("prayer", 396, null)))))
        assertEquals("widgets: prayer 396x252 2col", line(WidgetState(listOf(prayer4x2), home = null, lastError = null)))
    }

    @Test
    fun anOverlongHomeAppIsCutFromItsFrontSoTheLineKeepsItsBound() {
        // A package's distinctive part is its end, so a home app too long for the line loses its front.
        val long = "com.example.vendor.launcher.extended.edition.for.testing.only"
        val text = line(WidgetState(listOf(prayer4x2), home = long))
        assertEquals("widgets: prayer 396x252 2col, home: …endor.launcher.extended.edition.for.testing.only", text)
        assertEquals(WidgetDiagnostics.MAX_LENGTH, text.length)
        // Pixel's 37 characters are kept whole where they fit.
        assertTrue(line(WidgetState(emptyList(), home = pixel)).endsWith("home: $pixel"))
    }

    @Test
    fun onARealHomeScreenAppTheLineNamesTheFirstWidgetWhateverElseItCarries() {
        // The review's launchers (29 November 2026), each widget set a phone shows in their order and
        // errors as a broken widget notes them, again at every redraw, so "under 1 h ago" is the usual
        // state when one is reported: every line names the first widget whole and keeps the error's moment.
        val launchers = listOf(
            pixel, samsung, "com.sec.android.app.easylauncher", miui, "com.mi.android.globallauncher",
            "com.transsion.XOSLauncher", "com.transsion.hilauncher", "com.huawei.android.launcher",
            "com.hihonor.android.launcher", "com.oppo.launcher", "com.android.launcher", "net.oneplus.launcher",
            "com.bbk.launcher2", "com.motorola.launcher3", "com.microsoft.launcher", "com.teslacoilsw.launcher",
            "com.android.launcher3",
        )
        val ayah386 = PlacedWidget("ayah", 396, 386)
        val sets = listOf(
            listOf(prayer4x2), listOf(next2x2), listOf(prayer4x2, next2x2), listOf(prayer4x2, next2x2, ayah386),
            listOf(PlacedWidget("prayer", 1032, 1288, WidgetCard.TWO_COLUMN)),
        )
        val errors = listOf(
            null,
            RecordedWidgetError(now - 10.minutes, "IllegalStateException"),
            RecordedWidgetError(now - 5.hours, "IllegalArgumentException"),
            RecordedWidgetError(now - 2.days, "IllegalStateException"),
            RecordedWidgetError(now - 40.days, "RemoteViewsTooLargeException"),
        )
        var count = 0
        for (home in launchers) for (set in sets) for (error in errors) {
            val text = line(WidgetState(set, home, error))
            assertTrue(text.startsWith("widgets: ${named(set.first())}"), text)
            assertTrue(text.length <= WidgetDiagnostics.MAX_LENGTH, "${text.length}: $text")
            if (error != null) assertTrue(text.contains("error: " + NotificationDiagnostics.ago(error.at, now)), text)
            count++
        }
        assertEquals(17 * 5 * 5, count)
        // The two the review named: the three widgets of the device step on Pixel...
        assertEquals(
            "widgets: prayer 396x252 2col, next 190x251 stack, ayah 396x386, home: …nexuslauncher",
            line(WidgetState(listOf(prayer4x2, next2x2, ayah386), home = pixel)),
        )
        // ...and one prayer widget on Samsung's home app with an error under an hour old.
        assertEquals(
            "widgets: prayer 396x252 2col, home: …m.sec.android.app.launcher, error: under 1 h ago",
            line(WidgetState(listOf(prayer4x2), home = samsung, lastError = RecordedWidgetError(now - 10.minutes, "IllegalStateException"))),
        )
    }

    @Test
    fun theLineIsNeverLongerThanTheNotificationLinesLongest() {
        val launchers = listOf(null, miui, samsung, pixel, "com.example." + "y".repeat(120))
        val widgets = listOf(
            prayer4x2, next2x2, ayah4x2,
            PlacedWidget("prayer", 1032, 1288, WidgetCard.TWO_COLUMN),
            PlacedWidget("next", 60, 118, WidgetCard.SINGLE_CELL),
            PlacedWidget("lock", family = "rectangular"),
            PlacedWidget("TaqwaFutureWidget", family = "extraLargePortrait"),
        )
        val sets = (0..widgets.size).map { widgets.take(it) } + listOf(List(40) { prayer4x2 }, List(1_200) { next2x2 })
        val errors = listOf(
            null,
            RecordedWidgetError(now - 30.minutes),
            RecordedWidgetError(now - 20_000.days, "TransactionTooLargeException"),
            RecordedWidgetError(now + 20_000.days, "X".repeat(90)),
        )
        var count = 0
        for (home in launchers) for (set in sets) for (error in errors) {
            val text = line(WidgetState(set, home, error))
            assertTrue(text.length <= WidgetDiagnostics.MAX_LENGTH, "${text.length}: $text")
            assertTrue(text.startsWith("widgets: "), text)
            // The first widget is always named whole, whatever else must give way.
            if (set.isNotEmpty()) assertTrue(text.startsWith("widgets: ${named(set.first())}"), text)
            assertTrue('\n' !in text, text)
            count++
        }
        assertEquals(5 * 10 * 4, count)
    }

    @Test
    fun theLongestLineARealPhoneWritesIsPinned() {
        // Every home app above, every set of the three widgets a phone shows in their order, and
        // errors as they come: many fill the bound exactly, and the last of those in order is two
        // wide prayer widgets on a Samsung phone.
        val sets = listOf(
            emptyList(), listOf(prayer4x2), listOf(next2x2), listOf(ayah4x2),
            listOf(prayer4x2, next2x2), listOf(prayer4x2, ayah4x2), listOf(next2x2, ayah4x2),
            listOf(prayer4x2, next2x2, ayah4x2), listOf(prayer4x2, prayer4x2),
        )
        val errors = listOf(
            null,
            RecordedWidgetError(now - 30.minutes),
            RecordedWidgetError(now - 5.hours, "IllegalStateException"),
            RecordedWidgetError(now - 12.days, "IllegalArgumentException"),
            RecordedWidgetError(now - 400.days, "OutOfMemoryError"),
        )
        val longest = listOf(null, miui, samsung, pixel)
            .flatMap { home -> sets.flatMap { set -> errors.map { line(WidgetState(set, home, it)) } } }
            .maxWith(compareBy<String> { it.length }.thenBy { it })
        assertEquals("widgets: prayer 396x252 2col, prayer 396x252 2col, home: com.sec.android.app.launcher", longest)
        assertEquals(85, longest.length)
    }

    @Test
    fun thePortraitCellIsTheNarrowestOfTheLaunchersSizesOrTheMinWidthByTheMaxHeight() {
        // From Android 12 the launcher lists a cell for each orientation; the portrait one is narrower and taller.
        assertEquals(396f to 252.5f, WidgetDiagnostics.portraitSize(listOf(822.4f to 178.3f, 396f to 252.5f), 0, 0))
        // Of two equally narrow, the taller.
        assertEquals(190f to 260f, WidgetDiagnostics.portraitSize(listOf(190f to 251f, 190f to 260f), 0, 0))
        // Before Android 12, or a launcher that lists none: Glance's portrait, min width by max height.
        assertEquals(291f to 253f, WidgetDiagnostics.portraitSize(emptyList(), 291, 253))
        // A size of nothing is not a cell.
        assertEquals(291f to 253f, WidgetDiagnostics.portraitSize(listOf(0f to 0f), 291, 253))
        assertNull(WidgetDiagnostics.portraitSize(emptyList(), 0, 253))
        assertNull(WidgetDiagnostics.portraitSize(emptyList(), 291, 0))
    }

    @Test
    fun aReadThatAnswersGivesTheOneLine() = runTest {
        assertEquals(listOf("widgets: none"), widgetDiagnosticsOrNone(now) { WidgetState(emptyList()) })
    }

    @Test
    fun aReadThatFailsOrCannotTellPrintsNothing() = runTest {
        assertEquals(emptyList(), widgetDiagnosticsOrNone(now) { error("AppWidgetManager died") })
        assertEquals(emptyList(), widgetDiagnosticsOrNone(now) { null })
    }

    /** On the test's virtual clock, so the waits cost nothing. */
    @Test
    fun aReadSlowerThanASecondPrintsNothing() = runTest {
        assertEquals(emptyList(), widgetDiagnosticsOrNone(now) { delay(1_001); WidgetState(emptyList()) })
        assertEquals(listOf("widgets: none"), widgetDiagnosticsOrNone(now) { delay(999); WidgetState(emptyList()) })
    }

    @Test
    fun noLineCarriesAClockTimeOrASetting() {
        val text = line(WidgetState(listOf(prayer4x2, next2x2), samsung, RecordedWidgetError(now - 47.minutes, "IllegalStateException")))
        assertTrue(!Regex("""\d{1,2}:\d{2}""").containsMatchIn(text), text)
        assertTrue(!Regex("""\d+ ?min""").containsMatchIn(text), text)
        for (setting in listOf("sunrise", "light", "dark", "translucent", "background", "rows")) {
            assertTrue(setting !in text.lowercase(), "$setting in $text")
        }
    }
}
