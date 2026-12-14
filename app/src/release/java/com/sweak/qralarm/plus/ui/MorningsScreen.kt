package com.sweak.qralarm.plus.ui

import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.AccessAlarm
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material.icons.rounded.CardGiftcard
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MilitaryTech
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.stats.Medal
import com.sweak.qralarm.plus.stats.MedalState
import com.sweak.qralarm.plus.stats.Morning
import com.sweak.qralarm.plus.stats.WakeGame
import com.sweak.qralarm.plus.stats.WakeLevel
import com.sweak.qralarm.plus.stats.WakeLog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

internal val SunGold = Color(0xFFF2B33D)

/** The mornings: how long it takes you to get up, your level, your medals, and each morning. */
@Composable
internal fun MorningsScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val mornings = remember(scope.version) { WakeLog.load(prefs) }
    val medals = remember(scope.version) { WakeGame.medals(prefs, mornings) }
    val scores = remember(mornings) { WakeGame.scores(mornings) }
    val dayStats = remember(scope.version) { com.sweak.qralarm.plus.stats.Rewards.dayStats(prefs) }
    var asking by remember { mutableStateOf<Morning?>(null) }
    var recovering by remember { mutableStateOf<Morning?>(null) }
    var showing by remember { mutableStateOf<MedalState?>(null) }

    PlusScreenScaffold("Tus mañanas", scope.back) {
        item { MorningsSummary(mornings, onClick = null) }
        item { ImprovementCard(mornings, dayStats, medals) }
        item {
            SettingsGroup("Medallas · ${medals.count { it.tier != null }} de ${medals.size}") {
                MedalGrid(medals, Modifier.padding(12.dp)) { showing = it }
            }
        }
        val notes = WakeLog.topReasons(mornings)
        if (notes.isNotEmpty()) {
            item {
                SettingsGroup("Lo que más influye (14 días)") {
                    notes.take(4).forEachIndexed { index, (reason, count) ->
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
                    val indexed = mornings.indices.toList().takeLast(30).asReversed()
                    indexed.forEachIndexed { i, index ->
                        if (i > 0) RowDivider()
                        MorningRow(mornings[index], scores[index]?.points, scores[index]?.record == true) {
                            val m = mornings[index]
                            if (WakeLog.canRecover(prefs, m)) recovering = m else asking = m
                        }
                    }
                }
            }
            item { Note("Toca una mañana para apuntar qué la marcó: verás qué te ayuda más.") }
        }
        item {
            val diary = remember(scope.version) { com.sweak.qralarm.plus.stats.MorningDiary.events(prefs).asReversed().take(40) }
            SettingsGroup {
                MoreOptions("morning_diary", "Qué pasó cada mañana (registro)", divider = false) {
                    if (diary.isEmpty()) Text("Aún no hay nada apuntado.", modifier = Modifier.padding(16.dp), color = muted())
                    diary.forEach { e ->
                        Text(
                            com.sweak.qralarm.plus.stats.MorningDiary.label(e),
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }

    recovering?.let { morning ->
        var minutes by remember { mutableStateOf((morning.snoozes + 1) * 10) }
        AlertDialog(
            onDismissRequest = { recovering = null },
            title = { Text("¿Te levantaste y no se registró?") },
            text = {
                Column {
                    Text(
                        "Si la app se reinició (una actualización, el sistema) mientras sonaba o estaba pospuesta, tu escaneo pudo perderse. " +
                            "Dinos cuándo te levantaste y la mañana cuenta. Solo ${WakeLog.RECOVER_MAX} al mes: es para un fallo, no para un día flojo.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    StepperSetting(
                        "En pie tras el primer sonido",
                        "$minutes min",
                        canDecrease = minutes > 0,
                        canIncrease = minutes < 180,
                        onDecrease = { minutes = (minutes - 1).coerceAtLeast(0) },
                        onIncrease = { minutes = (minutes + 1).coerceAtMost(180) }
                    )
                    Text("Te quedan ${WakeLog.recoveriesLeft(prefs)} este mes.", style = MaterialTheme.typography.bodySmall, color = muted())
                }
            },
            confirmButton = {
                TextButton(colors = dialogButtonColors(), onClick = {
                    WakeLog.recover(prefs, morning.ringAt, minutes)
                    com.sweak.qralarm.plus.stats.MorningDiary.log(prefs, "Mañana recuperada a mano: en pie $minutes min tras sonar")
                    recovering = null
                    scope.refresh()
                }) { Text("Recuperar mi mañana") }
            },
            dismissButton = {
                TextButton(colors = dialogButtonColors(), onClick = { asking = morning; recovering = null }) { Text("Solo poner una nota") }
            }
        )
    }

    asking?.let { morning ->
        NoteDialog(morning, onDismiss = { asking = null }) { reason ->
            WakeLog.setReason(prefs, morning.ringAt, reason)
            asking = null
            scope.refresh()
        }
    }
    showing?.let { state ->
        AlertDialog(
            onDismissRequest = { showing = null },
            icon = { MedalBadge(state, 72.dp) },
            title = { Text(state.medal.title + (state.tier?.let { " · ${it.label}" } ?: ""), textAlign = TextAlign.Center) },
            text = { Text(medalLine(state), textAlign = TextAlign.Center) },
            confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { showing = null }) { Text("Vale") } }
        )
    }
}

internal fun medalLine(state: MedalState): String {
    val next = state.next
    return state.medal.what.replaceFirstChar { it.uppercase() } + ": ${state.count}." +
        if (next != null) " Siguiente nivel: $next." else " ¡Nivel máximo!"
}

/** Your time to get up, your level and the last week, at a glance; also the card on Progreso. */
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
                Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = SunGold)
                Spacer(Modifier.width(8.dp))
                Text("Tus mañanas", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (onClick != null) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = muted())
                }
            }
            if (mornings.none { it.isUp }) {
                Text(
                    "Aquí verás cuánto tardas en levantarte, tus récords, tu nivel y tus medallas. " +
                        "Levantarte es una de las victorias del día: cada día ganado te sube de nivel.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted(),
                    modifier = Modifier.padding(top = 8.dp)
                )
                return@Column
            }
            val last = mornings.last { it.isUp }
            val average = WakeLog.averageSeconds(mornings)
            val best = WakeLog.bestSeconds(mornings)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                Text(
                    WakeLog.timeLabel(last.secondsToGetUp ?: 0),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "en pie, la última vez",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted(),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                average?.let { StatPill("Media 7", WakeLog.timeLabel(it), Modifier.weight(1f)) }
                best?.let { StatPill("Récord", WakeLog.timeLabel(it), Modifier.weight(1f)) }
                val run = WakeGame.currentRun(mornings)
                StatPill("Racha <5 min", "$run", Modifier.weight(1f))
            }
            LevelBar(WakeGame.dayLevel(com.sweak.qralarm.plus.stats.Rewards.dayStats(com.sweak.qralarm.plus.PlusPrefs(androidx.compose.ui.platform.LocalContext.current)).won), Modifier.padding(top = 14.dp))
            WeekDots(mornings, Modifier.padding(top = 14.dp))
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(LocalContentColor.current.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = muted(), maxLines = 1)
    }
}

