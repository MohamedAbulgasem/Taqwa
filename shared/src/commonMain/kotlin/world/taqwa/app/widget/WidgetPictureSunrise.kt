package world.taqwa.app.widget

/**
 * Whether the in-app picture of the wide prayer widget draws the day's Sunrise as its list's sixth
 * row (widget sunrise, D2): as this platform's own widget decides it for the cell the picture stands
 * for, at the size the picture is drawn at ([fontScale], with [spToDp] the phone's own sp to dp), in
 * the interface's language ([languageTag]) and digits ([nativeDigits]), as the mirror is written.
 * Asked only for a content that carries a sunrise, which it does only while Show sunrise is on.
 */
internal expect fun pictureDrawsSunrise(
    content: WidgetContent,
    fontScale: Float,
    languageTag: String,
    nativeDigits: Boolean,
    spToDp: (Float) -> Float,
): Boolean
