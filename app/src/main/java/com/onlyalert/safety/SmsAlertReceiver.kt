package com.onlyalert.safety

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.provider.Telephony

class SmsAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
            for (sms in messages) {
                val body = sms.messageBody ?: ""
                if (body.contains("ONLY_ALERT_SOS", ignoreCase = true)) {
                    playEmergencyAlarm(context)
                    break
                }
            }
        }
    }

    private fun playEmergencyAlarm(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            am.setStreamVolume(
                AudioManager.STREAM_ALARM,
                am.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                0
            )
        } catch (_: Exception) {}

        Thread {
            try {
                val tone = ToneGenerator(AudioManager.STREAM_ALARM, 100)
                repeat(10) {
                    tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 450)
                    Thread.sleep(500)
                }
                tone.release()
            } catch (_: Exception) {}
        }.start()
    }
}
