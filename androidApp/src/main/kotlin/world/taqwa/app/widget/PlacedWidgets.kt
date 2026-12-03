package world.taqwa.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import kotlin.math.roundToInt
import world.taqwa.app.crash.PlacedWidget
import world.taqwa.app.crash.WidgetCard
import world.taqwa.app.crash.WidgetDiagnostics

/**
 * Every Taqwa widget on a home screen now, for the support email's widget line (`WidgetDiagnostics`
 * in `shared`, which reaches this through `androidPlacedWidgetsHook`): each by a short name, the
 * cell the launcher gives it in portrait, and for a prayer widget the card it draws there, asked of
 * [prayerCardChoice] with the mirror and the phone's text size, as the widget itself asks.
 *
 * The Prayer times widget first, then Next prayer, then the ayah, each by the launcher's id. Null
 * where the phone has no AppWidgetManager, which cannot tell, as `androidWidgetPlacementHook` says.
 * A widget whose cell could not be read is still named.
 */
internal fun placedWidgets(context: Context): List<PlacedWidget>? {
    val manager = AppWidgetManager.getInstance(context) ?: return null
    // Read once for every prayer widget, and only if there is one.
    val render by lazy { readWidgetRender(context, redrawRevision = 0) }
    return PROVIDERS.flatMap { (receiver, name, prayer) ->
        manager.getAppWidgetIds(ComponentName(context, receiver)).sorted().map { id ->
            val cell = runCatching { portraitCell(manager.getAppWidgetOptions(id)) }.getOrNull()
            val card = if (prayer && cell != null) {
                runCatching { cardOf(prayerCardChoice(context, render, cell.first, cell.second)) }.getOrNull()
            } else {
                null
            }
            PlacedWidget(name, cell?.first?.roundToInt(), cell?.second?.roundToInt(), card)
        }
    }
}

/** Each provider, the line's name for it, and whether it is a prayer widget, which draws a card. */
private val PROVIDERS = listOf(
    Triple(TaqwaMediumWidgetReceiver::class.java, "prayer", true),
    Triple(TaqwaSmallWidgetReceiver::class.java, "next", true),
    Triple(TaqwaAyahWidgetReceiver::class.java, "ayah", false),
)

/** The portrait cell from the launcher's options, as [WidgetDiagnostics.portraitSize] picks it. */
private fun portraitCell(options: Bundle): Pair<Float, Float>? {
    val sizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        @Suppress("DEPRECATION")
        options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().map { it.width to it.height }
    } else {
        emptyList()
    }
    return WidgetDiagnostics.portraitSize(
        sizes,
        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
    )
}

private fun cardOf(choice: PrayerCardChoice): WidgetCard = when (choice.fit) {
    is TwoColumnFit -> WidgetCard.TWO_COLUMN
    is StackedFit -> WidgetCard.STACKED
    is TinyFit -> WidgetCard.SINGLE_CELL
    is StripFit -> WidgetCard.STRIP
}
