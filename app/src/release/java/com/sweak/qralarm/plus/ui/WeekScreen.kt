package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.stats.WeekSummary

private val Gold = Color(0xFFFFC94D)

@Composable
internal fun WeekScreen(scope: ModuleScope) = ReviewScreen(scope, "Tu semana")

internal fun longDay(key: String): String = runCatching {
    val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(key)!!
    java.text.SimpleDateFormat("EEEE d", Spanish).format(date).replaceFirstChar { it.uppercase() }
}.getOrDefault(key)

@Composable
internal fun DayDot(day: WeekSummary.Day) {
    val wins = day.wins
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    when {
                        wins.won -> Gold
                        wins.achieved > 0 -> Gold.copy(alpha = 0.25f)
                        else -> Color.White.copy(alpha = 0.06f)
                    }
                )
                .border(if (day.isToday) 2.dp else 0.dp, if (day.isToday) Color.White else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (wins.achieved > 0) "${wins.achieved}" else "",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (wins.won) Color(0xFF2A1E00) else Color.White
            )
        }
        Text(day.letter, style = MaterialTheme.typography.labelMedium, color = muted(), modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
internal fun StatTile(value: String, label: String, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(16.dp)
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(1.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = muted())
    }
}
