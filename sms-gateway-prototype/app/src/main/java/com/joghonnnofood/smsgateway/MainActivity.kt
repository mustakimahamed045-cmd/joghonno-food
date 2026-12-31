package com.joghonnnofood.smsgateway

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.work.*
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var endpoint: EditText
    private lateinit var token: EditText
    private lateinit var simSpinner: Spinner
    private val subscriptions = mutableListOf<SubscriptionInfo>()
    private val prefs by lazy { getSharedPreferences("gateway", MODE_PRIVATE) }

    private val smsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshStatus() }
    private val phonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) loadSims() else refreshStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 34, 32, 28) }
        val heading = TextView(this).apply { text = "Joghonnno Food\nSMS Automation Gateway"; textSize = 23f; setPadding(0,0,0,16) }
        status = TextView(this).apply { textSize = 14f; setPadding(0,8,0,12) }
        endpoint = EditText(this).apply { hint = "Cloudflare API URL"; setSingleLine(); setText(prefs.getString("endpoint","https://joghonnofood.com") ?: "https://joghonnofood.com") }
        token = EditText(this).apply { hint = "Device token"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine(); setText(prefs.getString("token","") ?: "") }
        simSpinner = Spinner(this)
        val refresh = Button(this).apply { text = "Refresh SIM cards"; setOnClickListener { requestPhonePermission() } }
        val save = Button(this).apply { text = "Save connection settings"; setOnClickListener { saveSettings() } }
        val start = Button(this).apply { text = "Start automatic SMS"; setOnClickListener { if (saveSettings()) startAutomation() } }
        val stop = Button(this).apply { text = "Stop automatic SMS"; setOnClickListener { WorkManager.getInstance(this@MainActivity).cancelUniqueWork("joghonnno-sms-poll"); status.text = "Automatic polling stopped." } }
        val testPermission = Button(this).apply { text = "Grant SMS permission"; setOnClickListener { smsPermission.launch(Manifest.permission.SEND_SMS) } }
        val note = TextView(this).apply {
            text = "Keep this phone powered on, connected to mobile network and internet. WorkManager checks the queue periodically (normally every 15 minutes); it is not instant push. Android or carrier restrictions may block SMS permission or sending. Use a dedicated SIM and test before live use."
            textSize = 13f; setPadding(0,16,0,0)
        }
        listOf(heading,status,endpoint,token,TextView(this).apply{text="Sending SIM";textSize=14f},simSpinner,refresh,save,start,stop,testPermission,note).forEach { root.addView(it) }
        setContentView(ScrollView(this).apply { addView(root) })
        requestPhonePermission()
        refreshStatus()
    }

    private fun requestPhonePermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) loadSims()
        else phonePermission.launch(Manifest.permission.READ_PHONE_STATE)
    }

    @Suppress("MissingPermission")
    private fun loadSims() {
        try {
            val manager = getSystemService(TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            subscriptions.clear()
            subscriptions.addAll((manager.activeSubscriptionInfoList ?: emptyList()).sortedBy { it.simSlotIndex })
            val labels = subscriptions.map { "SIM ${it.simSlotIndex + 1} — ${it.carrierName}" }.ifEmpty { listOf("No active SIM") }
            simSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
            val saved = prefs.getInt("subId", -1)
            val selected = subscriptions.indexOfFirst { it.subscriptionId == saved }
            if (selected >= 0) simSpinner.setSelection(selected)
        } catch (e: Exception) { status.text = "SIM detection error: ${e.message}" }
    }

    private fun saveSettings(): Boolean {
        val url = endpoint.text.toString().trim().trimEnd('/')
        val deviceToken = token.text.toString().trim()
        if (!url.startsWith("https://") || deviceToken.isBlank()) {
            Toast.makeText(this, "HTTPS URL and device token are required", Toast.LENGTH_LONG).show(); return false
        }
        val i = simSpinner.selectedItemPosition
        if (i !in subscriptions.indices) { Toast.makeText(this, "Select an active SIM", Toast.LENGTH_LONG).show(); return false }
        prefs.edit().putString("endpoint", url).putString("token", deviceToken)
            .putInt("subId", subscriptions[i].subscriptionId).apply()
        Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show(); return true
    }

    private fun startAutomation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            smsPermission.launch(Manifest.permission.SEND_SMS); return
        }
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = PeriodicWorkRequestBuilder<SmsQueueWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("joghonnno-sms-poll", ExistingPeriodicWorkPolicy.UPDATE, request)
        val once = OneTimeWorkRequestBuilder<SmsQueueWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(this).enqueue(once)
        status.text = "Automation enabled. Queue check scheduled; Android may delay background work."
    }

    private fun refreshStatus() {
        val sms = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val phone = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        status.text = "Android ${android.os.Build.VERSION.RELEASE} · SMS permission: ${if(sms) "Granted" else "Not granted"} · SIM access: ${if(phone) "Granted" else "Not granted"}"
    }
}
