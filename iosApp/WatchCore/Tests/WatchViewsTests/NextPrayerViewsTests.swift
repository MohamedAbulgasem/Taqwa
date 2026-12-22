import AppKit
import CoreText
import SwiftUI
import XCTest
@testable import WatchViews

/// The complications as they are drawn from an adhan to its iqama (the iqama countdown's design, 22
/// December 2026): the real views, laid out on the Mac in an Apple Watch's own boxes, and read back.
/// `NextPrayerContentTests` holds the words each place writes; here they are measured, in every
/// language the phone has, so that none is cut, and the gauge, the ring and the bar are read as they
/// drain. What a face does to a corner's bezel line and to the inline line's type is its own, and only a
/// watch shows it.
final class NextPrayerViewsTests: XCTestCase {
    /// The repository: up from `Tests/WatchViewsTests/` through `iosApp/WatchCore/`.
    private static let repository = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent() // WatchViewsTests
        .deletingLastPathComponent() // Tests
        .deletingLastPathComponent() // WatchCore
        .deletingLastPathComponent() // iosApp
        .deletingLastPathComponent() // the repository

    /// Manrope, from the phone's own files, as both watch targets bundle it.
    override class func setUp() {
        super.setUp()
        for name in ["Manrope-SemiBold", "Manrope-ExtraBold"] {
            let file = repository.appendingPathComponent("shared/src/commonMain/composeResources/font/\(name).ttf")
            CTFontManagerRegisterFontsForURL(file as CFURL, .process, nil)
        }
    }

    /// The 40mm's boxes, the smallest a complication is drawn in.
    private let circular = CGSize(width: 42, height: 42)
    /// The Mac's own circular gauge has one size, whatever box it is given: its ring is read at that.
    private let macCircular = CGSize(width: 58, height: 58)
    private let corner = CGSize(width: 32, height: 32)
    private let rectangular = CGSize(width: 150, height: 47)
    /// The Smart Stack's card there, inside its margins, as the gallery lays it out.
    private let card: CGFloat = 138

    // MARK: - What drains

    /// Three quarters of the way to go, and a quarter: the gauge, the ring and the bar are lit for what is
    /// left, from the top clockwise and from the left; from the right in Arabic.
    @MainActor func testInAWindowTheGaugeTheRingAndTheBarDrain() throws {
        let english = try feed(in: "en")
        let arabic = try feed(in: "ar-LY")
        for left in [0.75, 0.25] {
            let content = try content(english, .asr, left: left)
            for (family, box) in [(WidgetFamily.accessoryCircular, macCircular), (.accessoryCorner, corner)] {
                let drawing = try draw(NextPrayerView(family: family, content: content), in: box)
                let lit = [45, 135, 225, 315].filter { drawing.isLit(at: $0) }
                XCTAssertEqual(lit, left == 0.75 ? [45, 135, 225] : [45], "\(family), \(left) left")
            }
            let bar = try draw(NextPrayerView(family: .accessoryRectangular, content: content), in: rectangular).bar
            XCTAssertEqual(bar.lowerBound, 0, accuracy: 0.02, "\(left) left")
            XCTAssertEqual(bar.upperBound, left, accuracy: 0.02)

            let mirrored = try draw(NextPrayerView(family: .accessoryRectangular, content: self.content(arabic, .asr, left: left)), in: rectangular).bar
            XCTAssertEqual(mirrored.lowerBound, 1 - left, accuracy: 0.02, "in Arabic, \(left) left")
            XCTAssertEqual(mirrored.upperBound, 1, accuracy: 0.02)
        }
    }

    // MARK: - No line is cut

    /// A line too long for its box is drawn smaller, down to 0.6 of its size in the rectangular and to half
    /// in the circular, and then its end is cut. In the smallest boxes there are, the longest phrase of each
    /// language, its longest minutes and its last minute's words stand in the rectangular at their full
    /// size, in the Smart Stack's card all but, and in the circular well above half.
    @MainActor func testNoLineIsCutInAnyLanguage() throws {
        for (tag, digits) in try languages() {
            for prayer in Prayer.allCases {
                for left in [0.98, 0.01] { // 29 minutes, and under one
                    let content = try content(feed(in: tag, digits: digits), prayer, left: left)
                    let label = "\(tag), \(content.rectangularLabel ?? "") \(content.rectangularValue ?? "")"
                    let row = natural(NextPrayerView(family: .accessoryRectangular, content: content))
                    XCTAssertLessThanOrEqual(row.width, rectangular.width, label)
                    XCTAssertGreaterThan(card / row.width, 0.95, "the card: \(label)")
                    XCTAssertLessThanOrEqual(row.height, rectangular.height, "\(label): both lines and the bar stand in the box")

                    let words = natural(CircularWords(label: content.circularLabel ?? "", value: content.circularValue ?? "", latin: content.latin))
                    XCTAssertGreaterThan(gaugeWidth / words.width, 0.65, "\(tag), \(content.circularLabel ?? "") \(content.circularValue ?? "")")
                }
            }
        }
    }

