package com.theworld.transition.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "the_world_prefs")

enum class PaletteStyle(val label: String, val accentHex: Long, val secondaryHex: Long) {
    THE_WORLD_NEGATIVE("Zaman Durdurma (Mor/Camgöbeği)", 0xFFD946EF, 0xFF38BDF8),
    STAR_PLATINUM_VIOLET("Star Platinum (Menekşe/Altın)", 0xFFA855F7, 0xFFFBBF24),
    CLASSIC_INVERT("Klasik Negatif Flaş", 0xFFFFFFFF, 0xFF94A3B8)
}

data class TransitionSettings(
    val serviceEnabled: Boolean = true,
    val useSwipeLockScreen: Boolean = false,
    val durationMs: Int = 1250,
    val intensity: Float = 0.92f,
    val soundEnabled: Boolean = true,
    val soundVolume: Float = 0.90f,
    val respectSilentMode: Boolean = true,
    val showClockRing: Boolean = true,
    val showBubbleCluster: Boolean = true,
    val paletteStyle: PaletteStyle = PaletteStyle.THE_WORLD_NEGATIVE,
    val customSoundUri: String? = null,
    val customWallpaperUri: String? = null
)

class TransitionPreferences(private val context: Context) {

    private object Keys {
        val SERVICE_ENABLED = booleanPreferencesKey("service_enabled")
        val USE_SWIPE_LOCK_SCREEN = booleanPreferencesKey("use_swipe_lock_screen")
        val DURATION_MS = intPreferencesKey("duration_ms")
        val INTENSITY = floatPreferencesKey("intensity")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val SOUND_VOLUME = floatPreferencesKey("sound_volume")
        val RESPECT_SILENT_MODE = booleanPreferencesKey("respect_silent_mode")
        val SHOW_CLOCK_RING = booleanPreferencesKey("show_clock_ring")
        val SHOW_BUBBLE_CLUSTER = booleanPreferencesKey("show_bubble_cluster")
        val PALETTE_STYLE = stringPreferencesKey("palette_style")
        val CUSTOM_SOUND_URI = stringPreferencesKey("custom_sound_uri")
        val CUSTOM_WALLPAPER_URI = stringPreferencesKey("custom_wallpaper_uri")
    }

    val settingsFlow: Flow<TransitionSettings> = context.dataStore.data.map { prefs ->
        val styleName = prefs[Keys.PALETTE_STYLE] ?: PaletteStyle.THE_WORLD_NEGATIVE.name
        val style = PaletteStyle.entries.firstOrNull { it.name == styleName }
            ?: PaletteStyle.THE_WORLD_NEGATIVE
        TransitionSettings(
            serviceEnabled = prefs[Keys.SERVICE_ENABLED] ?: true,
            useSwipeLockScreen = prefs[Keys.USE_SWIPE_LOCK_SCREEN] ?: false,
            durationMs = prefs[Keys.DURATION_MS] ?: 1250,
            intensity = prefs[Keys.INTENSITY] ?: 0.92f,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            soundVolume = prefs[Keys.SOUND_VOLUME] ?: 0.90f,
            respectSilentMode = prefs[Keys.RESPECT_SILENT_MODE] ?: true,
            showClockRing = prefs[Keys.SHOW_CLOCK_RING] ?: true,
            showBubbleCluster = prefs[Keys.SHOW_BUBBLE_CLUSTER] ?: true,
            paletteStyle = style,
            customSoundUri = prefs[Keys.CUSTOM_SOUND_URI],
            customWallpaperUri = prefs[Keys.CUSTOM_WALLPAPER_URI]
        )
    }

    suspend fun update(block: (TransitionSettings) -> TransitionSettings) {
        context.dataStore.edit { prefs ->
            val current = TransitionSettings(
                serviceEnabled = prefs[Keys.SERVICE_ENABLED] ?: true,
                useSwipeLockScreen = prefs[Keys.USE_SWIPE_LOCK_SCREEN] ?: false,
                durationMs = prefs[Keys.DURATION_MS] ?: 1250,
                intensity = prefs[Keys.INTENSITY] ?: 0.92f,
                soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
                soundVolume = prefs[Keys.SOUND_VOLUME] ?: 0.90f,
                respectSilentMode = prefs[Keys.RESPECT_SILENT_MODE] ?: true,
                showClockRing = prefs[Keys.SHOW_CLOCK_RING] ?: true,
                showBubbleCluster = prefs[Keys.SHOW_BUBBLE_CLUSTER] ?: true,
                paletteStyle = prefs[Keys.PALETTE_STYLE]?.let { name ->
                    PaletteStyle.entries.firstOrNull { it.name == name }
                } ?: PaletteStyle.THE_WORLD_NEGATIVE,
                customSoundUri = prefs[Keys.CUSTOM_SOUND_URI],
                customWallpaperUri = prefs[Keys.CUSTOM_WALLPAPER_URI]
            )
            val next = block(current)
            prefs[Keys.SERVICE_ENABLED] = next.serviceEnabled
            prefs[Keys.USE_SWIPE_LOCK_SCREEN] = next.useSwipeLockScreen
            prefs[Keys.DURATION_MS] = next.durationMs
            prefs[Keys.INTENSITY] = next.intensity
            prefs[Keys.SOUND_ENABLED] = next.soundEnabled
            prefs[Keys.SOUND_VOLUME] = next.soundVolume
            prefs[Keys.RESPECT_SILENT_MODE] = next.respectSilentMode
            prefs[Keys.SHOW_CLOCK_RING] = next.showClockRing
            prefs[Keys.SHOW_BUBBLE_CLUSTER] = next.showBubbleCluster
            prefs[Keys.PALETTE_STYLE] = next.paletteStyle.name
            if (next.customSoundUri != null) {
                prefs[Keys.CUSTOM_SOUND_URI] = next.customSoundUri
            } else {
                prefs.remove(Keys.CUSTOM_SOUND_URI)
            }
            if (next.customWallpaperUri != null) {
                prefs[Keys.CUSTOM_WALLPAPER_URI] = next.customWallpaperUri
            } else {
                prefs.remove(Keys.CUSTOM_WALLPAPER_URI)
            }
        }
    }
}
