package com.example.debug

import androidx.compose.runtime.Composable

/**
 * Compile-time boundary keeping synthetic fixture generators and debug diagnostics tools
 * strictly out of release builds (`src/debug` vs `src/release`).
 */
interface DebugToolsBridge {
    val isEnabled: Boolean

    @Composable
    fun DebugScreen(onBack: () -> Unit)
}