    /// How wide a line may be inside the 40mm's gauge: its ring takes a tenth of the box on each side, as
    /// drawn on a watch, and the words' upper and lower edges stand 9.5 from its middle.
    private var gaugeWidth: CGFloat {
        let radius = circular.width * 0.4
        return 2 * (radius * radius - 9.5 * 9.5).squareRoot()
    }

    /// A corner's line runs along the bezel, which neither wraps it nor says how much it holds. So to an
    /// iqama it is no more than a tenth longer than the longest it has had, "JUMUʿAH 12:36": the countdown
    /// where that is short enough, and the bare minutes elsewhere and in every last minute.
    @MainActor func testACornersLineIsNoLongerThanTheBezelIsKnownToHold() throws {
        func along(_ line: String) -> CGFloat {
            natural(Text(line).font(.system(size: 12.5, weight: .semibold, design: .rounded))).width
        }
        for (tag, digits) in try languages() {
            for left in [0.98, 0.01] {
                let line = try XCTUnwrap(content(feed(in: tag, digits: digits), .asr, left: left).cornerLine)
                XCTAssertLessThan(along(line) / along("JUMUʿAH 12:36"), 1.1, "\(tag), \(line)")
            }
        }
        for (tag, line) in [
            ("en", "IQAMA in 29 min"), ("ar-LY", "الإقامة بعد 29 د"), ("ur-IN", "اقامت ۲۹ منٹ میں"), ("bn-BD", "ইকামত ২৯মিঃ পরে"),
            ("fa-IR", "اقامه 29 دقیقه بعد"), ("hi-IN", "इक़ामत 29 मिनट में"),
            ("fr-FR", "IQAMA 29 min"), ("tr-TR", "KAMET 29 dk"), ("id-ID", "IQAMAH 29 mnt"), ("ms-MY", "IQAMAH 29 min"),
        ] {
            XCTAssertEqual(try content(feed(in: tag), .asr, left: 0.98).cornerLine, line, tag)
        }
    }

    /// The inline line is the longest of its three that the face's slot holds, whole.
    @MainActor func testTheInlineLineIsTheLongestTheSlotHolds() throws {
        let content = try content(feed(in: "en"), .maghrib, left: 0.98)
        XCTAssertEqual(content.inlineLines, ["MAGHRIB IQAMA in 29 min", "IQAMA in 29 min", "IQAMA 29 min"])
        let widths = content.inlineLines.map { natural(Text($0)).width.rounded(.up) }
        for (index, line) in content.inlineLines.enumerated() {
            // A slot it just fits, and one a point too short for the line before it.
            for width in index == 0 ? [widths[0], widths[0] + 60] : [widths[index], widths[index - 1] - 1] {
                let slot = CGSize(width: width, height: 20)
                let drawn = try draw(NextPrayerView(family: .accessoryInline, content: content), in: slot)
                XCTAssertTrue(try drawn.pixels == draw(Text(line), in: slot).pixels, "\(line), in \(width)")
            }
        }
    }

    // MARK: - The gallery

