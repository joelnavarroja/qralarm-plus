package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.stats.Morning
import com.sweak.qralarm.plus.stats.WakeLog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/** The mornings log: streak, the last 7 days, why mornings went wrong, and each morning. */
@Composable
internal fun MorningsScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val mornings = remember(scope.version) { WakeLog.load(prefs) }
    var asking by remember { mutableStateOf<Morning?>(null) }

    PlusScreenScaffold("Tus mañanas", scope.back) {
        item { MorningsSummary(mornings, onClick = null) }
        val reasons = WakeLog.topReasons(mornings)
        if (reasons.isNotEmpty()) {
            item {
                SettingsGroup("Lo que más falla (14 días)") {
                    reasons.take(4).forEachIndexed { index, (reason, count) ->
                        if (index > 0) RowDivider()
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(reason, modifier = Modifier.weight(1f))
                            Text("×$count", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        if (mornings.isNotEmpty()) {
            item {
                SettingsGroup("Cada mañana") {
                    mornings.takeLast(30).asReversed().forEachIndexed { index, morning ->
                        if (index > 0) RowDivider()
                        MorningRow(morning) { asking = morning }
                    }
                }
            }
            item { Note("Toca una mañana con fallos para apuntar qué pasó.") }
        }
    }

    asking?.let { morning ->
        ReasonDialog(morning, onDismiss = { asking = null }) { reason ->
            WakeLog.setReason(prefs, morning.ringAt, reason)
            asking = null
            scope.refresh()
        }
    }
}

/** Streak and the last 7 days at a glance; also the card on the home screen. */
@Composable
internal fun MorningsSummary(mornings: List<Morning>, onClick: (() -> Unit)?) {
    SettingsGroup {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = Color(0xFFFFB74D))
                Spacer(Modifier.width(8.dp))
                Text("Tus mañanas", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (onClick != null) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = muted())
                }
            }
            if (mornings.isEmpty()) {
                Text(
                    "Aquí verás cuánto tardas en levantarte, si aplazas y tu racha.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted(),
                    modifier = Modifier.padding(top = 8.dp)
                )
                return@Column
            }
            val streak = WakeLog.streak(mornings)
            val (clean, total) = WakeLog.cleanShare(mornings, days = 7)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                Text("$streak", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (streak == 1) "mañana seguida a la primera" else "mañanas seguidas a la primera",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted(),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            WeekDots(mornings, Modifier.padding(top = 12.dp))
            Text(
                "Últimos 7 días: $clean de $total a la primera",
                style = MaterialTheme.typography.bodySmall,
                color = muted(),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/** One circle per day of the last week: green at the first ring, red with trouble, empty with no alarm. */
@Composable
private fun WeekDots(mornings: List<Morning>, modifier: Modifier = Modifier) {
    val letters = mapOf(
        Calendar.MONDAY to "L", Calendar.TUESDAY to "M", Calendar.WEDNESDAY to "X", Calendar.THURSDAY to "J",
        Calendar.FRIDAY to "V", Calendar.SATURDAY to "S", Calendar.SUNDAY to "D"
    )
    val today = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (daysAgo in 6 downTo 0) {
            val day = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
            val start = day.timeInMillis
            val morning = mornings.lastOrNull { it.ringAt in start until start + 86_400_000L }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val content = LocalContentColor.current
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .then(
                            when {
                                morning == null -> Modifier.border(1.5.dp, content.copy(alpha = 0.3f), CircleShape)
                                morning.isClean -> Modifier.background(Ok, CircleShape)
                                else -> Modifier.background(MaterialTheme.colorScheme.error, CircleShape)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (morning != null) {
                        Icon(
                            if (morning.isClean) Icons.Rounded.Check else Icons.Rounded.Close,
                            contentDescription = if (morning.isClean) "A la primera" else "Con fallos",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    letters[day.get(Calendar.DAY_OF_WEEK)] ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted(),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MorningRow(morning: Morning, onAskReason: () -> Unit) {
    val dayFormat = remember { SimpleDateFormat("EEEE d · HH:mm", Spanish) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !morning.isClean, onClick = onAskReason)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(10.dp)
                .background(if (morning.isClean) Ok else MaterialTheme.colorScheme.error, CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                dayFormat.format(Date(morning.ringAt)).replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.titleSmall
            )
            val parts = buildList {
                add(morning.minutesToGetUp?.let { "en pie en $it min" } ?: "sin escanear")
                add(if (morning.snoozes == 0) "sin aplazar" else "aplazada ${morning.snoozes}×")
                if (morning.wakeChecksFailed > 0) add("volvió a sonar ${morning.wakeChecksFailed}×")
                if (morning.routineDone) add("rutina hecha")
            }
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted())
            when {
                morning.reason.isNotBlank() -> Text(
                    "Motivo: ${morning.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                !morning.isClean -> Text(
                    "Toca para apuntar qué pasó",
                    style = MaterialTheme.typography.bodySmall,
                    color = ErrorText
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReasonDialog(morning: Morning, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(morning.reason) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Qué pasó esta mañana?") },
        text = {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WakeLog.REASONS.forEach { reason ->
                        FilterChip(selected = text == reason, onClick = { text = reason }, label = { Text(reason) })
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(60) },
                    label = { Text("U otro motivo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }
        },
        confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { onSave(text) }) { Text("Guardar") } },
        dismissButton = { TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") } }
    )
}
