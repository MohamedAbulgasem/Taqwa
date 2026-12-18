package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.design.components.RowToggle
import world.taqwa.app.design.components.TaqwaPrimaryButton
import world.taqwa.app.design.components.TaqwaRow
import world.taqwa.app.design.components.TaqwaTextLink
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.PrayerStatus
import world.taqwa.app.domain.PrayerTime
import world.taqwa.app.domain.TimelineRow
import world.taqwa.app.domain.TodayState
import world.taqwa.app.domain.WidgetBackground
import world.taqwa.app.feature.prayer.PrayerScreen
import world.taqwa.app.feature.prayer.PrayerUiState
import world.taqwa.app.feature.prayer.WhoseTimes
import world.taqwa.app.feature.prayer.formatClock
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.recitation.dataSize
import world.taqwa.app.i18n.ClockFormat
import world.taqwa.app.i18n.LineSeparator
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.UiLanguage
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.i18n.isolatedClock
import world.taqwa.app.i18n.localizedPrayerName
import world.taqwa.app.prayer.engine.registry.EntryClass
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.a11y_hours
import world.taqwa.app.resources.a11y_minutes
import world.taqwa.app.resources.adjust_paused_for
import world.taqwa.app.resources.duration_hours_minutes
import world.taqwa.app.resources.prayer_a11y_countdown
import world.taqwa.app.resources.prayer_asr
import world.taqwa.app.resources.prayer_fajr
import world.taqwa.app.resources.prayer_isha
import world.taqwa.app.resources.prayer_maghrib
import world.taqwa.app.resources.recitation_downloads_a11y_delete
import world.taqwa.app.resources.recitation_downloads_delete
import world.taqwa.app.resources.ui_language
import world.taqwa.app.widget.WidgetContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Accessibility round 2, Task 5 (spec §5): the settings screens' small labels. Each change is
 * semantics only, so this reads the tree a screen reader walks. The merged tree is the one TalkBack
 * and VoiceOver walk; the unmerged tree keeps the texts a `clearAndSetSemantics` replaced, so "not
 * read" is asserted on the merged tree, and a node's own config is read on the unmerged one.
 *
 * Expected words come from the resources and the platform format, not from literals: the
 * simulator's language decides them. "Ya-Sin", "City" and the like are inputs, given and read back.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsLabelsTest {

    private val format = createPlatformFormat()

    @Composable
    private fun Scene(content: @Composable () -> Unit) {
        // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(LocalPlatformFormat provides format, content = content)
        }
    }

    /**
     * What Android reads before it names a role (`…DelegateCompat.android.kt:631`): the node's
     * `replacedChildren`, which leave out everything under a `clearAndSetSemantics`, are empty. The
     * test framework's unmerged tree keeps those children, so on a node from it the condition is
     * that the node clears its children or has none (Task 2's ruling).
     */
    private fun SemanticsNode.androidHasNoSemanticsChildren(): Boolean = config.isClearingSemantics || children.isEmpty()

    private fun SemanticsNode.isInside(ancestor: SemanticsNode): Boolean {
        var at: SemanticsNode? = parent
        while (at != null) {
            if (at.id == ancestor.id) return true
            at = at.parent
        }
        return false
    }

    /** Anything a screen reader would say: a text, an editable text or a description. */
    private val spoken = SemanticsMatcher("has text or a description") {
        SemanticsProperties.Text in it.config ||
            SemanticsProperties.EditableText in it.config ||
            SemanticsProperties.ContentDescription in it.config
    }

    private suspend fun comma(): String = if (UiLanguage.of(getString(Res.string.ui_language)).rtl) "، " else ", "

    // The widget previews ------------------------------------------------------------------------

    @Test
    fun theWidgetPreviewsAreNotRead() {
        runComposeUiTest {
            lateinit var content: WidgetContent
            setContent {
                Scene {
                    content = sampleWidgetContent()
                    Box(Modifier.width(360.dp)) {
                        WidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false, content = content)
                    }
                }
            }
            waitForIdle()
            // The picture is drawn: its sample rows are there, under the clearing.
            onAllNodesWithText(content.rows.first().displayName, useUnmergedTree = true).fetchSemanticsNodes()
                .let { assertTrue(it.isNotEmpty(), "the prayer picture drew no rows") }
            // And none of its sample times or names is read as a real one (audit sr-noise).
            onAllNodes(spoken).assertCountEquals(0)
        }
        runComposeUiTest {
            setContent {
                Scene {
                    Box(Modifier.width(360.dp)) {
                        AyahWidgetPreview(WidgetBackground.FOLLOW_THEME, systemIsDark = false)
                    }
                }
            }
            waitForIdle()
            assertTrue(onAllNodes(spoken, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "the ayah picture drew no text")
            onAllNodes(spoken).assertCountEquals(0)
        }
    }

    // The downloads list -------------------------------------------------------------------------

    private class Deletes {
        var count = 0
    }

    /** One downloaded Ya-Sin of 6.1 MB, its size as the row draws it captured in [size]. */
    private fun ComposeUiTest.surahRow(name: String, deletes: Deletes, size: (String) -> Unit) {
        setContent {
            Scene {
                size(dataSize(6_100_000))
                Box(Modifier.width(360.dp)) {
                    SurahRow(DownloadedSurah(36, name, 6_100_000)) { deletes.count++ }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun aDownloadedSurahIsTwoStopsAndItsDeleteSaysWhat() = runComposeUiTest {
        var size = ""
        val deletes = Deletes()
        surahRow("Ya-Sin", deletes) { size = it }
        val number = format.localizedDigits(36)

        // The first stop: the name, which says the number, the name and the size together.
        onNodeWithText("Ya-Sin").assertContentDescriptionEquals(listOf(number, "Ya-Sin", size).joinToString(comma()))
        // The number and the size are no stops of their own; they clear themselves, so not even
        // the unmerged tree holds their words.
        onAllNodesWithText(number, useUnmergedTree = true).assertCountEquals(0)
        onAllNodesWithText(size, useUnmergedTree = true).assertCountEquals(0)

        // The second stop: Delete, which says what it deletes, and is a button.
        val delete = onNode(hasClickAction())
        delete
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertContentDescriptionEquals(getString(Res.string.recitation_downloads_a11y_delete, "Ya-Sin", size))
        // Childless where Android looks, so it names the role; and CMP no longer appends the drawn
        // word to the label ("Delete Ya-Sin, 6.1 MB, Delete").
        val unmerged = onNode(hasClickAction(), useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(unmerged.androidHasNoSemanticsChildren(), "Delete keeps a semantics child, so Android does not name its role")
        onAllNodesWithText(getString(Res.string.recitation_downloads_delete)).assertCountEquals(0)
        assertEquals(null, delete.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text), "Delete still reads its drawn word")
        // A double-tap is the box's own click.
        delete.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, deletes.count)
        // Exactly the two stops a screen reader walks: the name and the delete.
        onAllNodes(spoken).assertCountEquals(2)
    }

    @Test
    fun underArabicADownloadedSurahIsJoinedByTheArabicComma() = inLanguage("ar") {
        runComposeUiTest {
            var size = ""
            surahRow("يس", Deletes()) { size = it }
            val number = format.localizedDigits(36)
            onNodeWithText("يس").assertContentDescriptionEquals("$number، يس، $size")
        }
    }

    // Manual adjustments -------------------------------------------------------------------------

    private class Changes {
        val values = mutableListOf<Int>()
    }

    /** Fajr at [minutes], its time [clock]; the prayer's name and the drawn offset captured. */
    private fun ComposeUiTest.adjustmentRow(
        minutes: Int,
        clock: String?,
        changes: Changes,
        captured: (name: String, offset: String) -> Unit,
    ) {
        setContent {
            Scene {
                val name = localizedPrayerName(Prayer.FAJR)
                captured(name, formatOffset(minutes))
                Box(Modifier.width(360.dp)) {
                    AdjustmentRow(label = name, clock = clock, minutes = minutes, applied = true, onChange = { changes.values += it })
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun anAdjustmentRowIsOneAdjustableNode() = runComposeUiTest {
        var name = ""
        var offset = ""
        val changes = Changes()
        adjustmentRow(5, "5:17", changes) { n, o -> name = n; offset = o }

        onAllNodesWithContentDescription(name).assertCountEquals(1)
        val row = onNodeWithContentDescription(name)
        row
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, listOf(offset, "5:17").joinToString(comma())))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(5f, -59f..59f, steps = 117)))
        // The name, the time and the offset are no stops of their own.
        onAllNodesWithText(name).assertCountEquals(0)
        onAllNodesWithText("5:17").assertCountEquals(0)
        onAllNodesWithText(offset, useUnmergedTree = true).assertCountEquals(0)

        // A swipe asks for a minute more (iOS: 118 / 117 of one) and the row's own onChange takes it.
        row.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(6.0085f)) }
        assertEquals(listOf(6), changes.values)
        // A target that rounds to the minute already set changes nothing.
        row.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(5.2f)) }
        assertEquals(listOf(6), changes.values)
        // No number, no step.
        row.performSemanticsAction(SemanticsActions.SetProgress) { assertFalse(it(Float.NaN)) }
        assertEquals(listOf(6), changes.values)
        // Past either end, the limit, which the row already accepts.
        row.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(Float.POSITIVE_INFINITY)) }
        row.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(-80f)) }
        assertEquals(listOf(6, ADJUSTMENT_LIMIT, -ADJUSTMENT_LIMIT), changes.values)

        // The two steppers keep their nodes, for Voice Access and Voice Control, and their clicks.
        onAllNodes(hasClickAction()).assertCountEquals(2)
        onNodeWithText("+").performClick()
        assertEquals(6, changes.values.last())
        onNodeWithText("−").performClick()
        assertEquals(4, changes.values.last())
    }

    @Test
    fun anAdjustmentWithoutATimeSaysItsOffsetAlone() = runComposeUiTest {
        var name = ""
        var offset = ""
        adjustmentRow(-2, null, Changes()) { n, o -> name = n; offset = o }
        onNodeWithContentDescription(name)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, offset))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(-2f, -59f..59f, steps = 117)))
    }

    @Test
    fun underArabicAnAdjustmentIsJoinedByTheArabicComma() = inLanguage("ar") {
        runComposeUiTest {
            var name = ""
            var offset = ""
            adjustmentRow(5, "٥:١٧", Changes()) { n, o -> name = n; offset = o }
            onNodeWithContentDescription(name)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "$offset، ٥:١٧"))
        }
    }

    /**
     * Fajr at [minutes], paused: the row given its paused line's words as the screen builds them,
     * "−2 min · paused (set for [setFor])"; the prayer's name, the drawn offset and the line captured.
     */
    private fun ComposeUiTest.pausedRow(
        minutes: Int,
        clock: String?,
        setFor: String,
        captured: (name: String, offset: String, line: String) -> Unit,
    ) {
        setContent {
            Scene {
                val name = localizedPrayerName(Prayer.FAJR)
                val offset = formatOffset(minutes)
                val line = stringResource(Res.string.adjust_paused_for, offset, setFor)
                captured(name, offset, line)
                Box(Modifier.width(360.dp)) {
                    AdjustmentRow(label = name, clock = clock, minutes = minutes, applied = false, onChange = {}, pausedText = line)
                }
            }
        }
        waitForIdle()
    }

    /**
     * A paused adjustment (set under another timetable, so not applied) says so on its row, in the
     * words of the line under it, with a comma for the line's dot: not "−2 min, 5:17" as if it
     * applied (accessibility round 3, item 8.3c).
     */
    @Test
    fun aPausedAdjustmentSaysItIsPaused() = inLanguage("en") {
        runComposeUiTest {
            var name = ""
            var offset = ""
            var line = ""
            pausedRow(-2, "5:17", "Diyanet") { n, o, l -> name = n; offset = o; line = l }
            assertEquals("$offset${LineSeparator.DOT}paused (set for Diyanet)", line)
            onNodeWithContentDescription(name)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "$offset, paused (set for Diyanet), 5:17"))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(-2f, -59f..59f, steps = 117)))
        }
    }

    @Test
    fun underArabicAPausedAdjustmentIsJoinedByTheArabicComma() = inLanguage("ar") {
        runComposeUiTest {
            var name = ""
            var line = ""
            pausedRow(-2, "5:17", "Diyanet") { n, _, l -> name = n; line = l }
            val comma = "${Char(0x060C)} "
            assertTrue(LineSeparator.DOT in line, "the paused line has no dot: $line")
            val said = onNodeWithContentDescription(name).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            assertEquals(line.replace(LineSeparator.DOT, comma) + comma + "5:17", said)
            assertFalse(Char(0x00B7) in said, "the row reads out the dot: $said")
        }
    }

    /**
     * On the screen: a paused row says it is paused, and for which timetable where that is known;
     * a row that applies says its offset alone, as before; the paused line under it is still drawn,
     * with its dot, and still asks the question again ("paused" is said on the row and on the line).
     */
    @Test
    fun onTheScreenOnlyAPausedRowSaysItIsPaused() = inLanguage("en") {
        runComposeUiTest {
            val names = mutableMapOf<Prayer, String>()
            val offsets = mutableMapOf<Prayer, String>()
            val adjustments = mapOf(Prayer.FAJR to -2, Prayer.DHUHR to 0, Prayer.ASR to -3, Prayer.ISHA to -4)
            setContent {
                Scene {
                    for (prayer in listOf(Prayer.FAJR, Prayer.DHUHR, Prayer.ASR, Prayer.ISHA)) {
                        names[prayer] = localizedPrayerName(prayer)
                        offsets[prayer] = formatOffset(adjustments.getValue(prayer))
                    }
                    ManualAdjustmentsScreen(
                        adjustments = adjustments,
                        confirmed = mapOf(Prayer.FAJR to "tr-diyanet"),
                        state = AdjustmentsState(
                            paused = setOf(Prayer.FAJR, Prayer.ISHA),
                            confirmedNameKeys = mapOf(Prayer.FAJR to "authority_diyanet"),
                        ),
                        onSet = { _, _, _ -> },
                        onOpenTimetable = {},
                        onBack = {},
                    )
                }
            }
            waitForIdle()
            fun says(prayer: Prayer, words: String) = onNodeWithContentDescription(names.getValue(prayer))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, words))
            says(Prayer.FAJR, "${offsets.getValue(Prayer.FAJR)}, paused (set for Diyanet)")
            says(Prayer.ISHA, "${offsets.getValue(Prayer.ISHA)}, paused")
            says(Prayer.ASR, offsets.getValue(Prayer.ASR))
            says(Prayer.DHUHR, offsets.getValue(Prayer.DHUHR))
            onNodeWithText("${offsets.getValue(Prayer.FAJR)}${LineSeparator.DOT}paused (set for Diyanet)").assertHasClickAction()
            onNodeWithText("${offsets.getValue(Prayer.ISHA)}${LineSeparator.DOT}paused").assertHasClickAction()
        }
    }

    // The shared buttons -------------------------------------------------------------------------

    @Test
    fun theSharedButtonsAreButtonsOnAndroidToo() = runComposeUiTest {
        var continued = 0
        var later = 0
        setContent {
            Scene {
                Column(Modifier.width(360.dp)) {
                    TaqwaPrimaryButton("Continue", onClick = { continued++ })
                    TaqwaTextLink("Not now", onClick = { later++ })
                    TaqwaPrimaryButton("Waiting", onClick = {}, enabled = false)
                }
            }
        }
        waitForIdle()
        for (label in listOf("Continue", "Not now", "Waiting")) {
            // The label is the button's own, one node with one text, not a Text child: that is
            // what lets Android name the role (spec §5, "Buttons say button").
            onAllNodesWithText(label).assertCountEquals(1)
            onNodeWithText(label)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assertTextEquals(label)
                .assertHasClickAction()
            val own = onNode(hasText(label) and hasClickAction(), useUnmergedTree = true).fetchSemanticsNode()
            assertEquals(listOf(label), own.config.getOrNull(SemanticsProperties.Text)?.map { it.text }, "\"$label\" is not the button's own text")
            assertTrue(own.androidHasNoSemanticsChildren(), "\"$label\" keeps a semantics child, so Android does not name its role")
        }
        onNodeWithText("Continue").assertIsEnabled().performClick()
        onNodeWithText("Not now").assertIsEnabled().performClick()
        assertEquals(1, continued)
        assertEquals(1, later)
        onNodeWithText("Waiting").assertIsNotEnabled()
    }

    // Prayer, sideways ---------------------------------------------------------------------------

    private val zone = TimeZone.of("Europe/Istanbul")
    private val twelveHour = createPlatformFormat(ClockFormat.TWELVE_HOUR)
    private val fajr = Instant.parse("2026-10-16T02:45:00Z")
    private val asr = fajr + 660.minutes
    private val maghrib = fajr + 900.minutes
    private val isha = fajr + 990.minutes

    private fun sideways(): PrayerUiState.Ready {
        val rows = listOf(
            TimelineRow(Prayer.FAJR, fajr, PrayerStatus.PASSED),
            TimelineRow(Prayer.DHUHR, fajr + 480.minutes, PrayerStatus.CURRENT),
            TimelineRow(Prayer.ASR, asr, PrayerStatus.UPCOMING),
            TimelineRow(Prayer.MAGHRIB, maghrib, PrayerStatus.UPCOMING),
            TimelineRow(Prayer.ISHA, isha, PrayerStatus.UPCOMING),
        )
        return PrayerUiState.Ready(
            location = GeoLocation(41.0082, 28.9784, "Europe/Istanbul", "Istanbul", "TR"),
            cityDisplayName = "Istanbul",
            hijri = "4 Rabi’ al-Akhir 1448",
            gregorian = "16 October 2026",
            today = TodayState(rows, PrayerTime(Prayer.ASR, asr), 4.hours + 10.minutes + 2.seconds, ringProgress = 0.4f),
            whose = WhoseTimes("authority_diyanet", EntryClass.A),
            qiblaBearingDegrees = 152.0,
            qiblaDistanceKm = 2406.0,
        )
    }

    private fun SemanticsNode.nearestTraversalGroup(): SemanticsNode? {
        var at: SemanticsNode? = parent
        while (at != null) {
            if (at.config.getOrNull(SemanticsProperties.IsTraversalGroup) == true) return at
            at = at.parent
        }
        return null
    }

    @Test
    fun prayerSidewaysIsTwoTraversalGroups() = runComposeUiTest {
        setContent {
            // Not TaqwaTheme: it also installs the system-bar and keep-screen-on effects.
            CompositionLocalProvider(LocalTaqwaColors provides LightColors, LocalPlatformFormat provides twelveHour) {
                Box(Modifier.size(800.dp, 400.dp)) {
                    PrayerScreen(
                        state = sideways(),
                        onChooseCity = {},
                        onOpenLocationSettings = {},
                        onOpenQibla = {},
                        onOpenAdhkar = {},
                        onOpenTasbeeh = {},
                    )
                }
            }
        }
        waitForIdle()
        val asrName = getString(Res.string.prayer_asr)
        val hours = getPluralString(Res.plurals.a11y_hours, 4, twelveHour.localizedDigits(4))
        val minutes = getPluralString(Res.plurals.a11y_minutes, 10, twelveHour.localizedDigits(10))
        val ring = getString(
            Res.string.prayer_a11y_countdown,
            asrName,
            getString(Res.string.duration_hours_minutes, hours, minutes),
            isolatedClock(formatClock(asr, zone, twelveHour)),
        )
        val countdown = onNodeWithContentDescription(ring).fetchSemanticsNode()
        val rows = listOf(
            "${getString(Res.string.prayer_fajr)}, ${formatClock(fajr, zone, twelveHour)}",
            "${getString(Res.string.prayer_maghrib)}, ${formatClock(maghrib, zone, twelveHour)}",
            "${getString(Res.string.prayer_isha)}, ${formatClock(isha, zone, twelveHour)}",
        ).map { onNodeWithContentDescription(it).fetchSemanticsNode() }

        // The ring's pane is a group of its own, holding no timeline row, so the countdown is read
        // with the city above it and never between two rows.
        val ringPane = assertNotNull(countdown.nearestTraversalGroup(), "the countdown is in no traversal group")
        for (row in rows) assertFalse(row.isInside(ringPane), "a timeline row is in the ring's pane")
        // And the timeline's pane is one too, which does not hold the countdown.
        for (row in rows) {
            val listPane = assertNotNull(row.nearestTraversalGroup(), "a timeline row is in no traversal group")
            assertFalse(countdown.isInside(listPane), "the countdown is in the timeline's pane")
        }
        val groups = onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true)).fetchSemanticsNodes()
        assertTrue(groups.size >= 2, "${groups.size} traversal groups sideways")
    }

    // Plain rows ---------------------------------------------------------------------------------

    @Test
    fun aPlainRowIsOneStop() = runComposeUiTest {
        setContent { Scene { Column(Modifier.width(360.dp)) { TaqwaRow("City", value = "Tripoli") } } }
        waitForIdle()
        // One stop, "City, Tripoli", where it was two; it takes no action of its own.
        val row = onNode(hasText("City") and hasText("Tripoli"))
        row.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        onAllNodesWithText("City").assertCountEquals(1)
        onAllNodesWithText("Tripoli").assertCountEquals(1)
        onAllNodes(spoken).assertCountEquals(1)
    }

    @Test
    fun aClickableInAPlainRowsTrailingSlotIsStillAStopOfItsOwn() = runComposeUiTest {
        var changed = 0
        setContent {
            Scene {
                Column(Modifier.width(360.dp)) {
                    TaqwaRow("City", value = "Tripoli", trailing = { TaqwaTextLink("Change", onClick = { changed++ }) })
                }
            }
        }
        waitForIdle()
        val row = onNode(hasText("City") and hasText("Tripoli"))
        row.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        row.assert(!hasText("Change"))
        onNodeWithText("Change").assertHasClickAction().performClick()
        assertEquals(1, changed)
    }

    @Test
    fun rowsThatClickOrToggleAreAsBefore() = runComposeUiTest {
        var clicked = 0
        var checked = false
        setContent {
            Scene {
                Column(Modifier.width(360.dp)) {
                    TaqwaRow("Show both Asr times", onClick = { clicked++ })
                    TaqwaRow("Prayer notifications", toggle = RowToggle(checked) { checked = it })
                }
            }
        }
        waitForIdle()
        onNodeWithText("Show both Asr times").assertHasClickAction().performClick()
        assertEquals(1, clicked)
        onNodeWithText("Prayer notifications")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(checked)
        onAllNodes(spoken).assertCountEquals(2)
    }
}