    /// The DEBUG gallery (`ComplicationGallery`) in English and in Arabic, on the screen of a 40mm watch
    /// and on a 49mm one's, as `-taqwaIqama 10` and `-taqwaAt` open it with seven minutes left to Asr's
    /// iqama and in the last one: each family and the card count to it, and without its countdown each
    /// draws the next prayer, as with no reminder. The 49mm's own boxes have not been read: these are the
    /// 46mm's as the widget logged them, the largest known, whose screen is 3 points narrower. With
    /// `TAQWA_GALLERY=<folder>` in the environment the drawings are written there, to be looked at; the
    /// Mac's circular gauge is drawn at its one size.
    @MainActor func testTheGalleryCountsToAnIqama() throws {
        let watches = [
            ("40mm", CGSize(width: 162, height: 197), ComplicationGallery.Boxes()),
            ("49mm", CGSize(width: 211, height: 257), ComplicationGallery.Boxes(
                circular: CGSize(width: 51, height: 51), corner: CGSize(width: 34, height: 34), rectangular: CGSize(width: 196, height: 80)
            )),
        ]
        for sample in ["capetown", "ar-sa"] {
            let file = Self.repository.appendingPathComponent("watchcore/vectors/\(try XCTUnwrap(DebugSample.resourceName(sample))).json")
            for at in ["16:13:00", "16:19:30"] {
                let now = try XCTUnwrap(DebugSample.clockStart(at, now: DebugSample.mockMidnight))
                func gallery(iqama: Int?, part: Int, on screen: CGSize, _ boxes: ComplicationGallery.Boxes) throws -> Drawing {
                    let text = try DebugSample.redated(Data(contentsOf: file), now: now, phrase: nil, iqama: iqama)
                    guard case let .feed(feed) = FeedDecoder.decode(text) else { throw NotAFeed() }
                    let model = AppModel(feed: feed, clock: ScriptedClock(start: now, frozen: true))
                    // Under the bar a watch draws its clock in.
                    return try draw(ComplicationGallery(model: model, part: part, boxes: boxes).padding(.top, 28), in: screen, scale: 4)
                }
                for (watch, screen, boxes) in watches {
                    for part in 1...3 {
                        let ringing = try gallery(iqama: 10, part: part, on: screen, boxes)
                        let same = try ringing.pixels == gallery(iqama: nil, part: part, on: screen, boxes).pixels
                        XCTAssertEqual(same, part == 3, "\(sample), \(at), \(watch), part \(part)")
                        if let folder = ProcessInfo.processInfo.environment["TAQWA_GALLERY"] {
                            let name = "gallery-\(sample)-\(at.filter { $0 != ":" })-iqama-\(watch)-part\(part).png"
                            try ringing.png.write(to: URL(fileURLWithPath: folder).appendingPathComponent(name))
                        }
                    }
                }
            }
        }
    }

    // MARK: - The feeds

    private enum Prayer: String, CaseIterable {
        case fajr, dhuhr, asr, maghrib, isha
    }

    /// `tools/watchface/phone-forms.json`: the phone's own words in each language and region, read from its
    /// strings and held to them by the face's tests.
    private struct Forms: Decodable {
        struct Locale: Decodable {
            let language: String
            let rtl: Bool
            let digitSets: [String]
            let countdown: [String: String]
            let iqama: [String: String]
        }

        let locales: [String: Locale]
    }

    private func forms() throws -> [String: Forms.Locale] {
        let file = Self.repository.appendingPathComponent("tools/watchface/phone-forms.json")
        return try JSONDecoder().decode(Forms.self, from: Data(contentsOf: file)).locales
    }

    /// Every language and region, with each set of digits its phones write.
    private func languages() throws -> [(String, String)] {
        try forms().sorted { $0.key < $1.key }.flatMap { tag, form in form.digitSets.map { (tag, $0) } }
    }

    /// The day read, a Saturday: every prayer has an iqama.
    private static let date = "2026-10-24"

