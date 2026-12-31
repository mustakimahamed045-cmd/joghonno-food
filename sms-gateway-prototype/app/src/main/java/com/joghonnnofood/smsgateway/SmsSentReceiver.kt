package com.joghonnnofood.smsgateway

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import java.net.HttpURLConnection
import java.net.URL

class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("jobId", -1L)
        val total = intent.getIntExtra("partCount", 1)
        val endpoint = intent.getStringExtra("endpoint") ?: return
        val token = intent.getStringExtra("token") ?: return
        val prefs = context.getSharedPreferences("sms_ack", Context.MODE_PRIVATE)
        val failed = resultCode != android.app.Activity.RESULT_OK
        val key = "job_$id"
        val previous = prefs.getInt(key, 0)
        val next = if (failed) -1 else previous + 1
        prefs.edit().putInt(key, next).apply()
        if (failed || next >= total) {
            prefs.edit().remove(key).apply()
            val error = when (resultCode) {
                SmsManager.RESULT_ERROR_NO_SERVICE -> "No mobile service"
                SmsManager.RESULT_ERROR_RADIO_OFF -> "Radio off"
                SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "Carrier or modem failure"
                else -> "SMS send failed"
            }
            val pending = goAsync()
            Thread {
                try {
                    val c = URL("$endpoint/api/sms/device/ack").openConnection() as HttpURLConnection
                    c.requestMethod = "POST"; c.connectTimeout = 12000; c.readTimeout = 12000; c.doOutput = true
                    c.setRequestProperty("X-Device-Token", token); c.setRequestProperty("Content-Type", "application/json")
                    val body = """{"id":$id,"success":${!failed},"error":"$error"}"""
                    c.outputStream.use { it.write(body.toByteArray()) }
                    val response = if (c.responseCode in 200..299) c.inputStream else c.errorStream
                    response?.close(); c.disconnect()
                } catch (_: Exception) {
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }
}
