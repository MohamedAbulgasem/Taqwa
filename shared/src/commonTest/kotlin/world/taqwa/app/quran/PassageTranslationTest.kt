package world.taqwa.app.quran

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PassageTranslationTest {
    @Test fun `a row equal to the one before it is left out`() {
        assertEquals("a b a", PassageTranslation.join(mapOf(1 to "a", 2 to "a", 3 to "b", 4 to "a")))
    }

    @Test fun `keys out of order are read in ayah order`() {
        assertEquals("a b c", PassageTranslation.join(mapOf(3 to "c", 1 to "a", 2 to "b")))
    }

    @Test fun `distinct rows are all kept`() {
        assertEquals("x y z", PassageTranslation.join(mapOf(1 to "x", 2 to "y", 3 to "z")))
    }

    @Test fun `no rows give null`() {
        assertNull(PassageTranslation.join(emptyMap()))
    }
}
