package com.r47u.bit2board.feature.ime.tactile

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.r47u.bit2board.common.tactile.SoundProfile
import com.r47u.bit2board.common.tactile.TactileKeyRole
import com.r47u.bit2board.common.tactile.TactileSoundSynth
import java.util.concurrent.ConcurrentHashMap

/**
 * Low-latency playback of synthesized tactile switch sounds.
 * Buffers are rendered once per (profile, role) and cached as PCM16;
 * each press plays through a short static-mode AudioTrack that
 * releases itself on completion. No audio assets, fully offline.
 */
object TactileSoundPlayer {

    private val cache = ConcurrentHashMap<Pair<SoundProfile, TactileKeyRole>, ShortArray>()

    private fun bufferFor(profile: SoundProfile, role: TactileKeyRole): ShortArray =
        cache.getOrPut(profile to role) {
            val pcm = TactileSoundSynth.render(profile, role)
            ShortArray(pcm.size) { i ->
                (pcm[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
            }
        }

    fun play(profile: SoundProfile, role: TactileKeyRole, volumePercent: Int) {
        if (profile == SoundProfile.OFF || volumePercent <= 0) return
        try {
            val data = bufferFor(profile, role)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(TactileSoundSynth.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(data.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(data, 0, data.size)
            val volume = (volumePercent / 100f).coerceIn(0.01f, 1f)
            track.setVolume(volume)
            track.setNotificationMarkerPosition(data.size)
            track.setPlaybackPositionUpdateListener(
                object : AudioTrack.OnPlaybackPositionUpdateListener {
                    override fun onMarkerReached(t: AudioTrack?) {
                        try {
                            t?.stop()
                        } catch (_: Exception) {
                        }
                        t?.release()
                    }

                    override fun onPeriodicNotification(t: AudioTrack?) = Unit
                }
            )
            track.play()
        } catch (_: Exception) {
            // Sound is best-effort; never break typing.
        }
    }
}
