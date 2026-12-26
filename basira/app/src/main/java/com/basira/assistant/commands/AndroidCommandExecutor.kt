package com.basira.assistant.commands

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.SmsManager
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.basira.assistant.accessibility.BasiraAccessibilityService
import com.basira.assistant.notifications.BasiraNotificationListener
import com.basira.assistant.reminders.ReminderScheduler
import com.basira.assistant.voice.ArabicText
import com.basira.assistant.voice.Command
import com.basira.assistant.voice.CommandHandler
import com.basira.assistant.voice.MessageChannel
import com.basira.assistant.voice.SpeechControls
import com.basira.assistant.voice.VolumeAction
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale

class AndroidCommandExecutor(
    private val context: Context,
    private val speechControls: SpeechControls,
    private val onPickDocument: () -> Unit,
    private val speakLater: (String) -> Unit
) : CommandHandler {
    private data class Contact(val name: String, val phone: String)

    private var contactChoices: List<Contact> = emptyList()
    private var contactCommand: Command? = null
    private var preresolvedCommand: Command? = null

    override fun confirmation(command: Command): String? {
        return when (command) {
            is Command.CallContact -> {
                if (command.phone != null) return "سأتصل بـ ${command.name}. هل أؤكد؟"
                if (!hasPermission(Manifest.permission.READ_CONTACTS)) return null
                val contact = findContact(command.name) ?: return null
                preresolvedCommand = command.copy(name = contact.name, phone = contact.phone)
                "سأتصل بـ ${contact.name}. هل أؤكد؟"
            }
            is Command.SendMessage -> {
                if (command.phone != null) {
                    return "سأرسل إلى ${command.contact} عبر ${if (command.channel == MessageChannel.WHATSAPP) "واتساب" else "SMS"} النص: ${command.text}. هل أؤكد؟"
                }
                if (!hasPermission(Manifest.permission.READ_CONTACTS)) return null
                val contact = findContact(command.contact.orEmpty()) ?: return null
                preresolvedCommand = command.copy(contact = contact.name, phone = contact.phone)
                "سأرسل إلى ${contact.name} عبر ${if (command.channel == MessageChannel.WHATSAPP) "واتساب" else "SMS"} النص: ${command.text}. هل أؤكد؟"
            }
            is Command.Emergency -> {
                val phone = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_EMERGENCY_PHONE, null)
                if (phone.isNullOrBlank()) return null
                if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) &&
                    !hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                ) return null
                if (!hasPermission(Manifest.permission.SEND_SMS)) return null
                "سأرسل موقعك إلى جهة الطوارئ. هل أؤكد؟"
            }
            is Command.Click -> "سأضغط على ${command.text}. هل أؤكد؟"
            else -> null
        }
    }

    override fun resolveText(text: String): Command? {
        if (contactChoices.isEmpty()) return null
        val normalized = ArabicText.normalize(text)
        val match = contactChoices.firstOrNull { contact ->
            val name = ArabicText.normalize(contact.name)
            normalized.isNotBlank() && (name == normalized || name.contains(normalized) || normalized.contains(name))
        } ?: run {
            contactChoices = emptyList()
            contactCommand = null
            return null
        }
        val original = contactCommand ?: return null
        contactChoices = emptyList()
        contactCommand = null
        return when (original) {
            is Command.CallContact -> original.copy(name = match.name, phone = match.phone)
            is Command.SendMessage -> original.copy(contact = match.name, phone = match.phone)
            else -> original
        }
    }

    override fun clearPending() {
        contactChoices = emptyList()
        contactCommand = null
        preresolvedCommand = null
    }

    override fun execute(request: Command): String {
        val command = preresolvedCommand ?: request
        preresolvedCommand = null
        return when (command) {
        is Command.OpenApp -> openApp(command.name)
        is Command.CallContact -> callContact(command)
        is Command.ReadCallLog -> readCallLog()
        is Command.SendMessage -> sendMessage(command)
        is Command.ReadNotifications -> readNotifications()
        is Command.ReadScreen -> readScreen()
        is Command.GoBack -> accessibilityAction { it.goBack() }
        is Command.GoHome -> accessibilityAction { it.goHome() }
        is Command.Click -> accessibilityAction { it.click(command.text) }
        is Command.CameraQuery -> "وصف المشهد بالذكاء الاصطناعي غير متاح في هذا البناء لأن نموذج الرؤية غير مثبت. لا أستطيع الادعاء برؤية الصورة."
        is Command.LocationQuery -> {
            locationCommands.location()
            "جارٍ تحديد موقعك..."
        }
        is Command.Directions -> {
            locationCommands.directions(command.destination)
            "جارٍ تجهيز التوجيه..."
        }
        is Command.Nearest -> {
            locationCommands.nearest(command.place)
            "جارٍ البحث عن أقرب ${command.place}..."
        }
        is Command.NavigationStatus -> {
            if (ArabicText.normalize(command.query).contains("وصف الطريق")) {
                locationCommands.repeatNavigation()
            } else {
                locationCommands.status()
                "جارٍ حساب المسافة والاتجاه..."
            }
        }
        is Command.TimeDate -> timeDate()
        is Command.Reminder -> ReminderScheduler.schedule(context, command.text, command.whenText.orEmpty())
        is Command.StopReading -> {
            speechControls.stopReading()
            ""
        }
        is Command.ResumeReading -> {
            speechControls.resumeReading()
            ""
        }
        is Command.Repeat -> {
            speechControls.repeatReading()
            ""
        }
        is Command.Flashlight -> flashlight(command.on)
        is Command.Volume -> volume(command.action)
        is Command.Battery -> battery()
        is Command.SaveNote -> saveNote(command.text)
        is Command.ReadNotes -> readNotes()
        is Command.Search -> search(command.query)
        is Command.YouTube -> youTube(command.query)
        is Command.Translate -> {
            NetworkCommands.translate(command.text, command.target ?: "en", speakLater)
            "جارٍ الترجمة..."
        }
        is Command.Math -> math(command.expression)
        is Command.Weather -> {
            NetworkCommands.weather(command.place ?: "القاهرة", speakLater)
            "جارٍ جلب الطقس..."
        }
        is Command.Emergency -> emergency()
        is Command.ReadDocument -> {
            onPickDocument()
            "اختر ملف PDF أو Word أو EPUB..."
        }
        is Command.ReadWebPage -> {
            NetworkCommands.readWebPage(command.url.orEmpty(), speakLater)
            "جارٍ قراءة الصفحة..."
        }
        is Command.Correction, is Command.Cancel -> "تم إلغاء الأمر"
        is Command.Question -> "لا أملك إجابة موثوقة عن هذا السؤال. هل تريد أمرًا بالهاتف؟"
        is Command.Conversation -> "أنا بصيرة، مساعدك الصوتي. قل أمرًا مثل اقرأ الشاشة أو كم الساعة."
        is Command.Unknown -> "لم أفهم الأمر بوضوح. أعد صياغته أو قل اسكت."
        }
    }

    private val locationCommands = LocationCommands(context, speakLater)

    private fun openApp(name: String): String {
        if (name.isBlank()) return "ما التطبيق الذي تريد فتحه؟"
        val normalized = ArabicText.normalize(name)
        val intent = when {
            normalized.contains("واتساب") -> context.packageManager.getLaunchIntentForPackage("com.whatsapp")
            normalized.contains("يوتيوب") -> context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
            normalized.contains("خرائط") || normalized.contains("خريطة") -> context.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
            normalized.contains("كاميرا") -> context.packageManager.getLaunchIntentForPackage("com.android.camera") ?: Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            normalized.contains("اعدادات") || normalized.contains("الاعدادات") -> Intent(Settings.ACTION_SETTINGS)
            else -> context.packageManager.getLaunchIntentForPackage(name)
                ?: findAppIntent(name)
        }
        return if (intent != null) {
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.fold(
                onSuccess = { "سأفتح $name" },
                onFailure = { "تعذر فتح $name. تأكد من تثبيت التطبيق." }
            )
        } else {
            "التطبيق $name غير مثبت أو غير ظاهر للمستخدم."
        }
    }

    private fun findAppIntent(name: String): Intent? {
        val wanted = ArabicText.normalize(name)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = context.packageManager.queryIntentActivities(intent, 0)
        val match = activities.firstOrNull { activity ->
            val label = ArabicText.normalize(activity.loadLabel(context.packageManager).toString())
            label == wanted || (wanted.isNotBlank() && (label.contains(wanted) || wanted.contains(label)))
        } ?: return null
        return context.packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
    }

    private fun callContact(command: Command.CallContact): String {
        if (command.phone == null) {
            if (!hasPermission(Manifest.permission.READ_CONTACTS)) {
                return "صلاحية جهات الاتصال غير مفعلة. لا أستطيع البحث عن الاسم."
            }
            val resolved = findContact(command.name)
            if (contactChoices.isNotEmpty()) contactCommand = command
            return resolved?.let { "يجب تأكيد جهة الاتصال قبل تنفيذ الإجراء." } ?: contactError
        }
        val contact = Contact(command.name, command.phone)
        if (!hasPermission(Manifest.permission.CALL_PHONE)) {
            openDialer(contact.phone)
            return "فتحت لوحة الاتصال بـ ${contact.name}. لم أجرِ المكالمة تلقائيًا لأن صلاحية CALL_PHONE غير مفعلة."
        }
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:${contact.phone}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "جارٍ الاتصال بـ ${contact.name}"
        }.getOrElse { "تعذر بدء المكالمة." }
    }

    private fun readCallLog(): String {
        if (!hasPermission(Manifest.permission.READ_CALL_LOG)) return "صلاحية سجل المكالمات غير مفعلة."
        val cursor = context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.CACHED_NAME),
            null, null, "${CallLog.Calls.DATE} DESC"
        ) ?: return "لا يوجد سجل مكالمات متاح."
        cursor.use {
            if (!it.moveToFirst()) return "لا توجد مكالمات في السجل."
            val number = it.getString(it.getColumnIndexOrThrow(CallLog.Calls.NUMBER)).orEmpty()
            val type = it.getInt(it.getColumnIndexOrThrow(CallLog.Calls.TYPE))
            val name = it.getString(it.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME))
            val label = if (!name.isNullOrBlank()) name else number
            val typeText = if (type == CallLog.Calls.MISSED_TYPE) "مكالمة فائتة" else "مكالمة"
            return "$typeText من $label"
        }
    }

    private fun sendMessage(command: Command.SendMessage): String {
        if (command.phone == null) {
            if (!hasPermission(Manifest.permission.READ_CONTACTS)) {
                return "صلاحية جهات الاتصال غير مفعلة. لا أستطيع البحث عن الاسم."
            }
            val resolved = findContact(command.contact.orEmpty())
            if (contactChoices.isNotEmpty()) contactCommand = command
            return resolved?.let { "يجب تأكيد المستلم قبل تنفيذ الإجراء." } ?: contactError
        }
        val contact = Contact(command.contact ?: "جهة الاتصال", command.phone)
        val text = command.text?.takeIf { it.isNotBlank() } ?: return "ما نص الرسالة؟"
        return when (command.channel) {
            MessageChannel.SMS -> sendSms(contact.phone, text, contact.name)
            MessageChannel.WHATSAPP -> openWhatsApp(contact.phone, text, contact.name)
        }
    }

    private fun sendSms(phone: String, text: String, name: String): String {
        if (!hasPermission(Manifest.permission.SEND_SMS)) {
            openSmsComposer(phone, text)
            return "فتحت رسالة SMS إلى $name. لم أُرسلها تلقائيًا لأن صلاحية SEND_SMS غير مفعلة."
        }
        return runCatching {
            SmsManager.getDefault().sendTextMessage(phone, null, text, null, null)
            "جارٍ إرسال رسالة SMS إلى $name"
        }.getOrElse {
            openSmsComposer(phone, text)
            "تعذر إرسال SMS تلقائيًا. فتحت وسيلة الإرسال الرسمية؛ راجع الرسالة واضغط إرسال."
        }
    }

    private fun openWhatsApp(phone: String, text: String, name: String): String {
        val encoded = URLEncoder.encode(text, "UTF-8")
        val number = phone.filter { it.isDigit() }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number?text=$encoded"))
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "فتحت واتساب إلى $name بالنص الجاهز. لم أُرسل الرسالة تلقائيًا؛ راجعها واضغط إرسال في واتساب."
        }.getOrElse {
            val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            runCatching { context.startActivity(share.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.fold(
                onSuccess = { "فتحت وسيلة مشاركة النص إلى $name. لم أُرسل الرسالة تلقائيًا." },
                onFailure = { "واتساب غير متاح على الجهاز." }
            )
        }
    }

    private fun openSmsComposer(phone: String, text: String) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).putExtra("sms_body", text)
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun openDialer(phone: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun readNotifications(): String {
        if (!BasiraNotificationListener.isEnabled(context)) {
            BasiraNotificationListener.openSettings(context)
            return "خدمة قراءة الإشعارات غير مفعلة. فتحت إعداداتها؛ فعّلها ثم أعد الأمر."
        }
        val items = BasiraNotificationListener.latest(context)
        return if (items.isEmpty()) "لا توجد إشعارات مقروءة حاليًا." else items.joinToString(". ", postfix = ".")
    }

    private fun readScreen(): String {
        if (!BasiraAccessibilityService.isEnabled(context)) {
            BasiraAccessibilityService.openSettings(context)
            return "خدمة قراءة الشاشة غير مفعلة. فتحت إعدادات إمكانية الوصول؛ فعّل بصيرة ثم أعد الأمر."
        }
        val text = BasiraAccessibilityService.activeService?.readScreen() ?: BasiraAccessibilityService.readScreen(context)
        return if (text.isNullOrBlank()) "الشاشة الحالية لا تحتوي نصًا مقروءًا بوضوح." else text
    }

    private fun accessibilityAction(action: (BasiraAccessibilityService) -> Boolean): String {
        if (!BasiraAccessibilityService.isEnabled(context)) {
            BasiraAccessibilityService.openSettings(context)
            return "خدمة إمكانية الوصول غير مفعلة. فتحت إعداداتها."
        }
        val service = BasiraAccessibilityService.activeService ?: return "خدمة إمكانية الوصول غير متاحة الآن."
        return if (action(service)) "تم تنفيذ الإجراء" else "تعذر تنفيذ الإجراء على الشاشة الحالية."
    }

    private fun flashlight(on: Boolean): String = runCatching {
        val manager = context.getSystemService(CameraManager::class.java)
        val id = manager.cameraIdList.firstOrNull() ?: return "لا توجد كاميرا متاحة."
        manager.setTorchMode(id, on)
        if (on) "تم تشغيل الكشاف" else "تم إيقاف الكشاف"
    }.getOrElse { "تعذر التحكم في الكشاف. تأكد من وجود كاميرا وحالة الجهاز." }

    private fun volume(action: VolumeAction): String {
        val manager = context.getSystemService(AudioManager::class.java)
        when (action) {
            VolumeAction.UP -> manager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            VolumeAction.DOWN -> manager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            VolumeAction.MUTE -> manager.setStreamMute(AudioManager.STREAM_MUSIC, true)
        }
        return when (action) {
            VolumeAction.UP -> "تم رفع الصوت"
            VolumeAction.DOWN -> "تم خفض الصوت"
            VolumeAction.MUTE -> "تم كتم الصوت"
        }
    }

    private fun battery(): String {
        val manager = context.getSystemService(BatteryManager::class.java)
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (level >= 0) "البطارية ${level} بالمائة" else "لا تتوفر قراءة البطارية الآن."
    }

    private fun timeDate(): String {
        val locale = Locale("ar", "EG")
        val calendar = Calendar.getInstance(locale)
        val time = java.text.SimpleDateFormat("hh:mm a", locale).format(calendar.time)
        val date = java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL, locale).format(calendar.time)
        return "الساعة $time والتاريخ $date"
    }

    private fun saveNote(text: String): String {
        if (text.isBlank()) return "ما الملحوظة التي تريد حفظها؟"
        val preferences = context.getSharedPreferences(NOTES_PREFS, Context.MODE_PRIVATE)
        val notes = org.json.JSONArray(preferences.getString(KEY_NOTES, "[]"))
        notes.put(text)
        preferences.edit().putString(KEY_NOTES, notes.toString()).apply()
        return "تم حفظ الملحوظة."
    }

    private fun readNotes(): String {
        val preferences = context.getSharedPreferences(NOTES_PREFS, Context.MODE_PRIVATE)
        val notes = org.json.JSONArray(preferences.getString(KEY_NOTES, "[]"))
        if (notes.length() == 0) return "لا توجد ملاحظات محفوظة."
        return buildString {
            for (index in 0 until notes.length()) {
                if (index > 0) append(". ")
                append(notes.optString(index))
            }
        }
    }

    private fun search(query: String): String {
        if (query.isBlank()) return "ما الذي تريد البحث عنه؟"
        val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, query)
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "سأفتح نتائج البحث عن $query"
        }.getOrElse {
            val browser = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}"))
            runCatching { context.startActivity(browser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.fold(
                onSuccess = { "سأفتح نتائج البحث عن $query" },
                onFailure = { "لا يوجد متصفح متاح للبحث." }
            )
        }
    }

    private fun youTube(query: String): String {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube://results?search_query=${URLEncoder.encode(query, "UTF-8")}"))
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "سأفتح نتائج يوتيوب لـ $query"
        }.getOrElse {
            val browser = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${URLEncoder.encode(query, "UTF-8")}"))
            runCatching { context.startActivity(browser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.fold(
                onSuccess = { "سأفتح نتائج يوتيوب لـ $query" },
                onFailure = { "يوتيوب غير متاح على الجهاز." }
            )
        }
    }

    private fun math(expression: String): String = try {
        "النتيجة ${MathEvaluator.format(MathEvaluator.evaluate(expression))}"
    } catch (error: IllegalArgumentException) {
        "تعذر حساب التعبير. تأكد من الأرقام والعمليات."
    }

    private fun emergency(): String {
        val preferences = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
        val phone = preferences.getString(KEY_EMERGENCY_PHONE, null)
        if (phone.isNullOrBlank()) return "لم أحفظ رقم طوارئ. أضفه من إعدادات بصيرة أولًا."
        if (!hasPermission(Manifest.permission.SEND_SMS)) {
            return "صلاحية SEND_SMS غير مفعلة. لن أرسل رسالة طوارئ تلقائيًا؛ فعّل الصلاحية أو استخدم وسيلة الإرسال الرسمية."
        }
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) &&
            !hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        ) {
            runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            return "صلاحية الموقع غير مفعلة. فتحت إعدادات الموقع؛ فعّلها ثم قل الحقني مرة أخرى."
        }
        locationCommands.currentLocation { location ->
            if (location == null) {
                speakLater("لا يمكن إرسال موقع الطوارئ لأن تحديد الموقع غير متاح.")
                return@currentLocation
            }
            val message = "طوارئ من مستخدم بصيرة. موقعي: https://maps.google.com/?q=${location.latitude},${location.longitude}"
            if (hasPermission(Manifest.permission.SEND_SMS)) {
                runCatching {
                    SmsManager.getDefault().sendTextMessage(phone, null, message, null, null)
                    speakLater("تم إرسال موقع الطوارئ عبر SMS.")
                }.onFailure { speakLater("تعذر إرسال رسالة الطوارئ.") }
            } else {
                openSmsComposer(phone, message)
                speakLater("فتحت رسالة طوارئ بالموقع. لم أُرسلها تلقائيًا لأن صلاحية SEND_SMS غير مفعلة.")
            }
        }
        return "جارٍ تجهيز رسالة الطوارئ..."
    }

    private fun findContact(name: String): Contact? {
        if (name.isBlank()) return null
        val cursor = runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null
            )
        }.getOrNull() ?: run {
            contactError = "تعذر قراءة جهات الاتصال."
            return null
        }
        val wanted = ArabicText.normalize(name)
        val wantedVariants = listOf(wanted, wanted.removePrefix("ل"), wanted.removePrefix("ب"), wanted.removePrefix("با"))
            .map { it.trim() }
        val contacts = cursor.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val contactName = cursor.getString(0).orEmpty()
                    val phone = cursor.getString(1).orEmpty()
                    if (contactName.isNotBlank() && phone.isNotBlank()) add(Contact(contactName, phone))
                }
            }
        }
        val exact = contacts.filter { contact ->
            wantedVariants.any { variant -> variant.isNotBlank() && ArabicText.normalize(contact.name) == variant }
        }
        val matches = exact.ifEmpty {
            contacts.filter { contact ->
                val normalizedName = ArabicText.normalize(contact.name)
                wantedVariants.any { variant ->
                    variant.isNotBlank() && (normalizedName.contains(variant) || variant.contains(normalizedName))
                }
            }
        }
        return when (matches.size) {
            0 -> {
                contactError = "لم أجد جهة اتصال باسم $name."
                null
            }
            1 -> matches.first()
            else -> {
                contactChoices = matches.take(4)
                contactError = matches.take(2).joinToString(" أم ") { it.name } + "؟"
                null
            }
        }
    }

    private var contactError: String = "لم أجد جهة الاتصال."

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val NOTES_PREFS = "basira_notes"
        private const val KEY_NOTES = "notes"
        private const val SETTINGS_PREFS = "basira_settings"
        private const val KEY_EMERGENCY_PHONE = "emergency_phone"
    }
}
