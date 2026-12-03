import WidgetKit
import SwiftUI
// The extension links `widgetcore.framework` alone — a slim Kotlin/Native framework with no
// Compose in it, because a WidgetKit extension runs under a ~30 MB memory ceiling. This file is
// also a member of the *app* target (for the `-taqwaWidgetPreview 1` debug route), which links
// `shared`; `shared` re-exports `:widgetcore`, so the Kotlin types below are spelled identically
// either way.
#if TAQWA_WIDGET_EXTENSION
import widgetcore
#else
import shared
#endif

/// Must match `IosKeyValueStore.APP_GROUP_ID` in `widgetcore/src/iosMain/.../KeyValueStore.ios.kt`
/// and both `.entitlements` files. A mismatch is silent: the widget reads an empty suite and
/// shows the placeholder state forever.
let taqwaAppGroupId = "group.world.taqwa.ios"

let taqwaSnapshotKey = "snapshot"
let taqwaBackgroundKey = "widget_background"

// MARK: - Copy

/// The prayer widgets' own strings.
///
/// Looked up by hand rather than handed to SwiftUI as a `LocalizedStringKey`, for the reason
/// `TaqwaAyahWidget.placeholderText` gives: this file is a member of the *app* target too and the
/// strings table ships only in the extension's bundle, so the `-taqwaWidgetPreview` route would
/// draw the raw keys. The fallbacks are the same copy `Localizable.strings` carries.
///
/// The two `Widget` declarations at the bottom of this file are the exception — a
/// `WidgetConfiguration` is only ever built inside the extension, so those use
/// `LocalizedStringKey` exactly as the ayah widget does.
private enum TaqwaWidgetStrings {

    static var placeholderTitle: String {
        localized("prayer_widget_placeholder_title", en: "Taqwa", ar: "تقوى")
    }

    static var placeholderBody: String {
        localized(
            "prayer_widget_placeholder_body",
            en: "Open Taqwa to load your prayer times.",
            ar: "افتح تقوى لتحميل مواقيت الصلاة."
        )
    }

    /// The prayer after the next one, on the rectangular complication. `%@` is the already-
    /// localised display name, so only the word in front of it is translated here.
    static func then(_ prayer: String) -> String {
        String(format: localized("lock_widget_then", en: "then %@", ar: "ثم %@"), prayer)
    }

    /// The sentence VoiceOver says for a prayer widget (accessibility round 2, spec §6): the Prayer
    /// screen ring's own words, `prayer_a11y_countdown` and `_soon`, copied into this table with
    /// `%n$@` places, which `:widgetcore`'s `PrayerWidgetSpeech` fills.
    static var countdownTemplate: String {
        localized("prayer_widget_a11y_countdown", en: "%1$@ in %2$@, at %3$@", ar: "%1$@ بعد %2$@، الساعة %3$@")
    }

    static var countdownSoonTemplate: String {
        localized("prayer_widget_a11y_countdown_soon", en: "%1$@ in under a minute, at %2$@", ar: "%1$@ بعد أقل من دقيقة، الساعة %2$@")
    }

    private static func localized(_ key: String, en: String, ar: String) -> String {
        let value = Bundle.main.localizedString(forKey: key, value: key, table: nil)
        guard value == key else { return value }
        let arabic = Locale.current.language.languageCode?.identifier.hasPrefix("ar") ?? false
        return arabic ? ar : en
    }
}

// MARK: - What VoiceOver says

/// One sentence for each prayer widget (accessibility round 2, spec §6), built by `:widgetcore`'s
/// `PrayerWidgetSpeech`, the sentence Android's cards say: "Dhuhr in 1 hour, 5 minutes, at 13:42",
/// "Dhuhr in under a minute, at 13:42", or, with no honest countdown, "Dhuhr, 13:42". Before it the
/// views had no accessibility modifiers, and VoiceOver read their fragments: "Dhuhr in", "1:05" as a
/// clock time, "13:42". The name is the interface's own (`nextPrayerShortName`), as the ring speaks
/// it, not the drawn "Maghrib · المغرب".
enum TaqwaWidgetSpeech {
    static func sentence(_ entry: TaqwaEntry, _ content: WidgetContent) -> String {
        PrayerWidgetSpeech.shared.sentence(
            name: content.nextPrayerShortName,
            clock: content.nextClockTime,
            remainingMinutes: entry.countdownMinutes.map { KotlinLong(value: $0) },
            countdownTemplate: TaqwaWidgetStrings.countdownTemplate,
            soonTemplate: TaqwaWidgetStrings.countdownSoonTemplate,
            duration: { parts in duration(hours: parts.hours, minutes: parts.minutes, languageTag: entry.languageTag) }
        )
    }

