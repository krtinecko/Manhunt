package com.example.manhunt

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import com.example.manhunt.ui.theme.ManhuntTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private var systemSplashReleased by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 31 && savedInstanceState == null) {
            splashScreen.setOnExitAnimationListener { splash ->
                splash.remove()
                systemSplashReleased = true
            }
        } else {
            systemSplashReleased = true
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            ManhuntTheme {
                var launching by rememberSaveable { mutableStateOf(savedInstanceState == null) }
                LaunchedEffect(launching) {
                    if (launching) {
                        withTimeoutOrNull(600L) { snapshotFlow { systemSplashReleased }.first { it } }
                        delay(450L)
                        launching = false
                    }
                }
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    val contentPadding = Modifier.padding(innerPadding)
                    if (launching) ManhuntLaunchScreen(contentPadding)
                    else GameRoomsScreen(contentPadding)
                }
            }
        }
    }
}
