package world.taqwa.app.feature.quran

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.design.components.TaqwaRow
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.quran.ReadingSettings
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_sheet_size
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The size slider's drawn thumb looks exactly as material3's did (accessibility round 2, the
 * whole-branch review): the thumb is now painted behind itself so it is no semantics child of the
 * slider, which is what lets Android say the slider's name. The slider as [ReadingSizeSlider] draws
 * it is compared pixel for pixel with [MaterialThumbSlider], the same composable with material3's
 * own `SliderDefaults.Thumb`, as it was before: at rest enabled and disabled, light and dark, and
 * held under a finger and dragged, when material3 halves the thumb's width. Each picture is taken in
 * a composition of its own at the same place, so the two differ only by their thumbs.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class)
class SizeSliderThumbTest {

    private val format = createPlatformFormat()

    private enum class Hold { REST, PRESSED, DRAGGED }

    /** What the reference slider's thumb holds, as it changes. */
    private var referenceHeld = emptyList<Interaction>()

    /** What the reference slider's thumb was holding when the last picture was taken. */
    private var heldWhenTaken = emptyList<Interaction>()

    /**
     * [ReadingSizeSlider] as it was before its thumb was drawn: material3's `SliderDefaults.Thumb`,
     * everything else as it is. It notes what its thumb holds, so the held pictures are known to be
     * of a held thumb; noting it draws nothing.
     */
    @Composable
    private fun MaterialThumbSlider(settings: ReadingSettings, enabled: Boolean) {
        val colors = LocalTaqwaColors.current
        val format = LocalPlatformFormat.current
        var liveSize by remember(settings.arabicSizeSp) { mutableStateOf(settings.arabicSizeSp.toFloat()) }
        val sizeLabel = stringResource(Res.string.quran_sheet_size)
        val sizeNow = format.localizedDigits(liveSize.roundToInt())
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.clearAndSetSemantics {}) {
                TaqwaRow(label = sizeLabel, value = sizeNow)
            }
            val sliderInteractions = remember { MutableInteractionSource() }
            LaunchedEffect(sliderInteractions) {
                val held = mutableListOf<Interaction>()
                sliderInteractions.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> held.add(interaction)
                        is PressInteraction.Release -> held.remove(interaction.press)
                        is PressInteraction.Cancel -> held.remove(interaction.press)
                        is DragInteraction.Start -> held.add(interaction)
                        is DragInteraction.Stop -> held.remove(interaction.start)
                        is DragInteraction.Cancel -> held.remove(interaction.start)
                    }
                    referenceHeld = held.toList()
                }
            }
            val sliderColors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.track,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
                disabledThumbColor = colors.accent.copy(alpha = 0.4f),
                disabledActiveTrackColor = colors.accent.copy(alpha = 0.4f),
                disabledInactiveTrackColor = colors.track.copy(alpha = 0.4f),
                disabledActiveTickColor = Color.Transparent,
                disabledInactiveTickColor = Color.Transparent,
            )
            Slider(
                value = liveSize,
                onValueChange = { liveSize = it },
                onValueChangeFinished = {},
                valueRange = ReadingSettings.MIN_SIZE.toFloat()..ReadingSettings.MAX_SIZE.toFloat(),
                steps = (ReadingSettings.MAX_SIZE - ReadingSettings.MIN_SIZE) / ReadingSettings.SIZE_STEP - 1,
                enabled = enabled,
                colors = sliderColors,
                interactionSource = sliderInteractions,
                thumb = {
                    SliderDefaults.Thumb(
                        interactionSource = sliderInteractions,
                        colors = sliderColors,
                        enabled = enabled,
                        thumbSize = DpSize(20.dp, 20.dp),
                    )
                },
                track = { sliderState ->
                    SliderDefaults.Track(
                        sliderState = sliderState,
                        colors = sliderColors,
                        enabled = enabled,
                        drawStopIndicator = null,
                        thumbTrackGapSize = 0.dp,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = sizeLabel
                        stateDescription = sizeNow
                    },
            )
        }
    }

    /** One picture of a slider in a composition of its own, held as [hold] says. */
    private fun picture(dark: Boolean, enabled: Boolean, hold: Hold, slider: @Composable (ReadingSettings, Boolean) -> Unit): ImageBitmap {
        lateinit var image: ImageBitmap
        referenceHeld = emptyList()
        runComposeUiTest {
            setContent {
                // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
                TaqwaThemeBody(dark = dark) {
                    CompositionLocalProvider(LocalPlatformFormat provides format) {
                        Box(Modifier.width(360.dp).testTag(SLIDER)) { slider(ReadingSettings(arabicSizeSp = 28), enabled) }
                    }
                }
            }
            waitForIdle()
            val line = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            when (hold) {
                Hold.REST -> Unit
                Hold.PRESSED -> line.performTouchInput { down(center) }
                // Past the touch slop and back, so the drag has begun and the finger is where it
                // went down.
                Hold.DRAGGED -> line.performTouchInput {
                    down(center)
                    moveBy(Offset(width / 8f, 0f))
                    moveBy(Offset(-width / 8f, 0f))
                }
            }
            waitForIdle()
            image = onNodeWithTag(SLIDER).captureToImage()
            heldWhenTaken = referenceHeld
            if (hold != Hold.REST) line.performTouchInput { up() }
            waitForIdle()
        }
        return image
    }

    /** Null when the two pictures are the same pixel for pixel, else what differs. */
    private fun differences(drawn: ImageBitmap, material: ImageBitmap): String? {
        if (drawn.width != material.width || drawn.height != material.height) {
            return "${drawn.width} x ${drawn.height} against ${material.width} x ${material.height}"
        }
        val a = drawn.toPixelMap()
        val b = material.toPixelMap()
        var count = 0
        var first: String? = null
        for (y in 0 until drawn.height) for (x in 0 until drawn.width) {
            if (a[x, y] != b[x, y]) {
                count++
                if (first == null) first = "($x, $y) ${a[x, y]} against ${b[x, y]}"
            }
        }
        return if (count == 0) null else "$count pixels differ, the first at $first"
    }

    private fun drawnSlider(): @Composable (ReadingSettings, Boolean) -> Unit = { settings, enabled ->
        ReadingSizeSlider(settings, enabled = enabled, onChange = {})
    }

    private fun materialSlider(): @Composable (ReadingSettings, Boolean) -> Unit = { settings, enabled ->
        MaterialThumbSlider(settings, enabled)
    }

    @Test
    fun atRestTheDrawnThumbIsMaterialsPixelForPixel() {
        val failures = mutableListOf<String>()
        for (dark in listOf(false, true)) for (enabled in listOf(true, false)) {
            val drawn = picture(dark, enabled, Hold.REST, drawnSlider())
            val material = picture(dark, enabled, Hold.REST, materialSlider())
            differences(drawn, material)?.let { failures += "dark $dark, enabled $enabled: $it" }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    @Test
    fun heldAndDraggedTheDrawnThumbIsMaterialsPixelForPixel() {
        val failures = mutableListOf<String>()
        val pictures = mutableMapOf<Hold, ImageBitmap>()
        for (hold in listOf(Hold.PRESSED, Hold.DRAGGED)) {
            val drawn = picture(dark = false, enabled = true, hold = hold, slider = drawnSlider())
            val material = picture(dark = false, enabled = true, hold = hold, slider = materialSlider())
            if (hold == Hold.DRAGGED) {
                assertTrue(heldWhenTaken.any { it is DragInteraction.Start }, "the drag had not begun when the picture was taken: $heldWhenTaken")
            }
            differences(drawn, material)?.let { failures += "$hold: $it" }
            pictures[hold] = material
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        // The dragged picture is not the pressed one: the held thumb's narrower shape (or the size it
        // was dragged to) is in it, so the comparison above was made on a held thumb.
        assertNotEquals(null, differences(pictures.getValue(Hold.DRAGGED), pictures.getValue(Hold.PRESSED)))
    }

    private companion object {
        const val SLIDER = "slider"
    }
}
