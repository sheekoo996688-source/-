package com.basira.assistant.voice

import java.util.Locale

object ArabicText {
    private val arabicDigits = mapOf(
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
        '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9'
    )

    fun normalize(input: String): String {
        var text = input.lowercase(Locale("ar", "EG"))
        text = text.replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
        text = text.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        text = text.replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        text = text.map { arabicDigits[it] ?: it }.joinToString("")
        text = text.replace(Regex("[^\\p{L}\\p{N}\\s+]"), " ")
        return text.replace(Regex("\\s+"), " ").trim()
    }

    fun isYes(input: String): Boolean {
        val text = normalize(input)
        return text in setOf("نعم", "اکد", "اكد", "موافق", "تمام", "ابعت", "اتصل", "نفذ")
    }

    fun isNo(input: String): Boolean {
        val text = normalize(input)
        return text in setOf("لا", "الغ", "الغاء", "متشكر", "مش عارف")
    }

    fun containsAny(text: String, vararg values: String): Boolean {
        val normalized = normalize(text)
        return values.any { normalize(it) in normalized }
    }

    fun toWesternDigits(input: String): String = input.map { arabicDigits[it] ?: it }.joinToString("")

    fun toArabicDigits(input: String): String {
        val western = "0123456789"
        val arabic = "٠١٢٣٤٥٦٧٨٩"
        return input.map { western.indexOf(it).let { index -> if (index >= 0) arabic[index] else it } }
            .joinToString("")
    }
}