    /// The sentence, then the rows the medium widget draws (". Fajr, " and its time, and so on),
    /// Sunrise after Fajr where `drawsSunrise` says its card draws it (widget sunrise, D7). Not drawn,
    /// it is the day's five rows word for word, as before.
    static func sentenceWithList(_ entry: TaqwaEntry, _ content: WidgetContent, drawsSunrise: Bool) -> String {
        PrayerWidgetSpeech.shared.withList(
            sentence: sentence(entry, content), content: content, languageTag: entry.languageTag, drawsSunrise: drawsSunrise
        )
    }

    /// The sentence, then the rectangular Lock Screen widget's "then" line with its time.
    static func sentenceWithThen(_ entry: TaqwaEntry, _ content: WidgetContent, _ then: WidgetPrayerRow?) -> String {
        let said = sentence(entry, content)
        guard let then else { return said }
        let name = PrayerNaming.shared.name(prayer: then.prayer, languageTag: entry.languageTag)
        return PrayerWidgetSpeech.shared.withLine(sentence: said, line: TaqwaWidgetStrings.then(name), clock: then.clockTime)
    }

    /// "1 hour, 5 minutes" in the phone's own words, in the mirror's language, a zero part left out.
    /// The owner accepted a comma's difference from the ring's own join (26 November 2026).
    static func duration(hours: Int64, minutes: Int64, languageTag: String) -> String {
        let formatter = DateComponentsFormatter()
        formatter.unitsStyle = .full
        formatter.allowedUnits = [.hour, .minute]
        formatter.zeroFormattingBehavior = .dropAll
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = languageTag.isEmpty ? Locale.current : Locale(identifier: languageTag)
        formatter.calendar = calendar
        var components = DateComponents()
        components.hour = Int(hours)
        components.minute = Int(minutes)
        return formatter.string(from: components) ?? ""
    }
}

// MARK: - Reading the mirror

enum TaqwaMirror {
    /// The mirror the app last wrote, or nil before it has written one. Everything an entry shows
    /// is worked out from it at that entry's own moment, through the same `:widgetcore` rules the
    /// Android widget uses; no timestamp of the write is needed, because every mirror since the
    /// two-day schedule carries absolute prayer instants. Past that schedule there is no honest
    /// countdown left, and the entry names the prayer without a number (B16) rather than
    /// extrapolating one from the write.
    static func read() -> WidgetSnapshot? {
        let store = KeyValueStore_iosKt.createWidgetKeyValueStore()
        return WidgetInputsMirror.shared.read(store: store)
    }

    static func background() -> WidgetBackground {
        let store = KeyValueStore_iosKt.createWidgetKeyValueStore()
        // Task 25 mirrors the Appearance setting into this key; until then every widget renders
        // the default, exactly as the Android widget does.
        guard let raw = store.getString(key: taqwaBackgroundKey) else { return .followTheme }
        return WidgetBackground.entries.first { $0.name == raw } ?? .followTheme
    }
}

// MARK: - Timeline

struct TaqwaEntry: TimelineEntry {
    let date: Date
    let content: WidgetContent?
    /// Minutes remaining at the moment this entry was worked out, from `WidgetCountdown`; nil
    /// when the mirror has run past its schedule and no honest countdown exists, in which case
    /// no number is drawn.
    let countdownMinutes: Int64?
    /// `WidgetCountdown.headline`: the "next prayer in" phrase, or the prayer's name alone when
    /// `countdownMinutes` is nil, so "in" never dangles over a missing number.
    let headline: String
    /// `WidgetCountdown.ringProgress`: the ring's fill, empty when `countdownMinutes` is nil
    /// rather than the fill frozen at the moment of writing.
    let ringProgress: Float
    let background: WidgetBackground
    /// `WidgetSnapshot.languageTag`, or `""` for the placeholder entry. Kept alongside `content`,
    /// which does not carry it, for anything that has to know which language the mirror was
    /// written in; the countdown's *digits* come from `arabicIndicDigits` below rather than from
    /// this tag (D2).
    let languageTag: String
    /// `WidgetSnapshot.arabicIndicDigits`: the digit set the *app* draws, as its own
    /// `PlatformFormat` answered when it wrote the mirror. The countdown is the one number this
    /// extension composes itself, so it is the one that has to be told rather than left to derive
    /// its own answer from `languageTag` — a device whose ICU data disagrees with CLDR's default
    /// for that tag (an `ar-LY` S23) then showed the countdown in different digits from the clock
    /// times beside it (D2, S23 round).
    let arabicIndicDigits: Bool

