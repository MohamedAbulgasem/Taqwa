package world.taqwa.app.design

/**
 * The holds on one display flag ([KeepScreenOn]), counted, so that holds which overlap leave the
 * flag set until the last of them has gone, whichever order they go in, and it then goes back to
 * what the first one found. The first hold remembers what it found; every hold sets the flag, and
 * only the last to go puts it back.
 *
 * Without the count each hold put back what it found itself, which is right only while holds end
 * in the reverse of the order they began. A hold that began under another's and outlived it had
 * found the other's flag, and put that back: the display held for good, on every screen.
 *
 * Never touches the flag itself, so it is the same on both platforms and tested in common code.
 * The actuals read and write the flag: one count per window on Android, where the flag is the
 * activity window's, and one for the app on iOS, where idleTimerDisabled is the application's.
 * Used only on the main thread, from the actuals' effects.
 */
internal class ScreenOnHolds {

    private var holds = 0
    private var found = false

    /** A hold begins, with the flag reading [current]; the caller then sets it. */
    fun take(current: Boolean) {
        if (holds == 0) found = current
        holds++
    }

    /**
     * A hold ends: what to put the flag back to when it was the last, or null while another still
     * holds it. An end with no hold left changes nothing.
     */
    fun give(): Boolean? {
        if (holds == 0) return null
        holds--
        return if (holds == 0) found else null
    }
}
