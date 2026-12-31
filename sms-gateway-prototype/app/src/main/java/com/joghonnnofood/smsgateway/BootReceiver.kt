package com.joghonnnofood.smsgateway

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("gateway", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("autoStart", false)) return
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return
        val service = Intent(context, SmsGatewayService::class.java)
        try { ContextCompat.startForegroundService(context, service) } catch (_: Exception) { }
    }
}