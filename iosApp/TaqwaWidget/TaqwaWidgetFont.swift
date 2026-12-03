import SwiftUI
import CoreText
import UIKit
// Same two-module arrangement as `TaqwaWidgetViews.swift`: this file is compiled into the
// extension (which links the Compose-free `widgetcore.framework`) *and* into the app, for the
// `-taqwaWidgetPreview 1` debug route. `shared` re-exports `:widgetcore`, so `UiLanguage` is
// spelled identically either way.
#if TAQWA_WIDGET_EXTENSION
import widgetcore
#else
import shared
#endif

/// The widgets' type rule, the app's own (1.8.0 design, rule 8): Manrope under a Latin-script
/// interface (`UiLanguage.latinScript`: en, fr, tr, id), the system font under Arabic, Urdu and
/// Bengali, exactly as before. A letter Manrope lacks (the Arabic of "Maghrib · المغرب", an
/// Arabic translation) is drawn by the system font in its place, as the app's text is: `text`
/// splits a string into runs and gives those letters the very system font the text had before.
/// Left to CoreText, a custom font falls back to its default cascade instead, whose Arabic face
/// is not the system's (it joins lam and meem in "المغرب", for one).
///
/// The faces are the app's own files, `shared/src/commonMain/composeResources/font/`, never
/// copied: `UIAppFonts` in `TaqwaWidget/Info.plist` registers them for the extension, which is the
/// shipping path. The app, which compiles this file for the `-taqwaWidgetPreview 1` route, carries
/// them only inside Compose's resource bundle, which `UIAppFonts` cannot name, so a face that is
/// not there is registered with the process from that bundle, as `TaqwaHafs` does.
enum TaqwaWidgetFont {
    /// The Manrope weight nearest the system weight a widget text had before 1.8.0. The app ships
    /// no Medium file (design rule 5), so `.medium` draws Manrope SemiBold, the nearest shipped,
    /// and keeps the system's Medium under a non-Latin interface, where nothing changes.
    enum Weight: CaseIterable {
        case light, regular, medium, semiBold, bold, extraBold

        /// The file's own PostScript name (name ID 6), read from each TTF with fontTools, not
        /// guessed. Each is also the file's name, plus `.ttf`.
        var postScriptName: String {
            switch self {
            case .light: return "Manrope-Light"
            case .regular: return "Manrope-Regular"
            case .medium, .semiBold: return "Manrope-SemiBold"
            case .bold: return "Manrope-Bold"
            case .extraBold: return "Manrope-ExtraBold"
            }
        }

        /// The shipped Manrope weight one step heavier, for a reader who has Bold Text on: the system
        /// font follows that setting by itself, but SwiftUI draws a custom face at the weight it is
        /// named, so a Manrope text would lose its bold while the system font's Arabic beside it
        /// kept it. ExtraBold, the heaviest shipped, stays ExtraBold.
        var bolder: Weight {
            switch self {
            case .light: return .regular
            case .regular: return .semiBold
            case .medium, .semiBold: return .bold
            case .bold, .extraBold: return .extraBold
            }
        }

        /// The weight the system font draws under Arabic, Urdu and Bengali: the one each text had
        /// before 1.8.0, so those widgets are unchanged.
        var system: Font.Weight {
            switch self {
            case .light: return .light
            case .regular: return .regular
            case .medium: return .medium
            case .semiBold: return .semibold
            case .bold: return .bold
            case .extraBold: return .heavy
            }
        }
    }

    /// Whether the interface the entry was written in uses Latin letters. `languageTag` is the
    /// mirror's; `""` (the placeholder, before the app has written one) asks the device's language.
    static func latin(languageTag: String) -> Bool {
        let tag = languageTag.isEmpty ? (Locale.current.language.languageCode?.identifier ?? "") : languageTag
        return UiLanguage.companion.of(tag: tag).latinScript
    }

    /// A text at a fixed `size`, which the reader's text size does not change (as
    /// `.system(size:)` was). `bold` is the reader's Bold Text (`legibilityWeight == .bold`), which
    /// steps Manrope up one weight (`Weight.bolder`); the system font follows it by itself.
    static func fixed(_ weight: Weight, _ size: CGFloat, latin: Bool, bold: Bool = false) -> Font {
        let face = bold ? weight.bolder : weight
        if latin, ready(face) {
            return .custom(face.postScriptName, fixedSize: size)
        }
        return .system(size: size, weight: weight.system)
    }

    /// A text that follows the reader's text size from `size` points, as the text `style` it had
    /// does. Under a non-Latin interface it is that style itself, unchanged, so `weight` must be
    /// the style's own (17 pt `.headline` is semibold, 11 pt `.caption2` regular).
    static func relative(_ weight: Weight, _ size: CGFloat, to style: Font.TextStyle, latin: Bool, bold: Bool = false) -> Font {
        let face = bold ? weight.bolder : weight
        if latin, ready(face) {
            return .custom(face.postScriptName, size: size, relativeTo: style)
        }
        switch style {
        case .body: return .body
        case .headline: return .headline
        case .caption: return .caption
        case .caption2: return .caption2
        default: return .system(style)
        }
    }

