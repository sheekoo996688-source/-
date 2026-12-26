package com.basira.assistant

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = getSharedPreferences("basira_settings", Context.MODE_PRIVATE)
        val location = getSharedPreferences("basira_location", Context.MODE_PRIVATE)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme {
                    Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
                        Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                            Text("إعدادات بصيرة", style = MaterialTheme.typography.headlineMedium)
                            var phone by remember { mutableStateOf(settings.getString("emergency_phone", "") ?: "") }
                            var home by remember { mutableStateOf(location.getString("home_address", "") ?: "") }
                            OutlinedTextField(
                                value = phone,
                                onValueChange = { phone = it },
                                label = { Text("رقم جهة الطوارئ") },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                            )
                            OutlinedTextField(
                                value = home,
                                onValueChange = { home = it },
                                label = { Text("عنوان المنزل") },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                            )
                            Button(onClick = {
                                settings.edit().putString("emergency_phone", phone).apply()
                                location.edit().putString("home_address", home).apply()
                                finish()
                            }) {
                                Text("حفظ")
                            }
                        }
                    }
                }
            }
        }
    }
}
