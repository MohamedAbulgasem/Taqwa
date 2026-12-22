import Foundation
import XCTest
@testable import WatchCore

/// What one entry of the next-prayer widget draws and says (plan 4 Task 6), which only the
/// gallery's shots held before (Ruling 64 item 3): the inline and corner lines, the one sentence
/// VoiceOver reads for a complication, in the feed's language, the form without the countdown, and
/// the empty form's words in plan 3's call 5 order. Every instant is the Cape Town sample's, as in
/// `GlanceTests`: its day 1 is Sunday 18 October 2026.
final class NextPrayerContentTests: XCTestCase {
    /// The watch's own words, told apart from the feed's.
    private let own = OwnLines(appName: "Taqwa (the watch's)", openOnPhone: "the watch's own open line", updateOnWatch: "the watch's own update line")

    private func capeTown(_ hours: Int64, _ minutes: Int64, _ seconds: Int64 = 0, day: Int64 = 1) -> Int64 {
        1_792_274_400 + (day - 1) * 86_400 + hours * 3_600 + minutes * 60 + seconds
    }

    /// The content of the timeline's first entry from [now].
    private func first(_ feed: WatchFeed?, newer: Bool = false, now: Int64) -> NextPrayerContent {
        let timeline = Glances.timeline(feed, newerVersionSeen: newer, now: now)
        return NextPrayerContent(timeline.entries[0], of: timeline, own: own)
    }

    /// The sample's timeline from after its last start: a spent feed.
    private func spent(_ feed: WatchFeed, newer: Bool = false) throws -> NextPrayerContent {
        let pastTheEnd = try XCTUnwrap(WatchRules.starts(feed).last).at + 60
        return first(feed, newer: newer, now: pastTheEnd)
    }

    // MARK: - A glance

    func testWithItsCountdownItSaysThePrayerTheTimeLeftAndItsTime() throws {
        let content = first(try StoreFixtures.sample, now: capeTown(14, 57, 30))

        XCTAssertTrue(content.countdownShown)
        XCTAssertEqual(content.inlineLine, "ASR in 1 h 12 min")
        XCTAssertEqual(content.cornerLine, "ASR 16:10")
        XCTAssertEqual(content.spoken(inline: false), Speech.line("Asr in 1 hour 12 minutes, at 16:10", language: "en"))
        XCTAssertEqual(content.spoken(inline: true), content.spoken(inline: false), "every family says the one sentence")
        XCTAssertEqual(content.spoken(inline: false).runs.first?.languageIdentifier, "en")
        XCTAssertEqual(content.rtl, false)
        XCTAssertTrue(content.latin)
    }

    func testWithoutTheCountdownItSaysTheRowsForm() throws {
        let content = first(try StoreFixtures.sample, now: capeTown(14, 57, 30)).withoutCountdown

        XCTAssertFalse(content.countdownShown)
        XCTAssertNotNil(content.glance, "the same glance")
        XCTAssertEqual(content.inlineLine, "ASR 16:10")
        XCTAssertEqual(content.cornerLine, "ASR 16:10")
        XCTAssertEqual(String(content.spoken(inline: false).characters), "Asr, 16:10")
        XCTAssertEqual(String(content.spoken(inline: true).characters), "Asr, 16:10")
    }

    func testTheHoursEndDrawsWithoutTheCountdown() throws {
        let now = capeTown(14, 57, 30)
        let timeline = Glances.timeline(try StoreFixtures.sample, newerVersionSeen: false, now: now)
        let end = try XCTUnwrap(timeline.entries.first { $0.at == now + Glances.horizon })

        let content = NextPrayerContent(end, of: timeline, own: own)

        XCTAssertFalse(content.countdownShown)
        XCTAssertEqual(content.inlineLine, "ASR 16:10")
        XCTAssertEqual(String(content.spoken(inline: false).characters), "Asr, 16:10")
    }

    func testAnArabicGlanceSpeaksArabic() throws {
        let content = first(try Vectors.feed("sampleArSa"), now: capeTown(14, 57, 30))

        XCTAssertEqual(content.inlineLine, "العصر بعد ١ س ١٢ د")
        XCTAssertEqual(content.cornerLine, "العصر ١٦:١٠")
        XCTAssertEqual(content.spoken(inline: false).runs.first?.languageIdentifier, "ar-SA")
        XCTAssertEqual(content.rtl, true)
        XCTAssertFalse(content.latin)
    }

    func testAnEntryWithNoGlanceNeverShowsACountdown() throws {
        let timeline = Glances.timeline(try StoreFixtures.sample, newerVersionSeen: false, now: capeTown(14, 58))
        let odd = GlanceEntry(at: capeTown(14, 58), glance: nil, relevant: false, countdownShown: true)

        XCTAssertFalse(NextPrayerContent(odd, of: timeline, own: own).countdownShown)
    }

