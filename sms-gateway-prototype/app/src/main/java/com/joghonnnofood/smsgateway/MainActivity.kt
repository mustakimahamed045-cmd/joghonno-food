package com.joghonnnofood.smsgateway

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var numberInput: EditText
    private lateinit var messageInput: EditText

    private val permissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshStatus()
        Toast.makeText(
            this,
            if (granted) "SMS permission granted" else "SMS permission not granted by Android",
            Toast.LENGTH_LONG
        ).show()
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
        status = TextView(this).apply { textSize = 15f; setPadding(0, 24, 0, 24) }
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
            setOnClickListener {
                permissionRequest.launch(Manifest.permission.SEND_SMS)
            }
        }
        val sendButton = Button(this).apply {
            text = "Send One Test SMS"
            setOnClickListener { sendTestSms() }
        }
        val note = TextView(this).apply {
            text = "Test build only. No background sending or Cloudflare connection is enabled yet. Android may block SEND_SMS because it is a hard-restricted permission; installing the APK does not guarantee that the permission can be granted."
            textSize = 13f
            setPadding(0, 24, 0, 0)
        }

        root.addView(heading)
        root.addView(status)
        root.addView(numberInput)
        root.addView(messageInput)
        root.addView(permissionButton)
        root.addView(sendButton)
        root.addView(note)
        setContentView(root)
        refreshStatus()
    }

    private fun refreshStatus() {
        val telephony = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        val hasTelephony = packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        val permission = ContextCompat.checkSelfPermission(
            this, Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED

        status.text = buildString {
            append("Device: ").append(android.os.Build.MANUFACTURER).append(" ")
                .append(android.os.Build.MODEL).append("\n")
            append("Android: ").append(android.os.Build.VERSION.RELEASE)
                .append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n")
            append("Telephony hardware: ").append(if (hasTelephony) "Available" else "Not detected").append("\n")
            append("SMS permission: ").append(if (permission) "Granted" else "Not granted")
        }
    }

    private fun sendTestSms() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, "Grant SMS permission first", Toast.LENGTH_LONG).show()
            return
        }

        val number = numberInput.text.toString().trim()
        val message = messageInput.text.toString().trim()
        if (number.isBlank() || message.isBlank()) {
            Toast.makeText(this, "Enter a recipient and message", Toast.LENGTH_LONG).show()
            return
        }

        try {
            @Suppress("DEPRECATION")
            val smsManager = SmsManager.getDefault()
            val parts = smsManager.divideMessage(message)
            smsManager.sendMultipartTextMessage(number, null, parts, null, null)
            Toast.makeText(this, "SMS handed to Android SMS service", Toast.LENGTH_LONG).show()
        } catch (error: Exception) {
            Toast.makeText(this, "SMS failed: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }
}
