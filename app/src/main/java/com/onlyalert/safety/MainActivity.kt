package com.onlyalert.safety

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.telephony.SmsManager
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var isTelugu = true
    private var isSirenPlaying = false
    private var isTorchOn = false
    private var isRecording = false
    private var mediaRecorder: MediaRecorder? = null
    private var safetyTimer: CountDownTimer? = null
    private val uiHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestAppPermissions()
        startProtectionService()
        build112StyleUI()
    }

    private fun requestAppPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_SMS,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CAMERA,
            Manifest.permission.VIBRATE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
        }
    }

    private fun startProtectionService() {
        val sIntent = Intent(this, OnlyAlertForegroundService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this, sIntent)
            } else {
                startService(sIntent)
            }
        } catch (_: Exception) {}
    }

    private fun getSavedContacts(): List<String> {
        val raw = prefs().getString("emergency_contacts", "") ?: ""
        return raw.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(20)
            .ifEmpty { listOf("112") }
    }

    private fun roundedBg(colorHex: String, radiusDp: Float = 16f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = radiusDp * resources.displayMetrics.density
        }
    }

    private fun build112StyleUI() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#FDF6F6"))
            setPadding(28, 32, 28, 48)
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 20)
        }
        val title = TextView(this).apply {
            text = "ONLY ALERT"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#8E1616"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val langBtn = Button(this).apply {
            text = if (isTelugu) "EN" else "తె"
            textSize = 14f
            setTextColor(Color.WHITE)
            background = roundedBg("#8E1616", 12f)
            setOnClickListener {
                isTelugu = !isTelugu
                build112StyleUI()
            }
        }
        header.addView(title)
        header.addView(langBtn)
        root.addView(header)

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg("#FFFFFF", 16f)
            setPadding(24, 24, 24, 24)
            elevation = 6f
        }
        statusCard.addView(TextView(this).apply {
            text = if (isTelugu) "రక్షణ స్థితి: ఆక్టివ్ (Shake-to-SOS ON)" else "Protection Status: Active (Shake-to-SOS ON)"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2E7D32"))
        })
        statusCard.addView(TextView(this).apply {
            text = if (isTelugu) "స్క్రీన్ ఆఫ్‌లో ఉన్నా షేక్ చేస్తే సైరన్ + లొకేషన్ SMS వెళ్తుంది" else "Shake phone anytime for Siren + Location SMS"
            textSize = 12f
            setTextColor(Color.DKGRAY)
        })
        root.addView(statusCard)

        val sosRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 24, 0, 16)
        }
        val sosBtn = Button(this).apply {
            text = if (isTelugu) "🚨 SOS అలర్ట్" else "🚨 SOS ALERT"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = roundedBg("#D32F2F", 16f)
            layoutParams = LinearLayout.LayoutParams(0, 140, 1f).apply { setMargins(0, 0, 10, 0) }
            setOnClickListener {
                triggerEmergencyAlert(
                    if (isTelugu) "EMERGENCY SOS! తక్షణ సహాయం కావాలి!" else "EMERGENCY SOS! Need help!",
                    true
                )
            }
        }
        val safeBtn = Button(this).apply {
            text = if (isTelugu) "✅ I'M SAFE" else "✅ I'M SAFE"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = roundedBg("#2E7D32", 16f)
            layoutParams = LinearLayout.LayoutParams(0, 140, 1f).apply { setMargins(10, 0, 0, 0) }
            setOnClickListener {
                stopSiren()
                safetyTimer?.cancel()
                sendSmsToContacts(if (isTelugu) "నేను సురక్షితంగా ఉన్నాను (I'M SAFE)." else "I am SAFE now.")
                toast(if (isTelugu) "సైరన్ ఆగింది, Safe SMS వెళ్ళింది" else "Siren stopped, Safe SMS sent")
            }
        }
        sosRow.addView(sosBtn)
        sosRow.addView(safeBtn)
        root.addView(sosRow)

        root.addView(TextView(this).apply {
            text = if (isTelugu) "ఎమర్జెన్సీ సర్వీసులు & టూల్స్" else "Emergency Services & Tools"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#333333"))
            setPadding(0, 12, 0, 12)
        })

        val gridItems = listOf(
            Pair(if (isTelugu) "🚔 పోలీస్ (100)" else "🚔 POLICE (100)") { dialNumber("100") },
            Pair(if (isTelugu) "🚑 మెడికల్ (108)" else "🚑 MEDICAL (108)") { dialNumber("108") },
            Pair(if (isTelugu) "👩 మహిళా (181)" else "👩 WOMEN (181)") { dialNumber("181") },
            Pair(if (isTelugu) "🔥 ఫైర్ (101)" else "🔥 FIRE (101)") { dialNumber("101") },
            Pair(if (isTelugu) "🎤 వాయిస్ SOS" else "🎤 VOICE SOS") { startVoiceHelpListener() },
            Pair(if (isTelugu) "📞 కాంటాక్ట్స్ (1-20)" else "📞 CONTACTS (1-20)") { showContactsManagerDialog() },
            Pair(if (isTelugu) "📱 ఫేక్ కాల్" else "📱 FAKE CALL") { showFakeCallDialog() },
            Pair(if (isTelugu) "🔦 ఫ్లాష్ లైట్" else "🔦 FLASHLIGHT") { toggleFlashlight() },
            Pair(if (isTelugu) "🎙️ వాయిస్ రికార్డ్" else "🎙️ VOICE RECORD") { toggleVoiceRecording() },
            Pair(if (isTelugu) "📷 క్విక్ ఫోటో" else "📷 QUICK PHOTO") {
                try {
                    startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
                } catch (_: Exception) {}
            },
            Pair(if (isTelugu) "⏱️ సేఫ్టీ టైమర్" else "⏱️ SAFETY TIMER") { showSafetyTimerDialog() },
            Pair(if (isTelugu) "🚗 వెహికల్ నోట్" else "🚗 VEHICLE NOTE") {
                showInputDialog(
                    if (isTelugu) "వెహికల్ నోట్" else "Vehicle Note",
                    prefs().getString("vehicle_note", "") ?: ""
                ) {
                    prefs().edit().putString("vehicle_note", it).apply()
                    toast("Saved")
                }
            },
            Pair(if (isTelugu) "🩺 మెడికల్ ID" else "🩺 MEDICAL ID") {
                showInputDialog(
                    if (isTelugu) "మెడికల్ ID" else "Medical ID",
                    prefs().getString("medical_id", "") ?: ""
                ) {
                    prefs().edit().putString("medical_id", it).apply()
                    toast("Saved")
                }
            },
            Pair(if (isTelugu) "🧮 క్యాలిక్యులేటర్" else "🧮 CALCULATOR") { showDisguisedCalculatorDialog() }
        )

        for (i in gridItems.indices step 2) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 6, 0, 6)
            }
            for (j in 0..1) {
                if (i + j < gridItems.size) {
                    val item = gridItems[i + j]
                    val cardBtn = Button(this).apply {
                        text = item.first
                        textSize = 13f
                        setTextColor(Color.parseColor("#8E1616"))
                        background = roundedBg("#FFFFFF", 14f)
                        elevation = 4f
                        layoutParams = LinearLayout.LayoutParams(0, 130, 1f).apply { setMargins(6, 4, 6, 4) }
                        setOnClickListener { item.second.invoke() }
                    }
                    row.addView(cardBtn)
                }
            }
            root.addView(row)
        }

        val shareBtn = Button(this).apply {
            text = if (isTelugu) "📍 లైవ్ లొకేషన్ షేర్ చేయండి (WhatsApp / SMS)" else "📍 Share Live Location (WhatsApp / SMS)"
            textSize = 14f
            setTextColor(Color.parseColor("#8E1616"))
            background = roundedBg("#F8D7DA", 14f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 20, 0, 0) }
            setOnClickListener {
                val msg = "My Emergency Location: ${getLocationUrl()}"
                try {
                    startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, msg)
                            },
                            "Only Alert"
                        )
                    )
                } catch (_: Exception) {}
            }
        }
        root.addView(shareBtn)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun triggerEmergencyAlert(baseMessage: String, playSiren: Boolean) {
        if (playSiren) startSiren()
        val locUrl = getLocationUrl()
        val vehicle = prefs().getString("vehicle_note", "")?.trim().orEmpty()
        val medical = prefs().getString("medical_id", "")?.trim().orEmpty()
        val details = buildString {
            if (vehicle.isNotEmpty()) append("\nVehicle: $vehicle")
            if (medical.isNotEmpty()) append("\nMedical ID: $medical")
        }
        sendSmsToContacts("ONLY_ALERT_SOS: $baseMessage\nLocation: $locUrl$details")
        toast(if (isTelugu) "సైరన్ + లొకేషన్ SMS పంపబడింది!" else "Siren + Location SMS sent!")
    }

    private fun sendSmsToContacts(message: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            toast("Allow SMS permission")
            return
        }
        val smsManager = getSystemService(SmsManager::class.java)
        for (number in getSavedContacts()) {
            try {
                smsManager?.sendTextMessage(number, null, message, null, null)
            } catch (_: Exception) {}
        }
    }

    private fun getLocationUrl(): String {
        val lm = getSystemService(LOCATION_SERVICE) as? LocationManager
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val loc: Location? = try {
                lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            } catch (_: SecurityException) {
                null
            }
            if (loc != null) return "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
        }
        return "Location unavailable"
    }

    private fun startSiren() {
        if (isSirenPlaying) return
        isSirenPlaying = true
        val am = getSystemService(AUDIO_SERVICE) as? AudioManager
        try {
            am?.setStreamVolume(
                AudioManager.STREAM_ALARM,
                am.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                0
            )
        } catch (_: Exception) {}
        Thread {
            try {
                val tone = ToneGenerator(AudioManager.STREAM_ALARM, 100)
                while (isSirenPlaying) {
                    tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 450)
                    Thread.sleep(500)
                }
                tone.release()
            } catch (_: Exception) {}
        }.start()
    }

    private fun stopSiren() {
        isSirenPlaying = false
    }

    private fun toggleFlashlight() {
        try {
            val cm = getSystemService(CAMERA_SERVICE) as? CameraManager ?: return
            val camId = cm.cameraIdList.firstOrNull() ?: return
            isTorchOn = !isTorchOn
            cm.setTorchMode(camId, isTorchOn)
            toast(if (isTorchOn) "Flashlight ON" else "Flashlight OFF")
        } catch (_: Exception) {}
    }

    private fun toggleVoiceRecording() {
        if (!isRecording) {
            try {
                val outFile = File(externalCacheDir, "only_alert_rec.3gp")
                mediaRecorder = MediaRecorder().apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)
                    setOutputFile(outFile.absolutePath)
                    prepare()
                    start()
                }
                isRecording = true
                toast(if (isTelugu) "రికార్డింగ్ ప్రారంభమైంది" else "Recording started")
            } catch (_: Exception) {}
        } else {
            try {
                mediaRecorder?.stop()
                mediaRecorder?.release()
            } catch (_: Exception) {}
            mediaRecorder = null
            isRecording = false
            toast(if (isTelugu) "రికార్డింగ్ సేవ్ అయింది" else "Recording saved")
        }
    }

    private fun startVoiceHelpListener() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (isTelugu) "te-IN" else Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say 'Help me' or 'Save me'")
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, 202)
        } catch (_: Exception) {
            toast("Voice unavailable")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 202 && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.joinToString(" ")
                ?.lowercase(Locale.getDefault()) ?: ""
            if (spoken.contains("help") || spoken.contains("save") || spoken.contains("సహాయం")) {
                triggerEmergencyAlert("VOICE SOS: $spoken", true)
            } else if (spoken.isNotEmpty()) {
                toast(spoken)
            }
        }
    }

    private fun showContactsManagerDialog() {
        val edit = EditText(this).apply { setText(getSavedContacts().joinToString(", ")) }
        AlertDialog.Builder(this).setTitle("Emergency Contacts (1-20)").setView(edit)
            .setPositiveButton("Save") { _, _ ->
                val cleaned = edit.text.toString().split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(20)
                prefs().edit().putString("emergency_contacts", cleaned.joinToString(",")).apply()
                toast("Contacts Saved")
            }.setNegativeButton("Cancel", null).show()
    }

    private fun showFakeCallDialog() {
        toast("Fake call in 5 seconds...")
        uiHandler.postDelayed({
            if (!isFinishing && !isDestroyed) {
                AlertDialog.Builder(this).setTitle("Incoming Call")
                    .setMessage("Home\n+91 98765 43210")
                    .setPositiveButton("Answer", null)
                    .setNegativeButton("Decline", null).show()
            }
        }, 5000L)
    }

    private fun showSafetyTimerDialog() {
        val options = arrayOf("5 min", "10 min", "15 min", "30 min")
        AlertDialog.Builder(this).setTitle("Safety Timer").setItems(options) { _, which ->
            val mins = listOf(5, 10, 15, 30)[which]
            safetyTimer?.cancel()
            safetyTimer = object : CountDownTimer(mins * 60_000L, 1000L) {
                override fun onTick(m: Long) {}
                override fun onFinish() {
                    triggerEmergencyAlert("Safety Timer Expired!", true)
                }
            }.start()
            toast("$mins min timer started")
        }.show()
    }

    private fun showDisguisedCalculatorDialog() {
        val edit = EditText(this).apply { hint = "Enter code (PIN: 1122)" }
        AlertDialog.Builder(this).setTitle("Calculator").setView(edit)
            .setPositiveButton("=") { _, _ ->
                toast(if (edit.text.toString().trim() == "1122") "Unlocked" else "= ${edit.text}")
            }.setNegativeButton("Close", null).show()
    }

    private fun showInputDialog(title: String, current: String, onSave: (String) -> Unit) {
        val edit = EditText(this).apply { setText(current) }
        AlertDialog.Builder(this).setTitle(title).setView(edit)
            .setPositiveButton("Save") { _, _ -> onSave(edit.text.toString()) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun dialNumber(number: String) {
        try {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
        } catch (_: Exception) {}
    }

    private fun prefs() = getSharedPreferences("only_alert_prefs", MODE_PRIVATE)
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