    /// The home-screen widgets' big countdown: Manrope Regular under a Latin-script interface, as
    /// the Widgets screen's picture of the widget draws it (design rule 8); SF Rounded Medium, as
    /// before, under Arabic, Urdu and Bengali. The caller keeps `.monospacedDigit()`: Manrope has
    /// tabular figures (`tnum`).
    static func countdown(_ size: CGFloat, latin: Bool, bold: Bool = false) -> Font {
        latin ? fixed(.regular, size, latin: true, bold: bold) : .system(size: size, weight: .medium, design: .rounded)
    }

    /// `string` as a `Text` at `weight` and `size` (following `style` when one is given, as
    /// `relative` does, else fixed; `bold` as for `fixed`): under a Latin-script interface in Manrope, except each run of
    /// letters Manrope lacks, which takes the system font the text had before 1.8.0; otherwise
    /// all of it in that system font, exactly as before. A space, a digit or a mark of punctuation
    /// Manrope has joins the run it stands in, so an Arabic phrase keeps its own spaces and stops.
    static func text(
        _ string: String, _ weight: Weight, _ size: CGFloat, relativeTo style: Font.TextStyle? = nil, latin: Bool,
        bold: Bool = false
    ) -> Text {
        let system = style.map { relative(weight, size, to: $0, latin: false) } ?? fixed(weight, size, latin: false)
        guard latin, ready(bold ? weight.bolder : weight), let covered = coverage else { return Text(string).font(system) }
        let manrope = style.map { relative(weight, size, to: $0, latin: true, bold: bold) }
            ?? fixed(weight, size, latin: true, bold: bold)
        let parts = runs(string, covered)
        guard let first = parts.first else { return Text(string).font(manrope) }
        return parts.dropFirst().reduce(Text(first.text).font(first.manrope ? manrope : system)) { text, run in
            text + Text(run.text).font(run.manrope ? manrope : system)
        }
    }

    /// Whether all of `string` draws in Manrope under this interface: no letter of it falls to the
    /// system font. The Ayah card sets its line spacing by it, since the two faces' lines differ.
    static func drawsWhollyInManrope(_ string: String, latin: Bool) -> Bool {
        guard latin, ready(.regular), let covered = coverage else { return false }
        return runs(string, covered).allSatisfy { $0.manrope }
    }

    /// `string` cut where it changes face. A letter (or mark) Manrope has is Manrope, one it lacks
    /// the system font's; anything else Manrope has (a space, a digit, punctuation) belongs to the
    /// run before it, or, at the start, to the first run after it.
    private static func runs(_ string: String, _ covered: CharacterSet) -> [(text: String, manrope: Bool)] {
        var result: [(text: String, manrope: Bool)] = []
        var leading = ""
        for character in string {
            let scalars = character.unicodeScalars
            let kind: Bool?
            if !scalars.allSatisfy({ covered.contains($0) }) {
                kind = false
            } else if scalars.contains(where: { CharacterSet.letters.contains($0) }) {
                kind = true
            } else {
                kind = nil
            }
            guard let manrope = kind else {
                if result.isEmpty { leading.append(character) } else { result[result.count - 1].text.append(character) }
                continue
            }
            if let last = result.last, last.manrope == manrope {
                result[result.count - 1].text.append(character)
            } else {
                result.append((leading + String(character), manrope))
                leading = ""
            }
        }
        if result.isEmpty && !leading.isEmpty { result.append((leading, true)) }
        return result
    }

    /// The characters Manrope maps, from its own `cmap` (the five weights map the same 678).
    private static let coverage: CharacterSet? = {
        guard ready(.regular) else { return nil }
        let font = CTFontCreateWithName(Weight.regular.postScriptName as CFString, 12, nil)
        return CTFontCopyCharacterSet(font) as CharacterSet
    }()

    // MARK: - Loading the faces

    /// Each face is looked up once per process. A face that cannot be loaded at all falls back to
    /// the system font at the same weight: a missing font must never take a widget down.
    private static let loaded: [String: Bool] = {
        var result: [String: Bool] = [:]
        for weight in Weight.allCases where result[weight.postScriptName] == nil {
            result[weight.postScriptName] = load(weight.postScriptName)
        }
        return result
    }()

    private static func ready(_ weight: Weight) -> Bool {
        loaded[weight.postScriptName] ?? false
    }

    private static func load(_ postScriptName: String) -> Bool {
        if UIFont(name: postScriptName, size: 12) != nil { return true }
        for url in candidateURLs(postScriptName) {
            // `.process` (not `.persistent`): the registration lives as long as this process and
            // leaves nothing behind on the device.
            if CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil) {
                return UIFont(name: postScriptName, size: 12) != nil
            }
        }
        return false
    }

    /// Where the TTF sits in each of the two bundles this file can find itself in.
    private static func candidateURLs(_ file: String) -> [URL] {
        let bundle = Bundle.main
        return [
            // The extension: the project's "Manrope (shared)" references, copied in by the build.
            bundle.url(forResource: file, withExtension: "ttf"),
            // The app: the Compose resources plugin's own copy.
            bundle.url(
                forResource: file,
                withExtension: "ttf",
                subdirectory: "compose-resources/composeResources/world.taqwa.app.resources/font"
            ),
        ].compactMap { $0 }
    }
}
