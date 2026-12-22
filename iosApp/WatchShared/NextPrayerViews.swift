import SwiftUI
import WidgetKit

/// The next-prayer widget's kind, named in both targets, and what the watch app does once it has
/// stored a feed (or seen a newer format): every timeline is reloaded, and on watchOS 11 and later
/// the Smart Stack's relevance is marked stale too. watchOS asks `relevance()` only now and then,
/// so without it the first feed, or a new city's, would not lift Taqwa before the coming prayers
/// until that next ask (P4.6 review round 1; `WidgetCenter.invalidateRelevance(ofKind:)`).
enum NextPrayerWidgets {
    /// The kind Task 4's placeholder kept, so a complication placed then stays placed.
    static let kind = "TaqwaNextPrayer"

    static func reload() {
        WidgetCenter.shared.reloadAllTimelines()
        if #available(watchOS 11.0, *) {
            WidgetCenter.shared.invalidateRelevance(ofKind: kind)
        }
    }
}

/// The next-prayer widget in one family (plan 4 Task 6, `faces.js`'s `aCircular`, `aAnalog`'s
/// corner, `aRect`, `aUtility` and `aStack`). It draws in the families' own boxes; [card] is the
/// Smart Stack's (`showsWidgetContainerBackground`), where the rectangular gains a header. Every
/// family is one accessibility element, its decorative shapes hidden, and nothing drawn changes for
/// VoiceOver.
struct NextPrayerView: View {
    let family: WidgetFamily
    let content: NextPrayerContent
    var card = false

    var body: some View {
        drawn
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(content.spoken(inline: family == .accessoryInline)))
            .feedDirection(rtl: content.rtl)
    }

    @ViewBuilder private var drawn: some View {
        if let glance = content.glance {
            switch family {
            case .accessoryCircular:
                CircularGlance(label: content.circularLabel ?? "", value: content.circularValue ?? "", fill: content.fill, latin: glance.latinScript)
            case .accessoryCorner:
                CornerGlance(line: content.cornerLine ?? "", fill: content.fill, rtl: glance.rtl)
            case .accessoryInline:
                if content.iqama == nil {
                    Text(content.inlineLine)
                } else {
                    // An iqama's line is long and some faces' slots are short: the longest that fits.
                    ViewThatFits(in: .horizontal) {
                        ForEach(content.inlineLines, id: \.self) { Text($0) }
                    }
                }
            default:
                if card {
                    StackCard(appName: content.appName, latin: content.latin) {
                        RectangularGlance(content: content)
                    }
                } else {
                    RectangularGlance(content: content)
                }
            }
        } else {
            EmptyForm(family: family, appName: content.appName, notice: content.notice, latin: content.latin, fromFeed: content.script != nil)
        }
    }
}

/// `aCircular`: the ring's track and accent arc as a gauge, with the label over the time; to an iqama
/// the label over the minutes left, in a gauge that drains.
private struct CircularGlance: View {
    let label: String
    let value: String
    let fill: Float
    let latin: Bool

    var body: some View {
        Gauge(value: Double(fill)) {
            EmptyView()
        } currentValueLabel: {
            CircularWords(label: label, value: value, latin: latin)
        }
        .gaugeStyle(.accessoryCircularCapacity)
        .tint(TaqwaColor.amber)
    }
}

/// The circular's two lines, inside its gauge.
struct CircularWords: View {
    let label: String
    let value: String
    let latin: Bool

    var body: some View {
        VStack(spacing: 0) {
            Text(label)
                .font(TaqwaFont.of(.extraBold, TaqwaFont.labelSize(7.6, latin: latin), latin: latin))
                .tracking(TaqwaFont.tracking(0.5, latin: latin))
                .foregroundStyle(TaqwaColor.amber)
                .widgetAccentable()
            Text(value)
                .font(TaqwaFont.of(.semiBold, 10, latin: latin))
                .foregroundStyle(TaqwaColor.ink)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.5)
    }
}

/// `aAnalog`'s corner: a gauge holding the Taqwa arch, with the label and the time along the bezel, or
/// to an iqama the label and the minutes left. The gauge is `appRing` drawn to the corner's own small
/// box (`RingGauge`): the system's circular gauge keeps the circular family's size, and would spill
/// out of a corner.
private struct CornerGlance: View {
    let line: String
    let fill: Float
    let rtl: Bool

    var body: some View {
        RingGauge(progress: fill, rtl: rtl) { side in
            ArchMark(height: side * 0.45)
                .foregroundStyle(TaqwaColor.mist)
        }
        .widgetLabel {
            Text(line)
                .foregroundStyle(TaqwaColor.amber)
        }
    }
}

