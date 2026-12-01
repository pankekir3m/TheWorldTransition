package com.theworld.transition.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.theworld.transition.data.TransitionPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Restarts UnlockTransitionService automatically after device reboot if enabled.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val enabled = runBlocking {
            TransitionPreferences(context.applicationContext).settingsFlow.first().serviceEnabled
        }
        if (enabled && Settings.canDrawOverlays(context)) {
            UnlockTransitionService.start(context.applicationContext)
        }
    }
}
