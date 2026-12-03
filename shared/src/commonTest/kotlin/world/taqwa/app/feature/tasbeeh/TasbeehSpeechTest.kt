package world.taqwa.app.feature.tasbeeh

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What a count means for the sentence a screen reader hears (accessibility round 2, spec §1): a
 * plain count, a part's end (which names the part that comes next), the set's end, and a later
 * round's zero, which is the only count that says its round.
 */
class TasbeehSpeechTest {
    private val afterPrayer = listOf(33, 66, 100)
    private val single = listOf(100)

    @Test fun anOrdinaryCountIsJustTheCount() = assertEquals(CountMoment.Plain, countMoment(13, 1, single))

    @Test fun theThirtyThirdNamesTheSecondPart() = assertEquals(CountMoment.PartDone(1), countMoment(33, 1, afterPrayer))

    @Test fun theSixtySixthNamesTheThird() = assertEquals(CountMoment.PartDone(2), countMoment(66, 1, afterPrayer))

    @Test fun theHundredthEndsTheRound() {
        assertEquals(CountMoment.SetDone, countMoment(100, 1, afterPrayer))
        assertEquals(CountMoment.SetDone, countMoment(100, 3, single))
    }

    @Test fun aLaterRoundIsSaidOnlyAtItsStart() {
        assertEquals(CountMoment.NewRound, countMoment(0, 2, single))
        assertEquals(CountMoment.Plain, countMoment(1, 2, single))
        assertEquals(CountMoment.Plain, countMoment(0, 1, single))
    }

    @Test fun aSinglePartSetHasNoPartEnd() = assertEquals(CountMoment.Plain, countMoment(33, 1, single))

    @Test fun aPresetWithNoPartsIsPlain() = assertEquals(CountMoment.Plain, countMoment(0, 1, emptyList()))
}