/// `aRect`: the label in the accent above the countdown, the time beside it in ink, and the period
/// bar, the ring's model laid flat. Without the countdown, the label and the time alone above the
/// bar's track. To an iqama, its phrase alone on the first line, since it is long, the minutes left on
/// the second in the time's ink and size, and the bar drains.
struct RectangularGlance: View {
    let content: NextPrayerContent

    var body: some View {
        VStack(alignment: .leading, spacing: 1) {
            if content.iqama == nil {
                HStack(alignment: .firstTextBaseline, spacing: 4) {
                    label
                    value
                }
                .lineLimit(1)
                .minimumScaleFactor(0.6)
            } else {
                VStack(alignment: .leading, spacing: 1) {
                    label
                    value
                }
                .lineLimit(1)
                .minimumScaleFactor(0.6)
            }
            if let countdown = content.rectangularCountdown {
                Text(countdown)
                    .font(TaqwaFont.of(.semiBold, 12.5, latin: content.latin))
                    .foregroundStyle(TaqwaColor.mist)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
            }
            PeriodBar(progress: content.fill)
                .padding(.top, 4)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var label: some View {
        Text(content.rectangularLabel ?? "")
            .font(TaqwaFont.of(.extraBold, TaqwaFont.labelSize(11.5, latin: content.latin), latin: content.latin))
            .tracking(TaqwaFont.tracking(1.1, latin: content.latin))
            .foregroundStyle(TaqwaColor.amber)
            .widgetAccentable()
    }

    private var value: some View {
        Text(content.rectangularValue ?? "")
            .font(TaqwaFont.of(.semiBold, 15, latin: content.latin))
            .foregroundStyle(TaqwaColor.ink)
    }
}

/// The period bar, 4 pt high: a hairline track, filled in reading order to the share of the period
/// gone, or to an iqama the share of its minutes left (from the right in a right-to-left language). With
/// no share, the track alone.
struct PeriodBar: View {
    let progress: Float

    var body: some View {
        GeometryReader { box in
            ZStack(alignment: .leading) {
                Capsule().fill(TaqwaColor.hairline)
                if progress > 0 {
                    Capsule()
                        .fill(TaqwaColor.amber)
                        .frame(width: max(4, box.size.width * CGFloat(min(progress, 1))))
                        .widgetAccentable()
                }
            }
        }
        .frame(height: 4)
        .accessibilityHidden(true)
    }
}

/// `aStack`: the rectangular below a header of the Taqwa arch and the app's name in mist, on the
/// card the widget's container background draws.
private struct StackCard<Content: View>: View {
    let appName: String
    let latin: Bool
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 5) {
                ArchMark(height: 11)
                    .foregroundStyle(TaqwaColor.mist)
                Text(appName)
                    .font(TaqwaFont.of(.semiBold, 10.5, latin: latin))
                    .foregroundStyle(TaqwaColor.mist)
                    .lineLimit(1)
            }
            content
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The Taqwa arch (`faces.js`'s `archMark`) drawn [height] tall, in the box of the arch itself. The
/// asset is the launcher icon's drawing, whose arch, stroke and all, stands about half its height
/// (508 of 1,024) and 0.4 of its width, centred: so the image is drawn twice the arch's height and
/// laid out in the arch's own box, its empty margin left to overflow.
struct ArchMark: View {
    let height: CGFloat

    var body: some View {
        Image("TaqwaArch")
            .resizable()
            .scaledToFit()
            .frame(width: height * 2, height: height * 2)
            .frame(width: height * 0.81, height: height)
            .accessibilityHidden(true)
    }
}

/// The empty form: the Taqwa arch on its own (circular, corner), the app's name above the notice
/// (rectangular), or the app's name (inline). From a spent feed it is in the feed's words and type;
/// with no feed, in the extension's own, in the watch's language.
private struct EmptyForm: View {
    let family: WidgetFamily
    let appName: String
    let notice: String
    let latin: Bool
    let fromFeed: Bool

    var body: some View {
        switch family {
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 2) {
                Text(appName)
                    .font(fromFeed ? TaqwaFont.of(.extraBold, 15, latin: latin) : .headline)
                    .foregroundStyle(TaqwaColor.amber)
                    .widgetAccentable()
                Text(notice)
                    .font(fromFeed ? TaqwaFont.of(.semiBold, 12.5, latin: latin) : .footnote)
                    .foregroundStyle(TaqwaColor.mist)
                    .lineLimit(2)
                    .minimumScaleFactor(0.7)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        case .accessoryInline:
            Text(appName)
        default:
            Image("TaqwaArch")
                .resizable()
                .scaledToFit()
                .foregroundStyle(TaqwaColor.amber)
                .widgetAccentable()
                .padding(6)
        }
    }
}
