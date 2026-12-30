package com.sweak.qralarm.plus.wake

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.routine.Exercise
import com.sweak.qralarm.plus.routine.MoveCounter
import com.sweak.qralarm.plus.scan.CodeScanActivity
import com.sweak.qralarm.plus.ui.PlusTheme
import kotlinx.coroutines.delay

/** The wake-up challenges, full screen over the lock screen. Back does nothing: finish them. */
class WakeMissionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
        setContent { PlusTheme { MissionScreen(onClose = { finish() }) } }
    }
}

private val Hot = Color(0xFFFF6B3D)
private val Done = Color(0xFF5BD68A)

@Composable
private fun MissionScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val prefs = remember { PlusPrefs(context) }
    val version by WakeMission.version.collectAsState()
    if (version < 0) return // read it: every change redraws with fresh prefs

    val squatsNeeded = WakeMission.squatsNeeded(prefs)
    val squats = prefs.missionSquatsDone.coerceAtMost(squatsNeeded)
    val pushupsNeeded = WakeMission.pushupsNeeded(prefs)
    val hamstringsNeeded = WakeMission.hamstringsNeeded(prefs)
    val pushups = prefs.missionPushupsDone.coerceAtMost(pushupsNeeded)
    val hamstrings = prefs.missionHamstringsDone.coerceAtMost(hamstringsNeeded)
    val lightNeeded = prefs.missionLight
    val waterNeeded = WakeMission.waterNeeded(prefs)
    val active = prefs.missionSince > 0
    val quietLeft = WakeMission.quietLeft()
    var lux by remember { mutableFloatStateOf(-1f) }
    var noCounter by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf(com.sweak.qralarm.plus.routine.SquatDetector.Phase.STILL) }
    var reading by remember { mutableStateOf(false) }
    // The glass: «Empezar» gives 20 s to drink it before «Me lo he bebido» unlocks.
    var glassLeft by remember { mutableStateOf(-1) }
    // Cold water with no washbasin code: 30 s to go and do it, then «Me la he lavado».
    var waterLeft by remember { mutableStateOf(-1) }
    LaunchedEffect(waterLeft > 0) {
        while (waterLeft > 0) { delay(1_000); waterLeft-- }
    }
    LaunchedEffect(glassLeft > 0) {
        while (glassLeft > 0) { delay(1_000); glassLeft-- }
    }

    // Finished (or given up): a moment to see it, then on with the morning.
    LaunchedEffect(active) {
        if (!active) {
            delay(1_800)
            onClose()
        }
    }

    // Squats: counted all the time the screen is open (only a real squat counts).
    DisposableEffect(squatsNeeded) {
        if (squatsNeeded <= 0 || prefs.missionSquatsDone >= squatsNeeded) return@DisposableEffect onDispose { }
        val base = prefs.missionSquatsDone
        val counter = MoveCounter(context, Exercise.SQUATS, onPhase = { phase = it }) { n ->
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            WakeMission.onSquats(context, base + n)
        }
        if (!counter.available) {
            noCounter = true
            WakeMission.skipSquats(context)
        } else counter.start()
        onDispose { counter.stop() }
    }

    // Light: the light sensor must see real light for two seconds.
    DisposableEffect(lightNeeded) {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_LIGHT)
        if (!lightNeeded || prefs.missionLightDone) return@DisposableEffect onDispose { }
        if (manager == null || sensor == null) {
            WakeMission.onLight(context) // no sensor: cannot be checked
            return@DisposableEffect onDispose { }
        }
        // The sensor only reports changes: a steady bright light is checked again 2 s later.
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val stillBright = Runnable { if (lux >= WakeMission.LIGHT_LUX) WakeMission.onLight(context) }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val was = lux >= WakeMission.LIGHT_LUX
                lux = event.values[0]
                val bright = lux >= WakeMission.LIGHT_LUX
                if (bright && !was) handler.postDelayed(stillBright, 2_000L)
                if (!bright) handler.removeCallbacks(stillBright)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        onDispose {
            handler.removeCallbacks(stillBright)
            manager.unregisterListener(listener)
        }
    }

    val scan = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { code ->
        if (code != null) WakeMission.onWater(context)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2A0A12), Color(0xFF120612))))
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                if (active) "Aún no está apagada" else "¡Ya estás despierto!",
                color = if (active) Hot else Done,
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (active) "Haz los retos y se calla. Cada uno que completas suma ${WakeMission.BONUS_SECONDS} s de silencio."
                else "Retos hechos. Buenos días.",
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )
            WakePurpose.forToday(prefs)?.let { purpose ->
                Spacer(Modifier.height(10.dp))
                Text(
                    if (purpose.startsWith("Hoy: ")) purpose else "Hoy te levantas para: $purpose",
                    color = Color(0xFFFFE6B0),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(16.dp))

            if (active) {
                val mutesLeft = WakeMission.mutesLeft(prefs)
                val quiet = quietLeft > 0
                Button(
                    onClick = { WakeMission.mute(context) },
                    enabled = mutesLeft > 0 && !quiet,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                        disabledContainerColor = Color.White.copy(alpha = 0.15f),
                        disabledContentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) {
                    Icon(Icons.Rounded.VolumeOff, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            quiet -> "En silencio · ${(quietLeft + 999) / 1000} s" +
                                if (WakeMission.justRewarded()) " · ¡+${WakeMission.BONUS_SECONDS} s!" else ""
                            mutesLeft > 0 -> "Silenciar ${WakeMission.muteLabel(prefs.missionMuteSeconds)} · quedan $mutesLeft"
                            else -> "Sin silencios hoy: termina los retos"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(16.dp))
            }

            if (squatsNeeded > 0) {
                Challenge(
                    Icons.Rounded.FitnessCenter,
                    "Sentadillas",
                    if (noCounter) "Este móvil no puede contarlas: reto saltado."
                    else "Móvil contra el pecho con las dos manos. Baja hasta que los muslos queden paralelos al suelo y sube.",
                    done = squats >= squatsNeeded,
                    progress = squats.toFloat() / squatsNeeded,
                    status = "$squats / $squatsNeeded"
                ) {
                    if (active && !noCounter) Box(Modifier.fillMaxWidth()) { SquatPhase(phase) }
                }
            }
            if (pushupsNeeded > 0) {
                Challenge(
                    Icons.Rounded.FitnessCenter,
                    "Flexiones",
                    Exercise.PUSHUPS.how,
                    done = prefs.missionPushupsSkipped || pushups >= pushupsNeeded,
                    progress = pushups.toFloat() / pushupsNeeded,
                    status = if (prefs.missionPushupsSkipped) "Omitido" else "$pushups / $pushupsNeeded"
                ) {
                    if (active) com.sweak.qralarm.plus.vision.ExerciseCamera(
                        exercise = com.sweak.qralarm.plus.vision.AiExercise.PUSHUPS,
                        count = pushups,
                        target = pushupsNeeded,
                        onStart = { WakeMission.onCamera() },
                        onRep = {
                            if (prefs.missionSince > 0 && prefs.missionPushupsDone < pushupsNeeded) {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                WakeMission.onPushups(context, prefs.missionPushupsDone + 1)
                            }
                        },
                        onSkip = { WakeMission.skipPushups(context) }
                    )
                }
            }
            if (hamstringsNeeded > 0) {
                Challenge(
                    Icons.Rounded.FitnessCenter,
                    "Estirar isquiotibiales",
                    Exercise.HAMSTRINGS.how,
                    done = prefs.missionHamstringsSkipped || hamstrings >= hamstringsNeeded,
                    progress = hamstrings.toFloat() / hamstringsNeeded,
                    status = if (prefs.missionHamstringsSkipped) "Omitido" else "$hamstrings / $hamstringsNeeded"
                ) {
                    if (active && (prefs.missionPushupsSkipped || pushups >= pushupsNeeded)) com.sweak.qralarm.plus.vision.ExerciseCamera(
                        exercise = com.sweak.qralarm.plus.vision.AiExercise.HAMSTRINGS,
                        count = hamstrings,
                        target = hamstringsNeeded,
                        onStart = { WakeMission.onCamera() },
                        onRep = {
                            if (prefs.missionSince > 0 && prefs.missionHamstringsDone < hamstringsNeeded) {
                                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                WakeMission.onHamstrings(context, prefs.missionHamstringsDone + 1)
                            }
                        },
                        onSkip = { WakeMission.skipHamstrings(context) }
                    )
                }
            }
            if (lightNeeded) {
                Challenge(
                    Icons.Rounded.WbSunny,
                    "Luz",
                    "Enciende la luz del cuarto o sube la persiana, y deja el móvil de cara a ella.",
                    done = prefs.missionLightDone,
                    progress = if (lux < 0) 0f else (lux / WakeMission.LIGHT_LUX).coerceIn(0f, 1f),
                    status = if (prefs.missionLightDone) "Hecho" else if (lux < 0) "Mirando…" else "Ahora: ${lux.toInt()} lux"
                )
            }
            if (waterNeeded) {
                Challenge(
                    Icons.Rounded.AcUnit,
                    "Agua fría",
                    if (WakeMission.waterHasCode(prefs)) "Ve al lavabo, agua fría en la cara y la nuca, y escanea el código que hay allí."
                    else "Ve al lavabo: agua fría en la cara y la nuca. Despierta de golpe.",
                    done = prefs.missionWaterDone,
                    progress = if (prefs.missionWaterDone) 1f else 0f,
                    status = if (prefs.missionWaterDone) "Hecho" else null
                ) {
                    if (!prefs.missionWaterDone && active) {
                        if (WakeMission.waterHasCode(prefs)) {
                            Button(
                                onClick = {
                                    WakeMission.onScanning()
                                    scan.launch(prefs.missionWaterCode to "Escanea el código del lavabo")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Hot, contentColor = Color.Black)
                            ) { Text("Escanear el código", fontWeight = FontWeight.Bold) }
                        } else if (waterLeft < 0) {
                            Button(
                                onClick = { WakeMission.onWaterStart(); waterLeft = 30 },
                                colors = ButtonDefaults.buttonColors(containerColor = Hot, contentColor = Color.Black)
                            ) { Text("Voy al lavabo", fontWeight = FontWeight.Bold) }
                        } else {
                            Button(
                                onClick = { WakeMission.onWater(context); waterLeft = -1 },
                                enabled = waterLeft == 0,
                                colors = ButtonDefaults.buttonColors(containerColor = Hot, contentColor = Color.Black)
                            ) { Text(if (waterLeft > 0) "Agua fría… $waterLeft s" else "Me la he lavado", fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }

            val extras = WakeMission.extrasNeeded(prefs).sortedBy { it != WakeMission.Extra.GLASS }
            if (extras.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Y además · en silencio mientras los haces",
                    color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
            }
            extras.forEach { extra ->
                val done = extra.key in prefs.missionExtrasDone
                Challenge(
                    when (extra) {
                        WakeMission.Extra.GRATITUDE -> Icons.Rounded.Favorite
                        WakeMission.Extra.CREED -> Icons.Rounded.MenuBook
                        WakeMission.Extra.GLASS -> Icons.Rounded.LocalDrink
                        else -> Icons.Rounded.SelfImprovement
                    },
                    extra.title,
                    extra.how,
                    done = done,
                    progress = if (done) 1f else 0f,
                    status = if (done) "Hecho" else null
                ) {
                    if (!done && active) {
                        if (extra == WakeMission.Extra.GLASS && glassLeft >= 0) {
                            Button(
                                onClick = { WakeMission.onExtra(context, extra); glassLeft = -1 },
                                enabled = glassLeft == 0,
                                colors = ButtonDefaults.buttonColors(containerColor = Hot, contentColor = Color.Black),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(if (glassLeft > 0) "Bébetelo… $glassLeft s" else "Me lo he bebido", fontWeight = FontWeight.Bold) }
                        } else if (extra == WakeMission.Extra.CREED && reading) {
                            Column(Modifier.fillMaxWidth()) {
                                com.sweak.qralarm.plus.mind.CreedPart.entries.forEach { part ->
                                    val text = com.sweak.qralarm.plus.mind.Creed.current(prefs, part)
                                    if (text.isNotBlank()) {
                                        Text(part.title, color = Hot, fontWeight = FontWeight.Bold)
                                        Text(text, color = Color.White, modifier = Modifier.padding(bottom = 10.dp))
                                    }
                                }
                                Button(
                                    onClick = { WakeMission.onExtra(context, extra) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Hot, contentColor = Color.Black),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Lo he leído", fontWeight = FontWeight.Bold) }
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (extra == WakeMission.Extra.CREED) reading = true
                                    if (extra == WakeMission.Extra.GLASS) glassLeft = 20
                                    WakeMission.startExtra(context, extra)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Hot, contentColor = Color.Black)
                            ) { Text(if (extra == WakeMission.Extra.CREED) "Leer" else "Empezar", fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }

            if (active) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Si sales de aquí, vuelve. Las llamadas de emergencia siempre funcionan.",
                    color = Color.White.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** What the sensor notices right now: that it is following you, before the count moves. Not a button, nor like one. */
@Composable
internal fun SquatPhase(phase: com.sweak.qralarm.plus.routine.SquatDetector.Phase, large: Boolean = false) {
    val color = when (phase) {
        com.sweak.qralarm.plus.routine.SquatDetector.Phase.STILL -> com.sweak.qralarm.plus.vision.PoseStatus.LOOKING
        com.sweak.qralarm.plus.routine.SquatDetector.Phase.DOWN -> com.sweak.qralarm.plus.vision.PoseStatus.DOWN
        com.sweak.qralarm.plus.routine.SquatDetector.Phase.UP -> com.sweak.qralarm.plus.vision.PoseStatus.UP
    }.color
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            when (phase) {
                com.sweak.qralarm.plus.routine.SquatDetector.Phase.STILL -> Icons.Rounded.Sensors
                com.sweak.qralarm.plus.routine.SquatDetector.Phase.DOWN -> Icons.Rounded.ArrowDownward
                com.sweak.qralarm.plus.routine.SquatDetector.Phase.UP -> Icons.Rounded.ArrowUpward
            },
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(if (large) 32.dp else 22.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(phase.label, color = color, fontSize = if (large) 26.sp else 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Challenge(
    icon: ImageVector,
    title: String,
    how: String,
    done: Boolean,
    progress: Float,
    status: String?,
    action: @Composable () -> Unit = {}
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .background(Color.White.copy(alpha = if (done) 0.05f else 0.09f), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (done) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (done) Done else Hot,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (status != null) Text(status, color = if (done) Done else Color.White, fontWeight = FontWeight.Bold)
        }
        if (!done) {
            Spacer(Modifier.height(8.dp))
            Text(how, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                color = Hot,
                trackColor = Color.White.copy(alpha = 0.15f),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { action() }
        }
    }
}
