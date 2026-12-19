package world.taqwa.app.audio

/**
 * A short audition from bytes already in hand — the reciter picker's fifteen-second preview (spec
 * §3, §5.5), which is a Compose resource file rather than a platform sound resource.
 *
 * Separate from [SoundPreviewPlayer] rather than a fourth case inside it: that one auditions a
 * *notification* sound, chooses its file from [world.taqwa.app.notifications.SoundAssets] and
 * plays it with notification audio attributes; a recitation preview is media, comes from
 * `composeResources`, and on Android has no `raw/` resource to point a `Uri` at. The two share
 * nothing but the word "preview".
 *
 * Both platforms ignore the ring/silent switch for these, as the adhan audition does: a preview
 * that plays nothing on a phone set to silent reads as a broken button.
 */
expect class ClipPlayer() {

    /**
     * Plays [bytes] from the start, stopping whatever this player was playing. MP3. [onEnd] is
     * called once, on the main thread, when the clip plays out by itself — not when [stop] cuts
     * it — so the picker can hand the audio back to a recitation it paused for the audition.
     *
     * A clip that cannot be played at all (a file that will not write, bytes that will not
     * decode, nothing to play) ends at once: [onEnd] is called, possibly before this returns,
     * because a caller that marked itself as playing and waits for the end would otherwise wait
     * for ever, in silence. On Android a clip the phone cuts short (another app's sound, the
     * headphones unplugged, the audio focus refused) ends the same way, through [onEnd].
     */
    fun play(bytes: ByteArray, onEnd: () -> Unit = {})

    /**
     * [play], with a clip the phone cuts short told apart from one that ends (WP39): instead of
     * [onEnd], [onInterrupted] is called, once and on the main thread, and the clip has already
     * been stopped. An end gives a paused recitation back, and a clip the phone cut short must
     * not. On Android that is the audio focus taken by another app's sound or by the recitation
     * itself, the headphones pulled out, or the focus refused at the start (a call). On the
     * iPhone it is an interruption beginning (a call, Siri, an alarm), the headphones pulled out,
     * or the recitation starting to sound. A clip that cannot be played at all still ends through
     * [onEnd].
     */
    fun play(bytes: ByteArray, onInterrupted: () -> Unit, onEnd: () -> Unit)

    fun stop()
}
