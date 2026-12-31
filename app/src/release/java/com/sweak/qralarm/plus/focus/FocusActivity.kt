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
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.sweak.qralarm.plus.plan.Goal
import com.sweak.qralarm.plus.plan.SubStep
import com.sweak.qralarm.plus.stats.FocusLog
import com.sweak.qralarm.plus.ui.FocusPlant
import com.sweak.qralarm.plus.ui.PlusActivity
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.StepList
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

    override fun onResume() {
        super.onResume()
        visible = true
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }

    companion object {
        /** On screen now: a phase ending here gets a soft bowl, not an alarm over it. */
        @Volatile var visible = false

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
private val Firefly = Color(0xFFE8FF9A)

/** Night forest while focusing, warm dusk while resting. */
private val FocusSky = listOf(Color(0xFF0B1A2C), Color(0xFF0A2420), Color(0xFF04100C))
private val BreakSky = listOf(Color(0xFF2A1838), Color(0xFF5A2D3C), Color(0xFF1C0F16))

/** Fixed little lights: (x, y, speed, phase), so they never jump between frames. */
private val Lights = List(28) { i ->
    val r = java.util.Random(i * 7919L)
    floatArrayOf(r.nextFloat(), 0.15f + r.nextFloat() * 0.7f, 0.3f + r.nextFloat() * 0.7f, r.nextFloat() * 6.28f)
}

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
    // Seconds since the screen opened, every frame: read only while drawing, so only the sky redraws.
    val time = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = androidx.compose.runtime.withFrameNanos { it }
        while (true) androidx.compose.runtime.withFrameNanos { time.floatValue = (it - start) / 1e9f }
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
    val accent = if (focusing) Leaf else Bloom
    var ticks by remember { mutableIntStateOf(0) }
    val taskOpen = remember(tick / 5, ticks) { Pomodoro.isTaskOpen(prefs) }
    // With steps to tick, the plant makes room for them.
    val stepped = remember(tick / 5, ticks) { Pomodoro.task(prefs)?.takeIf { it.steps.isNotEmpty() && !it.done } }
    val dialSize = if (stepped == null) 300.dp
    else (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.24f).coerceIn(110f, 220f).dp

    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { sky(focusing, progress, time.floatValue) }
    ) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onLeave) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Salir", tint = Ink.copy(alpha = 0.6f)) }
                Spacer(Modifier.weight(1f))
                Pill(
                    if (focusing) "ENFOQUE · ${prefs.focusRound} de ${prefs.focusRoundsBeforeLong}"
                    else if (Pomodoro.isLongBreak(prefs)) "DESCANSO LARGO" else "DESCANSO",
                    accent
                )
                Spacer(Modifier.weight(1f))
                if (focusing) SoundMenu(prefs) else Spacer(Modifier.size(48.dp))
            }
            if (stepped == null) Spacer(Modifier.weight(0.35f))
            Box(Modifier.size(dialSize), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { dial(progress, accent) }
                FocusPlant(
                    if (focusing) progress else 1f,
                    Modifier.size(dialSize * 2 / 3),
                    variant = if (focusing) grownToday else (grownToday - 1).coerceAtLeast(0),
                    alive = true
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                clock(remaining),
                fontSize = if (stepped == null) 76.sp else 56.sp,
                fontWeight = FontWeight.Thin,
                color = Ink,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
            )
            Text(
                if (focusing) (if (progress < 0.86f) "para que florezca" else "ya asoma la flor…")
                else "¡Ha florecido! +1 flor en tu jardín",
                style = MaterialTheme.typography.bodyMedium,
                color = accent.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(if (stepped == null) 18.dp else 12.dp))
            // The card takes the room left and scrolls inside: the buttons below never leave the screen.
            Box(if (stepped == null) Modifier else Modifier.weight(1f)) { TaskCard(
                label = if (focusing) "AHORA MISMO" else "AHORA",
                text = if (focusing) prefs.focusTask.ifBlank { "Una sola cosa. Sin el móvil." }
                else if (Pomodoro.isLongBreak(prefs)) "Sal a caminar o estírate: te lo has ganado."
                else "Levántate, bebe agua y mira lejos.",
                accent = accent,
                done = if (taskOpen) ({ com.sweak.qralarm.plus.alert.AlarmLike.silence(context); Pomodoro.markTaskDone(context); ticks++ }) else null,
                stepped = stepped,
                stepsTitle = if (focusing) null else prefs.focusTask,
                onStep = { step, done ->
                    com.sweak.qralarm.plus.alert.AlarmLike.silence(context)
                    Pomodoro.tickStep(context, step.id, done)
                    ticks++
                }
            ) }
            if (stepped == null) Spacer(Modifier.weight(1f)) else Spacer(Modifier.height(10.dp))
            Garden(grownToday, prefs.focusDailyGoal)
            Spacer(Modifier.height(14.dp))
            if (focusing) {
                var confirming by remember { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onStop) { Text("Necesito parar", color = Ink.copy(alpha = 0.4f)) }
                    TextButton(onClick = { confirming = true }) { Text("Ya está, cuéntala", color = Leaf.copy(alpha = 0.8f)) }
                }
                if (confirming) {
                    val done = ((Pomodoro.phaseLengthMs(prefs) - remaining) / 60_000L).toInt()
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { confirming = false },
                        title = { Text("¿Contarla como hecha?") },
                        text = {
                            Text(
                                "Llevas $done min. Solo si de verdad has estado concentrado y has terminado lo que tocaba: " +
                                    "cuenta como flor, marcada como «contada a mano»."
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = { confirming = false; Pomodoro.finishNow(context); tick++ }) { Text("Sí, me lo he ganado") }
                        },
                        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Sigo") } }
                    )
                }
            } else {
                Button(
                    onClick = { com.sweak.qralarm.plus.alert.AlarmLike.silence(context); Pomodoro.start(context, prefs.focusTask, prefs.focusGoalId); tick++ },
                    colors = ButtonDefaults.buttonColors(containerColor = Leaf, contentColor = Color(0xFF0B1F18)),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().height(58.dp)
                ) { Text("Plantar la siguiente", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                TextButton(onClick = { com.sweak.qralarm.plus.alert.AlarmLike.silence(context); Pomodoro.endBreak(context); onLeave() }) { Text("Terminar por ahora", color = Ink.copy(alpha = 0.6f)) }
            }
        }
    }
}

