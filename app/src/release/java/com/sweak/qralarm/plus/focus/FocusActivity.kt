package com.sweak.qralarm.plus.focus

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Soundscape
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.FocusLog
import com.sweak.qralarm.plus.ui.FocusPlant
import com.sweak.qralarm.plus.ui.PlusActivity
import com.sweak.qralarm.plus.ui.PlusTheme
import kotlinx.coroutines.delay

/**
 * The pomodoro as a place to be in: full screen and dark, the plant growing big in the middle,
 * the time left, the one thing you are on, and the sound you chose. Nothing else to look at.
 * Leaving it does not stop the pomodoro; stopping is done from the Pomodoro screen.
 */
class FocusActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            PlusTheme {
                Focus(
                    onLeave = { finish() },
                    onStop = {
                        startActivity(
                            Intent(this, PlusActivity::class.java)
                                .putExtra(PlusActivity.EXTRA_OPEN, "focus")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        )
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        fun launch(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(context, FocusActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }
    }
}

private val Leaf = Color(0xFF7FD8A0)
private val Ink = Color(0xFFF2F0E8)
private val Bloom = Color(0xFFFFC94D)

@Composable
private fun Focus(onLeave: () -> Unit, onStop: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            if (Pomodoro.isRunning(prefs) && Pomodoro.remainingMs(prefs, now) == 0L) Pomodoro.checkDue(context)
            tick++
            delay(1_000)
        }
    }
    val phase = remember(tick) { prefs.focusPhase }
    if (phase == Pomodoro.IDLE) {
        LaunchedEffect(Unit) { onLeave() }
        return
    }
    val remaining = Pomodoro.remainingMs(prefs, now)
    val progress = (1f - remaining.toFloat() / Pomodoro.phaseLengthMs(prefs)).coerceIn(0f, 1f)
    val grownToday = remember(tick / 30) { FocusLog.doneOn(FocusLog.load(prefs), DayPlans.dayKey(prefs)).size }
    val focusing = phase == Pomodoro.FOCUS

    val glow = rememberInfiniteTransition(label = "glow")
    val pulse by glow.animateFloat(0.85f, 1f, infiniteRepeatable(tween(4_000, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1F18), Color(0xFF06100D), Color(0xFF030605))))
                drawCircle(
                    Brush.radialGradient(
                        listOf((if (focusing) Leaf else Bloom).copy(alpha = 0.16f * pulse), Color.Transparent),
                        center = Offset(size.width / 2, size.height * 0.42f),
                        radius = size.width * 0.8f
                    ),
                    radius = size.width * 0.8f,
                    center = Offset(size.width / 2, size.height * 0.42f)
                )
            }
    ) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onLeave) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Salir", tint = Ink.copy(alpha = 0.6f)) }
                Spacer(Modifier.weight(1f))
                if (focusing) SoundMenu(prefs)
            }
            Spacer(Modifier.weight(0.4f))
            Text(
                if (focusing) "Pomodoro ${prefs.focusRound} de ${prefs.focusRoundsBeforeLong}" else "¡Ha florecido!",
                style = MaterialTheme.typography.titleMedium,
                color = if (focusing) Ink.copy(alpha = 0.6f) else Bloom
            )
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val inset = 6.dp.toPx()
                    drawCircle(Ink.copy(alpha = 0.06f), style = Stroke(4.dp.toPx()), radius = size.minDimension / 2 - inset)
                    drawArc(
                        (if (focusing) Leaf else Bloom).copy(alpha = 0.8f), -90f, 360f * progress, false,
                        topLeft = Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                        style = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                FocusPlant(
                    if (focusing) progress else 1f,
                    Modifier.size(220.dp),
                    variant = if (focusing) grownToday else (grownToday - 1).coerceAtLeast(0),
                    alive = true
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(clock(remaining), fontSize = 64.sp, fontWeight = FontWeight.Light, color = Ink)
            Text(
                if (focusing) prefs.focusTask.ifBlank { "Una sola cosa. Sin el móvil." }
                else if (Pomodoro.isLongBreak(prefs)) "Descanso largo: sal a caminar o estírate."
                else "Descanso: levántate, bebe agua y mira lejos.",
                style = MaterialTheme.typography.titleLarge,
                color = Ink.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp)
            )
            if (grownToday > 0) {
                Text(
                    "Hoy: $grownToday ${if (grownToday == 1) "flor" else "flores"} de ${prefs.focusDailyGoal}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Bloom.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            if (focusing) {
                Text(
                    "Si dejas el móvil boca abajo, mejor. Esta pantalla se queda encendida.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.copy(alpha = 0.35f),
                    textAlign = TextAlign.Center
                )
                TextButton(onClick = onStop) { Text("Necesito parar", color = Ink.copy(alpha = 0.4f)) }
            } else {
                Button(
                    onClick = { Pomodoro.start(context, prefs.focusTask, prefs.focusGoalId); tick++ },
                    colors = ButtonDefaults.buttonColors(containerColor = Leaf, contentColor = Color(0xFF0B1F18)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().height(58.dp)
                ) { Text("Plantar la siguiente", style = MaterialTheme.typography.titleMedium) }
                TextButton(onClick = { Pomodoro.endBreak(context); onLeave() }) { Text("Terminar por ahora", color = Ink.copy(alpha = 0.6f)) }
            }
        }
    }
}

@Composable
private fun SoundMenu(prefs: PlusPrefs) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(false) }
    var current by remember { mutableIntStateOf(prefs.focusAmbient) }
    Box {
        TextButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Leaf, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(Soundscape.Ambient.entries.getOrElse(current) { Soundscape.Ambient.NONE }.label, color = Leaf)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Soundscape.Ambient.entries.filter { it != Soundscape.Ambient.SONG || prefs.practiceSong != null }.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label, fontWeight = if (option.ordinal == current) FontWeight.Bold else FontWeight.Normal) },
                    onClick = {
                        open = false
                        current = option.ordinal
                        prefs.focusAmbient = option.ordinal
                        Soundscape.startAmbient(context, option, prefs.practiceSong)
                    }
                )
            }
        }
    }
}

private fun clock(ms: Long): String {
    val s = (ms + 999) / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