    // MARK: - From an adhan to its iqama (the iqama countdown's design, 22 December 2026)

    /// The Cape Town phone whose Iqama reminder is on: Saturday 24 October is `capeTown`'s day 7, its Asr
    /// at 16:11 and that iqama at 16:21.
    private var ringing: WatchFeed {
        get throws { try StoreFixtures.decoded(try Vectors.data("phone/phone-capetown-iqama-en.json")) }
    }

    /// [feed] with the language and the words of a window another phone's.
    private func speaking(_ feed: WatchFeed, _ language: String, countdown: WatchCountdownPhrases, iqama: WatchIqamaWords) -> WatchFeed {
        let ui = feed.ui
        return WatchFeed(
            version: feed.version, writtenAt: feed.writtenAt, days: feed.days, place: feed.place,
            ui: WatchUi(
                language: language, rtl: ui.rtl, digitZero: ui.digitZero, twelveHour: ui.twelveHour, am: ui.am, pm: ui.pm,
                countdown: countdown, nextIn: ui.nextIn, spoken: ui.spoken, screens: ui.screens,
                ringDigitZero: ui.ringDigitZero, latinScript: ui.latinScript, iqama: iqama
            ),
            tasbeeh: feed.tasbeeh
        )
    }

    func testFromTheAdhanEachPlaceCountsToTheIqama() throws {
        // 7 min 30 s before Asr's iqama, three quarters of its ten minutes still to come.
        let content = first(try ringing, now: capeTown(16, 13, 30, day: 7))

        XCTAssertEqual(content.circularLabel, "IQAMA")
        XCTAssertEqual(content.circularValue, "7 min")
        XCTAssertEqual(content.cornerLine, "IQAMA in 7 min")
        XCTAssertEqual(content.rectangularLabel, "ASR IQAMA")
        XCTAssertEqual(content.rectangularValue, "in 7 min")
        XCTAssertNil(content.rectangularCountdown, "the minutes are the value, in ink, and nothing is in mist")
        XCTAssertEqual(content.inlineLine, "ASR IQAMA in 7 min")
        XCTAssertEqual(content.inlineLines, ["ASR IQAMA in 7 min", "IQAMA in 7 min", "IQAMA 7 min"], "shorter ones for a short slot")
        XCTAssertEqual(content.fill, 0.75, "what is left, draining")
        XCTAssertEqual(content.spoken(inline: false), Speech.line("Asr iqama in 7 minutes", language: "en"))
        XCTAssertEqual(content.spoken(inline: true), content.spoken(inline: false), "every family says the one sentence")
    }

    func testInTheLastMinuteTheSmallPlacesWriteOne() throws {
        let content = first(try ringing, now: capeTown(16, 20, 30, day: 7))

        XCTAssertEqual(content.circularValue, "1 min", "never 0")
        XCTAssertEqual(content.cornerLine, "IQAMA 1 min", "a corner's bezel cannot hold the words")
        XCTAssertEqual(content.rectangularLabel, "ASR IQAMA")
        XCTAssertEqual(content.rectangularValue, "in under a minute")
        XCTAssertEqual(content.inlineLines, ["ASR IQAMA in under a minute", "IQAMA in under a minute", "IQAMA 1 min"])
        XCTAssertEqual(content.fill, Float(30) / Float(600))
        XCTAssertEqual(String(content.spoken(inline: false).characters), "Asr iqama in under a minute")
    }

    func testAnArabicPhonesIqamaIsDrawnAndSaidInArabic() throws {
        // Sunday 18 October in Tripoli, 3 min 30 s before Maghrib's iqama at 18:41.
        let feed = try StoreFixtures.decoded(try Vectors.data("phone/phone-tripoli-iqama-ar-ly12.json"))
        let content = first(feed, now: capeTown(18, 37, 30))

        XCTAssertEqual(content.circularLabel, "الإقامة")
        XCTAssertEqual(content.circularValue, "3 د")
        XCTAssertEqual(content.cornerLine, "الإقامة بعد 3 د")
        XCTAssertEqual(content.rectangularLabel, "إقامة المغرب")
        XCTAssertEqual(content.rectangularValue, "بعد 3 د")
        XCTAssertEqual(content.inlineLine, "إقامة المغرب بعد 3 د")
        XCTAssertEqual(content.spoken(inline: false), Speech.line("إقامة المغرب بعد 3 دقائق", language: "ar-LY"))
        XCTAssertEqual(content.fill, 0.7)
    }

