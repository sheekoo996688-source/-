package com.basira.assistant.commands

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.basira.assistant.voice.ArabicText
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean

class LocationCommands(
    private val context: Context,
    private val speakLater: (String) -> Unit
) {
    fun currentLocation(callback: (Location?) -> Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            callback(null)
            return
        }
        val manager = context.getSystemService(LocationManager::class.java)
        val last = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null) {
            callback(last)
            return
        }
        val answered = AtomicBoolean(false)
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (answered.compareAndSet(false, true)) {
                    manager.removeUpdates(this)
                    callback(location)
                }
            }

            override fun onProviderDisabled(provider: String) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
        }
        val provider = if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            LocationManager.GPS_PROVIDER
        } else {
            LocationManager.NETWORK_PROVIDER
        }
        runCatching { manager.requestSingleUpdate(provider, listener, Looper.getMainLooper()) }
            .onFailure {
                if (answered.compareAndSet(false, true)) callback(null)
            }
        Handler(Looper.getMainLooper()).postDelayed({
            if (answered.compareAndSet(false, true)) {
                manager.removeUpdates(listener)
                callback(null)
            }
        }, 10_000)
    }

    fun location() {
        if (!hasLocationPermission()) {
            openLocationSettings()
            speakLater("صلاحية الموقع غير مفعلة. فتحت إعدادات الموقع؛ فعّلها ثم أعد الأمر.")
            return
        }
        currentLocation { location ->
            if (location == null) {
                speakLater("لم أتمكن من تحديد موقعك الآن. تأكد من تفعيل GPS وصلاحية الموقع.")
            } else {
                val opened = openMaps("geo:${location.latitude},${location.longitude}?q=${location.latitude},${location.longitude}")
                speakLater(
                    if (opened) "إحداثياتك ${location.latitude} و${location.longitude}. فتحت الخرائط لموقعك."
                    else "إحداثياتك ${location.latitude} و${location.longitude}، لكن تعذر فتح الخرائط."
                )
            }
        }
    }

    fun directions(destination: String) {
        val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val home = preferences.getString(KEY_HOME_ADDRESS, null)
        val wantsHome = ArabicText.normalize(destination).contains("المنزل")
        if (wantsHome && home.isNullOrBlank()) {
            speakLater("لم أحفظ عنوان المنزل. أضفه من إعدادات بصيرة أولًا.")
            return
        }
        val place = if (wantsHome) home else destination
        if (place.isNullOrBlank()) {
            speakLater("لم أحدد الوجهة. قل مثلًا وديني إلى القاهرة.")
            return
        }
        preferences.edit().putString(KEY_DESTINATION, place).apply()
        val encoded = URLEncoder.encode(place, "UTF-8")
        Thread {
            val result = runCatching {
                val json = NetworkCommands.fetch("https://nominatim.openstreetmap.org/search?format=json&limit=1&q=$encoded")
                org.json.JSONArray(json.orEmpty()).optJSONObject(0)
            }.getOrNull()
            val lat = result?.optString("lat")?.toDoubleOrNull()
            val lon = result?.optString("lon")?.toDoubleOrNull()
            if (lat != null && lon != null) {
                saveDestinationLocation(lat, lon)
                val opened = openMaps("geo:$lat,$lon?q=${Uri.encode(place)}")
                speakLater(
                    if (opened) "سأفتح الخرائط للتوجيه إلى $place. التوجيه الصوتي خطوة بخطوة يتم في تطبيق الخرائط."
                    else "تم تحديد إحداثيات $place، لكن تعذر فتح الخرائط."
                )
            } else {
                val opened = openMaps("geo:0,0?q=${Uri.encode(place)}")
                speakLater(
                    if (opened) "تعذر تحديد إحداثيات الوجهة، فتحت بحث الخرائط؛ المسافة غير متاحة حالياً."
                    else "تعذر تحديد إحداثيات الوجهة وتعذر فتح الخرائط."
                )
            }
        }.start()
    }

    fun nearest(place: String) {
        if (!hasLocationPermission()) {
            openLocationSettings()
            speakLater("صلاحية الموقع غير مفعلة. فتحت إعدادات الموقع؛ فعّلها ثم أعد البحث.")
            return
        }
        currentLocation { location ->
            if (location == null) {
                speakLater("لا يمكن البحث عن مكان قريب بدون تحديد موقعك.")
                return@currentLocation
            }
            val amenity = when {
                ArabicText.normalize(place).contains("صيدلي") -> "pharmacy"
                ArabicText.normalize(place).contains("مستشف") -> "hospital"
                ArabicText.normalize(place).contains("محطة") -> "station"
                else -> "pharmacy"
            }
            val query = if (amenity == "station") {
                "[out:json];node(around:2000,${location.latitude},${location.longitude})[railway=station];out 1;"
            } else {
                "[out:json];node(around:2000,${location.latitude},${location.longitude})[amenity=$amenity];out 1;"
            }
            val url = "https://overpass-api.de/api/interpreter?data=${URLEncoder.encode(query, "UTF-8")}"
            Thread {
                val result = runCatching { NetworkCommands.fetchJson(url) }.getOrNull()
                val element = result?.optJSONArray("elements")?.optJSONObject(0)
                if (element == null) {
                    speakLater("تعذر العثور على مكان قريب الآن. جرّب مرة أخرى أو افتح الخرائط.")
                    return@Thread
                }
                val name = element.optJSONObject("tags")?.optString("name")?.ifEmpty { null } ?: "مكان قريب"
                val lat = element.optDouble("lat", location.latitude)
                val lon = element.optDouble("lon", location.longitude)
                val distance = FloatArray(1)
                Location.distanceBetween(location.latitude, location.longitude, lat, lon, distance)
                val opened = openMaps("geo:$lat,$lon?q=${Uri.encode(name)}")
                speakLater(
                    "أقرب $place هو $name على بعد حوالي ${"%.1f".format(distance[0] / 1000)} كيلومتر. " +
                        if (opened) "فتحت الخرائط." else "تعذر فتح الخرائط."
                )
            }.start()
        }
    }

    fun status() {
        if (!hasLocationPermission()) {
            openLocationSettings()
            speakLater("صلاحية الموقع غير مفعلة. فتحت إعدادات الموقع؛ فعّلها ثم أعد السؤال.")
            return
        }
        val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val destination = preferences.getString(KEY_DESTINATION, null)
        if (destination.isNullOrBlank()) {
            speakLater("لا يوجد مسار نشط حاليًا. قل وديني إلى مكان أولًا.")
            return
        }
        currentLocation { location ->
            if (location == null) {
                speakLater("لا يمكن حساب المسافة بدون تحديد موقعك.")
                return@currentLocation
            }
            val destinationLocation = preferences.getString(KEY_DESTINATION_LOCATION, null)
            if (destinationLocation.isNullOrBlank()) {
                speakLater("لا أملك إحداثيات الوجهة المحفوظة. افتح الخرائط أولًا ثم أعد السؤال.")
                return@currentLocation
            }
            val parts = destinationLocation.split(",")
            if (parts.size != 2) return@currentLocation
            val distance = FloatArray(1)
            Location.distanceBetween(location.latitude, location.longitude, parts[0].toDouble(), parts[1].toDouble(), distance)
            val destination = Location("destination").apply {
                latitude = parts[0].toDouble()
                longitude = parts[1].toDouble()
            }
            val bearing = location.bearingTo(destination)
            val direction = when {
                bearing >= 315 || bearing < 45 -> "شمال"
                bearing < 135 -> "شرق"
                bearing < 225 -> "جنوب"
                else -> "غرب"
            }
            val message = "المسافة حوالي ${"%.1f".format(distance[0] / 1000)} كيلومتر والاتجاه العام $direction. هذا تقدير مباشر وليس تعليمات عبور."
            preferences.edit().putString(KEY_LAST_NAVIGATION, message).apply()
            speakLater(message)
        }
    }

    fun repeatNavigation(): String = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_LAST_NAVIGATION, null) ?: "لا يوجد وصف طريق محفوظ."

    fun saveDestinationLocation(latitude: Double, longitude: Double) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DESTINATION_LOCATION, "$latitude,$longitude").apply()
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun openLocationSettings() {
        runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun openMaps(uri: String): Boolean = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    companion object {
        private const val PREFS_NAME = "basira_location"
        private const val KEY_HOME_ADDRESS = "home_address"
        private const val KEY_DESTINATION = "destination"
        private const val KEY_DESTINATION_LOCATION = "destination_location"
        private const val KEY_LAST_NAVIGATION = "last_navigation"
    }
}
