package com.prankdom.sevendays

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                CountdownAlerts(context).restore()
                CustomTimerAlerts(context).restore()
            }
            CountdownAlerts.ACTION -> CountdownAlerts(context).deliver()
            CustomTimerAlerts.ACTION -> CustomTimerAlerts(context).deliver()
        }
    }
}
