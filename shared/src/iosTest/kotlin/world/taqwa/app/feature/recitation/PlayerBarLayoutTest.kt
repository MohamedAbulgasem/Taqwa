package world.taqwa.app.feature.recitation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.quran.TextKind
import world.taqwa.app.recitation.Reciter
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.recitation_a11y_pause
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The player bar at the default text size, laid out and coloured as it was before accessibility
 * round 2 gave it words (spec §3, "Nothing drawn moves"): the bar's own box (83 dp, 109 with the
 * incoming strip), the seek line's and every control a finger can reach (the monogram, the place,
 * previous, play, next and close) keep the bounds they had, in English and Arabic, between readings
 * and while the voice reads; and the hairline, the surface, the line's fill and track and the play
 * disc keep their colours. The numbers were read from the bar as it was before its words were added,
 * in the simulator harness's own window.
 */
@OptIn(ExperimentalTestApi::class)
class PlayerBarLayoutTest {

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

    private fun ComposeUiTest.scene(state: BarState, surahName: String = "Al-Baqarah", incomingName: String = "") {
        val format = createPlatformFormat()
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalDensity provides Density(density.density, 1f),
                ) {
                    Box(Modifier.size(400.dp, 200.dp)) {
                        PlayerBar(
                            bar = state,
                            surahName = surahName,
                            onToggle = {},
                            onNext = {},
                            onPrevious = {},
                            onOpenPicker = {},
                            onDismiss = {},
                            modifier = Modifier.testTag(BAR),
                            incomingSurahName = incomingName,
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    /** The bar's box, the seek line's, then every reachable control top to bottom and start to end. */
    private fun ComposeUiTest.boxes(): List<DpRect> {
        val clickable = onAllNodes(hasClickAction())
        val controls = clickable.fetchSemanticsNodes().indices.map { clickable[it].getUnclippedBoundsInRoot() }
            .sortedWith(compareBy<DpRect>({ it.top.value }, { it.left.value }))
        val seek = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).getUnclippedBoundsInRoot()
        return listOf(onNodeWithTag(BAR).getUnclippedBoundsInRoot(), seek) + controls
    }

    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = DpRect(left.dp, top.dp, right.dp, bottom.dp)

    /** Compose's own tolerance for a bounds assertion: half a dp, under a pixel at any density. */
    private fun assertSame(expected: List<DpRect>, actual: List<DpRect>, scene: String) {
        val shown = actual.joinToString(",\n") { "rect(${it.left.value}f, ${it.top.value}f, ${it.right.value}f, ${it.bottom.value}f)" }
        assertEquals(expected.size, actual.size, "$scene: boxes\n$shown")
        for (i in expected.indices) {
            val e = expected[i]
            val a = actual[i]
            val same = listOf(e.left to a.left, e.top to a.top, e.right to a.right, e.bottom to a.bottom)
                .all { (x, y) -> abs(x.value - y.value) <= 0.5f }
            assertTrue(same, "$scene: box $i is at $a, not $e\n$shown")
        }
    }

    @Test
    fun theBarKeepsItsBoxesBetweenReadings() = inLanguage("en") {
        runComposeUiTest {
            scene(bar)
            assertSame(englishPlain, boxes(), "English")
        }
    }

    @Test
    fun theBarKeepsItsBoxesWhileTheVoiceReads() = inLanguage("en") {
        runComposeUiTest {
            scene(bar.copy(readingAloud = TextKind.TRANSLATION))
            assertSame(englishPlain, boxes(), "English, reading aloud")
        }
    }

    @Test
    fun theBarKeepsItsBoxesWithTheIncomingStrip() = inLanguage("en") {
        runComposeUiTest {
            scene(bar.copy(incoming = IncomingDownload(3, reciter, 0.38f)), incomingName = "Al-Imran")
            assertSame(englishIncoming, boxes(), "English, incoming")
        }
    }

    @Test
    fun theBarKeepsItsBoxesInArabic() = inLanguage("ar") {
        runComposeUiTest {
            scene(bar, surahName = "البقرة")
            assertSame(arabicPlain, boxes(), "Arabic")
        }
    }

    @Test
    fun theBarKeepsItsColours() = inLanguage("en") {
        runComposeUiTest {
            scene(bar)
            val px = density.density
            val pixels = onNodeWithTag(BAR).captureToImage().toPixelMap()
            fun at(xDp: Float, yDp: Float): Color = pixels[(xDp * px).toInt(), (yDp * px).toInt()]
            assertEquals(LightColors.hairline, at(200f, 0f), "the hairline over the bar")
            assertEquals(LightColors.surface, at(2f, 10f), "the bar's surface")
            // The seek line, 3 dp: its fill from the reading edge at 10 %, then the track.
            val seek = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).getUnclippedBoundsInRoot()
            fun lineIn(xDp: Float): List<Color> =
                ((seek.top.value * px).roundToInt() until (seek.bottom.value * px).roundToInt())
                    .map { pixels[(xDp * px).toInt(), it] }
                    .filter { it != LightColors.surface }
            val fill = lineIn(seek.left.value + 6f)
            val track = lineIn(seek.right.value - 6f)
            assertEquals((3 * px).roundToInt(), fill.size, "the fill is 3 dp")
            assertTrue(fill.all { it == LightColors.accent }, "the fill is the accent: $fill")
            assertEquals((3 * px).roundToInt(), track.size, "the track is 3 dp")
            assertTrue(track.all { it == LightColors.track }, "the track is the track: $track")
            // The play disc, above its glyph.
            val play = onNode(hasContentDescription(getString(Res.string.recitation_a11y_pause))).getUnclippedBoundsInRoot()
            val centreX = (play.left.value + play.right.value) / 2f
            val centreY = (play.top.value + play.bottom.value) / 2f
            assertEquals(LightColors.accent, at(centreX, centreY - 14f), "the play disc")
        }
    }

    // The bar, the seek line, then the place, previous, play, next, close and the monogram (whose
    // box sits a dp lower than the buttons', so it sorts last).
    private val englishPlain = listOf(
        rect(0f, 0f, 400f, 83f),
        rect(63f, 1f, 337f, 27f),
        rect(58f, 27f, 196f, 83f),
        rect(196f, 31f, 244f, 79f),
        rect(244f, 31f, 292f, 79f),
        rect(292f, 31f, 340f, 79f),
        rect(340f, 31f, 388f, 79f),
        rect(12f, 32f, 58f, 78f),
    )
    private val englishIncoming = listOf(
        rect(0f, 0f, 400f, 109f),
        rect(63f, 27f, 337f, 53f),
        rect(58f, 53f, 196f, 109f),
        rect(196f, 57f, 244f, 105f),
        rect(244f, 57f, 292f, 105f),
        rect(292f, 57f, 340f, 105f),
        rect(340f, 57f, 388f, 105f),
        rect(12f, 58f, 58f, 104f),
    )
    private val arabicPlain = listOf(
        rect(0f, 0f, 400f, 83f),
        rect(64f, 1f, 336f, 27f),
        rect(58f, 27f, 196f, 83f),
        rect(196f, 31f, 244f, 79f),
        rect(244f, 31f, 292f, 79f),
        rect(292f, 31f, 340f, 79f),
        rect(340f, 31f, 388f, 79f),
        rect(12f, 32f, 58f, 78f),
    )

    private companion object {
        const val BAR = "player-bar"
    }
}
