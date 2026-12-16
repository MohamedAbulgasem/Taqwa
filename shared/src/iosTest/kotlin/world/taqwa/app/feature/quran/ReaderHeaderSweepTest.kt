package world.taqwa.app.feature.quran

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_juz_page
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Every title the reader's header can show and the caption under it, in every interface, on a
 * 320, 360 and 411 dp phone, at Android's text sizes from the default to twice it under English,
 * French, Turkish, Indonesian and Malay and at the default size under Bengali, Hindi, Arabic, Urdu
 * and Persian, each drawn as the header's rule for it says ([headerTextMisfit]):
 * - the surah's Latin name, under English, French, Turkish, Indonesian, Malay, Bengali and Hindi, as
 *   the 1.8.0 shrink draws it: at its own size where it fits there, else at the largest size down to
 *   three quarters of the default size's at which it does, else at that least size;
 * - the caption under a Latin-script interface, the same;
 * - the Arabic name under Arabic, Urdu and Persian, and the caption under Arabic, Urdu, Persian,
 *   Bengali and Hindi, at their own size, as 1.7.0 drew them, cut where they are too long (spec rule
 *   2).
 * The Bengali interface's titles followed the last rule until the owner's answer to A53 (28 November
 * 2026). Run on the code before that answer, every text here held its rule but the Bengali-interface
 * titles that do not fit at their own size, which were drawn cut at it; any later change to how one
 * of these texts fits fails here.
 *
 * Above the default size Bengali, Hindi, Arabic, Urdu and Persian take accessibility round 2's rule
 * instead (spec §7): two lines with whole words, never below the size the default size draws them
 * at, and the height of the tallest text the header can show held while the reader reads.
 * LargeTextScreensTest holds that with the names that test it hardest (andWholeAtTwiceTheSize,
 * theReaderHeaderKeepsItsHeightWhileReading), so this sweep leaves those sizes to it.
 *
 * Each interface, width and size is composed once and the header shown each surah in turn, its
 * caption the juz and page the surah starts on, in the interface's digits.
 */
@OptIn(ExperimentalTestApi::class)
class ReaderHeaderSweepTest {

    @Test
    fun everyTitleAndCaptionIsDrawnByItsInterfacesRule() {
        val misfits = mutableListOf<String>()
        val tally = mutableMapOf<String, Int>()
        var texts = 0
        for (tag in SWEEP_TAGS) inLanguage(tag) {
            val latinInterface = tag in LATIN_TAGS
            val arabicTitles = tag in ARABIC_TITLE_TAGS
            // Above the default size Bengali, Hindi, Arabic, Urdu and Persian take round 2's two lines (the KDoc).
            val scales = if (latinInterface) SWEEP_SCALES else listOf(1f)
            for (width in SWEEP_WIDTHS) for (fontScale in scales) runComposeUiTest {
                val digits = createPlatformFormat()
                val titles = SURAHS.map { if (arabicTitles) it.nameArabic else it.nameLatin }
                val captions = SURAHS.map { getString(Res.string.quran_juz_page, digits.localizedDigits(it.juz), digits.localizedDigits(it.page)) }
                var shown by mutableStateOf(0)
                setContent {
                    val window = LocalDensity.current
                    TaqwaThemeBody(dark = false) {
                        CompositionLocalProvider(LocalDensity provides Density(window.density, fontScale)) {
                            Box(Modifier.width(width.dp)) {
                                ReaderHeader(titles[shown], captions[shown], mushafSelected = false, onBack = {}, onToggleMode = {}, onOpenSheet = {})
                            }
                        }
                    }
                }
                for (i in SURAHS.indices) {
                    shown = i
                    waitForIdle()
                    val what = "$tag in $width dp at ${fontScale}x"
                    val checks = listOf(
                        Triple("title", titles[i], if (arabicTitles) HeaderFit.OWN_SIZE else HeaderFit.SHRINK),
                        Triple("caption", captions[i], if (latinInterface) HeaderFit.SHRINK else HeaderFit.OWN_SIZE),
                    )
                    for ((kind, text, fit) in checks) {
                        texts++
                        val misfit = headerTextMisfit(text, fontScale, fit) ?: continue
                        misfits += "$what, surah ${i + 1}'s $kind: $misfit"
                        tally["$tag $kind"] = (tally["$tag $kind"] ?: 0) + 1
                    }
                }
            }
        }
        assertTrue(
            misfits.isEmpty(),
            "${misfits.size} of $texts texts not drawn by their rule ($tally); the first ${minOf(misfits.size, 40)}:\n" +
                misfits.take(40).joinToString("\n"),
        )
    }