    /// Capitals are the language's own, as a prayer's label's are: Turkish writes İ. Its countdown is
    /// longer than a corner's bezel is sure to hold, so the corner writes the minutes alone from the adhan
    /// on, and never one form and then the other.
    func testATurkishPhonesIqamaIsInTurkishCapitalsAndItsCornerIsShort() throws {
        let turkish = speaking(
            try ringing, "tr",
            countdown: WatchCountdownPhrases(hoursMinutes: "%1$s sa %2$s dk sonra", hours: "%1$s sa sonra", minutes: "%1$s dk sonra", underAMinute: "bir dakika içinde"),
            iqama: WatchIqamaWords(
                label: "Kamet", fajr: "Sabah kameti", dhuhr: "Öğle kameti", asr: "İkindi kameti", maghrib: "Akşam kameti", isha: "Yatsı kameti",
                minutes: "%1$s dk", spokenIn: "%1$s, %2$s sonra", spokenSoon: "%1$s bir dakikadan az"
            )
        )
        let content = first(turkish, now: capeTown(16, 13, 30, day: 7))

        XCTAssertEqual(content.rectangularLabel, "İKİNDİ KAMETİ")
        XCTAssertEqual(content.rectangularValue, "7 dk sonra")
        XCTAssertEqual(content.circularLabel, "KAMET")
        XCTAssertEqual(content.cornerLine, "KAMET 7 dk")
        for minute in Int64(11)...20 {
            let corner = first(turkish, now: capeTown(16, minute, 30, day: 7)).cornerLine
            XCTAssertEqual(corner, "KAMET \(max(20 - minute, 1)) dk", "16:\(minute):30")
        }
    }

    func testOutsideAWindowEachPlaceDrawsTheNextPrayerAsItDid() throws {
        // A minute before Asr's adhan, and at its iqama; and a phone with the reminder off, at the adhan.
        let off = try StoreFixtures.decoded(try Vectors.data("phone/phone-capetown-friday-en.json"))
        let before = first(try ringing, now: capeTown(16, 9, 30, day: 7))
        let after = first(try ringing, now: capeTown(16, 21, day: 7))
        for (content, label, time, countdown) in [
            (before, "ASR", "16:11", "in 1 min"), (after, "MAGHRIB", "19:11", "in 2 h 49 min"),
            (first(off, now: capeTown(16, 11, day: 7)), "MAGHRIB", "19:11", "in 2 h 59 min"),
        ] {
            XCTAssertNil(content.iqama)
            XCTAssertEqual(content.circularLabel, label)
            XCTAssertEqual(content.circularValue, time)
            XCTAssertEqual(content.cornerLine, "\(label) \(time)")
            XCTAssertEqual(content.rectangularLabel, label)
            XCTAssertEqual(content.rectangularValue, time)
            XCTAssertEqual(content.rectangularCountdown, countdown)
            XCTAssertEqual(content.inlineLines, ["\(label) \(countdown)"])
            XCTAssertEqual(content.fill, content.glance?.progress)
        }
        XCTAssertEqual(after.fill, Float(601) / Float(3 * 3_600), "at the iqama the period's true share, from the adhan at 16:11 to 19:11")
    }

    func testWithoutTheCountdownNoPlaceNamesAnIqama() throws {
        // The gallery's third part, inside a window; and the hour's end, when that falls inside one.
        let now = capeTown(15, 15, day: 7)
        let timeline = Glances.timeline(try ringing, newerVersionSeen: false, now: now)
        let end = try XCTUnwrap(timeline.entries.first { $0.at == now + Glances.horizon })
        for content in [first(try ringing, now: capeTown(16, 13, 30, day: 7)).withoutCountdown, NextPrayerContent(end, of: timeline, own: own)] {
            XCTAssertNil(content.iqama)
            XCTAssertEqual(content.circularLabel, "MAGHRIB")
            XCTAssertEqual(content.circularValue, "19:11")
            XCTAssertEqual(content.cornerLine, "MAGHRIB 19:11")
            XCTAssertEqual(content.rectangularLabel, "MAGHRIB")
            XCTAssertEqual(content.rectangularValue, "19:11")
            XCTAssertNil(content.rectangularCountdown)
            XCTAssertEqual(content.inlineLines, ["MAGHRIB 19:11"])
            XCTAssertEqual(content.fill, 0, "the track alone")
            XCTAssertEqual(String(content.spoken(inline: false).characters), "Maghrib, 19:11")
        }
    }

    // MARK: - The empty form, in plan 3's call 5 order

    func testASpentFeedSaysOpenTaqwaOnYourPhoneInItsOwnWords() throws {
        let feed = try StoreFixtures.sample
        let content = try spent(feed)

        XCTAssertNil(content.glance)
        XCTAssertFalse(content.countdownShown)
        XCTAssertEqual(content.appName, feed.words.appName)
        XCTAssertEqual(content.notice, "Open Taqwa on your phone")
        XCTAssertEqual(content.inlineLine, feed.words.appName, "the inline draws the app's name alone")
        XCTAssertNil(content.cornerLine, "the corner is the arch alone")
        XCTAssertEqual(content.spoken(inline: false), Speech.line("\(feed.words.appName), Open Taqwa on your phone", language: "en"))
        XCTAssertEqual(content.spoken(inline: true), Speech.line(feed.words.appName, language: "en"), "the inline says what it draws")
        XCTAssertEqual(content.rtl, false, "the feed's direction")
        XCTAssertTrue(content.latin, "and its type")
    }

