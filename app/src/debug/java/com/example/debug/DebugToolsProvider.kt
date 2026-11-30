package com.example.debug

import androidx.compose.runtime.Composable

object DebugToolsProvider : DebugToolsBridge {
    override val isEnabled: Boolean = true

    @Composable
    override fun DebugScreen(onBack: () -> Unit) {
        DebugFixturesScreen(onBack = onBack)
    }
}
