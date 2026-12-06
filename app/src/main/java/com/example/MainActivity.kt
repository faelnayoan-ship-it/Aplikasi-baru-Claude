package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AdShieldApp
import com.example.ui.AdShieldViewModel
import com.example.ui.theme.AdShieldTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: AdShieldViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            AdShieldTheme(paletteId = settings.themeId, language = settings.language) {
                AdShieldApp(vm)
            }
        }
    }
}