    /// Built through the shared `WidgetDigits` against the mirror's recorded choice, so this
    /// countdown, the Android one and the app all agree (D2 — it used to ask `NumberFormatter` for
    /// the locale default instead, which is the guess the mirror now replaces). Minute-granular and
    /// redrawn at most once a minute, so the per-second tabular-jitter exception of the Prayer
    /// screen's ring (spec §4.2) does not apply. Nil with `countdownMinutes`.
    var countdownText: String? {
        countdownMinutes.map { minutes in
            let m = max(0, minutes)
            let text = String(format: "%d:%02d", m / 60, m % 60)
            return WidgetDigits.shared.localize(text: text, nativeDigits: arabicIndicDigits, languageTag: languageTag)
        }
    }
}

struct TaqwaTimelineProvider: TimelineProvider {
    /// Spec §4.5 asks for a countdown, so an entry a minute for the next hour: WidgetKit renders
    /// entries the system already holds without waking the extension. Each entry starts on a whole
    /// minute and is worked out half-way through it (`WidgetMinutes`), so it reads what the Prayer
    /// screen reads for every second it is on screen bar the minute's first, and no entry goes on
    /// counting to a prayer that has begun (B36).
    private static let entryCount = 60

    func placeholder(in context: Context) -> TaqwaEntry {
        TaqwaEntry(
            date: Date(), content: nil, countdownMinutes: nil, headline: "", ringProgress: 0,
            background: .followTheme, languageTag: "", arabicIndicDigits: false
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (TaqwaEntry) -> Void) {
        let entry = Self.entries(from: Date()).first!
        // The widget gallery asks for a snapshot before the app has necessarily written a mirror.
        // A gallery card reading "open Taqwa to load your prayer times" sells nothing, so the
        // preview shows a representative day instead; a real home-screen render never takes
        // this branch because it is not a preview.
        if context.isPreview && entry.content == nil {
            completion(Self.sampleEntry(background: entry.background))
        } else {
            completion(entry)
        }
    }

    /// A plausible afternoon, in the gallery's own language, for the preview alone.
    static func sampleEntry(background: WidgetBackground) -> TaqwaEntry {
        let tag = Locale.current.language.languageCode?.identifier ?? "en"
        // The gallery's own language, through the same tables the live widget uses: Sabah · الفجر
        // in a Turkish gallery, فجر alone in an Urdu one, never the English names.
        func name(_ prayer: Prayer) -> String {
            PrayerNaming.shared.display(
                prayer: prayer, languageTag: tag,
                localizedName: PrayerNaming.shared.name(prayer: prayer, languageTag: tag)
            )
        }
        let rows: [WidgetPrayerRow] = [
            WidgetPrayerRow(prayer: .fajr, displayName: name(.fajr), clockTime: "5:35", isCurrent: false),
            WidgetPrayerRow(prayer: .dhuhr, displayName: name(.dhuhr), clockTime: "12:46", isCurrent: false),
            WidgetPrayerRow(prayer: .asr, displayName: name(.asr), clockTime: "16:03", isCurrent: true),
            WidgetPrayerRow(prayer: .maghrib, displayName: name(.maghrib), clockTime: "18:32", isCurrent: false),
            WidgetPrayerRow(prayer: .isha, displayName: name(.isha), clockTime: "19:50", isCurrent: false),
        ]
        let content = WidgetContent(
            nextPrayerDisplayName: name(.maghrib),
            countdownMinutes: 21,
            nextClockTime: "18:32",
            rows: rows,
            ringProgress: 0.86,
            countdownLabel: PrayerNaming.shared.countdownLabel(prayer: .maghrib, languageTag: tag),
            nextPrayerShortName: PrayerNaming.shared.shortName(prayer: .maghrib, languageTag: tag),
            sunrise: nil
        )
        return TaqwaEntry(
            date: Date(), content: content, countdownMinutes: 21, headline: content.countdownLabel,
            ringProgress: 0.86, background: background, languageTag: tag,
            arabicIndicDigits: WidgetDigits.shared.defaultsToArabicIndic(languageTag: tag)
        )
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<TaqwaEntry>) -> Void) {
        // The app calls WidgetCenter.shared.reloadAllTimelines() whenever the mirror changes, so
        // `.atEnd` is only the floor for a phone whose owner has not opened the app in an hour.
        completion(Timeline(entries: Self.entries(from: Date()), policy: .atEnd))
    }