    /// The Cape Town phone whose Iqama reminder is on, in [tag]'s words and [digits], and each iqama half an
    /// hour after its adhan, the longest gap the reminder has.
    private func feed(in tag: String, digits: String? = nil) throws -> WatchFeed {
        let form = try XCTUnwrap(try forms()[tag], tag)
        let file = Self.repository.appendingPathComponent("watchcore/vectors/phone/phone-capetown-iqama-en.json")
        var root = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: file)) as? [String: Any])
        var ui = try XCTUnwrap(root["ui"] as? [String: Any])
        ui["language"] = form.language
        ui["rtl"] = form.rtl
        ui["digitZero"] = String(try XCTUnwrap((digits ?? form.digitSets[0]).first))
        ui["latinScript"] = !["ar", "ur", "bn", "fa", "hi"].contains(form.language)
        ui["countdown"] = form.countdown
        ui["iqama"] = try XCTUnwrap(ui["iqama"] as? [String: String]).merging(form.iqama) { _, theirs in theirs }
        root["ui"] = ui
        root["days"] = try XCTUnwrap(root["days"] as? [[String: Any]]).map { day in
            var day = day
            guard let times = day["times"] as? [String: Int64], day["iqama"] is [String: Any] else { return day }
            day["iqama"] = Dictionary(uniqueKeysWithValues: Prayer.allCases.map { ($0.rawValue, times[$0.rawValue]! + 1_800) })
            return day
        }
        guard case let .feed(feed) = FeedDecoder.decode(try JSONSerialization.data(withJSONObject: root)) else {
            throw NotAFeed()
        }
        return feed
    }

    private struct NotAFeed: Error {}

    /// What an entry draws with [left] of [prayer]'s half hour still to come.
    private func content(_ feed: WatchFeed, _ prayer: Prayer, left: Double) throws -> NextPrayerContent {
        let day = try XCTUnwrap(feed.days.first { $0.date == Self.date })
        let iqama = try XCTUnwrap(day.iqama)
        let at = try XCTUnwrap([iqama.fajr, iqama.dhuhr, iqama.asr, iqama.maghrib, iqama.isha][Prayer.allCases.firstIndex(of: prayer)!])
        let timeline = Glances.timeline(feed, newerVersionSeen: false, now: at - Int64(left * 1_800))
        let content = NextPrayerContent(timeline.entries[0], of: timeline, own: OwnLines(appName: "", openOnPhone: "", updateOnWatch: ""))
        XCTAssertEqual(try XCTUnwrap(content.iqama).left, Float(left), accuracy: 0.001)
        return content
    }

    // MARK: - Drawing and reading

    /// The size [view] takes with nothing to hold it in.
    @MainActor private func natural(_ view: some View) -> CGSize {
        NSHostingView(rootView: view.fixedSize()).fittingSize
    }

    /// [view] drawn on black in [box], as a watch is always dark, [scale] pixels to a point.
    @MainActor private func draw(_ view: some View, in box: CGSize, scale: CGFloat = 8) throws -> Drawing {
        let slot = view.frame(width: box.width, height: box.height).background(Color.black)
        let renderer = ImageRenderer(content: slot.environment(\.colorScheme, .dark))
        renderer.scale = scale
        let drawing = try Drawing(XCTUnwrap(renderer.cgImage, "it is drawn"))
        XCTAssertTrue(drawing.pixels.contains { $0 > 0 && $0 < 255 }, "and it is not blank")
        return drawing
    }

    private struct Drawing {
        let image: CGImage
        let width: Int
        let height: Int
        /// Red, green, blue and alpha of every pixel, from the top left.
        let pixels: [UInt8]

        init(_ image: CGImage) throws {
            self.image = image
            width = image.width
            height = image.height
            var bytes = [UInt8](repeating: 0, count: width * height * 4)
            let context = try XCTUnwrap(CGContext(
                data: &bytes, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
                space: XCTUnwrap(CGColorSpace(name: CGColorSpace.sRGB)), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ))
            context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
            pixels = bytes
        }

        var png: Data {
            get throws { try XCTUnwrap(NSBitmapImageRep(cgImage: image).representation(using: .png, properties: [:])) }
        }

        /// Whether a pixel is the accent, F0B429, and not a gauge's own track, a darker amber.
        private func isAmber(_ x: Int, _ y: Int) -> Bool {
            guard (0..<width).contains(x), (0..<height).contains(y) else { return false }
            let at = (y * width + x) * 4
            return pixels[at] > 180 && pixels[at + 2] < 100
        }

        /// Whether the ring is lit [degrees] clockwise from 12 o'clock: amber anywhere in the outer third of
        /// the way from the middle, where no word stands.
        func isLit(at degrees: Int) -> Bool {
            let angle = Double(degrees) * .pi / 180
            let across = sin(angle), up = cos(angle)
            let half = Double(min(width, height)) / 2
            for radius in stride(from: half * 0.7, to: half, by: 1) {
                let x = Double(width) / 2 + radius * across
                let y = Double(height) / 2 - radius * up
                if isAmber(Int(x), Int(y)) { return true }
            }
            return false
        }

        /// The part of the width the bar is lit over, from the left. It is the lowest thing drawn.
        var bar: ClosedRange<Double> {
            guard let last = (0..<height).last(where: { y in (0..<width).contains { isAmber($0, y) } }) else { return 0...0 }
            let lit = (0..<width).filter { isAmber($0, max(last - 8, 0)) }
            guard let first = lit.first, let end = lit.last else { return 0...0 }
            return Double(first) / Double(width)...Double(end + 1) / Double(width)
        }
    }
}
