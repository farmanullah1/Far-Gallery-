package com.example.debug

import androidx.compose.runtime.Composable

object DebugToolsProvider : DebugToolsBridge {
    override val isEnabled: Boolean = false

    @Composable
    override fun DebugScreen(onBack: () -> Unit) = Unit
}