/** The sky, two hills and the fireflies (petals while resting), more of them as the plant grows. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.sky(focusing: Boolean, progress: Float, t: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(if (focusing) FocusSky else BreakSky))
    val glow = if (focusing) Leaf else Bloom
    val breathe = 0.85f + 0.15f * kotlin.math.sin(t * 2 * Math.PI.toFloat() / 8f)
    drawCircle(
        Brush.radialGradient(listOf(glow.copy(alpha = 0.18f * breathe), Color.Transparent), center = Offset(w / 2, h * 0.36f), radius = w * 0.85f),
        radius = w * 0.85f, center = Offset(w / 2, h * 0.36f)
    )
    // Hills at the bottom, the far one lighter.
    val far = androidx.compose.ui.graphics.Path().apply {
        moveTo(0f, h * 0.86f)
        cubicTo(w * 0.25f, h * 0.80f, w * 0.55f, h * 0.90f, w, h * 0.82f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    val near = androidx.compose.ui.graphics.Path().apply {
        moveTo(0f, h * 0.93f)
        cubicTo(w * 0.35f, h * 0.88f, w * 0.7f, h * 0.97f, w, h * 0.91f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(far, Color.Black.copy(alpha = 0.25f))
    drawPath(near, Color.Black.copy(alpha = 0.45f))
    val count = if (focusing) 6 + (progress * 22).toInt() else Lights.size
    for (i in 0 until count) {
        val (x0, y0, speed, ph) = Lights[i]
        val x = (x0 * w + kotlin.math.sin(t * 0.3f * speed + ph) * w * 0.04f)
        val y = if (focusing) y0 * h + kotlin.math.cos(t * 0.25f * speed + ph) * h * 0.02f
        else ((y0 + t * 0.03f * speed) % 1f) * h // petals drift down
        val twinkle = 0.35f + 0.65f * ((kotlin.math.sin(t * 1.7f * speed + ph) + 1f) / 2f)
        val color = if (focusing) Firefly else listOf(Bloom, Color(0xFFFF8FA3), Color(0xFFFFB27A))[i % 3]
        val r = (if (focusing) 2.2f else 3.2f) * density
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.5f * twinkle), Color.Transparent), center = Offset(x, y), radius = r * 5),
            radius = r * 5, center = Offset(x, y)
        )
        drawCircle(color.copy(alpha = 0.9f * twinkle), r, Offset(x, y))
    }
}

/** A watch dial: 60 marks that light up as time passes, with a glowing head. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.dial(progress: Float, accent: Color) {
    val c = Offset(size.width / 2, size.height / 2)
    val outer = size.minDimension / 2 - 4.dp.toPx()
    val lit = (progress * 60).toInt()
    for (i in 0 until 60) {
        val major = i % 5 == 0
        val len = (if (major) 14 else 8).dp.toPx()
        val a = Math.toRadians(i * 6.0 - 90).toFloat()
        val dir = Offset(kotlin.math.cos(a), kotlin.math.sin(a))
        drawLine(
            if (i < lit) accent.copy(alpha = if (major) 1f else 0.8f) else Ink.copy(alpha = if (major) 0.22f else 0.1f),
            c + dir * (outer - len), c + dir * outer,
            strokeWidth = (if (major) 3 else 2).dp.toPx(), cap = StrokeCap.Round
        )
    }
    val a = Math.toRadians(progress * 360.0 - 90).toFloat()
    val head = c + Offset(kotlin.math.cos(a), kotlin.math.sin(a)) * (outer - 7.dp.toPx())
    drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.7f), Color.Transparent), center = head, radius = 18.dp.toPx()), 18.dp.toPx(), head)
    drawCircle(Ink, 4.dp.toPx(), head)
}

@Composable
private fun Pill(text: String, accent: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.5.sp,
        color = accent,
        modifier = Modifier
            .background(accent.copy(alpha = 0.12f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp)
    )
}

@Composable
private fun TaskCard(
    label: String,
    text: String,
    accent: Color,
    done: (() -> Unit)?,
    stepped: Goal?,
    /** Whose steps they are, when [text] is about something else (the rest). */
    stepsTitle: String?,
    onStep: (SubStep, Boolean) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Ink.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
            .border(1.dp, Ink.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row {
            Text(label, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.5.sp, color = Ink.copy(alpha = 0.45f), modifier = Modifier.weight(1f))
            if (stepped != null) Text(
                "${stepped.steps.count { it.done }} de ${stepped.steps.size} pasos",
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
        }
        Text(
            text,
            style = if (stepped == null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            color = Ink,
            modifier = Modifier.padding(top = 4.dp)
        )
        if (stepped != null) {
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f, fill = false).padding(top = 4.dp).verticalScroll(scroll)) {
                if (!stepsTitle.isNullOrBlank()) Text(
                    stepsTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = Ink.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 6.dp)
                )
                StepList(stepped, ink = Ink, accent = accent, follow = true, onTick = onStep)
            }
        }
        if (done != null) {
            TextButton(onClick = done, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text("✓  ¡Lo he terminado!", color = accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Today's garden: one pot per pomodoro of the daily goal, in flower once grown. */
@Composable
private fun Garden(grown: Int, goal: Int) {
    val pots = maxOf(goal, grown).coerceIn(1, 8)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            repeat(pots) { i ->
                FocusPlant(
                    if (i < grown) 1f else 0f,
                    Modifier.size(34.dp).alpha(if (i < grown) 1f else 0.35f),
                    variant = i,
                    empty = i >= grown
                )
            }
        }
        Text(
            if (grown == 0) "Tu jardín de hoy: planta la primera" else "Tu jardín de hoy · $grown de $goal",
            style = MaterialTheme.typography.labelMedium,
            color = Ink.copy(alpha = 0.5f),
            modifier = Modifier.padding(top = 4.dp)
        )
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
