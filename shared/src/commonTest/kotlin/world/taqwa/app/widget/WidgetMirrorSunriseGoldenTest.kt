package world.taqwa.app.widget

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

/**
 * D1 of the widget sunrise design: with Show sunrise off, the mirror the app writes and the content
 * every widget draws from it are what 926966f04, the build before Sunrise, produced, for every one
 * of [SunriseSamples]' fixed inputs. The goldens were taken by running [SunriseSamples], unchanged,
 * at that commit: each is the number of lines and their FNV-1a digest ([SunriseSamples.digest]).
 */
class WidgetMirrorSunriseGoldenTest {

    /** [SunriseSamples.mirrorSweep] at 926966f04, by "sample format". */
    private val mirrors = mapOf(
        "ordinary en-24" to "1440:3fa10a75fb5be10e",
        "ordinary en-12" to "288:e19a8b9fab469245",
        "ordinary ar-indic" to "288:2412118fcbe04be2",
        "ordinary fr" to "288:f0dacab0abaf013e",
        "ordinary ur" to "288:86472f2d12dbfaf4",
        "ordinary bn" to "288:378611098e065502",
        "isha-after-midnight en-24" to "1440:d1bb816dbe4485f2",
        "isha-after-midnight en-12" to "288:fef91bd4926c4766",
        "isha-after-midnight ar-indic" to "288:e063a7decde0f90a",
        "isha-after-midnight fr" to "288:74b40e9b52d49cd8",
        "isha-after-midnight ur" to "288:dea53cb5e98e4058",
        "isha-after-midnight bn" to "288:8dc1aef581ccbc1b",
        "far-north en-24" to "1440:93f4167ea02c24e6",
        "far-north en-12" to "288:bea8ba7ca0ca91da",
        "far-north ar-indic" to "288:f494b9f87dd32f50",
        "far-north fr" to "288:558fa858ed51e01f",
        "far-north ur" to "288:ef0c45e31eecc73c",
        "far-north bn" to "288:ba813c229cb02b79",
        "polar en-24" to "1440:93833bea490ac5f",
        "polar en-12" to "288:b725f871aa4c3d1d",
        "polar ar-indic" to "288:aea636cc56b5a23f",
        "polar fr" to "288:1d2aca3fe789dc39",
        "polar ur" to "288:7ca46f9f4c733a7",
        "polar bn" to "288:7b06bd715ffe2b38",
    )

    /** [SunriseSamples.contentSweep] at 926966f04, by "sample format". */
    private val contents = mapOf(
        "ordinary en-24" to "23520:50d3baa88c063b7d",
        "ordinary en-12" to "3360:d250d1f8c6cc2be9",
        "ordinary ar-indic" to "3360:9f152819d416db9d",
        "ordinary fr" to "3360:94fd992a17c0586f",
        "ordinary ur" to "3360:e41e263d60695eaf",
        "ordinary bn" to "3360:8def5788de33d5d5",
        "isha-after-midnight en-24" to "23520:62941d480128ef4f",
        "isha-after-midnight en-12" to "3360:92ee17fa4da0f083",
        "isha-after-midnight ar-indic" to "3360:b5fcda698606ed1d",
        "isha-after-midnight fr" to "3360:d3c3d66bc02d9ea5",
        "isha-after-midnight ur" to "3360:4428d1a23c97ca49",
        "isha-after-midnight bn" to "3360:4e0036aceb4fc227",
        "far-north en-24" to "23520:9ba3091feb73c39e",
        "far-north en-12" to "3360:131f6510b4addde1",
        "far-north ar-indic" to "3360:f76343f8e1860def",
        "far-north fr" to "3360:690406309ad41b34",
        "far-north ur" to "3360:fc9812ca0dae0605",
        "far-north bn" to "3360:d75ab861d661e66",
        "polar en-24" to "23520:46fb12890972bab3",
        "polar en-12" to "3360:91dbad827a600751",
        "polar ar-indic" to "3360:ed167a2402ee1e8f",
        "polar fr" to "3360:eaf7e17e7f07f32d",
        "polar ur" to "3360:a5a7c0bd07e4f209",
        "polar bn" to "3360:8376474c3cd433b",
    )

    @Test
    fun withShowSunriseOffEveryMirrorIsTheBuildBeforeSunrisesToTheByte() {
        for (s in SunriseSamples.all) {
            for (f in SunriseSamples.formats) {
                assertEquals(mirrors.getValue("${s.name} ${f.name}"), SunriseSamples.digest(SunriseSamples.mirrorSweep(s, f)), "${s.name} ${f.name}")
            }
        }
    }

