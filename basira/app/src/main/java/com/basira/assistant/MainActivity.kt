package com.basira.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basira.assistant.accessibility.BasiraAccessibilityService
import com.basira.assistant.documents.DocumentReader
import com.basira.assistant.notifications.BasiraNotificationListener
import com.basira.assistant.voice.SpeechController

class MainActivity : ComponentActivity() {
    private lateinit var voiceController: SpeechController
    private var status by mutableStateOf("بصيرة جاهزة")
    private var listening by mutableStateOf(false)
    private var showOnboarding by mutableStateOf(false)
    private var speechRate by mutableStateOf(1f)
    private var pitch by mutableStateOf(1f)

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        status = "تم تحديث صلاحيات الميكروفون والموقع وجهات الاتصال"
    }

    private val documentPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        try {
            val text = DocumentReader.read(this, uri)
            voiceController.speak(text)
            status = "تمت قراءة الملف"
        } catch (error: Exception) {
            val message = error.message ?: "تعذر قراءة الملف"
            voiceController.speak(message)
            status = message
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOnboarding = !getSharedPreferences("basira_settings", Context.MODE_PRIVATE)
            .getBoolean("onboarded", false)
        voiceController = SpeechController(
            context = this,
            onState = { status = it },
            onListeningChange = { listening = it },
            onPickDocument = {
                documentPicker.launch(
                    arrayOf(
                        "application/pdf",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/epub+zip",
                        "text/plain"
                    )
                )
            }
        )
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    if (showOnboarding) {
                        OnboardingScreen(
                            onRequestPermissions = {
                                voiceController.speak("سأطلب الآن صلاحيات الميكروفون والكاميرا والموقع وجهات الاتصال والمكالمات والرسائل")
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.RECORD_AUDIO,
                                        Manifest.permission.CAMERA,
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                        Manifest.permission.READ_CONTACTS,
                                        Manifest.permission.READ_CALL_LOG,
                                        Manifest.permission.CALL_PHONE,
                                        Manifest.permission.SEND_SMS,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    )
                                )
                            },
                            onAccessibility = {
                                voiceController.speak("سأفتح إعدادات إمكانية الوصول لتفعيل قراءة الشاشة")
                                BasiraAccessibilityService.openSettings(this)
                            },
                            onNotifications = {
                                voiceController.speak("سأفتح إعدادات مستمع الإشعارات")
                                BasiraNotificationListener.openSettings(this)
                            },
                            onDone = {
                                getSharedPreferences("basira_settings", Context.MODE_PRIVATE).edit()
                                    .putBoolean("onboarded", true).apply()
                                showOnboarding = false
                                voiceController.speak("بصيرة جاهزة. قل يا بصيرة أو اضغط زر التحدث")
                                voiceController.startWakeWordLoop()
                            }
                        )
                    } else {
                        AssistantScreen(
                            status = status,
                            listening = listening,
                            speechRate = speechRate,
                            pitch = pitch,
                            onListen = {
                                if (listening) voiceController.stopListening() else voiceController.startListening()
                            },
                            onWakeWord = { voiceController.startWakeWordLoop() },
                            onStop = { voiceController.stopReading() },
                            onResume = { voiceController.resumeReading() },
                            onRepeat = { voiceController.repeatReading() },
                            onRateChange = {
                                speechRate = it
                                voiceController.setSpeechRate(it)
                            },
                            onPitchChange = {
                                pitch = it
                                voiceController.setPitch(it)
                            },
                            onSettings = { startActivity(Intent(this, SettingsActivity::class.java)) }
                        )
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_HEADSETHOOK) {
            voiceController.startListening()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        voiceController.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun AssistantScreen(
    status: String,
    listening: Boolean,
    speechRate: Float,
    pitch: Float,
    onListen: () -> Unit,
    onWakeWord: () -> Unit,
    onStop: () -> Unit,
    onResume: () -> Unit,
    onRepeat: () -> Unit,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "بصيرة",
            color = Color.Yellow,
            fontSize = 40.sp,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Text(
            status,
            color = Color.White,
            fontSize = 26.sp,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        Button(
            onClick = onListen,
            modifier = Modifier.fillMaxWidth().height(190.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (listening) Color.Red else Color.Yellow,
                contentColor = Color.Black
            )
        ) {
            Text(if (listening) "إيقاف الاستماع" else "تحدث", fontSize = 36.sp)
        }
        Button(onClick = onWakeWord, modifier = Modifier.fillMaxWidth()) {
            Text("تشغيل كلمة يا بصيرة", fontSize = 22.sp)
        }
        RowOfActions(onStop, onResume, onRepeat)
        Text("سرعة القراءة: ${"%.1f".format(speechRate)}", color = Color.White, fontSize = 22.sp)
        Slider(
            value = speechRate,
            onValueChange = onRateChange,
            valueRange = 0.5f..2f,
            modifier = Modifier.fillMaxWidth()
        )
        Text("نبرة الصوت: ${"%.1f".format(pitch)}", color = Color.White, fontSize = 22.sp)
        Slider(
            value = pitch,
            onValueChange = onPitchChange,
            valueRange = 0.5f..2f,
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
            Text("إعدادات الطوارئ والمنزل", fontSize = 22.sp)
        }
    }
}

@Composable
private fun RowOfActions(onStop: () -> Unit, onResume: () -> Unit, onRepeat: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("إيقاف القراءة", fontSize = 22.sp) }
        Button(onClick = onResume, modifier = Modifier.fillMaxWidth()) { Text("استكمال القراءة", fontSize = 22.sp) }
        Button(onClick = onRepeat, modifier = Modifier.fillMaxWidth()) { Text("إعادة آخر جملة", fontSize = 22.sp) }
    }
}

@Composable
private fun OnboardingScreen(
    onRequestPermissions: () -> Unit,
    onAccessibility: () -> Unit,
    onNotifications: () -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("مرحبًا بك في بصيرة", color = Color.Yellow, fontSize = 34.sp)
        Text(
            "سأشرح كل صلاحية بصوت وأفتح مكان تفعيلها خطوة خطوة. لا تعمل بعض الوظائف إلا بعد موافقتك.",
            color = Color.White,
            fontSize = 24.sp
        )
        Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
            Text("شرح وطلب الصلاحيات", fontSize = 22.sp)
        }
        Button(onClick = onAccessibility, modifier = Modifier.fillMaxWidth()) {
            Text("تفعيل قراءة الشاشة والضغط", fontSize = 22.sp)
        }
        Button(onClick = onNotifications, modifier = Modifier.fillMaxWidth()) {
            Text("تفعيل قراءة الإشعارات", fontSize = 22.sp)
        }
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(100.dp)) {
            Text("ابدأ استخدام بصيرة", fontSize = 26.sp)
        }
    }
}
