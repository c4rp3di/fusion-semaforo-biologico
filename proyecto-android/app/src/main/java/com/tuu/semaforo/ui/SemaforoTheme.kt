package com.tuu.semaforo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SemaforoDark = darkColorScheme(
    primary = Color(0xFF9CCDB7),
    onPrimary = Color(0xFF082D20),
    secondary = Color(0xFFB8C8D9),
    background = Color(0xFF101316),
    surface = Color(0xFF191E22),
    surfaceVariant = Color(0xFF252C31),
    onSurface = Color(0xFFE7ECEF),
    onSurfaceVariant = Color(0xFFC1C9CE),
    error = Color(0xFFFFB4AB)
)

@Composable
fun SemaforoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SemaforoDark, content = content)
}
