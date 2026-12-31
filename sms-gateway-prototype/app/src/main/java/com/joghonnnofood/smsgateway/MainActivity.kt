package com.joghonnnofood.smsgateway

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.telephony.SmsManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var numberInput: EditText
    private lateinit var messageInput: EditText
    private lateinit var simSpinner: Spinner
    private lateinit var simHint: TextView
    private val subscriptions = mutableListOf<SubscriptionInfo>()

    private val permissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshStatus()
        Toast.makeText(this, if (granted) "SMS permission granted" else "SMS permission not granted", Toast.LENGTH_LONG).show()
    }

    private val phoneStateRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) loadSimCards()
        else {
            subscriptions.clear()
            simHint.text = "SIM list permission not granted. Allow Phone permission to choose SIM 1 or SIM 2."
            updateSimSpinner()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 40, 36, 36)
        }

        val heading = TextView(this).apply {
            text = "Joghonnno Food — SMS Gateway Test"
            textSize = 21f
        }
        status = TextView(this).apply { textSize = 15f; setPadding(0, 24, 0, 18) }
        simHint = TextView(this).apply {
            text = "Choose the SIM card that should send the SMS."
            textSize = 14f
            setPadding(0, 8, 0, 8)
        }
        simSpinner = Spinner(this)
        val refreshSimButton = Button(this).apply {
            text = "Refresh / Detect SIM Cards"
            setOnClickListener { requestSimAccessAndLoad() }
        }
        numberInput = EditText(this).apply {
            hint = "Test recipient number (e.g. 01XXXXXXXXX)"
            inputType = android.text.InputType.TYPE_CLASS_PHONE
        }
        messageInput = EditText(this).apply {
            hint = "Test message"
            setText("Joghonnno Food SMS Gateway test.")
            minLines = 3
            gravity = android.view.Gravity.TOP
        }
        val permissionButton = Button(this).apply {
            text = "Request SMS Permission"
            setOnClickListener { permissionRequest.launch(Manifest.permission.SEND_SMS) }
        }
        val sendButton = Button(this).apply {
            text = "Send One Test SMS"
            setOnClickListener { sendTestSms() }
        }
        val note = TextView(this).apply {
            text = "Test build only. No background sending or Cloudflare connection is enabled yet. Select a SIM before sending. Android may restrict SMS and SIM-information permissions."
            textSize = 13f
            setPadding(0, 24, 0, 0)
        }

        root.addView(heading)
        root.addView(status)
        root.addView(simHint)
        root.addView(simSpinner)
        root.addView(refreshSimButton)
        root.addView(numberInput)
        root.addView(messageInput)
        root.addView(permissionButton)
        root.addView(sendButton)
        root.addView(note)
        setContentView(root)
        refreshStatus()
        requestSimAccessAndLoad()
    }

    private fun requestSimAccessAndLoad() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            loadSimCards()
        } else {
            phoneStateRequest.launch(Manifest.permission.READ_PHONE_STATE)
        }
    }

    @Suppress("MissingPermission")
    private fun loadSimCards() {
        try {
            val manager = getSystemService(TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val active = manager.activeSubscriptionInfoList ?: emptyList()
            subscriptions.clear()
            subscriptions.addAll(active.sortedBy { it.simSlotIndex })
            updateSimSpinner()
            simHint.text = if (subscriptions.isEmpty()) {
                "No active SIM detected. Check that a SIM is enabled, then tap Refresh."
            } else {
                "Select the SIM card to send from. The selected SIM will be used for this test."
            }
        } catch (error: Exception) {
            simHint.text = "Could not read SIM cards: ${error.message}"
            subscriptions.clear()
            updateSimSpinner()
        }
    }

    private fun updateSimSpinner() {
        val labels = subscriptions.mapIndexed { index, info ->
            val slot = if (info.simSlotIndex >= 0) "SIM ${info.simSlotIndex + 1}" else "SIM ${index + 1}"
            val carrier = info.carrierName?.toString()?.takeIf { it.isNotBlank() } ?: "Unknown operator"
            "$slot — $carrier"
        }.ifEmpty { listOf("No active SIM available") }

        simSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        simSpinner.isEnabled = subscriptions.isNotEmpty()
    }

    private fun refreshStatus() {
        val hasTelephony = packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        val permission = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val phonePermission = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        status.text = buildString {
            append("Device: ").append(android.os.Build.MANUFACTURER).append(" ").append(android.os.Build.MODEL).append("\n")
            append("Android: ").append(android.os.Build.VERSION.RELEASE).append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n")
            append("Telephony hardware: ").append(if (hasTelephony) "Available" else "Not detected").append("\n")
            append("SMS permission: ").append(if (permission) "Granted" else "Not granted").append("\n")
            append("SIM information permission: ").append(if (phonePermission) "Granted" else "Not granted")
        }
    }

    private fun sendTestSms() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Grant SMS permission first", Toast.LENGTH_LONG).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Allow Phone permission, then refresh SIM cards", Toast.LENGTH_LONG).show()
            requestSimAccessAndLoad()
            return
        }
        val selectedIndex = simSpinner.selectedItemPosition
        if (selectedIndex !in subscriptions.indices) {
            Toast.makeText(this, "No active SIM selected. Tap Refresh / Detect SIM Cards.", Toast.LENGTH_LONG).show()
            return
        }

        val number = numberInput.text.toString().trim()
        val message = messageInput.text.toString().trim()
        if (number.isBlank() || message.isBlank()) {
            Toast.makeText(this, "Enter a recipient and message", Toast.LENGTH_LONG).show()
            return
        }

        try {
            val selectedSim = subscriptions[selectedIndex]
            val smsManager = getSystemService(SmsManager::class.java).createForSubscriptionId(selectedSim.subscriptionId)
            val parts = smsManager.divideMessage(message)
            smsManager.sendMultipartTextMessage(number, null, parts, null, null)
            val simLabel = "SIM ${selectedSim.simSlotIndex + 1} — ${selectedSim.carrierName}"
            Toast.makeText(this, "SMS handed to Android using $simLabel", Toast.LENGTH_LONG).show()
        } catch (error: Exception) {
            Toast.makeText(this, "SMS failed: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }
}