    static func entries(from start: Date) -> [TaqwaEntry] {
        let background = TaqwaMirror.background()
        guard let snapshot = TaqwaMirror.read() else {
            return [TaqwaEntry(
                date: start, content: nil, countdownMinutes: nil, headline: "", ringProgress: 0,
                background: background, languageTag: "", arabicIndicDigits: false
            )]
        }
        let minutes = WidgetMinutes.shared.timeline(
            nowEpochSeconds: Int64(start.timeIntervalSince1970), count: Int32(entryCount)
        )
        return minutes.map { minute in
            // The first entry is dated at the start of the minute already under way, so the
            // widget is right from the reload on rather than from the next whole minute.
            let date = Date(timeIntervalSince1970: TimeInterval(minute.showAtEpochSeconds))
            let epoch = minute.evaluateAtEpochSeconds
            // Each entry is the widget as it should read at that minute: past a prayer the next
            // one takes over, its row lights up and the label changes, with no reload needed.
            let content = WidgetContentBuilder.shared.build(snapshot: snapshot, nowEpochSeconds: epoch)
            let derived = WidgetCountdown.shared.remainingMinutesAt(snapshot: snapshot, nowEpochSeconds: epoch)
            return TaqwaEntry(
                date: date,
                content: content,
                countdownMinutes: derived?.int64Value,
                headline: WidgetCountdown.shared.headline(content: content, remainingMinutes: derived),
                ringProgress: WidgetCountdown.shared.ringProgress(content: content, remainingMinutes: derived),
                background: background,
                languageTag: snapshot.languageTag,
                arabicIndicDigits: snapshot.arabicIndicDigits
            )
        }
    }
}

// MARK: - Palette

extension Color {
    /// `WidgetPaletteColors` hands over plain ARGB longs precisely so neither platform's widget
    /// target needs a UI-framework colour type as a shared-code dependency; this is the one place
    /// iOS converts it to something SwiftUI can paint.
    init(argb: Int64) {
        let a = Double((argb >> 24) & 0xFF) / 255.0
        let r = Double((argb >> 16) & 0xFF) / 255.0
        let g = Double((argb >> 8) & 0xFF) / 255.0
        let b = Double(argb & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: a)
    }
}

/// Applies the user's background choice. `TRANSLUCENT_OR_FROSTED` is *Frosted* on iOS: WidgetKit
/// cannot sample the wallpaper for its own blur, so the honest equivalent is the system widget
/// material rather than a fake translucent fill (spec §4.5).
struct TaqwaWidgetSurface: ViewModifier {
    let colors: WidgetPaletteColors
    let frosted: Bool
    /// False for the in-app debug preview route, where `containerBackground(for: .widget)` does
    /// nothing because there is no widget container to paint.
    let inWidgetContainer: Bool

    /// The card's own edge padding, gated the same way the background fill below is: inside a
    /// widget container, `containerBackground` (iOS 17+) already applies WidgetKit's standard
    /// content margins, so a card that added its own on top would be inset twice. Below iOS 17 —
    /// this app's deployment target — the container falls back to a plain `.background`, which
    /// insets nothing, so the card needs its own padding there exactly as it does outside a
    /// container altogether (the in-app preview route, where there is no container at all).
    /// Centralised here, rather than duplicated per widget, so any card that opts in via
    /// `taqwaSurface` gets the iOS 16 case right without re-deriving it.
    static func cardPadding(inWidgetContainer: Bool) -> CGFloat {
        guard inWidgetContainer else { return 14 }
        if #available(iOS 17.0, *) { return 0 }
        return 14
    }

    @ViewBuilder
    func body(content: Content) -> some View {
        if inWidgetContainer, #available(iOS 17.0, *) {
            if frosted {
                content.containerBackground(.regularMaterial, for: .widget)
            } else {
                content.containerBackground(Color(argb: colors.backgroundArgb), for: .widget)
            }
        } else if frosted {
            // iOS 16 has no containerBackground; the material still reads as frosted here.
            content.background(.regularMaterial)
        } else {
            content.background(Color(argb: colors.backgroundArgb))
        }
    }
}

extension View {
    func taqwaSurface(_ colors: WidgetPaletteColors, frosted: Bool, inWidgetContainer: Bool) -> some View {
        modifier(TaqwaWidgetSurface(colors: colors, frosted: frosted, inWidgetContainer: inWidgetContainer))
    }
}

// MARK: - Home screen

struct TaqwaHomeWidgetView: View {
    @Environment(\.widgetFamily) private var environmentFamily
    @Environment(\.colorScheme) private var colorScheme
    let entry: TaqwaEntry
    /// Set only by the in-app debug preview, where there is no widget environment to read.
    var familyOverride: WidgetFamily? = nil
    var inWidgetContainer: Bool = true
    /// Set only by `mediumDrawsSunrise`, to measure one of the medium cards `medium(_:)` chooses
    /// between; the widget and the debug preview leave it to that choice.
    var mediumListOverride: TaqwaMediumList? = nil

    private var family: WidgetFamily { familyOverride ?? environmentFamily }

    /// Manrope under a Latin-script interface, the system font otherwise (`TaqwaWidgetFont`).
    private var latin: Bool { TaqwaWidgetFont.latin(languageTag: entry.languageTag) }