    @Test
    fun withShowSunriseOffEveryMinutesContentIsTheBuildBeforeSunrises() {
        for (s in SunriseSamples.all) {
            for (f in SunriseSamples.formats) {
                assertEquals(contents.getValue("${s.name} ${f.name}"), SunriseSamples.digest(SunriseSamples.contentSweep(s, f)), "${s.name} ${f.name}")
            }
        }
    }

    @Test
    fun withShowSunriseOffNoMinutesContentCarriesASunrise() {
        for (s in SunriseSamples.all) {
            for (written in SunriseSamples.writeMoments(s)) {
                val snapshot = WidgetInputsMirror.deserialize(SunriseSamples.mirrorOff(s, written, SunriseSamples.english))!!
                assertTrue(snapshot.sunriseClockTimes.isEmpty(), s.name)
                for (minute in SunriseSamples.drawMinutes(s)) {
                    assertNull(WidgetContentBuilder.build(snapshot, minute.epochSeconds).sunrise, "${s.name} $minute")
                }
            }
        }
    }

    /** Two of the sweep's mirrors whole, as 926966f04 wrote them, so a failure above can be read. */
    @Test
    fun twoMirrorsReadAsTheyDidByteForByte() {
        assertEquals(
            "DHUHR|180|13:00|FAJR=04:59;DHUHR=13:00;ASR=16:36;MAGHRIB=19:29;ISHA=20:55|FAJR|en-US|0.625" +
            "|Dhuhr in|1788696000|1788667140|ISHA@1788638220@20:57@-1;FAJR@1788667140@04:59@0" +
            ";DHUHR@1788696000@13:00@0;ASR@1788708960@16:36@0;MAGHRIB@1788719340@19:29@0" +
            ";ISHA@1788724500@20:55@0;FAJR@1788753660@05:01@1;DHUHR@1788782340@12:59@1" +
            ";ASR@1788795240@16:34@1;MAGHRIB@1788805560@19:26@1;ISHA@1788810720@20:52@1|0",
            SunriseSamples.mirrorOff(SunriseSamples.ordinary, SunriseSamples.ordinary.start + 10.hours, SunriseSamples.english),
        )
        assertEquals(
            "DHUHR|167|12:47|FAJR=00:38;DHUHR=12:47;ASR=17:42;MAGHRIB=00:16;ISHA=00:44|FAJR|en-US|0.775" +
            "|Dhuhr in|1779101220|1779057480|ASR@1779032460@17:41@-1;MAGHRIB@1779055980@00:13@-1" +
            ";FAJR@1779057480@00:38@0;DHUHR@1779101220@12:47@0;ASR@1779118920@17:42@0" +
            ";MAGHRIB@1779142560@00:16@0;ISHA@1779144240@00:44@0;FAJR@1779144000@00:40@1" +
            ";DHUHR@1779187620@12:47@1;ASR@1779205320@17:42@1;MAGHRIB@1779229140@00:19@1" +
            ";ISHA@1779230820@00:47@1|0",
            SunriseSamples.mirrorOff(SunriseSamples.farNorth, SunriseSamples.farNorth.start + 10.hours, SunriseSamples.english),
        )
    }

    /**
     * What 926966f04 wrote with Show sunrise on: its times carried SUNRISE, which never drew a
     * row. Read now, it is off (D4): no sunrise, and the content exactly as it drew then.
     */
    @Test
    fun aMirrorTheBuildBeforeSunriseWroteWithItOnReadsAsOff() {
        val older = WidgetInputsMirror.deserialize(
            "DHUHR|180|13:00|FAJR=04:59;SUNRISE=06:31;DHUHR=13:00;ASR=16:36;MAGHRIB=19:29;ISHA=20:55|FAJR" +
            "|en-US|0.625|Dhuhr in|1788696000|1788667140|ISHA@1788638220@20:57@-1;FAJR@1788667140@04:59@0" +
            ";DHUHR@1788696000@13:00@0;ASR@1788708960@16:36@0;MAGHRIB@1788719340@19:29@0" +
            ";ISHA@1788724500@20:55@0;FAJR@1788753660@05:01@1;DHUHR@1788782340@12:59@1" +
            ";ASR@1788795240@16:34@1;MAGHRIB@1788805560@19:26@1;ISHA@1788810720@20:52@1|0",
        )!!
        assertTrue(older.sunriseClockTimes.isEmpty())
        assertNull(WidgetContentBuilder.build(older).sunrise)
        val off = WidgetInputsMirror.deserialize(
            SunriseSamples.mirrorOff(SunriseSamples.ordinary, SunriseSamples.ordinary.start + 10.hours, SunriseSamples.english),
        )!!
        for (minute in SunriseSamples.drawMinutes(SunriseSamples.ordinary)) {
            val content = WidgetContentBuilder.build(older, minute.epochSeconds)
            assertNull(content.sunrise)
            assertEquals(WidgetContentBuilder.build(off, minute.epochSeconds), content, "$minute")
        }
    }
}
