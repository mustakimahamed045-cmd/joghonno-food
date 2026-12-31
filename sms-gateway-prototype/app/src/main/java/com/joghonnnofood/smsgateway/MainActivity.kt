package com.joghonnnofood.smsgateway

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var endpoint: EditText
    private lateinit var token: EditText
    private lateinit var simSpinner: Spinner
    private val subscriptions = mutableListOf<android.telephony.SubscriptionInfo>()
    private val prefs by lazy { getSharedPreferences("gateway", MODE_PRIVATE) }

    private val smsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refreshStatus()
        if (granted && prefs.getBoolean("autoStart", false)) startGatewayService()
    }
    private val phonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) loadSims() else refreshStatus() }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 34, 32, 28) }
        val heading = TextView(this).apply { text = "Joghonnno Food\nAlways-on SMS Gateway"; textSize = 23f; setPadding(0,0,0,16) }
        status = TextView(this).apply { textSize = 14f; setPadding(0,8,0,12) }
        endpoint = EditText(this).apply { hint = "Cloudflare API URL"; setSingleLine(); setText(prefs.getString("endpoint","https://joghonnofood.com") ?: "https://joghonnofood.com") }
        token = EditText(this).apply { hint = "Device token"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine(); setText(prefs.getString("token","") ?: "") }
        simSpinner = Spinner(this)
        val refresh = Button(this).apply { text = "Refresh SIM cards"; setOnClickListener { requestPhonePermission() } }
        val save = Button(this).apply { text = "Save connection settings"; setOnClickListener { saveSettings() } }
        val start = Button(this).apply { text = "Enable always-on SMS"; setOnClickListener { if (saveSettings()) enableAutomation() } }
        val stop = Button(this).apply { text = "Stop automatic SMS"; setOnClickListener {
            prefs.edit().putBoolean("autoStart", false).apply()
            stopService(Intent(this@MainActivity, SmsGatewayService::class.java))
            status.text = "Automatic SMS stopped."
        } }
        val battery = Button(this).apply { text = "Allow background running (Battery settings)"; setOnClickListener { openBatterySettings() } }
        val note = TextView(this).apply {
            text = "After setup, the gateway runs as an Android foreground service with a persistent notification and resumes after phone restart. Keep the phone powered on, SIM active and internet connected. Do not Force Stop the app. Android/carrier restrictions can still delay or prevent SMS."
            textSize = 13f; setPadding(0,16,0,0)
        }
        listOf(heading,status,endpoint,token,TextView(this).apply{text="Sending SIM";textSize=14f},simSpinner,refresh,save,start,stop,battery,note).forEach { root.addView(it) }
        setContentView(ScrollView(this).apply { addView(root) })
        requestPhonePermission()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        refreshStatus()
    }

    private fun requestPhonePermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) loadSims()
        else phonePermission.launch(Manifest.permission.READ_PHONE_STATE)
    }

    @Suppress("MissingPermission")
    private fun loadSims() {
        try {
            val manager = getSystemService(TELEPHONY_SUBSCRIPTION_SERVICE) as android.telephony.SubscriptionManager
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

    private fun enableAutomation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean("autoStart", true).apply()
            smsPermission.launch(Manifest.permission.SEND_SMS); return
        }
        prefs.edit().putBoolean("autoStart", true).apply()
        startGatewayService()
    }

    private fun startGatewayService() {
        val intent = Intent(this, SmsGatewayService::class.java)
        try {
            ContextCompat.startForegroundService(this, intent)
            status.text = "Always-on SMS Gateway enabled. Keep its persistent notification visible."
        } catch (e: Exception) { status.text = "Could not start background service: ${e.message}" }
    }

    private fun openBatterySettings() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:$packageName") }
            startActivity(intent)
        } catch (_: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }

    private fun refreshStatus() {
        val sms = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val phone = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        status.text = "Android ${Build.VERSION.RELEASE} · SMS permission: ${if(sms) "Granted" else "Not granted"} · SIM access: ${if(phone) "Granted" else "Not granted"} · Auto-start: ${prefs.getBoolean("autoStart", false)}"
    }
}