    /// The reader's Bold Text (Settings › Accessibility › Display & Text Size). The system font
    /// follows it by itself; a custom face does not, so `TaqwaWidgetFont` steps Manrope up a
    /// weight for it (`Weight.bolder`).
    @Environment(\.legibilityWeight) private var legibilityWeight
    private var bold: Bool { legibilityWeight == .bold }

    /// The reader's Increase Contrast (Settings › Accessibility › Display & Text Size): the widgets'
    /// high-contrast palette (accessibility round 2, spec §6). Off, the palette is today's.
    @Environment(\.colorSchemeContrast) private var colorSchemeContrast
    private var highContrast: Bool { colorSchemeContrast == .increased }

    private var colors: WidgetPaletteColors {
        // FOLLOW_THEME resolves against the widget's own rendering environment, which is what the
        // user actually sees — not the app process's last known appearance.
        WidgetPalette.shared.colorsFor(background: entry.background, systemIsDark: colorScheme == .dark, highContrast: highContrast)
    }

    /// The clock line's opacity: this widget's own 0.7, lifted under Increase Contrast to the
    /// palette's floor. The Double 0.7 itself while the floor is 0, not 0.7 by way of a Float
    /// (0.69999998…), so the default widget draws the alpha it always drew.
    private var secondaryOpacity: Double { max(0.7, Double(colors.secondaryAlphaFloor)) }

    var body: some View {
        Group {
            if let content = entry.content {
                if family == .systemSmall {
                    small(content)
                } else {
                    medium(content)
                }
            } else {
                placeholder
            }
        }
        // Under Increase Contrast a Frosted widget is drawn on its solid card: the system material
        // shows the wallpaper through it, and no text colour holds 4.5 : 1 over every wallpaper.
        .taqwaSurface(colors, frosted: entry.background == .translucentOrFrosted && !highContrast, inWidgetContainer: inWidgetContainer)
    }

