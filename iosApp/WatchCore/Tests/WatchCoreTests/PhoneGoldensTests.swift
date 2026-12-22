import XCTest
@testable import WatchCore

/// The feeds a phone writes, read as the watch will read them: plan 2's goldens, the phone's own
/// builder's output (`watchcore/vectors/phone/`), and the four samples the debug builds start from.
/// Each is held whole to its text, key by key (`TextValues`).
final class PhoneGoldensTests: XCTestCase {

    func testEveryPhoneGoldenDecodes() throws {
        for name in Vectors.nonEmpty(try Vectors.files(in: "phone", endingIn: ".json"), "phone goldens") {
            let text = try Vectors.data("phone/\(name)")
            guard case let .feed(feed) = FeedDecoder.decode(text) else {
                XCTFail("\(name) is no feed")
                continue
            }
            XCTAssertEqual(feed.days.count, 31, name)
            XCTAssertFalse(feed.ui.language.isEmpty, name)
            TextValues.assertFeedHolds(feed, text, name)
        }
    }

    /// The two phones whose Iqama reminder is on (the iqama countdown's design of 22 December 2026):
    /// each day but the last, whose iqamas need the Fajr of a day past the table, has each prayer's at
    /// the reminder's own minutes after its adhan, and a Friday none for its Dhuhr; and at each of those
    /// adhans the rule begins to count to it, the whole window still to come. The other goldens are of
    /// phones with the reminder off, and hold neither key.
    func testTheIqamasAreInTheGoldensOfThePhonesThatRingThemAndInNoOther() throws {
        let minutes: [(prayer: WatchPrayer, after: Int64)] = [(.FAJR, 15), (.DHUHR, 10), (.ASR, 10), (.MAGHRIB, 5), (.ISHA, 10)]
        var ringing: [String] = []
        for name in Vectors.nonEmpty(try Vectors.files(in: "phone", endingIn: ".json"), "phone goldens") {
            let text = try Vectors.data("phone/\(name)")
            guard case let .feed(feed) = FeedDecoder.decode(text) else {
                XCTFail("\(name) is no feed")
                continue
            }
            guard feed.ui.iqama != nil else {
                XCTAssertFalse(String(decoding: text, as: UTF8.self).contains("iqama"), name)
                XCTAssertTrue(feed.days.allSatisfy { $0.iqama == nil }, name)
                continue
            }
            ringing.append(name)
            XCTAssertNil(feed.days.last?.iqama, name)
            for day in feed.days.dropLast() {
                let iqama = try XCTUnwrap(day.iqama, "\(name) \(day.date)")
                for (prayer, after) in minutes {
                    let adhan = day.times.of(WatchTime.of(prayer))
                    let friday = ["FRI", "الجمعة"].contains(day.weekday)
                    let at: Int64? = prayer == .DHUHR && friday ? nil : adhan + after * 60
                    XCTAssertEqual(iqama.of(prayer), at, "\(name) \(day.date) \(prayer)")
                    let window = WatchRules.iqama(feed, now: adhan)
                    XCTAssertEqual(window, at.map { WatchIqamaMoment(prayer: prayer, from: adhan, at: $0, secondsLeft: after * 60, left: 1) }, "\(name) \(day.date) \(prayer)")
                }
            }
        }
        XCTAssertEqual(ringing, ["phone-capetown-iqama-en.json", "phone-tripoli-iqama-ar-ly12.json"])
    }

    func testTheFourSamplesDecode() throws {
        let samples = try Vectors.files(in: "", endingIn: ".json").filter { $0.hasPrefix("sample-feed-capetown") }
        XCTAssertEqual(samples.count, 4, "the samples: \(samples)")
        for name in samples {
            let text = try Vectors.data(name)
            guard case let .feed(feed) = FeedDecoder.decode(text) else {
                XCTFail("\(name) is no feed")
                continue
            }
            XCTAssertEqual(feed.days.count, 31, name)
            XCTAssertFalse(feed.place.city.isEmpty, name)
            XCTAssertFalse(feed.ui.language.isEmpty, name)
            TextValues.assertFeedHolds(feed, text, name)
        }
    }
}
