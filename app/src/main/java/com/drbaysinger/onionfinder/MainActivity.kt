package com.drbaysinger.onionfinder

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.drbaysinger.onionfinder.ui.OnionFinderApp

private const val KEY_BULGARIAN = "bulgarian"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so the system bars need light icons even when the phone is in light mode.
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        setContent {
            var bulgarian by remember { mutableStateOf(prefs.getBoolean(KEY_BULGARIAN, true)) }
            OnionFinderApp(bulgarian) {
                bulgarian = !bulgarian
                prefs.edit().putBoolean(KEY_BULGARIAN, bulgarian).apply()
            }
        }
    }
}
