package world.taqwa.app.recitation

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What kind of network an iPhone is on, as the Wi-Fi-only rule asks it at the tap (bug hunt B13):
 * by the interface the system's path uses. A personal hotspot is expensive, but it arrives on the
 * Wi-Fi interface and counts as Wi-Fi, which is the owner's rule; a phone on Wi-Fi with mobile data
 * also on is on Wi-Fi.
 */
class NetworkKindTest {

    @Test
    fun noSatisfiedPathIsNone() {
        assertEquals(NetworkKind.NONE, networkKindOf(satisfied = false, usesCellular = false, usesWifi = false, usesWired = false))
        assertEquals(NetworkKind.NONE, networkKindOf(satisfied = false, usesCellular = true, usesWifi = false, usesWired = false))
        assertEquals(NetworkKind.NONE, networkKindOf(satisfied = false, usesCellular = false, usesWifi = true, usesWired = false))
    }

    @Test
    fun cellularAloneIsMetered() {
        assertEquals(NetworkKind.METERED, networkKindOf(satisfied = true, usesCellular = true, usesWifi = false, usesWired = false))
    }

    @Test
    fun wifiIsUnmetered() {
        assertEquals(NetworkKind.UNMETERED, networkKindOf(satisfied = true, usesCellular = false, usesWifi = true, usesWired = false))
    }

    @Test
    fun wifiWithCellularAlsoListedIsUnmetered() {
        assertEquals(NetworkKind.UNMETERED, networkKindOf(satisfied = true, usesCellular = true, usesWifi = true, usesWired = false))
    }

    @Test
    fun wiredIsUnmetered() {
        assertEquals(NetworkKind.UNMETERED, networkKindOf(satisfied = true, usesCellular = false, usesWifi = false, usesWired = true))
        assertEquals(NetworkKind.UNMETERED, networkKindOf(satisfied = true, usesCellular = true, usesWifi = false, usesWired = true))
    }

    /** A VPN or a path the system will not name: not known to be mobile data, so not refused for it. */
    @Test
    fun anOtherInterfaceOnlyIsUnmeteredNotMetered() {
        assertEquals(NetworkKind.UNMETERED, networkKindOf(satisfied = true, usesCellular = false, usesWifi = false, usesWired = false))
    }
}
