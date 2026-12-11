package com.j1939monitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.j1939monitor.ui.theme.J1939Theme
import com.j1939monitor.ui.theme.Palette

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            J1939Theme {
                Box(Modifier.fillMaxSize().background(Palette.Bg), contentAlignment = Alignment.Center) {
                    Text("J1939 Monitor", color = Palette.Text)
                }
            }
        }
    }
}
