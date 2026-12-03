package world.taqwa.app.widget

/**
 * The Android two-column card's own decision for the 4x2 the picture stands for
 * ([PrayerWidgetFit.pictured]), its rows measured as this phone draws the widget's text. The
 * language and digits are already in the rows, which are all that decision measures.
 */
internal actual fun pictureDrawsSunrise(
    content: WidgetContent,
    fontScale: Float,
    languageTag: String,
    nativeDigits: Boolean,
    spToDp: (Float) -> Float,
): Boolean = PrayerWidgetFit.pictured(content, WidgetTextScale.of(fontScale, spToDp), WidgetListWidths::sixRows).drawsSunrise