    /// Spec §4.5 small: next prayer name, countdown, clock time. One question answered.
    private func small(_ content: WidgetContent) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            // Already the fully-localised "next prayer in" phrase (e.g. "Dhuhr in" / "متبقٍّ على
            // الظهر") — never compose an "in" suffix here, or a hardcoded English word leaks into
            // every non-English locale, which is exactly the bug this field exists to close. With
            // no honest countdown it is the name alone and the number below is left out (B16).
            TaqwaWidgetFont.text(entry.headline, .semiBold, 15, latin: latin, bold: bold)
                .minimumScaleFactor(0.7)
                .lineLimit(2)
                .foregroundColor(Color(argb: colors.accentArgb))
            if let countdown = entry.countdownText {
                Text(countdown)
                    .font(TaqwaWidgetFont.countdown(34, latin: latin, bold: bold))
                    .monospacedDigit()
                    .minimumScaleFactor(0.6)
                    .lineLimit(1)
                    .foregroundColor(Color(argb: colors.textArgb))
            }
            TaqwaWidgetFont.text(content.nextClockTime, .regular, 15, latin: latin, bold: bold)
                .foregroundColor(Color(argb: colors.textArgb).opacity(secondaryOpacity))
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(TaqwaWidgetSpeech.sentence(entry, content))
    }

    /// Spec §4.5 medium: countdown on the left, all five times on the right, current in accent.
    ///
    /// With Show sunrise on, the mirror carries the row day's sunrise (`content.sunrise`) and the list
    /// gains it after Fajr wherever six rows fit the widget whole and only the list changes (widget
    /// sunrise, D6), as SwiftUI lays the card out, on every medium size, text size and Bold Text:
    /// `ViewThatFits` takes the first of three cards that fits.
    /// - `.six`: the six rows, where the whole card fits at its own size both ways. Every text is
    ///   then whole on its own lines, and the countdown block's texts, whole at their own width beside
    ///   the list, draw as on the five-row card, the block centred as before.
    /// - `.sixWithinFive`: the six rows, where Sunrise is no wider than the widest prayer row, so the
    ///   list keeps the five rows' width and the block its column, and the six fit the height. This is
    ///   the card where the block's own text already takes two lines on the five-row card (a Bengali
    ///   "next prayer in" on the smallest widget), which the first card cannot fit at its own size.
    /// - `.five`: the five-row card, as with the setting off.
    /// With the setting off there is no sunrise, and the five-row card is drawn alone, as before.
    ///
    /// No test target reaches this card, its three choices, `TaqwaWithinTheFiveRows` or
    /// `mediumDrawsSunrise`: the widget extension has none. They were proven by renders of every
    /// published medium size, with Show sunrise on and off, against the build before, and a change to
    /// any of them needs the same renders again before it ships.
    @ViewBuilder
    private func medium(_ content: WidgetContent) -> some View {
        if let list = mediumListOverride {
            mediumCard(content, list: list)
        } else if content.sunrise == nil {
            mediumCard(content, list: .five)
        } else {
            ViewThatFits {
                mediumCard(content, list: .six)
                ViewThatFits(in: .vertical) {
                    mediumCard(content, list: .sixWithinFive)
                    mediumCard(content, list: .five)
                }
            }
        }
    }

    /// The medium card with `list` as its list, and its one VoiceOver sentence naming exactly the rows
    /// it draws (D7).
    private func mediumCard(_ content: WidgetContent, list: TaqwaMediumList) -> some View {
        HStack(alignment: .center, spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                // See `small(_:)` — same already-localised "next prayer in" phrase.
                TaqwaWidgetFont.text(entry.headline, .semiBold, 14, latin: latin, bold: bold)
                    .minimumScaleFactor(0.7)
                    .lineLimit(2)
                    .foregroundColor(Color(argb: colors.accentArgb))
                if let countdown = entry.countdownText {
                    Text(countdown)
                        .font(TaqwaWidgetFont.countdown(36, latin: latin, bold: bold))
                        .monospacedDigit()
                        .minimumScaleFactor(0.6)
                        .lineLimit(1)
                        .foregroundColor(Color(argb: colors.textArgb))
                }
                TaqwaWidgetFont.text(content.nextClockTime, .regular, 13, latin: latin, bold: bold)
                    .foregroundColor(Color(argb: colors.textArgb).opacity(secondaryOpacity))
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            // `rows` comes from `ObligatoryPrayers`; Sunrise joins it only through `listRows`, and is
            // never current, so it draws as a row that is not, as the Prayer screen draws it.
            Group {
                if list == .sixWithinFive {
                    TaqwaWithinTheFiveRows(sunriseIndex: content.listRows(withSunrise: true).firstIndex { $0.prayer == .sunrise } ?? -1) {
                        ForEach(content.listRows(withSunrise: true), id: \.prayer) { row in mediumRow(row) }
                    }
                } else {
                    VStack(alignment: .leading, spacing: 2) {
                        ForEach(content.listRows(withSunrise: list == .six), id: \.prayer) { row in mediumRow(row) }
                    }
                }
            }
            // Exactly as wide as its longest row and no wider, so the countdown block on the
            // left keeps the rest. (`layoutPriority` here let the spacers inside each row claim
            // the whole card and pushed the countdown out of existence.)
            .fixedSize(horizontal: true, vertical: false)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(TaqwaWidgetSpeech.sentenceWithList(entry, content, drawsSunrise: list != .five))
    }

    /// One row of the medium card's list.
    private func mediumRow(_ row: WidgetPrayerRow) -> some View {
        HStack(spacing: 8) {
            // No `minimumScaleFactor` here: in the old fixed 130 pt column the longest
            // name ("Maghrib · المغرب") shrank on its own and read as a different size
            // from the four rows around it. Every row is set at the same size now.
            // The Arabic beside a Latin name ("Maghrib · المغرب") is not in Manrope,
            // so the system font draws it, as the app's own rows do.
            TaqwaWidgetFont.text(row.displayName, row.isCurrent ? .semiBold : .regular, 12, latin: latin, bold: bold)
                .lineLimit(1)
            Spacer(minLength: 8)
            TaqwaWidgetFont.text(row.clockTime, row.isCurrent ? .semiBold : .regular, 12, latin: latin, bold: bold)
                .monospacedDigit()
        }
        .foregroundColor(Color(argb: row.isCurrent ? colors.accentArgb : colors.textArgb))
    }

    /// Whether the medium card draws `entry`'s sunrise in a widget whose content is `size`, as
    /// `medium(_:)`'s `ViewThatFits` decides it: the `.six` card at its own size fits `size` both ways,
    /// or the `.sixWithinFive` card, in `size`'s width, fits its height. With `bold`, the reader's Bold
    /// Text. The in-app picture of the widget asks it (`TaqwaMediumWidgetFit`, the app's) on the main
    /// thread; the widget itself never does.
    static func mediumDrawsSunrise(_ entry: TaqwaEntry, in size: CGSize, bold: Bool) -> Bool {
        guard entry.content?.sunrise != nil else { return false }
        func card(_ list: TaqwaMediumList) -> some View {
            TaqwaHomeWidgetView(entry: entry, familyOverride: .systemMedium, inWidgetContainer: false, mediumListOverride: list)
                .environment(\.legibilityWeight, bold ? .bold : .regular)
        }
        let six = UIHostingController(rootView: card(.six).fixedSize()).sizeThatFits(in: size)
        if six.width <= size.width && six.height <= size.height { return true }
        let within = UIHostingController(rootView: card(.sixWithinFive).fixedSize(horizontal: false, vertical: true)).sizeThatFits(in: size)
        return within.height <= size.height
    }

    private var placeholder: some View {
        VStack(spacing: 4) {
            TaqwaWidgetFont.text(TaqwaWidgetStrings.placeholderTitle, .semiBold, 15, latin: latin, bold: bold)
                .foregroundColor(Color(argb: colors.accentArgb))
            TaqwaWidgetFont.text(TaqwaWidgetStrings.placeholderBody, .regular, 12, latin: latin, bold: bold)
                .multilineTextAlignment(.center)
                .foregroundColor(Color(argb: colors.textArgb).opacity(secondaryOpacity))
        }
        .padding(8)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        // Before the app's first run the widget is one VoiceOver stop too: its two texts, read
        // together ("Taqwa, Open Taqwa to load your prayer times.").
        .accessibilityElement(children: .combine)
    }
}

