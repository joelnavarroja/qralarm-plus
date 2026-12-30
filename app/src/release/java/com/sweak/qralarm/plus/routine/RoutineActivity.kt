package com.sweak.qralarm.plus.routine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material3.LocalContentColor
import com.sweak.qralarm.plus.ui.CreedEditor
import com.sweak.qralarm.plus.mind.CreedPart
import com.sweak.qralarm.plus.mind.Creed
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.ui.GoalsEditor
import com.sweak.qralarm.plus.ui.SettingsGroup
import com.sweak.qralarm.plus.ui.dialogButtonColors
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.scan.CodeScanActivity
import kotlinx.coroutines.delay

/** Full-screen view of the current routine step, with a big "Hecho" button. */
class RoutineActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        setContent {
            PlusTheme {
                Surface(color = androidx.compose.ui.graphics.Color.Transparent) {
                    RoutineScreen(onClose = { finish() })
                }
            }
        }
    }
}

@Composable
private fun RoutineScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val version by RoutineEngine.version.collectAsState()
    var snapshot by remember { mutableStateOf(RoutineEngine.snapshot(context)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirmStop by remember { mutableStateOf(false) }
    val scanLauncher = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { code ->
        if (code != null) RoutineEngine.next(context, scanned = true)
    }

    LaunchedEffect(version) { snapshot = RoutineEngine.snapshot(context) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            snapshot = RoutineEngine.snapshot(context)
            delay(1_000)
        }
    }

    val step = snapshot.step
    if (!snapshot.active || step == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val isLast = snapshot.index == snapshot.total - 1

    if (snapshot.paused) {
        PausedStep(snapshot, step, onStop = { confirmStop = true })
    } else if (snapshot.waitUntil > 0) {
        WaitingStep(snapshot, step, onClose = onClose, onStop = { confirmStop = true })
    } else if (step.isMove) {
        MoveStep(snapshot, step, now, onStop = { confirmStop = true })
    } else if (step.mode == StepMode.AWAY) {
        AwayStep(snapshot, step, now, onClose = onClose, onStop = { confirmStop = true })
    } else if (step.mode == StepMode.PLAN) {
        PlanStep(snapshot, step, isLast, onStop = { confirmStop = true })
    } else if (step.mode == StepMode.CREED) {
        CreedStep(snapshot, step, isLast, onStop = { confirmStop = true })
    } else Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Paso ${snapshot.index + 1} de ${snapshot.total}",
                style = MaterialTheme.typography.labelLarge
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (snapshot.index + 1f) / snapshot.total },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(40.dp))
            Text(
                step.title,
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            if (step.instructions.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    step.instructions,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
            }
        }

        if (snapshot.endsAt > 0) {
            val remaining = ((snapshot.endsAt - now) / 1000).coerceAtLeast(0)
            if (step.isScan) {
                Text(
                    "Escanéalo antes de que vuelva a sonar la alarma",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
            }
            Text(
                "%d:%02d".format(remaining / 60, remaining % 60),
                fontSize = 72.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Light
            )
            if (step.mode == StepMode.TIMER) {
                // Short on time? The same step, shorter: what counts is doing it.
                var chosen by remember(step.id) { mutableStateOf(step.minutes) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    (listOf(5, 10) + step.minutes).distinct().sorted().forEach { m ->
                        androidx.compose.material3.FilterChip(
                            selected = chosen == m,
                            onClick = { chosen = m; RoutineEngine.setDuration(context, m) },
                            label = { Text(if (m == 5) "Exprés 5 min" else "$m min") }
                        )
                    }
                }
            }
        } else if (step.isScan) {
            Text(
                "Ve hasta el código y escanéalo para seguir",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        } else {
            Text(
                "Cuando acabes, pulsa «${if (isLast) "Terminar" else "Hecho"}»",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (step.mediaLink.isNotBlank()) {
                val guide = com.sweak.qralarm.plus.mind.Guide.of(step.mediaLink)
                OutlinedButton(
                    onClick = {
                        if (guide != null) {
                            com.sweak.qralarm.plus.mind.PracticeActivity.launch(context, guide, ((snapshot.endsAt - System.currentTimeMillis()) / 60_000L).toInt().takeIf { it > 0 })
                        } else if (StepPlayer.isLocal(step.mediaLink)) {
                            StepPlayer.play(context, step.mediaLink, step.volumePercent)
                        } else runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(step.mediaLink.trim()))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        when {
                            guide != null -> "Abrir: ${guide.title}"
                            StepPlayer.isLocal(step.mediaLink) -> "Música: ${step.mediaName.ifBlank { "tu canción" }}"
                            else -> "Abrir la música"
                        },
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            Button(
                onClick = {
                    if (step.isScan) scanLauncher.launch(step.code to "Escanea: ${step.title}")
                    else RoutineEngine.next(context)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
            ) {
                Text(
                    when {
                        step.isScan -> "Escanear código"
                        isLast -> "Terminar"
                        else -> "Hecho"
                    },
                    fontSize = 24.sp
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (snapshot.canPause) {
                    OutlinedButton(onClick = { RoutineEngine.pause(context) }) { Text("Pausar") }
                }
                if (snapshot.canStop) {
                    TextButton(colors = dialogButtonColors(), onClick = { confirmStop = true }) { Text("Parar rutina") }
                }
            }
            if (!snapshot.canStop) {
                Text("No se puede parar hasta escanear los códigos.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("¿Parar la rutina?") },
            text = {
                Text(
                    if (stopIsAlmost(snapshot.index, snapshot.total)) "Solo te falta «${step.title}»: contará como casi, la mitad de una victoria."
                    else "Se cancela lo que queda de la rutina de hoy."
                )
            },
            confirmButton = {
                TextButton(colors = dialogButtonColors(), onClick = {
                    confirmStop = false
                    RoutineEngine.stop(context)
                }) { Text("Parar") }
            },
            dismissButton = {
                TextButton(colors = dialogButtonColors(), onClick = { confirmStop = false }) { Text("Seguir") }
            }
        )
    }
}

/** A step that writes the day plan: tomorrow's goals at night, today's in the morning. */
@Composable
private fun PlanStep(snapshot: RoutineEngine.Snapshot, step: RoutineStep, isLast: Boolean, onStop: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val day = remember(step.id) { DayPlans.dayKey(prefs, if (snapshot.kind == RoutineKind.NIGHT) 1 else 0) }
    var hasGoal by remember(day) { mutableStateOf(DayPlans.get(prefs, day).written.isNotEmpty()) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Paso ${snapshot.index + 1} de ${snapshot.total}", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(progress = { (snapshot.index + 1f) / snapshot.total }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(28.dp))
        Text(step.title, fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (step.instructions.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(step.instructions, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(20.dp))
        SettingsGroup {
            GoalsEditor(day = day, showDone = false, onChange = { plan -> hasGoal = plan.written.isNotEmpty() })
        }
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = { RoutineEngine.next(context) },
            enabled = hasGoal,
            modifier = Modifier.fillMaxWidth().height(72.dp)
        ) { Text(if (isLast) "Terminar" else "Hecho", fontSize = 24.sp) }
        if (!hasGoal) {
            Spacer(Modifier.height(8.dp))
            Text("Escribe al menos uno para seguir.", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        if (snapshot.canStop) {
            TextButton(colors = dialogButtonColors(), onClick = onStop) { Text("Parar rutina") }
        } else {
            Text("No se puede parar hasta escanear los códigos.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** "Mi código": principles, given word and this year's testament, to read and retouch. */
@Composable
private fun CreedStep(snapshot: RoutineEngine.Snapshot, step: RoutineStep, isLast: Boolean, onStop: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val empty = remember { Creed.isEmpty(prefs) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Paso ${snapshot.index + 1} de ${snapshot.total}", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(progress = { (snapshot.index + 1f) / snapshot.total }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(28.dp))
        Text(step.title, fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(
            if (empty) "Escríbelo por primera vez: queda guardado para siempre, con cada versión." else step.instructions,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        CreedPart.entries.forEach { part ->
            if (part == CreedPart.WORD) {
                com.sweak.qralarm.plus.ui.WordBlock()
            } else {
                SettingsGroup(if (part == CreedPart.TESTAMENT) null else part.title) {
                    CreedEditor(part)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                Creed.markRead(prefs)
                RoutineEngine.next(context)
            },
            modifier = Modifier.fillMaxWidth().height(72.dp)
        ) { Text(if (isLast) "Terminar" else "Hecho", fontSize = 24.sp) }
        Spacer(Modifier.height(8.dp))
        if (snapshot.canStop) {
            TextButton(colors = dialogButtonColors(), onClick = onStop) { Text("Parar rutina") }
        } else {
            Text("No se puede parar hasta escanear los códigos.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * Out (the gym): first «Me voy», and once gone «Ya he vuelto», so a stray tap on the way out does
 * not skip it. The routine waits without a clock and carries on when you are back.
 */
@Composable
private fun AwayStep(snapshot: RoutineEngine.Snapshot, step: RoutineStep, now: Long, onClose: () -> Unit, onStop: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val next = remember(snapshot.index) { RoutineEngine.nextTitle(context) }
    val gone = isGone(prefs.routineTouchedAt, prefs.routineAwayAt, now)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Paso ${snapshot.index + 1} de ${snapshot.total}", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(progress = { (snapshot.index + 1f) / snapshot.total }, modifier = Modifier.fillMaxWidth())
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            androidx.compose.material3.Icon(
                Icons.AutoMirrored.Rounded.DirectionsRun,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(72.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(step.title, fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Text(
                if (gone) "Tu rutina te espera." else step.instructions.ifBlank { "La rutina te espera aquí." },
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            if (next != null) {
                Spacer(Modifier.height(24.dp))
                Text(
                    "Al volver: $next",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .background(LocalContentColor.current.copy(alpha = 0.10f), RoundedCornerShape(50))
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        }
        Button(
            onClick = {
                if (gone) RoutineEngine.next(context) else {
                    prefs.routineAwayAt = System.currentTimeMillis()
                    onClose()
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
        ) { Text(if (gone) "Ya he vuelto" else "Me voy", fontSize = 24.sp) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!gone) TextButton(colors = dialogButtonColors(), onClick = { RoutineEngine.next(context) }) { Text("Hoy no toca") }
            if (snapshot.canStop) TextButton(colors = dialogButtonColors(), onClick = onStop) { Text("Parar rutina") }
        }
    }
}

/** A night step waiting for its time: nothing to do until then. */
@Composable
private fun WaitingStep(snapshot: RoutineEngine.Snapshot, step: RoutineStep, onClose: () -> Unit, onStop: () -> Unit) {
    val context = LocalContext.current
    val time = remember(snapshot.waitUntil) {
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(snapshot.waitUntil))
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Paso ${snapshot.index + 1} de ${snapshot.total}", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { snapshot.index.toFloat() / snapshot.total }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(56.dp))
            Text("A las $time", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
            Spacer(Modifier.height(8.dp))
            Text(step.title, fontSize = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Text(
                "Hasta entonces, a tu aire. Te aviso a su hora.",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(64.dp)) { Text("Vale", fontSize = 24.sp) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { RoutineEngine.next(context) }, modifier = Modifier.fillMaxWidth()) { Text("Empezar ya") }
            Spacer(Modifier.height(8.dp))
            if (snapshot.canStop) TextButton(colors = dialogButtonColors(), onClick = onStop) { Text("Parar rutina") }
        }
    }
}

/** The routine on hold: where it stopped, and how to carry on. */
@Composable
private fun PausedStep(snapshot: RoutineEngine.Snapshot, step: RoutineStep, onStop: () -> Unit) {
    val context = LocalContext.current
    val left = snapshot.pausedLeft / 1000
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Paso ${snapshot.index + 1} de ${snapshot.total}", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { (snapshot.index + 1f) / snapshot.total }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(56.dp))
            Text("En pausa", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
            Spacer(Modifier.height(8.dp))
            Text(step.title, fontSize = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (left > 0) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "%d:%02d".format(left / 60, left % 60),
                    fontSize = 56.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Light
                )
                Text("por delante cuando sigas", style = MaterialTheme.typography.bodyMedium)
            }
            if (snapshot.pauseEndsAt > 0) {
                val time = remember(snapshot.pauseEndsAt) {
                    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(snapshot.pauseEndsAt))
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "Aún queda un código por escanear: sigue sola a las $time.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Button(onClick = { RoutineEngine.resume(context) }, modifier = Modifier.fillMaxWidth().height(72.dp)) {
                Text("Seguir", fontSize = 24.sp)
            }
            Spacer(Modifier.height(8.dp))
            if (snapshot.canStop) TextButton(colors = dialogButtonColors(), onClick = onStop) { Text("Parar rutina") }
        }
    }
}

/** An exercise the phone counts by itself, in silence: the step passes when it is done. */
@Composable
private fun MoveStep(snapshot: RoutineEngine.Snapshot, step: RoutineStep, now: Long, onStop: () -> Unit) {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val exercise = Exercise.of(step.exercise)
    val camera = exercise == Exercise.PUSHUPS || exercise == Exercise.HAMSTRINGS
    var count by androidx.compose.runtime.saveable.rememberSaveable(step.id) { mutableStateOf(0) }
    var available by remember(step.id) { mutableStateOf(true) }
    var phase by remember(step.id) { mutableStateOf(SquatDetector.Phase.STILL) }
    val nudge = remember(step.id) { MoveNudge(context, step) }
    fun rep() {
        if (count >= step.reps) return
        count++
        view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
        nudge.onRep()
        if (count == step.reps) {
            nudge.stop()
            RoutineEngine.next(context, scanned = true)
        }
    }
    androidx.compose.runtime.DisposableEffect(step.id) {
        val counter = if (camera) null else MoveCounter(context, exercise, onPhase = { phase = it }) { rep() }
        available = counter?.available ?: true
        counter?.start()
        if (available) nudge.play()
        onDispose {
            counter?.stop()
            nudge.stop()
        }
    }
    val bounce by androidx.compose.animation.core.animateFloatAsState(
        if (count % 2 == 0) 1f else 1.12f,
        androidx.compose.animation.core.spring(dampingRatio = 0.4f),
        label = "rep"
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .then(if (camera) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Paso ${snapshot.index + 1} de ${snapshot.total}", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { (snapshot.index + 1f) / snapshot.total }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(if (camera) 8.dp else 32.dp))
            Text(step.title, fontSize = 36.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(step.instructions.ifBlank { exercise.how }, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "$count",
                fontSize = if (camera) 50.sp else 120.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.graphicsLayer(scaleX = bounce, scaleY = bounce)
            )
            Text("de ${step.reps} ${exercise.unit}", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { (count.toFloat() / step.reps).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(10.dp)
            )
            if (exercise == Exercise.SQUATS && available) {
                Spacer(Modifier.height(12.dp))
                com.sweak.qralarm.plus.wake.SquatPhase(phase, large = true)
            }
            if (snapshot.endsAt > 0) {
                val remaining = ((snapshot.endsAt - now) / 1000).coerceAtLeast(0)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Antes de que vuelva a sonar: %d:%02d".format(remaining / 60, remaining % 60),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (camera) {
                androidx.compose.runtime.key(step.id) {
                    com.sweak.qralarm.plus.vision.ExerciseCamera(
                        exercise = com.sweak.qralarm.plus.vision.AiExercise.of(exercise.key),
                        count = count,
                        target = step.reps,
                        onRep = { rep() },
                        onSkip = { nudge.stop(); RoutineEngine.next(context, scanned = true) }
                    )
                }
            } else if (!available) {
                Text("Este móvil no tiene el sensor para contarlas: hazlas y pulsa «Hecho».", textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { RoutineEngine.next(context, scanned = true) }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                    Text("Hecho", fontSize = 22.sp)
                }
            } else {
                Text(
                    if (step.nudge || StepPlayer.isLocal(step.mediaLink)) "Suena hasta que empiezas: mientras las haces, silencio y una vibración por cada una."
                    else "Sin ruido: solo una vibración corta por cada una.",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (snapshot.canPause) OutlinedButton(onClick = { RoutineEngine.pause(context) }) { Text("Pausar") }
                if (snapshot.canStop) TextButton(colors = dialogButtonColors(), onClick = onStop) { Text("Parar rutina") }
            }
        }
    }
}
