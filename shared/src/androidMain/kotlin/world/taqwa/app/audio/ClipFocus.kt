package world.taqwa.app.audio

import android.media.AudioManager

/**
 * What a change of audio focus means to a clip that is playing: another app taking the sound for
 * good or for a while ends the clip. A request to duck (a notification's ping) does not: the clip
 * is speech, so Android leaves the ducking to the player and the clip carries on at full volume
 * over the ping, because cutting a passage of the Qur'an for a ping is worse than talking over it. A gain stops nothing.
 */
internal fun clipStopsOnFocusChange(change: Int): Boolean =
    change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