    /**
     * Above the default size under the Bengali interface the iPhone draws every title as round 2 does,
     * as before OB1: OB1's step-down (one line, at the size the default size draws it at) is Android's
     * ([titlesStepDownOnOneLine]; the owner's call B1 of 1.8.0 keeps the iPhone as it was), so no title
     * steps down at any width here, and from 375 dp (the narrowest iPhone, and the larger ones at
     * Display Zoom) up every title is whole in at most two lines with no word broken, the iPhone's line
     * breaker ending a line after a hyphen ("Al-" over "Mumtahanah"). On 320 dp (an iPhone SE, 12 mini
     * or 13 mini at Display Zoom) and on 360 dp (no iPhone) round 2's two lines leave some names broken
     * inside a word, as since round 2; the run prints them for that owner's call.
     */
    @Test
    fun theBengaliTitlesAboveTheDefaultSizeTakeRoundTwosLinesOnTheIPhone() = inLanguage("bn") {
        val failures = mutableListOf<String>()
        val steppedDown = mutableListOf<String>()
        val broken = mutableListOf<String>()
        val titles = SURAHS.map { it.nameLatin }
        for (width in listOf(320, 360, 375, 402, 411)) for (fontScale in SWEEP_SCALES.filter { it > 1f }) runComposeUiTest {
            val digits = createPlatformFormat()
            val captions = SURAHS.map { getString(Res.string.quran_juz_page, digits.localizedDigits(it.juz), digits.localizedDigits(it.page)) }
            var shown by mutableStateOf(0)
            setContent {
                val window = LocalDensity.current
                TaqwaThemeBody(dark = false) {
                    CompositionLocalProvider(LocalDensity provides Density(window.density, fontScale)) {
                        Box(Modifier.width(width.dp)) {
                            ReaderHeader(titles[shown], captions[shown], mushafSelected = false, onBack = {}, onToggleMode = {}, onOpenSheet = {})
                        }
                    }
                }
            }
            val notWhole = mutableListOf<String>()
            for (i in titles.indices) {
                shown = i
                waitForIdle()
                val title = titles[i]
                val (layout, _) = drawnOf(title)
                val input = layout.layoutInput
                val atLeast = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                    .measure(title, input.style.copy(fontSize = (input.style.fontSize.value / fontScale).sp), softWrap = false, maxLines = 1)
                    .let { it.getLineRight(0) - it.getLineLeft(0) }
                val what = "\"$title\" in $width dp at ${fontScale}x"
                val whole = layout.lineCount <= 2 && !layout.didOverflowHeight && layout.getLineEnd(layout.lineCount - 1) == title.length &&
                    (0 until layout.lineCount).all { endsBetweenWords(title, layout.getLineEnd(it)) }
                val stepped = layout.lineCount == 1 && layout.getLineRight(0) - layout.getLineLeft(0) < atLeast - 0.5f
                if (stepped) steppedDown += what
                if (!whole) notWhole += "$title ${(0 until layout.lineCount).map { layout.getLineEnd(it) }}"
                when {
                    stepped -> failures += "$what steps down below the default size's size on one line"
                    width >= 375 && !whole -> failures += "$what is not whole in two lines: ends ${(0 until layout.lineCount).map { layout.getLineEnd(it) }}"
                }
            }
            if (notWhole.isNotEmpty()) broken += "$width dp at ${fontScale}x, ${notWhole.size}: ${notWhole.joinToString("; ")}"
        }
        println("OB1 iPhone sweep: ${steppedDown.size} step down: ${steppedDown.joinToString("; ")}")
        println("OB1 iPhone sweep, not whole in two lines:\n" + broken.joinToString("\n"))
        assertTrue(failures.isEmpty(), "${failures.size} Bengali titles above 100 %:\n" + failures.take(40).joinToString("\n"))
    }
}

private val SWEEP_TAGS = listOf("en", "fr", "tr", "id", "ms", "bn", "hi", "ar", "ur", "fa")
private val LATIN_TAGS = setOf("en", "fr", "tr", "id", "ms")

/** The right-to-left interfaces, whose header names the surah in Arabic (`ReaderHeader`'s `isRtlLocale()`). */
private val ARABIC_TITLE_TAGS = setOf("ar", "ur", "fa")

private val SWEEP_WIDTHS = listOf(320, 360, 411)

