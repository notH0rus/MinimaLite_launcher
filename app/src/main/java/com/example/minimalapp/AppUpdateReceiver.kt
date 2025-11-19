package com.example.minimalapp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AppUpdateReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_REFRESH_APPS = "com.example.minimalapp.REFRESH_APPS"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_PACKAGE_ADDED || intent?.action == Intent.ACTION_PACKAGE_REMOVED) {
            val refreshIntent = Intent(ACTION_REFRESH_APPS).apply {
                setPackage(context.packageName)
            }
            context.sendBroadcast(refreshIntent)
        }
    }
}