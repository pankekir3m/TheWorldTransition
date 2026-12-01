package com.theworld.transition.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.net.Uri
import com.theworld.transition.R
import com.theworld.transition.data.TransitionSettings

/**
 * Plays the Time-Stop sound effect with minimal latency using a preloaded SoundPool
 * for the bundled WAV and async MediaPlayer fallback for custom user-picked files.
 */
class TimeStopAudioPlayer(private val context: Context) {

    private val audioAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(audioAttrs)
        .build()

    @Volatile
    private var bundledLoaded = false
    private var bundledSoundId: Int = 0
    private var activeMediaPlayer: MediaPlayer? = null

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0 && sampleId == bundledSoundId) {
                bundledLoaded = true
            }
        }
        bundledSoundId = runCatching {
            soundPool.load(context, R.raw.time_stop_sfx, 1)
        }.getOrDefault(0)
    }

    fun play(settings: TransitionSettings) {
        if (!settings.soundEnabled) return
        if (settings.respectSilentMode && isPhoneSilent()) return

        val vol = settings.soundVolume.coerceIn(0f, 1f)
        if (settings.customSoundUri.isNullOrBlank()) {
            if (bundledLoaded && bundledSoundId != 0) {
                soundPool.play(bundledSoundId, vol, vol, 1, 0, 1f)
                return
            }
        } else {
            if (playCustomAsync(settings.customSoundUri, vol)) {
                return
            }
        }

        // Fallback if SoundPool hasn't finished initial load yet
        playBundledFallback(vol)
    }

    fun release() {
        releaseMediaPlayer()
        runCatching { soundPool.release() }
    }

    private fun releaseMediaPlayer() {
        val current = activeMediaPlayer
        activeMediaPlayer = null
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

    private fun playCustomAsync(uriString: String, vol: Float): Boolean {
        releaseMediaPlayer()
        return runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(audioAttrs)
                setDataSource(context, Uri.parse(uriString))
                setVolume(vol, vol)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { player ->
                    if (activeMediaPlayer === player) activeMediaPlayer = null
                    runCatching { player.release() }
                }
                setOnErrorListener { player, _, _ ->
                    if (activeMediaPlayer === player) activeMediaPlayer = null
                    runCatching { player.release() }
                    true
                }
                prepareAsync()
            }
            activeMediaPlayer = mp
            true
        }.getOrDefault(false)
    }

    private fun playBundledFallback(vol: Float) {
        releaseMediaPlayer()
        runCatching {
            val afd = context.resources.openRawResourceFd(R.raw.time_stop_sfx)
            val mp = MediaPlayer().apply {
                setAudioAttributes(audioAttrs)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                setVolume(vol, vol)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { player ->
                    if (activeMediaPlayer === player) activeMediaPlayer = null
                    runCatching { player.release() }
                }
                prepareAsync()
            }
            activeMediaPlayer = mp
        }
    }
}