/** Level, name and the way to the next one. */
@Composable
internal fun LevelBar(level: WakeLevel, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.MilitaryTech, contentDescription = null, tint = SunGold, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Nivel ${level.number} · ${level.name}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("${level.points} ${if (level.points == 1) "día ganado" else "días ganados"}", style = MaterialTheme.typography.labelLarge, color = SunGold)
        }
        LinearProgressIndicator(
            progress = { level.progress },
            color = SunGold,
            trackColor = LocalContentColor.current.copy(alpha = 0.15f),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp)
        )
        Text(
            (if (level.toNext == 1) "1 día ganado más" else "${level.toNext} días ganados más") + " para el nivel ${level.number + 1}",
            style = MaterialTheme.typography.labelSmall,
            color = muted(),
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

/** One circle per day of the last week, with the minutes it took; brighter gold, faster. */
@Composable
private fun WeekDots(mornings: List<Morning>, modifier: Modifier = Modifier) {
    val letters = mapOf(
        Calendar.MONDAY to "L", Calendar.TUESDAY to "M", Calendar.WEDNESDAY to "X", Calendar.THURSDAY to "J",
        Calendar.FRIDAY to "V", Calendar.SATURDAY to "S", Calendar.SUNDAY to "D"
    )
    val today = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val content = LocalContentColor.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (daysAgo in 6 downTo 0) {
            val day = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
            val start = day.timeInMillis
            val morning = mornings.lastOrNull { it.ringAt in start until start + 86_400_000L }
            val seconds = morning?.secondsToGetUp
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .then(
                            if (seconds == null) Modifier.border(1.5.dp, content.copy(alpha = 0.3f), CircleShape)
                            else Modifier.background(speedColor(seconds), CircleShape)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (seconds != null) {
                        Text(
                            if (seconds < 60) "${seconds}s" else "${seconds / 60}'",
                            color = Color(0xFF2A1A00),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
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

/** Bright gold under a minute, softer the longer it took: always a warm colour, never red. */
internal fun speedColor(seconds: Long): Color {
    val t = (seconds / 900f).coerceIn(0f, 1f)
    return lerp(Color(0xFFFFD54F), Color(0xFFB8A58A), t)
}

@Composable
internal fun MedalGrid(medals: List<MedalState>, modifier: Modifier = Modifier, onClick: (MedalState) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        medals.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { state ->
                    Column(
                        Modifier.weight(1f).clickable { onClick(state) }.padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        MedalBadge(state, 54.dp)
                        Text(
                            state.medal.title,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        if (state.next != null) {
                            LinearProgressIndicator(
                                progress = { state.progress },
                                color = SunGold,
                                trackColor = LocalContentColor.current.copy(alpha = 0.12f),
                                modifier = Modifier.padding(top = 4.dp).width(40.dp).height(3.dp)
                            )
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

internal fun medalIcon(medal: Medal): ImageVector = when (medal) {
    Medal.UP -> Icons.Rounded.WbSunny
    Medal.FAST -> Icons.Rounded.Bolt
    Medal.FLASH -> Icons.Rounded.FlashOn
    Medal.NO_SNOOZE -> Icons.Rounded.NotificationsOff
    Medal.RUN -> Icons.Rounded.LocalFireDepartment
    Medal.RECORD -> Icons.Rounded.EmojiEvents
    Medal.FULL -> Icons.Rounded.SelfImprovement
    Medal.WEEKEND -> Icons.Rounded.CalendarMonth
    Medal.SUPER_FAST -> Icons.Rounded.RocketLaunch
    Medal.AWAKE -> Icons.Rounded.Visibility
    Medal.EARLY -> Icons.Rounded.AccessAlarm
    Medal.DAWN -> Icons.Rounded.WbTwilight
    Medal.BETTER -> Icons.AutoMirrored.Rounded.TrendingUp
    Medal.MONDAY -> Icons.Rounded.Today
    Medal.PERFECT_WEEK -> Icons.Rounded.Stars
    Medal.IRON_MONTH -> Icons.Rounded.MilitaryTech
    Medal.DAYS_WON -> Icons.Rounded.Verified
    Medal.NEVER_TWICE -> Icons.Rounded.Link
    Medal.PHOENIX -> Icons.Rounded.Whatshot
    Medal.PRIZE -> Icons.Rounded.CardGiftcard
}

/** A round medal in its tier's metal; grey and faint until it is won. */
@Composable
internal fun MedalBadge(state: MedalState, size: Dp) {
    val tier = state.tier
    val base = tier?.let { Color(it.color) } ?: LocalContentColor.current.copy(alpha = 0.25f)
    Box(
        Modifier
            .size(size)
            .alpha(if (tier == null) 0.6f else 1f)
            .background(
                Brush.linearGradient(listOf(lerp(base, Color.White, 0.35f), base, lerp(base, Color.Black, 0.3f))),
                CircleShape
            )
            .border(2.dp, lerp(base, Color.White, 0.5f).copy(alpha = if (tier == null) 0.3f else 0.9f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            medalIcon(state.medal),
            contentDescription = state.medal.title,
            tint = if (tier == null) LocalContentColor.current.copy(alpha = 0.5f) else Color(0xFF2A1A00),
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

@Composable
private fun MorningRow(morning: Morning, points: Int?, record: Boolean, onNote: () -> Unit) {
    val dayFormat = remember { SimpleDateFormat("EEEE d · HH:mm", Spanish) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onNote)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(10.dp)
                .background(morning.secondsToGetUp?.let { speedColor(it) } ?: muted(), CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                dayFormat.format(Date(morning.ringAt)).replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.titleSmall
            )
            val parts = buildList {
                add(morning.secondsToGetUp?.let { "en pie en ${WakeLog.timeLabel(it)}" } ?: "sin escanear · toca si te levantaste")
                if (morning.recovered) add("recuperada")
                if (record) add("¡récord!")
                if (morning.rangAgain || morning.wakeChecksFailed > 0) add("volvió a sonar")
                if (morning.routineDone) add("rutina hecha")
            }
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted())
            if (morning.reason.isNotBlank()) {
                Text("Nota: ${morning.reason}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
        }
        if (points != null) Text("+$points", color = SunGold, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteDialog(morning: Morning, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(morning.reason) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Qué marcó esta mañana?") },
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
                    label = { Text("U otra cosa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }
        },
        confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { onSave(text) }) { Text("Guardar") } },
        dismissButton = { TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") } }
    )
}