    func testASpentArabicFeedKeepsItsWordsDirectionAndType() throws {
        let feed = try Vectors.feed("sampleArSa")
        let content = try spent(feed)

        XCTAssertEqual(content.appName, "تقوى")
        XCTAssertEqual(content.notice, feed.words.openOnPhone)
        XCTAssertEqual(content.spoken(inline: false).runs.first?.languageIdentifier, "ar-SA")
        XCTAssertEqual(content.rtl, true)
        XCTAssertFalse(content.latin)
    }

    /// Ruling 75 item 1: the empty form's sentence joins the app's name and its notice with the
    /// comma the row's form takes (`Glances.separator`): "، " in Arabic and Urdu, a right-to-left
    /// feed, as this watch's Today joins that notice ("…، حدّث تقوى على ساعتك", `TodayTests`),
    /// ", " otherwise. Bengali is `GlanceTests`' (`testABengaliFeedKeepsTheLatinCommaInEveryJoin`).
    func testTheEmptyFormJoinsTheNameAndTheNoticeAsTodayDoes() throws {
        let arabic = try Vectors.feed("sampleArSa")
        XCTAssertEqual(String(try spent(arabic).spoken(inline: false).characters), "تقوى، افتح تقوى على هاتفك")
        XCTAssertEqual(String(try spent(arabic, newer: true).spoken(inline: false).characters), "تقوى، حدّث تقوى على ساعتك")
        XCTAssertEqual(String(try spent(arabic).spoken(inline: true).characters), "تقوى", "the inline says the name alone")
        guard case let .feed(urdu) = FeedDecoder.decode(try Vectors.data("phone/phone-capetown-ur24.json")) else {
            throw VectorError("phone-capetown-ur24.json is no feed")
        }
        XCTAssertEqual(String(try spent(urdu).spoken(inline: false).characters), "تقویٰ، اپنے فون پر تقویٰ کھولیں")
        XCTAssertEqual(String(try spent(urdu, newer: true).spoken(inline: false).characters), "تقویٰ، اپنی گھڑی پر تقویٰ اپڈیٹ کریں")
        let english = try StoreFixtures.sample
        XCTAssertEqual(String(try spent(english).spoken(inline: false).characters), "Taqwa, Open Taqwa on your phone")
        XCTAssertEqual(String(try spent(english, newer: true).spoken(inline: false).characters), "Taqwa, Update Taqwa on your watch")
    }

    func testANewerFormatSaysTheUpdateFirstWithAFeedOrWithout() throws {
        let feed = try StoreFixtures.sample

        XCTAssertEqual(try spent(feed, newer: true).notice, "Update Taqwa on your watch", "the feed's own words")
        XCTAssertEqual(String(try spent(feed, newer: true).spoken(inline: false).characters), "\(feed.words.appName), Update Taqwa on your watch")
        XCTAssertEqual(first(nil, newer: true, now: capeTown(14, 58)).notice, own.updateOnWatch, "the watch's own")
        XCTAssertEqual(first(nil, newer: false, now: capeTown(14, 58)).notice, own.openOnPhone)
    }

    func testWithNoFeedTheWatchsOwnWordsSpeakInTheWatchsLanguage() {
        let content = first(nil, now: capeTown(14, 58))

        XCTAssertNil(content.glance)
        XCTAssertEqual(content.appName, own.appName)
        XCTAssertEqual(content.inlineLine, own.appName)
        XCTAssertNil(content.cornerLine)
        XCTAssertEqual(String(content.spoken(inline: false).characters), "\(own.appName), \(own.openOnPhone)")
        XCTAssertEqual(String(content.spoken(inline: true).characters), own.appName)
        XCTAssertNil(content.spoken(inline: false).runs.first?.languageIdentifier, "no language: the watch's own")
        XCTAssertNil(content.rtl, "the watch's own direction")
        XCTAssertFalse(content.latin, "the system font, as the watch draws its own words")
    }

    func testARunningFeedWithANewerFormatSeenStillSaysItsGlance() throws {
        let content = first(try StoreFixtures.sample, newer: true, now: capeTown(14, 57, 30))

        XCTAssertNotNil(content.glance)
        XCTAssertEqual(String(content.spoken(inline: false).characters), "Asr in 1 hour 12 minutes, at 16:10")
        XCTAssertEqual(content.notice, "Update Taqwa on your watch", "kept for the empty form")
    }
}
