import SwiftUI
import WidgetKit

// What the complications' views and their gallery name that the Mac does not have, so that
// `WatchViews` can compile them as they are and `NextPrayerViewsTests` can draw them. Nothing here is
// in a watch target: there each name is WidgetKit's, SwiftUI's or the app's own.

/// The four accessory families, which WidgetKit keeps from the Mac.
enum WidgetFamily {
    case accessoryCircular, accessoryCorner, accessoryRectangular, accessoryInline
}

extension View {
    /// The words a face draws along its bezel. The Mac has no bezel: the gallery writes the corner's
    /// line under its ring.
    func widgetLabel(@ViewBuilder label: () -> some View) -> some View { self }
}

extension WidgetCenter {
    func invalidateRelevance(ofKind kind: String) {}
}

/// The arch, the one image in the watch's asset catalogue, which the Mac's tests do not have: read from
/// its drawing there, once.
func Image(_ name: String) -> SwiftUI.Image {
    SwiftUI.Image(nsImage: arch).renderingMode(.template)
}

private let arch: NSImage = {
    let drawing = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent() // WatchViews
        .deletingLastPathComponent() // Tests
        .deletingLastPathComponent() // WatchCore
        .deletingLastPathComponent() // iosApp
        .appendingPathComponent("WatchShared/WatchAssets.xcassets/TaqwaArch.imageset/TaqwaArch.svg")
    return NSImage(contentsOf: drawing) ?? NSImage()
}()

/// The app's model, as much of it as the gallery reads.
final class AppModel: ObservableObject {
    let feed: WatchFeed?
    let newerVersionSeen = false
    let clock: AppClock

    init(feed: WatchFeed?, clock: AppClock) {
        self.feed = feed
        self.clock = clock
    }
}
