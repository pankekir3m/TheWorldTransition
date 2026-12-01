package com.theworld.transition.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.theworld.transition.MainActivity
import com.theworld.transition.R
import com.theworld.transition.audio.TimeStopAudioPlayer
import com.theworld.transition.data.TransitionPreferences
import com.theworld.transition.data.TransitionSettings
import com.theworld.transition.effect.DefaultArtwork
import com.theworld.transition.effect.TimeStopRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground service that listens for screen unlock (ACTION_USER_PRESENT) and screen wake
 * to play the Time-Stop transition overlay and sound effect on the real phone screen.
 */
class UnlockTransitionService : Service() {

    companion object {
        const val ACTION_START = "com.theworld.transition.ACTION_START"
        const val ACTION_STOP = "com.theworld.transition.ACTION_STOP"
        const val ACTION_TEST_OVERLAY = "com.theworld.transition.ACTION_TEST_OVERLAY"
        const val ACTION_TEST_SWIPE_LOCK = "com.theworld.transition.ACTION_TEST_SWIPE_LOCK"

        private const val CHANNEL_ID = "unlock_transition_channel"
        private const val NOTIFICATION_ID = 7701

        fun start(context: Context) {
            val intent = Intent(context, UnlockTransitionService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, UnlockTransitionService::class.java))
        }

        fun triggerTestOverlay(context: Context) {
            val intent = Intent(context, UnlockTransitionService::class.java).apply {
                action = ACTION_TEST_OVERLAY
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun triggerTestSwipeLock(context: Context) {
            val intent = Intent(context, UnlockTransitionService::class.java).apply {
                action = ACTION_TEST_SWIPE_LOCK
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var preferences: TransitionPreferences
    private lateinit var audioPlayer: TimeStopAudioPlayer
    private lateinit var windowManager: WindowManager
    private var currentSettings = TransitionSettings()

    private val sharedRenderer = TimeStopRenderer()
    private var preloadedBackdrop: Bitmap? = null
    private var lastBackdropUri: String? = "__unset__"
    private var activeOverlayView: View? = null
    private var receiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (!currentSettings.serviceEnabled) {
                ServiceDiagnostics.recordEvent("Servis kapalı olduğu için atlandı ($action)")
                return
            }
            when (action) {
                Intent.ACTION_SCREEN_ON -> {
                    val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    val keyguardLocked = km?.isKeyguardLocked == true
                    ServiceDiagnostics.recordEvent("Ekran açıldı (kilitli=$keyguardLocked)")
                    if (!keyguardLocked) {
                        if (currentSettings.useSwipeLockScreen) {
                            showSwipeLockOverlay()
                        } else {
                            showUnlockBurstOverlay()
                        }
                    }
                }

                Intent.ACTION_USER_PRESENT -> {
                    ServiceDiagnostics.recordEvent("Kilit açıldı (USER_PRESENT)")
                    if (currentSettings.useSwipeLockScreen) {
                        showSwipeLockOverlay()
                    } else {
                        showUnlockBurstOverlay()
                    }
                }

                Intent.ACTION_SCREEN_OFF -> {
                    ServiceDiagnostics.recordEvent("Ekran kapandı")
                    removeActiveOverlay()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        preferences = TransitionPreferences(applicationContext)
        audioPlayer = TimeStopAudioPlayer(applicationContext)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        createNotificationChannel()
        startForegroundSafely()

        serviceScope.launch {
            preferences.settingsFlow.collect { latest ->
                currentSettings = latest
                if (!latest.serviceEnabled) {
                    removeActiveOverlay()
                }
                if (latest.customWallpaperUri != lastBackdropUri) {
                    lastBackdropUri = latest.customWallpaperUri
                    val loaded = withContext(Dispatchers.IO) {
                        DefaultArtwork.loadOrGenerateBackdrop(
                            context = applicationContext,
                            customUri = latest.customWallpaperUri,
                            width = 720,
                            height = 1600
                        )
                    }
                    val old = preloadedBackdrop
                    preloadedBackdrop = loaded
                    if (old != null && old !== loaded && activeOverlayView == null) {
                        old.recycle()
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(unlockReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(unlockReceiver, filter)
        }
        receiverRegistered = true
        ServiceDiagnostics.setRunning(true)
        ServiceDiagnostics.recordEvent("Arka plan servisi başlatıldı")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                removeActiveOverlay()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_TEST_OVERLAY -> showUnlockBurstOverlay()
            ACTION_TEST_SWIPE_LOCK -> showSwipeLockOverlay()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
            receiverRegistered = false
        }
        removeActiveOverlay()
        preloadedBackdrop?.recycle()
        preloadedBackdrop = null
        audioPlayer.release()
        serviceScope.cancel()
        ServiceDiagnostics.setRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundSafely() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun showUnlockBurstOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            ServiceDiagnostics.recordError("Üst katman izni verilmemiş (canDrawOverlays=false)")
            return
        }
        removeActiveOverlay()

        val overlay = TimeStopOverlayView(
            context = this,
            renderer = sharedRenderer,
            settings = currentSettings,
            onFinished = { removeActiveOverlay() }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val added = try {
            windowManager.addView(overlay, params)
            activeOverlayView = overlay
            true
        } catch (t: Throwable) {
            ServiceDiagnostics.recordError("Overlay açılamadı: ${t.message ?: t::class.java.simpleName}")
            false
        }

        if (added) {
            audioPlayer.play(currentSettings)
            overlay.startAnimation()
        }
    }

    private fun showSwipeLockOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            ServiceDiagnostics.recordError("Üst katman izni verilmemiş (canDrawOverlays=false)")
            return
        }
        removeActiveOverlay()

        val swipeView = SwipeLockOverlayView(
            context = this,
            renderer = sharedRenderer,
            preloadedBackdrop = preloadedBackdrop,
            settings = currentSettings,
            onUnlockBurst = { audioPlayer.play(currentSettings) },
            onFinished = { removeActiveOverlay() }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_FULLSCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            windowManager.addView(swipeView, params)
            activeOverlayView = swipeView
        } catch (t: Throwable) {
            ServiceDiagnostics.recordError("Kaydırma katmanı açılamadı: ${t.message ?: t::class.java.simpleName}")
        }
    }

    private fun removeActiveOverlay() {
        val current = activeOverlayView ?: return
        activeOverlayView = null
        when (current) {
            is TimeStopOverlayView -> current.cancelAnimation()
            is SwipeLockOverlayView -> current.cleanup()
        }
        runCatching { windowManager.removeViewImmediate(current) }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.service_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.service_notif_title))
            .setContentText(getString(R.string.service_notif_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }
}
