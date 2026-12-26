package com.basira.assistant.voice

import java.util.Locale

class CommandParser {
    fun parse(input: String): Command {
        val raw = input.trim()
        val text = ArabicText.normalize(raw)
        if (text.isEmpty()) return Command.Unknown(raw)

        fun has(vararg values: String): Boolean = values.any { ArabicText.normalize(it) in text }
        fun starts(vararg values: String): Boolean = values.any { text.startsWith(ArabicText.normalize(it)) }

        if (has("اسكت") || text == ArabicText.normalize("إلغاء") || has("الغ الامر")) return Command.Cancel
        if (has("لا اقصد", "صحح", "غير الامر")) return Command.Correction(replacementAfter(raw))
        if (has("اوقف القراءه", "اوقف القراءة")) return Command.StopReading
        if (has("اكمل", "استكمل", "كمله")) return Command.ResumeReading
        if (has("اعد اخر", "اعيد", "كرر اخر")) return Command.Repeat
        if (has("الحقني")) return Command.Emergency

        if (has("الكشاف")) {
            val off = listOf("واقفه", "وقفله", "عطله", "طفي").any { has(it) }
            return Command.Flashlight(!off)
        }
        if (has("اكتمه", "كتم الصوت")) return Command.Volume(VolumeAction.MUTE)
        if (has("وطيه", "خفض الصوت")) return Command.Volume(VolumeAction.DOWN)
        if (has("علي الصوت", "ارفع الصوت")) return Command.Volume(VolumeAction.UP)
        if (has("البطاريه", "البطارية")) return Command.Battery
        if (has("كم الساعه", "كم الساعة", "الساعه كام", "الساعة كام", "النهارده", "النهاردة")) return Command.TimeDate

        if (has("مين بيتصل", "مكالمه فائته", "مكالمة فائتة", "سجل المكالمات")) return Command.ReadCallLog
        if (has("اخر رساله", "آخر رسالة", "الرسايل", "الاشعارات", "الإشعارات")) return Command.ReadNotifications
        if (has("الشاشه", "الشاشة", "ما يحدث على الهاتف")) return Command.ReadScreen
        if (has("ارجع", "رجوع")) return Command.GoBack
        if (has("الرئيسيه", "الرئيسية")) return Command.GoHome
        if (has("دوس على")) return Command.Click(afterAny(raw, listOf("دوس على")))

        if (starts("ابعت", "ارسل")) return parseMessage(raw, text)
        if (has("اتصل")) return Command.CallContact(afterAny(raw, listOf("اتصل ب", "اتصل با", "اتصل")))
        if (starts("افتح")) return Command.OpenApp(afterAny(raw, listOf("افتح")).removePrefix("تطبيق").trim())

        if (has("كاميرا", "امامي", "أمامي", "الطاوله", "الطاولة", "اللافتة", "المنتج", "ما لون", "صف لي المكان")) {
            return Command.CameraQuery(raw)
        }
        if (has("انا فين", "أنا فين", "مكاني")) return Command.LocationQuery()
        if (has("اقرب", "أقرب")) return Command.Nearest(afterAny(raw, listOf("اقرب", "أقرب")))
        if (has("وديني", "وجهني", "دلني على")) {
            return Command.Directions(
                afterAny(raw, listOf("وديني", "وجهني", "دلني على"))
                    .removePrefix("إلى ").removePrefix("الي ")
            )
        }
        if (has("كم تبعد", "الاتجاه التالي", "وصف الطريق")) return Command.NavigationStatus(raw)
        if (has("فكرني", "ذكرني", "منبه", "مؤقت")) return parseReminder(raw, text)
        if (has("احفظ ملحوظه", "احفظ ملاحظة", "سجل ملاحظه", "سجل ملاحظة")) {
            return Command.SaveNote(afterAny(raw, listOf("احفظ ملحوظه", "احفظ ملاحظة", "سجل ملاحظه", "سجل ملاحظة")))
        }
        if (has("ملحوظاتي", "ملاحظاتي")) return Command.ReadNotes
        if (has("الجو")) return Command.Weather(placeAfter(raw))
        if (has("يوتيوب")) return Command.YouTube(afterAny(raw, listOf("يوتيوب")))
        if (has("دور على", "ابحث عن")) return Command.Search(afterAny(raw, listOf("دور على", "ابحث عن")))
        if (starts("ترجم")) return parseTranslation(raw, text)
        if (starts("احسب")) return Command.Math(afterAny(raw, listOf("احسب")))
        if (has("ملف", "مستند", "كتاب", "pdf", "word")) return Command.ReadDocument
        if (has("صفحه", "الصفحة", "الانترنت", "الإنترنت")) return Command.ReadWebPage(extractUrl(raw))

        if (raw.contains("?") || questionWord(text)) return Command.Question(raw)
        return Command.Conversation(raw)
    }

