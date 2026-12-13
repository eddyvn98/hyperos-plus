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
    primary = Color(0xFFFFB28A), onPrimary = Color(0xFF46200B),
    primaryContainer = Color(0xFF59301D), onPrimaryContainer = Color(0xFFFFDCC7),
    background = Color(0xFF151413), surface = Color(0xFF151413),
    onBackground = Color(0xFFF3EFEA), onSurface = Color(0xFFF3EFEA),
    surfaceVariant = Color(0xFF282624), onSurfaceVariant = Color(0xFFCCC2B8),
    secondaryContainer = Color(0xFF34302C), onSecondaryContainer = Color(0xFFF3EFEA),
    outline = Color(0xFF95897D), outlineVariant = Color(0xFF423B35)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF9E421D), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3D3), onPrimaryContainer = Color(0xFF4B210E),
    background = Color(0xFFFAF9F6), surface = Color(0xFFFAF9F6),
    onBackground = Color(0xFF24211F), onSurface = Color(0xFF24211F),
    surfaceVariant = Color(0xFFF0ECE7), onSurfaceVariant = Color(0xFF615B54),
    secondaryContainer = Color(0xFFECE5DD), onSecondaryContainer = Color(0xFF28221D),
    outline = Color(0xFF86796D), outlineVariant = Color(0xFFDDD5CC)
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
