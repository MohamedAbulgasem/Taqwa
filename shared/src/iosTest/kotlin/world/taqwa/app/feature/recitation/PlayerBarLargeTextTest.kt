package world.taqwa.app.feature.recitation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.quran.TextKind
import world.taqwa.app.recitation.Reciter
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.recitation_a11y_go_to_playing
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The player bar at large text (accessibility round 2, spec §3, audit vm-player-bar). At the default
 * size it is its design height, 83 dp and 109 with the incoming strip, whatever the language, and it
 * reports that height. Above it, where today's text fits its row, nothing moves; where today's text
 * is cut, the row it is in grows until it holds it, the seek line and the place still take the whole
 * height of their rows, and the bar reports the height it is drawn at, which the reading screens keep
 * clear above the default size ([barClearance]).
 *
 * "Cut" is read as LargeTextScreensTest reads it for a plain `Text`: its words laid out afresh in the
 * width it is drawn in, with its own lines and overflow, against the height it is drawn at. Not the
 * layout its semantics answer with, which for a plain text is laid out again and on the simulator is
 * not always the drawn one.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerBarLargeTextTest {

    private val reciter = Reciter(
        id = "ar.alafasy",
        nameEn = "Mishary Rashid Alafasy",
        nameAr = "مشاري راشد العفاسي",
        style = "murattal",
        kbps = 64,
        gapMs = 300,
        hue = "amber",
        release = "audio-ar.alafasy-v1",
        totalBytes = 1L,
    )

    /** Al-Baqarah 255 at 12:05 of 2:05:30, the clocks in h:mm:ss. */
    private val bar = BarState(
        reciter = reciter,
        surah = 2,
        ayah = 255,
        ayahCount = 286,
        fraction = 0.1f,
        playing = true,
        buffering = false,
        positionMs = 12 * 60_000L + 5_000,
        durationMs = 125 * 60_000L + 30_000,
    )

    private val states = listOf(
        "plain" to bar,
        "reading" to bar.copy(readingAloud = TextKind.TRANSLATION),
        "incoming" to bar.copy(incoming = IncomingDownload(4, reciter, 0.38f)),
    )

    private val languages = listOf("en", "ar", "fr", "tr", "id", "ur", "bn", "fa", "ms", "hi")

    /** The surah as the bar names it: in Arabic under an Arabic-script interface, as the app passes it. */
    private fun surahName(language: String) = if (language in listOf("ar", "ur", "fa")) "البقرة" else "Al-Baqarah"

    private class Reported {
        var height: Dp? = null
    }

    private fun ComposeUiTest.scene(fontScale: Float, state: BarState, surahName: String, reported: Reported = Reported(), density: Float? = null) {
        val format = createPlatformFormat()
        setContent {
            val window = LocalDensity.current
            // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalDensity provides Density(density ?: window.density, fontScale),
                ) {
                    // Taller than any bar, so a row that filled what it was given would show.
                    Box(Modifier.size(360.dp, ROOM.dp)) {
                        PlayerBar(
                            bar = state,
                            surahName = surahName,
                            onToggle = {},
                            onNext = {},
                            onPrevious = {},
                            onOpenPicker = {},
                            onDismiss = {},
                            modifier = Modifier.testTag(BAR),
                            incomingSurahName = "An-Nisa",
                            onHeightChanged = { reported.height = it },
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.barBox(): DpRect = onNodeWithTag(BAR).getUnclippedBoundsInRoot()

    private fun ComposeUiTest.seekBox(): DpRect =
        onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).getUnclippedBoundsInRoot()

    /** The bar's box, the seek line's, then every reachable control top to bottom and start to end. */
    private fun ComposeUiTest.boxes(): List<DpRect> {
        val clickable = onAllNodes(hasClickAction())
        val controls = clickable.fetchSemanticsNodes().indices.map { clickable[it].getUnclippedBoundsInRoot() }
            .sortedWith(compareBy<DpRect>({ it.top.value }, { it.left.value }))
        return listOf(barBox(), seekBox()) + controls
    }

    /** The place: the surah and ayah, whose action is "Go to the ayah being recited". */
    private fun ComposeUiTest.placeBox(): DpRect {
        val goTo = runBlocking { getString(Res.string.recitation_a11y_go_to_playing) }
        return onNode(SemanticsMatcher("the place") { it.config.getOrNull(SemanticsActions.OnClick)?.label == goTo })
            .getUnclippedBoundsInRoot()
    }

    /** Every text the bar draws, with whether it is cut: what it needs afresh against what it is given. */
    private fun ComposeUiTest.cuts(): List<String> {
        val px = density.density
        val nodes = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        return nodes.mapNotNull { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val input = layouts.single().layoutInput
            val box = node.boundsInRoot
            val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
            val fresh = measurer.measure(
                input.text,
                input.style,
                overflow = input.overflow,
                softWrap = input.softWrap,
                maxLines = input.maxLines,
                constraints = Constraints(maxWidth = box.width.roundToInt().coerceAtLeast(1)),
            )
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            if (fresh.size.height > box.height + 0.5f) "\"$text\" needs ${fresh.size.height / px} dp, drawn ${box.height / px}" else null
        }
    }

    private fun DpRect.shown() = "rect(${left.value}f, ${top.value}f, ${right.value}f, ${bottom.value}f)"

    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = DpRect(left.dp, top.dp, right.dp, bottom.dp)

    /** Compose's own tolerance for a bounds assertion: half a dp, under a pixel at any density. */
    private fun near(expected: Float, actual: Float) = abs(expected - actual) <= 0.5f

    private fun assertSame(expected: List<DpRect>, actual: List<DpRect>, scene: String) {
        val shown = actual.joinToString(",\n") { it.shown() }
        assertEquals(expected.size, actual.size, "$scene: boxes\n$shown")
        for (i in expected.indices) {
            val e = expected[i]
            val a = actual[i]
            val same = near(e.left.value, a.left.value) && near(e.top.value, a.top.value) &&
                near(e.right.value, a.right.value) && near(e.bottom.value, a.bottom.value)
            assertTrue(same, "$scene: box $i is at ${a.shown()}, not ${e.shown()}\n$shown")
        }
    }

    @Test
    fun atTheDefaultSizeTheBarIsItsDesignHeightAndReportsIt() {
        for (language in languages) inLanguage(language) {
            for ((kind, state) in states) {
                runComposeUiTest {
                    val reported = Reported()
                    scene(1f, state, surahName(language), reported)
                    val design = if (state.incoming != null) 109f else 83f
                    val box = barBox()
                    assertTrue(near(design, box.bottom.value - box.top.value), "$language $kind: the bar is ${box.shown()}, not $design dp")
                    val height = reported.height
                    assertTrue(height != null && near(design, height.value), "$language $kind: the bar reported $height, not $design dp")
                }
            }
        }
    }

    /** A size at which every text of a language's bar is whole on today's code, and where its seek line starts. */
    private class Fits(val language: String, val fontScale: Float, val seekStart: Float, val incoming: Boolean = true)

    /**
     * Where today's text is whole the bar is today's, as read from it before the rows could grow: its
     * box and every control's as at the default size, and the seek line between its clocks where
     * today's code puts it at that size. Bengali's plain bar still fits at 150 %, where its strip is
     * already cut.
     */
    @Test
    fun whereItsTextFitsTheBarKeepsItsBoxes() {
        val cases = listOf(
            Fits("en", 1.15f, 69f),
            Fits("en", 1.3f, 75f),
            Fits("en", 1.4f, 79f),
            Fits("fr", 1.4f, 79f),
            Fits("tr", 1.4f, 79f),
            Fits("id", 1.4f, 79f),
            Fits("ar", 1.15f, 70f),
            Fits("ar", 1.2f, 72f),
            Fits("ur", 1.2f, 72f),
            Fits("bn", 1.3f, 76f),
            Fits("bn", 1.5f, 84f, incoming = false),
            // Persian, Malay and Hindi, measured on 4 December 2026: each bar is the one its script's
            // language draws above, Arabic's, English's and Bengali's, box for box.
            Fits("fa", 1.2f, 72f),
            Fits("ms", 1.4f, 79f),
            Fits("hi", 1.3f, 76f),
            Fits("hi", 1.5f, 84f, incoming = false),
        )
        for (case in cases) inLanguage(case.language) {
            for ((kind, state) in states) {
                if (state.incoming != null && !case.incoming) continue
                runComposeUiTest {
                    scene(case.fontScale, state, surahName(case.language))
                    val strip = if (state.incoming != null) 26f else 0f
                    val expected = listOf(
                        rect(0f, 0f, 360f, 83f + strip),
                        rect(case.seekStart, 1f + strip, 360f - case.seekStart, 27f + strip),
                        rect(58f, 27f + strip, 156f, 83f + strip),
                        rect(156f, 31f + strip, 204f, 79f + strip),
                        rect(204f, 31f + strip, 252f, 79f + strip),
                        rect(252f, 31f + strip, 300f, 79f + strip),
                        rect(300f, 31f + strip, 348f, 79f + strip),
                        rect(12f, 32f + strip, 58f, 78f + strip),
                    )
                    assertSame(expected, boxes(), "${case.language} at ${case.fontScale}, $kind")
                    assertEquals(emptyList<String>(), cuts(), "${case.language} at ${case.fontScale}, $kind: cut")
                }
            }
        }
    }

    /** A size at which today's code cuts a text of a language's bar, in the states it cuts. */
    private class Cut(val language: String, val fontScale: Float, val kinds: List<String> = listOf("plain", "reading", "incoming"))

    /**
     * The bar's height where its text has grown it, as characterized on the change (task notes,
     * Taqwa-work/a11y-round-2/task8/characterize-after.txt), without the strip and with it; reading
     * aloud the bar is as tall as without. Each is its rows at the height their tallest text needs.
     * Persian's, Malay's and Hindi's, measured on 4 December 2026, are Arabic's, English's and
     * Bengali's at every size.
     */
    private fun grownHeight(language: String, fontScale: Float, incoming: Boolean): Float {
        val latin = language in listOf("en", "fr", "tr", "id", "ms")
        val arabicScript = language in listOf("ar", "ur", "fa")
        val indic = language in listOf("bn", "hi")
        val (plain, strip) = when {
            latin && fontScale == 1.5f -> 85f to 111f
            latin && fontScale == 1.8f -> 100f to 131f
            latin && fontScale == 2f -> 110f to 144f
            arabicScript && fontScale == 1.3f -> 85f to 111f
            arabicScript && fontScale == 1.4f -> 90f to 116f
            arabicScript && fontScale == 1.5f -> 94f to 120f
            arabicScript && fontScale == 1.8f -> 111f to 139f
            arabicScript && fontScale == 2f -> 122f to 153f
            indic && fontScale == 1.4f -> 83f to 110f
            indic && fontScale == 1.5f -> 83f to 112f
            indic && fontScale == 1.8f -> 95f to 129f
            indic && fontScale == 2f -> 105f to 143f
            else -> error("no characterized height for $language at $fontScale")
        }
        return if (incoming) strip else plain
    }

    /**
     * Where today's code cuts a text, the row it is in grows until it holds it: every text is whole,
     * the bar is taller than its design height and exactly as tall as characterized ([grownHeight]), the
     * seek line's and the place's tap areas still take the whole height of their rows, the buttons keep
     * their size, and the bar reports the height it is drawn at. The sizes are the characterization's:
     * the clocks are cut from 150 % under a Latin-script interface (Malay's too), the ayah caption from
     * 130 % under Arabic, Urdu and Persian (and at 140 %), Bengali's and Hindi's incoming strip from
     * 140 %, and every language's bar at 180 % and 200 %.
     */
    @Test
    fun whereItsTextIsCutTheBarGrowsUntilItHoldsIt() {
        val cases = languages.flatMap { language ->
            listOf(Cut(language, 1.8f), Cut(language, 2f))
        } + listOf("en", "fr", "tr", "id", "ms").map { Cut(it, 1.5f) } +
            listOf("ar", "ur", "fa").flatMap { listOf(Cut(it, 1.3f), Cut(it, 1.4f), Cut(it, 1.5f)) } +
            listOf("bn", "hi").flatMap { listOf(Cut(it, 1.4f, listOf("incoming")), Cut(it, 1.5f, listOf("incoming"))) }
        for (case in cases) inLanguage(case.language) {
            for ((kind, state) in states) {
                if (kind !in case.kinds) continue
                runComposeUiTest {
                    val reported = Reported()
                    scene(case.fontScale, state, surahName(case.language), reported)
                    val scene = "${case.language} at ${case.fontScale}, $kind"
                    val cut = cuts()
                    assertTrue(cut.isEmpty(), "$scene: cut: $cut")
                    val box = barBox()
                    val height = box.bottom.value - box.top.value
                    val design = if (state.incoming != null) 109f else 83f
                    assertTrue(height > design + 0.5f, "$scene: the bar is still $height dp")
                    val pinned = grownHeight(case.language, case.fontScale, state.incoming != null)
                    assertTrue(near(pinned, height), "$scene: the bar is $height dp, not the $pinned its rows need")
                    // The tap areas still take the whole height of their rows: the seek line's row
                    // ends where the place's begins, and the place ends with the bar.
                    val seek = seekBox()
                    val place = placeBox()
                    assertTrue(near(seek.bottom.value, place.top.value), "$scene: the seek line ${seek.shown()} and the place ${place.shown()}")
                    assertTrue(near(box.bottom.value, place.bottom.value), "$scene: the place ${place.shown()} in the bar ${box.shown()}")
                    // Previous, play, next and close stay 48 dp, the monogram 46.
                    val controls = boxes().drop(2).filterNot { it == place }
                    assertEquals(5, controls.size, "$scene: controls ${controls.map { it.shown() }}")
                    for (control in controls) {
                        val w = control.right.value - control.left.value
                        val h = control.bottom.value - control.top.value
                        assertTrue(near(w, h) && (near(48f, w) || near(46f, w)), "$scene: a control is ${control.shown()}")
                    }
                    val reportedHeight = reported.height
                    assertTrue(reportedHeight != null && near(height, reportedHeight.value), "$scene: the bar reported $reportedHeight, drawn $height dp")
                }
            }
        }
    }

    /**
     * Where nothing in the bar has grown, the room the reading screens keep under it is its design
     * height at every density, though the bar drawn there is its rows rounded to whole pixels one by
     * one: 229 px at density 2.75 (83.27 dp), 287 at 2.625 with the strip (109.33 dp), and the same at
     * 1.5, 1.75, 2.5, 2.8125 and 3.75. So between 100 % and the first cut the reader's end and its follow
     * room, the Back-to-ayah pill and the Mushaf's page keep the pixel the 100 % guard keeps for them
     * (spec §3). The bar's rows are [playerBarRows]', pixel for pixel.
     */
    @Test
    fun whereNothingGrewTheRoomKeptIsTheDesignHeightAtEveryDensity() = inLanguage("en") {
        val failures = mutableListOf<String>()
        for (d in listOf(1.5f, 1.75f, 2f, 2.5f, 2.625f, 2.75f, 2.8125f, 3f, 3.5f, 3.75f)) {
            for ((kind, state) in states) runComposeUiTest {
                val reported = Reported()
                scene(1.15f, state, surahName("en"), reported, density = d)
                val height = reported.height
                if (height == null) {
                    failures += "$kind at density $d: no height reported"
                } else {
                    val rows = playerBarRows(state).sumOf { (it.value * d).roundToInt() }
                    val drawn = (height.value * d).roundToInt()
                    if (drawn != rows) failures += "$kind at density $d: the bar is $drawn px, its rows $rows"
                    val room = barClearance(state, height, 1.15f, d)
                    if (room != playerBarHeight(state)) failures += "$kind at density $d: the room kept is $room for a bar of $height ($drawn px), not ${playerBarHeight(state)}"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    private companion object {
        const val BAR = "player-bar"
        const val ROOM = 400f
    }
}
