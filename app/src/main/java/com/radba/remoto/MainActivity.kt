package com.radba.remoto

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.radba.remoto.ui.MainScreen
import com.radba.remoto.ui.SplashScreen
import com.radba.remoto.ui.theme.RadbaTheme

/**
 * Activity única: splash animada e depois o shell Compose ([MainScreen]).
 */
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsState()
            // Only the theme inputs should invalidate this composition: the rest
            // of UiState (apps, bitmaps, stats) changes constantly.
            val prefs by remember { derivedStateOf { state.prefs } }
            RadbaTheme(prefs = prefs, onSeedResolved = { viewModel.setThemeSeed(it) }) {
                var entered by rememberSaveable { mutableStateOf(false) }
                if (!entered) {
                    SplashScreen(onFinished = { entered = true })
                } else {
                    MainScreen(viewModel)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForeground()
    }

    override fun onStop() {
        viewModel.onAppBackground()
        super.onStop()
    }
}
