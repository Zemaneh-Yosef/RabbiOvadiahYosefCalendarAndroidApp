package com.EJ.ROvadiahYosefCalendar.presentation.theme

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.MaterialTheme

@Composable
fun RabbiOvadiahYosefCalendarTheme(
        content: @Composable () -> Unit
) {
    MaterialTheme(colorScheme = wearColorScheme, content = content)
}
