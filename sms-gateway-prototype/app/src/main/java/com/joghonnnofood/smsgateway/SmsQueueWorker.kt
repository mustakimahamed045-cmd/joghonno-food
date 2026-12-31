package com.joghonnnofood.smsgateway

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class SmsQueueWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences("gateway", Context.MODE_PRIVATE)
        val base = prefs.getString("endpoint", "")?.trimEnd('/') ?: ""
        val token = prefs.getString("token", "") ?: ""
        val subId = prefs.getInt("subId", -1)
        if (!base.startsWith("https://") || token.isBlank() || subId < 0) return@withContext Result.failure()
        if (androidx.core.content.ContextCompat.checkSelfPermission(applicationContext, android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return@withContext Result.failure()
        try {
            val conn = (URL("$base/api/sms/device/poll").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 15000; readTimeout = 20000; doOutput = true
                setRequestProperty("X-Device-Token", token); setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write("{}".toByteArray()) }
            val response = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream).bufferedReader().use { it.readText() }
            if (conn.responseCode !in 200..299) throw IllegalStateException("Gateway HTTP ${conn.responseCode}")
            conn.disconnect()
            val jobs = JSONObject(response).optJSONArray("jobs") ?: return@withContext Result.success()
            val sms = applicationContext.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
            for (i in 0 until jobs.length()) {
                val job = jobs.getJSONObject(i)
                val id = job.getLong("id")
                val phone = job.getString("phone")
                val message = job.getString("message")
                val parts = sms.divideMessage(message)
                val intents = ArrayList<PendingIntent>()
                for (part in parts.indices) {
                    val intent = Intent(applicationContext, SmsSentReceiver::class.java).apply {
                        action = "com.joghonnnofood.smsgateway.SMS_SENT"
                        putExtra("jobId", id); putExtra("partCount", parts.size); putExtra("partIndex", part)
                        putExtra("endpoint", base); putExtra("token", token)
                    }
                    intents.add(PendingIntent.getBroadcast(applicationContext, (id.toInt()*31)+part, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                }
                sms.sendMultipartTextMessage(phone, null, parts, intents, null)
                Thread.sleep(1200)
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
