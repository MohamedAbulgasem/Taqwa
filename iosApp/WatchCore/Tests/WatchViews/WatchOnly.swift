import SwiftUI
import WidgetKit

// What the complications' views name that the Mac does not have, so that `WatchViews` can compile
// them as they are and `NextPrayerViewsTests` can draw them. Nothing here is in a watch target: there
// each name is WidgetKit's or SwiftUI's.

/// The four accessory families, which WidgetKit keeps from the Mac.
enum WidgetFamily {
    case accessoryCircular, accessoryCorner, accessoryRectangular, accessoryInline
}

extension View {
    /// The words a face draws along its bezel. The Mac has no bezel, and draws none.
    func widgetLabel(@ViewBuilder label: () -> some View) -> some View { self }
}

extension WidgetCenter {
    func invalidateRelevance(ofKind kind: String) {}
}
