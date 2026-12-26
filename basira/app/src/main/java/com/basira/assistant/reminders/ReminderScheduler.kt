package com.basira.assistant.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.basira.assistant.voice.ArabicText
import java.util.Calendar
import java.util.Locale

object ReminderScheduler {
    fun schedule(context: Context, text: String, whenText: String): String {
        val trigger = parseWhen(whenText) ?: return "لم أفهم وقت التذكير. قل مثلًا بعد 10 دقائق أو الساعة 7."
        val intent = Intent(context, ReminderReceiver::class.java).putExtra(ReminderReceiver.EXTRA_TEXT, text)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            trigger.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
        val time = java.text.SimpleDateFormat("hh:mm a", Locale("ar", "EG")).format(trigger)
        return "تم تعيين التذكير: $text في $time"
    }

    private fun parseWhen(input: String): Long? {
        val text = ArabicText.normalize(input)
        val now = System.currentTimeMillis()
        Regex("(?:بعد\\s+)?(\\d+)\\s*(دق\\S*|ساع\\S*)").find(text)?.let { match ->
            val amount = match.groupValues[1].toLong()
            val unit = match.groupValues[2]
            return now + if (unit.startsWith("س")) amount * 3_600_000 else amount * 60_000
        }
        if (Regex("بعد\\s+ساعه").containsMatchIn(text)) return now + 3_600_000
        if (Regex("بعد\\s+دقيقه").containsMatchIn(text)) return now + 60_000
        Regex("الساعه\\s+(\\d{1,2})(?::(\\d{2}))?").find(text)?.let { match ->
            val calendar = Calendar.getInstance()
            calendar.set(Calendar.HOUR_OF_DAY, match.groupValues[1].toInt())
            calendar.set(Calendar.MINUTE, match.groupValues[2].ifEmpty { "0" }.toInt())
            calendar.set(Calendar.SECOND, 0)
            if (calendar.timeInMillis <= now) calendar.add(Calendar.DAY_OF_YEAR, 1)
            return calendar.timeInMillis
        }
        if (text.contains("غد") || text.contains("بكره")) {
            val calendar = Calendar.getInstance()
            calendar.add(Calendar.DAY_OF_YEAR, 1)
            return calendar.timeInMillis
        }
        return null
    }
}