    private fun parseMessage(raw: String, normalized: String): Command {
        val channel = if (ArabicText.normalize("واتساب") in normalized) MessageChannel.WHATSAPP else MessageChannel.SMS
        var rest = afterAny(raw, listOf("ابعت", "ارسل"))
        rest = rest.replace(Regex("واتساب", RegexOption.IGNORE_CASE), "")
        rest = rest.replace(Regex("^\\s*(رسالة|رساله)\\s*"), "").trim()
        val marker = Regex("\\s+(?:و?قول(?:\\s+له)?|نص)\\s+").find(rest)
        val contactPart = marker?.let { rest.substring(0, it.range.first) } ?: rest
        val message = marker?.let { rest.substring(it.range.last + 1).trim() }
        val contact = contactPart.trim().ifEmpty { null }
        return Command.SendMessage(contact, message?.ifEmpty { null }, channel)
    }

    private fun parseReminder(raw: String, normalized: String): Command {
        val rest = afterAny(raw, listOf("فكرني", "ذكرني", "منبه", "مؤقت"))
        val hasTime = listOf("بعد", "الساعه", "الساعة", "غد", "بكره", "صباح", "مساء").any {
            ArabicText.normalize(it) in normalized
        } || Regex("\\d+\\s*(دق|ساع)").containsMatchIn(normalized)
        val cleaned = rest
            .replace(Regex("(بعد\\s+)?\\d+\\s*\\S+"), "")
            .replace(Regex("(الساعه|الساعة)\\s+\\d{1,2}(?::\\d{2})?"), "")
            .replace(Regex("(غدًا|غدا|بكره|بكرة)"), "")
            .trim()
        return Command.Reminder(
            text = if (hasTime) cleaned.ifEmpty { "تذكير" } else rest,
            whenText = if (hasTime) rest else null
        )
    }

    private fun parseTranslation(raw: String, normalized: String): Command {
        val rest = afterAny(raw, listOf("ترجم"))
        val target = when {
            ArabicText.normalize("الانجليزية") in normalized || ArabicText.normalize("الإنجليزية") in normalized -> "en"
            ArabicText.normalize("الفرنسيه") in normalized || ArabicText.normalize("الفرنسية") in normalized -> "fr"
            ArabicText.normalize("الالمانيه") in normalized || ArabicText.normalize("الألمانية") in normalized -> "de"
            ArabicText.normalize("العربه") in normalized || ArabicText.normalize("العربية") in normalized -> "ar"
            else -> null
        }
        val text = rest.replace(Regex("(إلى|الي)\\s+.*$"), "").trim().ifEmpty { rest }.trim()
        return Command.Translate(text, target)
    }

    private fun placeAfter(raw: String): String? {
        val marker = Regex("(?:في|ب)\\s+([^?]+)").find(raw) ?: return null
        return marker.groupValues[1].trim().ifEmpty { null }
    }

    private fun questionWord(text: String): Boolean =
        listOf("ما ", "كيف", "لماذا", "اين", "متى", "من ", "هل ", "كم ").any { ArabicText.normalize(it) in text }
}

private fun afterAny(raw: String, markers: List<String>): String {
    val lower = raw.lowercase(Locale("ar", "EG"))
    val match = markers.mapNotNull { marker ->
        val index = lower.indexOf(marker)
        if (index < 0) null else index to marker.length
    }.minByOrNull { it.first }
    if (match == null) return raw.trim()
    return raw.substring(match.first + match.second).trim()
}

private fun replacementAfter(raw: String): String {
    val lower = raw.lowercase(Locale("ar", "EG"))
    val marker = listOf("لا اقصد", "لا أقصد", "صحح", "غير الامر", "غيّر الأمر").firstOrNull { lower.contains(it) } ?: return ""
    val index = lower.indexOf(marker)
    return raw.substring(index + marker.length).trim()
}

private fun extractUrl(raw: String): String? =
    Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(raw)?.value
