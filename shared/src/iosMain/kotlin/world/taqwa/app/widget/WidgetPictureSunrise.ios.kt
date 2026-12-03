package world.taqwa.app.widget

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.UIKit.UIDevice
import platform.UIKit.UIScreen

/**
 * What the Swift app's `TaqwaMediumWidgetFit` answers for the picture (widget sunrise, D2 and D6):
 * whether the iPhone's medium prayer widget, its content [width] x [height] points, draws
 * [content]'s sunrise, as that widget's own SwiftUI card decides it (`TaqwaHomeWidgetView`), in
 * [languageTag]'s face, with Arabic-Indic digits where [arabicIndicDigits], and with the reader's
 * Bold Text. SwiftUI is reachable from Swift alone, as `WidgetCenter` is, so the question is a hook
 * the app installs at launch ([WidgetPictureBridge.mediumWidget]).
 *
 * Public, and in Swift a protocol.
 */
interface MediumWidgetSunriseHook {
    fun drawsSunrise(
        content: WidgetContent,
        languageTag: String,
        arabicIndicDigits: Boolean,
        width: Double,
        height: Double,
    ): Boolean
}

/**
 * The hook, set from `iOSApp.init`; null until then, in tests that set none, and always in the
 * widget extension, which draws no picture.
 */
object WidgetPictureBridge {
    var mediumWidget: MediumWidgetSunriseHook? = null
}

/**
 * The iPhone's medium widget's own decision for this iPhone (D6): the content size of its medium
 * widget ([IphoneMediumWidget]) asked of the widget's card through the hook. No hook, or a hook that
 * throws, keeps the picture's five rows, as with Show sunrise off. [fontScale] and [spToDp] are not
 * asked: the medium widget's texts are a fixed size whatever the reader's text size.
 */
internal actual fun pictureDrawsSunrise(
    content: WidgetContent,
    fontScale: Float,
    languageTag: String,
    nativeDigits: Boolean,
    spToDp: (Float) -> Float,
): Boolean {
    val hook = WidgetPictureBridge.mediumWidget ?: return false
    val size = thisIphonesMediumContent()
    return runCatching { hook.drawsSunrise(content, languageTag, nativeDigits, size.width, size.height) }.getOrDefault(false)
}

/** This iPhone's medium widget's content, from its screen's size in points and its iOS. */
@OptIn(ExperimentalForeignApi::class)
internal fun thisIphonesMediumContent(): IphoneMediumWidget.Size {
    val (width, height) = UIScreen.mainScreen.bounds.useContents { size.width to size.height }
    val major = UIDevice.currentDevice.systemVersion.substringBefore('.').toIntOrNull() ?: 0
    return IphoneMediumWidget.contentSize(width, height, major)
}

/**
 * The iPhone's medium Home Screen widget, in points (widget sunrise, D6). The app runs on iOS 16 and
 * later, on iPhone alone (`IPHONEOS_DEPLOYMENT_TARGET`, `TARGETED_DEVICE_FAMILY` 1).
 */
internal object IphoneMediumWidget {

    data class Size(val width: Double, val height: Double)

    /**
     * Apple's published widget sizes (Human Interface Guidelines, Widgets): the screen's portrait
     * size in points, as `UIScreen` gives it under Display Zoom too (a zoomed iPhone SE is
     * 320 x 568), to its medium widget's size.
     */
    val Published: List<Pair<Size, Size>> = listOf(
        Size(430.0, 932.0) to Size(364.0, 170.0),
        Size(428.0, 926.0) to Size(364.0, 170.0),
        Size(414.0, 896.0) to Size(360.0, 169.0),
        Size(414.0, 736.0) to Size(348.0, 157.0),
        Size(393.0, 852.0) to Size(338.0, 158.0),
        Size(390.0, 844.0) to Size(338.0, 158.0),
        Size(375.0, 812.0) to Size(329.0, 155.0),
        Size(375.0, 667.0) to Size(321.0, 148.0),
        Size(360.0, 780.0) to Size(329.0, 155.0),
        Size(320.0, 568.0) to Size(292.0, 141.0),
    )

    /**
     * WidgetKit's content margins on each side from iOS 17, where the card's background is the
     * widget container's (`TaqwaWidgetSurface`). On iOS 16 there are none, and the card adds none.
     */
    const val MARGIN_FROM_IOS_17: Double = 16.0

    /**
     * The medium widget on a screen [screenWidth] x [screenHeight] points, either way up: the
     * published size for a published screen, and for any other the size of the published screen
     * nearest below it (the widest no wider, then the tallest no taller), or the smallest.
     */
    fun widgetSize(screenWidth: Double, screenHeight: Double): Size {
        val width = minOf(screenWidth, screenHeight)
        val height = maxOf(screenWidth, screenHeight)
        Published.firstOrNull { (screen, _) -> screen.width == width && screen.height == height }?.let { return it.second }
        return Published
            .filter { (screen, _) -> screen.width <= width && screen.height <= height }
            .maxWithOrNull(compareBy<Pair<Size, Size>> { it.first.width }.thenBy { it.first.height })
            ?.second
            ?: Published.minBy { it.second.height }.second
    }

    /** What the card is given of [widgetSize]: all of it on iOS 16, inside the margins from iOS 17. */
    fun contentSize(screenWidth: Double, screenHeight: Double, systemMajorVersion: Int): Size {
        val widget = widgetSize(screenWidth, screenHeight)
        if (systemMajorVersion < 17) return widget
        return Size(widget.width - 2 * MARGIN_FROM_IOS_17, widget.height - 2 * MARGIN_FROM_IOS_17)
    }
}
