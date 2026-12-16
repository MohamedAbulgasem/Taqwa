package world.taqwa.app.widget

import android.app.Application
import android.content.Context
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import world.taqwa.app.domain.Prayer
import world.taqwa.app.domain.WidgetBackground
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The prayer widget's countdown block as a launcher holds it: Glance's own RemoteViews for the stacked card (the 2x2)
 * and the two-column card (the one-row and 4x2 cells), applied by Robolectric's Android the way a launcher applies a
 * widget's draws, a new draw onto the views of the last one wherever the layout is the same.
 *
 * Build 7 drew a Persian, Arabic or Urdu card's number and time in boxes shorter than their lines, as heights on their
 * TextViews, and a Latin card drawn next on the same widget kept them (emulator, Android 16, 5 December 2026). Build
 * 8a stated the Latin lines' own heights, which Glance sends from Android 13 only. Now a box is a view of its own
 * ([BlockLine]), so no countdown or clock TextView ever carries a height, on any version, and a Latin card drawn on a
 * boxed card's views is the card drawn fresh. Robolectric runs Android 13 and Android 16 here, the versions on this
 * Mac; Android 12 and 12L, where Glance sends no wrapped height, are held by the first test, which needs no height
 * to be sent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33, 36])
class BlockLineLauncherTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun aBoxedLineIsABoxAroundATextThatHasNoHeightOfItsOwn() {
        for (card in Card.entries) {
            val views = card.drawn(persian, boxed = true)
            val (label, number, clock) = blockTexts(views)
            for ((name, line, box) in listOf(Triple("number", number, card.numberBoxDp), Triple("time", clock, card.clockBoxDp))) {
                assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, line.layoutParams.height, "${card.name} $name: its TextView")
                val holder = line.parent as View
                assertEquals(px(box), holder.layoutParams.height, "${card.name} $name: the box around it")
                assertTrue(label.parent !== holder, "${card.name} $name: a view of its own between the line and the block")
            }
        }
    }

    @Test
    fun aLineAtItsOwnHeightIsABareTextInTheBlock() {
        for (card in Card.entries) {
            val (label, number, clock) = blockTexts(card.drawn(english, boxed = false))
            for ((name, line) in listOf("number" to number, "time" to clock)) {
                assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, line.layoutParams.height, "${card.name} $name")
                assertTrue(label.parent === line.parent, "${card.name} $name: in the block's own column")
            }
        }
    }

    @Test
    fun aCardDrawnOnTheViewsOfACardWithOtherLinesIsTheCardDrawnFresh() {
        val orders = listOf(
            (persian to true) to (english to false),
            (english to false) to (persian to true),
        )
        for (card in Card.entries) for ((first, then) in orders) {
            val where = "${card.name}: ${first.first.languageTag} then ${then.first.languageTag}"
            val earlier = card.remoteViews(first.first, first.second)
            val later = card.remoteViews(then.first, then.second)
            assertEquals(earlier.layoutId, later.layoutId, "$where: the launcher applies the draw onto the views it has")
            val host = FrameLayout(context)
            val root = earlier.apply(context, host).also(host::addView)
            later.reapply(context, root)
            laidOut(host, card)
            val fresh = card.drawn(then.first, then.second)
            assertEquals(placed(fresh), placed(host), where)
        }
    }

    /** The two cards that draw a countdown block, at a cell each, with a Persian-like box and the lines' own heights. */
    private enum class Card(val cell: DpSize, val numberBoxDp: Float, val clockBoxDp: Float) {
        Stacked(DpSize(161.dp, 202.dp), numberBoxDp = 52f, clockBoxDp = 20f),
        TwoColumn(DpSize(339.dp, 93.dp), numberBoxDp = 34f, clockBoxDp = 16f);

        fun fit(boxed: Boolean): PrayerCardFit = when (this) {
            Stacked -> StackedFit(
                countdownSp = 44f, labelSp = 15f, clockSp = 15f, gapDp = 4f,
                numberBoxDp = if (boxed) numberBoxDp else 0f, clockBoxDp = if (boxed) clockBoxDp else 0f,
            )
            TwoColumn -> TwoColumnFit(
                countdownSp = 30f, labelSp = 13f, clockSp = 13f, leftWidthDp = 120f, padVDp = 8f, listInsetDp = 2f, rowSp = 12f,
                numberBoxDp = if (boxed) numberBoxDp else 0f, clockBoxDp = if (boxed) clockBoxDp else 0f,
            )
        }
    }

    private fun Card.remoteViews(render: WidgetRender, boxed: Boolean): RemoteViews {
        val fit = fit(boxed)
        return runBlocking {
            DrawOnce {
                when (fit) {
                    is StackedFit -> StackedCard(render, fit)
                    is TwoColumnFit -> TwoColumnCard(render, fit, render.content?.rows)
                    else -> error("no countdown block in $fit")
                }
            }.compose(context, size = cell)
        }
    }

    private fun Card.drawn(render: WidgetRender, boxed: Boolean): ViewGroup {
        val host = FrameLayout(context)
        host.addView(remoteViews(render, boxed).apply(context, host))
        laidOut(host, this)
        return host
    }

    private fun laidOut(host: ViewGroup, card: Card) {
        val w = px(card.cell.width.value)
        val h = px(card.cell.height.value)
        host.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        host.layout(0, 0, w, h)
    }

    /** The block's heading, number and time: the first three TextViews in drawing order. */
    private fun blockTexts(root: View): Triple<TextView, TextView, TextView> {
        val texts = buildList { collect(root, this) }
        return Triple(texts[0], texts[1], texts[2])
    }

    private fun collect(view: View, into: MutableList<TextView>) {
        if (view is TextView) into += view
        if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i), into)
    }

    /** Every TextView's text, its place on the card and its drawn size. */
    private fun placed(root: View): List<String> = buildList<TextView> { collect(root, this) }.map { text ->
        var left = 0
        var top = 0
        var view: View = text
        while (view !== root) {
            left += view.left
            top += view.top
            view = view.parent as View
        }
        "${text.text} at $left,$top ${text.width}x${text.height}"
    }

    private fun px(dp: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.resources.displayMetrics).toInt()

    private class DrawOnce(private val content: @Composable () -> Unit) : GlanceAppWidget() {
        override val sizeMode: SizeMode = SizeMode.Exact

        override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { content() }
    }

    private companion object {
        val colors = WidgetPalette.colorsFor(WidgetBackground.FOLLOW_THEME, systemIsDark = false)

        fun render(languageTag: String, arabicIndicDigits: Boolean, heading: String) = WidgetRender(
            content = WidgetContent(
                nextPrayerDisplayName = "Asr",
                countdownMinutes = 74,
                nextClockTime = "16:10",
                rows = Prayer.entries.take(5).map { WidgetPrayerRow(it, it.name, "12:00", isCurrent = false) },
                ringProgress = 0.5f,
                countdownLabel = heading,
            ),
            remainingMinutes = 74,
            colors = colors,
            arabicIndicDigits = arabicIndicDigits,
            languageTag = languageTag,
        )

        /** Persian's Arabic-Indic digits from the widget's own digit rule; the heading's script does not matter here. */
        val persian = render("fa", arabicIndicDigits = true, heading = "Asr")
        val english = render("en", arabicIndicDigits = false, heading = "Asr in")
    }
}
