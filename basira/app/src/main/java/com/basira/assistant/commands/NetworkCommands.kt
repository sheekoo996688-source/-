package com.basira.assistant.commands

import android.text.Html
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object NetworkCommands {
    fun fetchJson(url: String): org.json.JSONObject? = fetch(url)?.let { org.json.JSONObject(it) }

    fun fetch(url: String): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        return runCatching {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("User-Agent", "Basira/1.0")
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val text = stream.bufferedReader().use(BufferedReader::readText)
            if (connection.responseCode in 200..299) text else null
        }.getOrNull().also { connection.disconnect() }
    }

    fun weather(place: String, speakLater: (String) -> Unit) {
        Thread {
            val encoded = URLEncoder.encode(place, "UTF-8")
            val geocode = runCatching {
                fetchJson("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=ar&format=json")
            }.getOrNull()
            val location = geocode?.optJSONArray("results")?.optJSONObject(0)
            if (location == null) {
                speakLater("لم أجد المدينة $place. تأكد من اسم المدينة.")
                return@Thread
            }
            val lat = location.optDouble("latitude")
            val lon = location.optDouble("longitude")
            val name = location.optString("name", place)
            val forecast = runCatching {
                fetchJson("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,weather_code&format=json")
            }.getOrNull()
            val current = forecast?.optJSONObject("current")
            if (current == null) {
                speakLater("تعذر جلب بيانات الطقس الآن. تحقق من الإنترنت.")
                return@Thread
            }
            val temperature = current.optDouble("temperature_2m")
            val humidity = current.optInt("relative_humidity_2m")
            val code = current.optInt("weather_code")
            speakLater("طقس $name: الحرارة ${MathEvaluator.format(temperature)} درجة والرطوبة $humidity%. ${weatherDescription(code)}")
        }.start()
    }

    fun translate(text: String, target: String, speakLater: (String) -> Unit) {
        Thread {
            val source = if (target == "ar") "en" else "ar"
            val query = URLEncoder.encode(text, "UTF-8")
            val url = "https://api.mymemory.translated.net/get?q=$query&langpair=$source|$target"
            val result = runCatching { fetchJson(url) }.getOrNull()
            val translated = result?.optJSONObject("responseData")?.optString("translatedText")
            if (translated.isNullOrBlank()) {
                speakLater("تعذر إتمام الترجمة الآن. تحقق من الإنترنت أو أعد المحاولة.")
            } else {
                speakLater("الترجمة: $translated")
            }
        }.start()
    }

    fun readWebPage(url: String, speakLater: (String) -> Unit) {
        Thread {
            val html = runCatching { fetch(url) }.getOrNull()
            if (html.isNullOrBlank()) {
                speakLater("تعذر قراءة الصفحة. تأكد من الرابط واتصال الإنترنت.")
                return@Thread
            }
            val text = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString()
                .replace(Regex("\\s+"), " ").trim()
            if (text.isBlank()) {
                speakLater("الصفحة لا تحتوي نصًا مقروءًا بوضوح.")
            } else {
                speakLater(text.take(6000))
            }
        }.start()
    }

    private fun weatherDescription(code: Int): String = when (code) {
        0 -> "الجو صافٍ."
        in 1..3 -> "الجو غالبًا مشمس مع بعض السحب."
        in 51..67, in 80..82 -> "يتوقع رشات مطر خفيفة."
        in 71..77, in 85..86 -> "يتوقع ثلج خفيف."
        in 95..99 -> "يتوقع عواصف رعدية."
        else -> "البيانات الحالية غير واضحة تمامًا."
    }
}
