package com.httpcall.lights

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.httpcall.lights.ui.MainViewModel
import com.httpcall.lights.ui.screens.MainScreen
import com.httpcall.lights.ui.theme.HttpCallLightsTheme
import com.httpcall.lights.widget.LightWidgetSyncCoordinator

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HttpCallLightsTheme {
                MainScreen(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Sync live states whenever the user returns to the app, pushing updates to widgets too
        viewModel.refreshAllLights()
        LightWidgetSyncCoordinator.ensureActiveSyncRunning(this)
    }
}
