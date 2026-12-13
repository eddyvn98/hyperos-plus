/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.hyperosplus.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFECECEC), onPrimary = Color(0xFF212121),
    primaryContainer = Color(0xFF2F2F2F), onPrimaryContainer = Color(0xFFECECEC),
    background = Color(0xFF212121), surface = Color(0xFF2F2F2F),
    onBackground = Color(0xFFECECEC), onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF2F2F2F), onSurfaceVariant = Color(0xFFB4B4B4),
    secondaryContainer = Color(0xFF2F2F2F), onSecondaryContainer = Color(0xFFECECEC),
    outline = Color(0xFF707070), outlineVariant = Color(0xFF424242)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0D0D0D), onPrimary = Color.White,
    primaryContainer = Color(0xFFF4F4F4), onPrimaryContainer = Color(0xFF0D0D0D),
    background = Color(0xFFFBFBFB), surface = Color.White,
    onBackground = Color(0xFF0D0D0D), onSurface = Color(0xFF0D0D0D),
    surfaceVariant = Color(0xFFF4F4F4), onSurfaceVariant = Color(0xFF707070),
    secondaryContainer = Color(0xFFF4F4F4), onSecondaryContainer = Color(0xFF0D0D0D),
    outline = Color(0xFF9A9A9A), outlineVariant = Color(0xFFE8E8E8)
)

@Composable
fun HyperOSPlusTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
