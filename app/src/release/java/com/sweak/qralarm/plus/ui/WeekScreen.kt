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
internal fun WeekScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val context = scope.context
    val week = remember(scope.version) { WeekSummary.compute(prefs) }
    var pickingTime by remember { mutableStateOf(false) }

    PlusScreenScaffold(title = "Tu semana", onBack = scope.back) {
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${week.daysWon}", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, color = Gold)
                    Text(" / 7", style = MaterialTheme.typography.headlineSmall, color = muted(), modifier = Modifier.padding(bottom = 6.dp))
                }
                Text("días ganados en los últimos 7", style = MaterialTheme.typography.bodyMedium, color = muted())
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    week.days.forEach { day -> DayDot(day) }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(if (week.goals > 0) "${week.goalsDone}/${week.goals}" else "—", "objetivos cumplidos", Modifier.weight(1f))
                StatTile("${week.pomodoros}", "pomodoros", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile("${week.pausesClosed}", "distracciones evitadas", Modifier.weight(1f))
                StatTile(if (week.creedStreak > 0) "${week.creedStreak}" else "—", "días seguidos con Mi código", Modifier.weight(1f))
            }
        }
        week.best?.let { best ->
            item {
                SettingsGroup("Tu mejor día") {
                    Text(
                        "${longDay(best.key)}: ${best.wins.achieved} de ${best.wins.possible} victorias" +
                            if (best.goals > 0) ", ${best.goalsDone} de ${best.goals} objetivos" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
        if (week.moments.isNotEmpty()) {
            item {
                SettingsGroup("Tus momentos de la semana") {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        week.moments.take(10).forEach { MomentCard(it) { scope.open("wins") } }
                    }
                }
            }
        }
        if (week.pending.isNotEmpty()) {
            item {
                SettingsGroup("Se quedó pendiente") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        week.pending.forEach { Text("· $it", style = MaterialTheme.typography.bodyLarge) }
                        Text(
                            "¿Sigue importando? Ponlo en el plan de mañana o suéltalo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted(),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
        item {
            SettingsGroup("Resumen del domingo") {
                SwitchSetting(
                    title = "Avisarme el domingo",
                    checked = prefs.weekSummary,
                    description = "Como los demás avisos: a pantalla completa, para cerrar la semana."
                ) { prefs.weekSummary = it; WeekSummary.schedule(context); scope.refresh() }
                if (prefs.weekSummary) {
                    RowDivider()
                    ValueSetting("Hora", AppBlocker.minuteLabel(prefs.weekSummaryMinute)) { pickingTime = true }
                }
            }
        }
    }
    if (pickingTime) {
        TimeDialog(
            initialMinute = prefs.weekSummaryMinute,
            onDismiss = { pickingTime = false },
            onSave = {
                prefs.weekSummaryMinute = it
                WeekSummary.schedule(context)
                pickingTime = false
                scope.refresh()
            }
        )
    }
}

private fun longDay(key: String): String = runCatching {
    val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(key)!!
    java.text.SimpleDateFormat("EEEE d", Spanish).format(date).replaceFirstChar { it.uppercase() }
}.getOrDefault(key)

@Composable
private fun DayDot(day: WeekSummary.Day) {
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
private fun StatTile(value: String, label: String, modifier: Modifier) {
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