/** Android's text sizes from the default to twice it. */
private val SWEEP_SCALES = listOf(1f, 1.15f, 1.3f, 1.5f, 1.8f, 2f)

/** A surah as the header shows it: its two names and the juz and page it starts on. */
private class HeaderSurah(val nameArabic: String, val nameLatin: String, val juz: Int, val page: Int)

/** quran.db's 114 surahs (its surah table's name_ar, name_en, start_juz and start_page). */
private val SURAHS = listOf(
    HeaderSurah("الفاتحة", "Al-Fatihah", 1, 1),
    HeaderSurah("البقرة", "Al-Baqarah", 1, 2),
    HeaderSurah("آل عمران", "Ali 'Imran", 3, 50),
    HeaderSurah("النساء", "An-Nisa", 4, 77),
    HeaderSurah("المائدة", "Al-Ma'idah", 6, 106),
    HeaderSurah("الأنعام", "Al-An'am", 7, 128),
    HeaderSurah("الأعراف", "Al-A'raf", 8, 151),
    HeaderSurah("الأنفال", "Al-Anfal", 9, 177),
    HeaderSurah("التوبة", "At-Tawbah", 10, 187),
    HeaderSurah("يونس", "Yunus", 11, 208),
    HeaderSurah("هود", "Hud", 11, 221),
    HeaderSurah("يوسف", "Yusuf", 12, 235),
    HeaderSurah("الرعد", "Ar-Ra'd", 13, 249),
    HeaderSurah("ابراهيم", "Ibrahim", 13, 255),
    HeaderSurah("الحجر", "Al-Hijr", 14, 262),
    HeaderSurah("النحل", "An-Nahl", 14, 267),
    HeaderSurah("الإسراء", "Al-Isra", 15, 282),
    HeaderSurah("الكهف", "Al-Kahf", 15, 293),
    HeaderSurah("مريم", "Maryam", 16, 305),
    HeaderSurah("طه", "Taha", 16, 312),
    HeaderSurah("الأنبياء", "Al-Anbiya", 17, 322),
    HeaderSurah("الحج", "Al-Hajj", 17, 332),
    HeaderSurah("المؤمنون", "Al-Mu'minun", 18, 342),
    HeaderSurah("النور", "An-Nur", 18, 350),
    HeaderSurah("الفرقان", "Al-Furqan", 18, 359),
    HeaderSurah("الشعراء", "Ash-Shu'ara", 19, 367),
    HeaderSurah("النمل", "An-Naml", 19, 377),
    HeaderSurah("القصص", "Al-Qasas", 20, 385),
    HeaderSurah("العنكبوت", "Al-'Ankabut", 20, 396),
    HeaderSurah("الروم", "Ar-Rum", 21, 404),
    HeaderSurah("لقمان", "Luqman", 21, 411),
    HeaderSurah("السجدة", "As-Sajdah", 21, 415),
    HeaderSurah("الأحزاب", "Al-Ahzab", 21, 418),
    HeaderSurah("سبإ", "Saba", 22, 428),
    HeaderSurah("فاطر", "Fatir", 22, 434),
    HeaderSurah("يس", "Ya-Sin", 22, 440),
    HeaderSurah("الصافات", "As-Saffat", 23, 446),
    HeaderSurah("ص", "Sad", 23, 453),
    HeaderSurah("الزمر", "Az-Zumar", 23, 458),
    HeaderSurah("غافر", "Ghafir", 24, 467),
    HeaderSurah("فصلت", "Fussilat", 24, 477),
    HeaderSurah("الشورى", "Ash-Shura", 25, 483),
    HeaderSurah("الزخرف", "Az-Zukhruf", 25, 489),
    HeaderSurah("الدخان", "Ad-Dukhan", 25, 496),
    HeaderSurah("الجاثية", "Al-Jathiyah", 25, 499),
    HeaderSurah("الأحقاف", "Al-Ahqaf", 26, 502),
    HeaderSurah("محمد", "Muhammad", 26, 507),
    HeaderSurah("الفتح", "Al-Fath", 26, 511),
    HeaderSurah("الحجرات", "Al-Hujurat", 26, 515),
    HeaderSurah("ق", "Qaf", 26, 518),
    HeaderSurah("الذاريات", "Adh-Dhariyat", 26, 520),
    HeaderSurah("الطور", "At-Tur", 27, 523),
    HeaderSurah("النجم", "An-Najm", 27, 526),
    HeaderSurah("القمر", "Al-Qamar", 27, 528),
    HeaderSurah("الرحمن", "Ar-Rahman", 27, 531),
    HeaderSurah("الواقعة", "Al-Waqi'ah", 27, 534),
    HeaderSurah("الحديد", "Al-Hadid", 27, 537),
    HeaderSurah("المجادلة", "Al-Mujadilah", 28, 542),
    HeaderSurah("الحشر", "Al-Hashr", 28, 545),
    HeaderSurah("الممتحنة", "Al-Mumtahanah", 28, 549),
    HeaderSurah("الصف", "As-Saff", 28, 551),
    HeaderSurah("الجمعة", "Al-Jumu'ah", 28, 553),
    HeaderSurah("المنافقون", "Al-Munafiqun", 28, 554),
    HeaderSurah("التغابن", "At-Taghabun", 28, 556),
    HeaderSurah("الطلاق", "At-Talaq", 28, 558),
    HeaderSurah("التحريم", "At-Tahrim", 28, 560),
    HeaderSurah("الملك", "Al-Mulk", 29, 562),
    HeaderSurah("القلم", "Al-Qalam", 29, 564),
    HeaderSurah("الحاقة", "Al-Haqqah", 29, 566),
    HeaderSurah("المعارج", "Al-Ma'arij", 29, 568),
    HeaderSurah("نوح", "Nuh", 29, 570),
    HeaderSurah("الجن", "Al-Jinn", 29, 572),
    HeaderSurah("المزمل", "Al-Muzzammil", 29, 574),
    HeaderSurah("المدثر", "Al-Muddaththir", 29, 575),
    HeaderSurah("القيامة", "Al-Qiyamah", 29, 577),
    HeaderSurah("الانسان", "Al-Insan", 29, 578),
    HeaderSurah("المرسلات", "Al-Mursalat", 29, 580),
    HeaderSurah("النبإ", "An-Naba", 30, 582),
    HeaderSurah("النازعات", "An-Nazi'at", 30, 583),
    HeaderSurah("عبس", "'Abasa", 30, 585),
    HeaderSurah("التكوير", "At-Takwir", 30, 586),
    HeaderSurah("الإنفطار", "Al-Infitar", 30, 587),
    HeaderSurah("المطففين", "Al-Mutaffifin", 30, 587),
    HeaderSurah("الإنشقاق", "Al-Inshiqaq", 30, 589),
    HeaderSurah("البروج", "Al-Buruj", 30, 590),
    HeaderSurah("الطارق", "At-Tariq", 30, 591),
    HeaderSurah("الأعلى", "Al-A'la", 30, 591),
    HeaderSurah("الغاشية", "Al-Ghashiyah", 30, 592),
    HeaderSurah("الفجر", "Al-Fajr", 30, 593),
    HeaderSurah("البلد", "Al-Balad", 30, 594),
    HeaderSurah("الشمس", "Ash-Shams", 30, 595),
    HeaderSurah("الليل", "Al-Layl", 30, 595),
    HeaderSurah("الضحى", "Ad-Duha", 30, 596),
    HeaderSurah("الشرح", "Ash-Sharh", 30, 596),
    HeaderSurah("التين", "At-Tin", 30, 597),
    HeaderSurah("العلق", "Al-'Alaq", 30, 597),
    HeaderSurah("القدر", "Al-Qadr", 30, 598),
    HeaderSurah("البينة", "Al-Bayyinah", 30, 598),
    HeaderSurah("الزلزلة", "Az-Zalzalah", 30, 599),
    HeaderSurah("العاديات", "Al-'Adiyat", 30, 599),
    HeaderSurah("القارعة", "Al-Qari'ah", 30, 600),
    HeaderSurah("التكاثر", "At-Takathur", 30, 600),
    HeaderSurah("العصر", "Al-'Asr", 30, 601),
    HeaderSurah("الهمزة", "Al-Humazah", 30, 601),
    HeaderSurah("الفيل", "Al-Fil", 30, 601),
    HeaderSurah("قريش", "Quraysh", 30, 602),
    HeaderSurah("الماعون", "Al-Ma'un", 30, 602),
    HeaderSurah("الكوثر", "Al-Kawthar", 30, 602),
    HeaderSurah("الكافرون", "Al-Kafirun", 30, 603),
    HeaderSurah("النصر", "An-Nasr", 30, 603),
    HeaderSurah("المسد", "Al-Masad", 30, 603),
    HeaderSurah("الإخلاص", "Al-Ikhlas", 30, 604),
    HeaderSurah("الفلق", "Al-Falaq", 30, 604),
    HeaderSurah("الناس", "An-Nas", 30, 604),
)
