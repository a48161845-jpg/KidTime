package com.kidtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (Prefs.get(c, "mode") == "tablet") {
            try {
                c.startForegroundService(Intent(c, TabletService::class.java))
            } catch (e: Exception) {
            }
        }
    }
}