/// The medium card's lists (`TaqwaHomeWidgetView.medium(_:)`): the day's five prayers, or six with
/// Sunrise after Fajr, as wide as their widest row or held to the five prayer rows' width.
enum TaqwaMediumList {
    case five, six, sixWithinFive
}

/// The six rows of the medium card's `.sixWithinFive` list, laid out as its `VStack(spacing: 2)` lays
/// the others, but as wide as the five prayer rows alone, so the countdown block keeps the column it
/// has on the five-row card. A Sunrise row wider than all five could not be drawn whole there: the
/// list then asks for more height than any widget has, and `ViewThatFits` passes the card by.
struct TaqwaWithinTheFiveRows: Layout {
    let sunriseIndex: Int
    private let spacing: CGFloat = 2
    /// Taller than any widget, finite so no size sum overflows.
    private let tooTall: CGFloat = 100_000

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let sizes = subviews.map { $0.sizeThatFits(.unspecified) }
        let width = sizes.indices.filter { $0 != sunriseIndex }.map { sizes[$0].width }.max() ?? 0
        guard sizes.indices.contains(sunriseIndex), sizes[sunriseIndex].width <= width else {
            return CGSize(width: width, height: tooTall)
        }
        let height = sizes.map(\.height).reduce(0, +) + spacing * CGFloat(max(0, sizes.count - 1))
        return CGSize(width: width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var y = bounds.minY
        for subview in subviews {
            let height = subview.sizeThatFits(.unspecified).height
            subview.place(at: CGPoint(x: bounds.minX, y: y), anchor: .topLeading, proposal: ProposedViewSize(width: bounds.width, height: height))
            y += height + spacing
        }
    }
}

// MARK: - Lock screen

struct TaqwaLockScreenWidgetView: View {
    @Environment(\.widgetFamily) private var environmentFamily
    let entry: TaqwaEntry
    var familyOverride: WidgetFamily? = nil

    private var family: WidgetFamily { familyOverride ?? environmentFamily }

    /// Manrope under a Latin-script interface, the system font otherwise (`TaqwaWidgetFont`). The
    /// Lock Screen draws these two families in the font they ask for; only an inline widget is
    /// drawn in the system's own whatever it asks, and this widget offers none.
    private var latin: Bool { TaqwaWidgetFont.latin(languageTag: entry.languageTag) }

    /// The reader's Bold Text (Settings › Accessibility › Display & Text Size). The system font
    /// follows it by itself; a custom face does not, so `TaqwaWidgetFont` steps Manrope up a
    /// weight for it (`Weight.bolder`).
    @Environment(\.legibilityWeight) private var legibilityWeight
    private var bold: Bool { legibilityWeight == .bold }

    /// The one after the next — the "then …" line. `rows` is in prayer order and excludes
    /// Sunrise, so the row following the next prayer is the answer, wrapping past Isha to Fajr.
    static func prayerAfterNext(_ content: WidgetContent) -> WidgetPrayerRow? {
        guard !content.rows.isEmpty,
              let i = content.rows.firstIndex(where: { $0.displayName == content.nextPrayerDisplayName })
        else { return content.rows.first }
        return content.rows[(i + 1) % content.rows.count]
    }

    var body: some View {
        face.lockScreenContainer()
    }

