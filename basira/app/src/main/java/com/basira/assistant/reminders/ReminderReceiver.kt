package com.basira.assistant.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import com.basira.assistant.R
import java.util.Locale

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val text = intent.getStringExtra(EXTRA_TEXT) ?: "تذكير من بصيرة"
        showNotification(context, text)
        speak(context, text) { pendingResult.finish() }
    }

    private fun showNotification(context: Context, text: String) {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(CHANNEL_ID, "تذكيرات بصيرة", NotificationManager.IMPORTANCE_HIGH)
            manager.createNotificationChannel(channel)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("بصيرة")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .build()
            manager.notify(text.hashCode(), notification)
        }
    }

    private fun speak(context: Context, text: String, onFinished: () -> Unit) {
        lateinit var tts: TextToSpeech
        var finished = false
        fun finish() {
            if (!finished) {
                finished = true
                onFinished()
            }
        }
        tts = TextToSpeech(context) { status ->
            if (status != TextToSpeech.SUCCESS) {
                tts.shutdown()
                finish()
                return@TextToSpeech
            }
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    tts.shutdown()
                    finish()
                }

                override fun onError(utteranceId: String?) {
                    tts.shutdown()
                    finish()
                }
            })
            tts.language = Locale("ar", "EG")
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reminder")
        }
    }

    companion object {
        const val EXTRA_TEXT = "reminder_text"
        private const val CHANNEL_ID = "basira_reminders"
    }
}
