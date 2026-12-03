package world.taqwa.app.crash

import world.taqwa.app.widget.placedWidgets

/**
 * The placed widgets as WidgetKit reports them, through the hook the Widgets screen asks
 * (`iosWidgetPlacementHook`): each by its name and its family, in a fixed order, since WidgetKit's
 * is not. Read when the email is written, waiting at most [WidgetDiagnostics.READ_MILLIS]; a
 * WidgetKit failure or a slow answer is no line at all. The iPhone has no home screen app to name,
 * and no Glance.
 */
actual suspend fun widgetState(): WidgetState? =
    placedWidgets(WidgetDiagnostics.READ_MILLIS)?.let { widgets -> WidgetState(iosPlacedWidgets(widgets)) }

/** "TaqwaHomeWidget systemMedium" as the line's "prayer medium"; a kind or family this build does not know as WidgetKit names it. */
internal fun iosPlacedWidgets(widgets: List<String>): List<PlacedWidget> = widgets
    .map { widget ->
        val kind = widget.substringBefore(' ')
        val family = widget.substringAfter(' ', missingDelimiterValue = "").trim().ifEmpty { null }
        kind to family?.let(::familyWord)
    }
    .sortedWith(compareBy({ rank(KINDS.keys.toList(), it.first) }, { it.second?.let { word -> rank(FAMILIES, word) } ?: -1 }))
    .map { (kind, family) -> PlacedWidget(KINDS[kind] ?: kind, family = family) }

/** The kinds in `iosApp/TaqwaWidget`, in the line's order, by the names the Widgets screen gives them. */
private val KINDS = linkedMapOf(
    "TaqwaHomeWidget" to "prayer",
    "TaqwaAyahWidget" to "ayah",
    "TaqwaLockScreenWidget" to "lock",
)

private val FAMILIES = listOf("small", "medium", "large", "extraLarge", "circular", "rectangular", "inline")

/** "systemMedium" as "medium", "accessoryCircular" as "circular"; any qualifier before a dot left out. */
private fun familyWord(family: String): String {
    val name = family.substringAfterLast('.')
    val word = listOf("system", "accessory").firstOrNull { name.startsWith(it) && name.length > it.length }
        ?.let { name.removePrefix(it) } ?: name
    return word.replaceFirstChar { it.lowercaseChar() }
}

/** Where [value] stands in [order]; after all of them when it is not there. */
private fun <T> rank(order: List<T>, value: T): Int = order.indexOf(value).let { if (it < 0) order.size else it }