    @ViewBuilder
    private var face: some View {
        if let content = entry.content {
            switch family {
            case .accessoryCircular:
                // Spec §4.5: ring + name + countdown — a real progress ring, the same
                // motif CountdownRing uses on the Prayer screen, fed by the entry's `ringProgress`
                // (empty, with no number, once there is no honest countdown).
                ZStack {
                    AccessoryWidgetBackground()
                    Gauge(value: Double(entry.ringProgress).clamped01()) {
                        EmptyView()
                    } currentValueLabel: {
                        VStack(spacing: -1) {
                            // The interface language's own name, whole (`PrayerNaming.shortName`),
                            // the Arabic with its article. The gauge gives this label 40.6 × 29 pt
                            // whatever the ring's size, and every name fits it at 11 pt: Maghrib,
                            // the widest at 45 pt, draws at 0.9; المغرب needs 34. Clipping to four letters cut
                            // every Arabic name and left "Akşa" in Turkish (B37).
                            TaqwaWidgetFont.text(content.nextPrayerShortName, .medium, 11, latin: latin, bold: bold)
                                .minimumScaleFactor(0.6)
                                .lineLimit(1)
                            if let countdown = entry.countdownText {
                                Text(countdown)
                                    .font(TaqwaWidgetFont.fixed(.bold, 12, latin: latin, bold: bold))
                                    .monospacedDigit()
                                    .minimumScaleFactor(0.6)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .gaugeStyle(.accessoryCircularCapacity)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(TaqwaWidgetSpeech.sentence(entry, content))
            default:
                VStack(alignment: .leading, spacing: 1) {
                    HStack {
                        // The next prayer's name as the list writes it, beside its start time, as
                        // the "then" line names the one after: "Maghrib in" beside a start time read
                        // as a countdown (the owner's decision, 3 Nov 2026).
                        TaqwaWidgetFont.text(content.nextPrayerDisplayName, .semiBold, 17, relativeTo: .headline, latin: latin, bold: bold)
                            .lineLimit(1)
                            .minimumScaleFactor(0.6)
                        Spacer(minLength: 4)
                        TaqwaWidgetFont.text(content.nextClockTime, .semiBold, 17, relativeTo: .headline, latin: latin, bold: bold)
                            .monospacedDigit()
                    }
                    // The prayer after the next, with its time at the line's end under the next
                    // prayer's (the owner's decision of 1 November: a name with no time said little).
                    if let then = Self.prayerAfterNext(content) {
                        HStack {
                            TaqwaWidgetFont.text(TaqwaWidgetStrings.then(then.displayName), .regular, 11, relativeTo: .caption2, latin: latin, bold: bold)
                                .lineLimit(1)
                                .minimumScaleFactor(0.6)
                            Spacer(minLength: 4)
                            TaqwaWidgetFont.text(then.clockTime, .regular, 11, relativeTo: .caption2, latin: latin, bold: bold)
                                .monospacedDigit()
                        }
                        .opacity(0.7)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(TaqwaWidgetSpeech.sentenceWithThen(entry, content, Self.prayerAfterNext(content)))
            }
        } else {
            placeholderTitle
        }
    }

    /// The placeholder's one word, before the app has written a mirror. It names no font in 1.7.0,
    /// so it draws the environment's, the body style; under a Latin-script interface that becomes
    /// Manrope at the body style's size, and otherwise the text is left exactly as it was.
    @ViewBuilder
    private var placeholderTitle: some View {
        if latin {
            TaqwaWidgetFont.text(TaqwaWidgetStrings.placeholderTitle, .regular, 17, relativeTo: .body, latin: true, bold: bold)
        } else {
            Text(TaqwaWidgetStrings.placeholderTitle)
        }
    }
}

private extension Double {
    func clamped01() -> Double { Swift.min(1, Swift.max(0, self)) }
}

private extension View {
    /// iOS 17 and later draw "Please adopt containerBackground API" over a widget whose view never
    /// calls `containerBackground(for: .widget)`, the Lock Screen's included. The 1.4.0 build (Xcode
    /// 27.2) showed it on the iPhone 12 (iOS 27.0) where 1.3.0's had drawn. The Lock Screen draws its
    /// own backdrop, so the container's is clear; the round widget keeps its AccessoryWidgetBackground
    /// in the view, where the in-app preview route, which has no container, sees it too.
    @ViewBuilder
    func lockScreenContainer() -> some View {
        if #available(iOS 17.0, *) {
            containerBackground(for: .widget) { Color.clear }
        } else {
            self
        }
    }
}

// MARK: - Widget declarations

struct TaqwaHomeWidget: Widget {
    let kind = "TaqwaHomeWidget"
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: TaqwaTimelineProvider()) { entry in
            TaqwaHomeWidgetView(entry: entry)
        }
        .configurationDisplayName(LocalizedStringKey("home_widget_name"))
        .description(LocalizedStringKey("home_widget_description"))
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct TaqwaLockScreenWidget: Widget {
    let kind = "TaqwaLockScreenWidget"
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: TaqwaTimelineProvider()) { entry in
            TaqwaLockScreenWidgetView(entry: entry)
        }
        .configurationDisplayName(LocalizedStringKey("lock_widget_name"))
        .description(LocalizedStringKey("lock_widget_description"))
        .supportedFamilies([.accessoryCircular, .accessoryRectangular])
    }
}
