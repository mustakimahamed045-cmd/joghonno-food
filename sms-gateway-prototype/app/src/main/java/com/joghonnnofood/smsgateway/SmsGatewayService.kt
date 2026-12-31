package com.joghonnnofood.smsgateway

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import androidx.work.WorkManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class SmsGatewayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var running = false

    override fun onCreate() {
        super.onCreate()
        WorkManager.getInstance(this).cancelUniqueWork("joghonnno-sms-poll")
        createChannel()
        startForeground(NOTIFICATION_ID, notification("Connecting to Joghonnno Food server…"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!running) {
            running = true
            scope.launch { pollingLoop() }
        }
        return START_STICKY
    }

    private suspend fun pollingLoop() {
        while (currentCoroutineContext().isActive) {
            try {
                val prefs = getSharedPreferences("gateway", MODE_PRIVATE)
                val base = prefs.getString("endpoint", "")?.trimEnd('/') ?: ""
                val token = prefs.getString("token", "") ?: ""
                val subId = prefs.getInt("subId", -1)
                val allowed = ContextCompat.checkSelfPermission(this@SmsGatewayService, android.Manifest.permission.SEND_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!allowed || !base.startsWith("https://") || token.isBlank() || subId < 0) {
                    updateNotification("Setup or SMS permission required")
                    delay(30000); continue
                }
                val response = withContext(Dispatchers.IO) { post("$base/api/sms/device/poll", token, "{}") }
                val jobs = JSONObject(response).optJSONArray("jobs")
                var sentCount = 0
                if (jobs != null) {
                    val manager = getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
                    for (i in 0 until jobs.length()) {
                        val job = jobs.getJSONObject(i)
                        val id = job.getLong("id")
                        val parts = manager.divideMessage(job.getString("message"))
                        val callbacks = ArrayList<PendingIntent>()
                        for (part in parts.indices) {
                            val callback = Intent(this@SmsGatewayService, SmsSentReceiver::class.java).apply {
                                action = "com.joghonnnofood.smsgateway.SMS_SENT"
                                putExtra("jobId", id); putExtra("partCount", parts.size); putExtra("partIndex", part)
                                putExtra("endpoint", base); putExtra("token", token)
                            }
                            callbacks.add(PendingIntent.getBroadcast(this@SmsGatewayService, id.toInt() * 31 + part, callback, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                        }
                        manager.sendMultipartTextMessage(job.getString("phone"), null, parts, callbacks, null)
                        sentCount++
                        delay(1200)
                    }
                }
                updateNotification("Online · SMS submitted: $sentCount · checking every 25 seconds")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateNotification("Waiting for internet/server · retrying")
            }
            delay(25000)
        }
    }

    private fun post(url: String, token: String, body: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 12000; readTimeout = 15000; doOutput = true
            setRequestProperty("X-Device-Token", token); setRequestProperty("Content-Type", "application/json")
        }
        return try {
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) error("HTTP $code")
            text
        } finally { c.disconnect() }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "SMS Gateway", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Keeps the Joghonnno Food SMS gateway running"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Joghonnno SMS Gateway active")
            .setContentText(text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text))
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "joghonnno_sms_gateway"
        private const val NOTIFICATION_ID = 2401
    }
}