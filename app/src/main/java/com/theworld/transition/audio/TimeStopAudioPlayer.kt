package com.theworld.transition.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import com.theworld.transition.R
import com.theworld.transition.data.TransitionSettings

/**
 * Plays the built-in Time-Stop shockwave WAV or a user-selected audio file.
 */
class TimeStopAudioPlayer(private val context: Context) {

    private var activePlayer: MediaPlayer? = null

    fun play(settings: TransitionSettings) {
        if (!settings.soundEnabled) return
        if (settings.respectSilentMode && isPhoneSilent()) return

        release()

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val vol = settings.soundVolume.coerceIn(0f, 1f)

        val player = tryCreateCustomPlayer(settings.customSoundUri, attrs)
            ?: createBundledPlayer(attrs)
            ?: return

        activePlayer = player
        player.setVolume(vol, vol)
        player.setOnCompletionListener { mp ->
            if (activePlayer === mp) {
                activePlayer = null
            }
            runCatching { mp.release() }
        }
        player.setOnErrorListener { mp, _, _ ->
            if (activePlayer === mp) {
                activePlayer = null
            }
            runCatching { mp.release() }
            true
        }
        runCatching { player.start() }
    }

    fun release() {
        val current = activePlayer
        activePlayer = null
        if (current != null) {
            runCatching {
                if (current.isPlaying) current.stop()
                current.release()
            }
        }
    }

    private fun isPhoneSilent(): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return am.ringerMode != AudioManager.RINGER_MODE_NORMAL
    }

    private fun tryCreateCustomPlayer(uriString: String?, attrs: AudioAttributes): MediaPlayer? {
        if (uriString.isNullOrBlank()) return null
        return runCatching {
            val uri = Uri.parse(uriString)
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(context, uri)
                prepare()
            }
        }.getOrNull()
    }

    private fun createBundledPlayer(attrs: AudioAttributes): MediaPlayer? {
        return runCatching {
            val afd = context.resources.openRawResourceFd(R.raw.time_stop_sfx)
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                prepare()
            }
        }.getOrNull()
    }
}
