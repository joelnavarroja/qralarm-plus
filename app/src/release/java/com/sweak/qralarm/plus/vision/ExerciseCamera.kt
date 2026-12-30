package com.sweak.qralarm.plus.vision

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.Surface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material3.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import com.sweak.qralarm.plus.mind.Soundscape

private const val MAX_SESSION_MS = 5 * 60_000L
private const val NO_REPS_MS = 45_000L

/**
 * An exercise counted with the camera: how to place the phone and «Empezar»; only then does the
 * camera open, full screen. A missing key, denied camera or unavailable provider must never trap a
 * ringing alarm: the challenge is skipped.
 */
@Composable
internal fun ExerciseCamera(
    exercise: AiExercise,
    count: Int,
    target: Int,
    onRep: () -> Unit,
    onSkip: () -> Unit,
    onStart: () -> Unit = {}
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val lifecycle by owner.lifecycle.currentStateAsState()
    val provider = remember { runCatching { exercise.provider(context) }.getOrNull() }
    val key = remember { provider?.let { runCatching { VisionAi.key(context, it) }.getOrNull() } }
    val skip by rememberUpdatedState(onSkip)
    var failure by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        asking = false
        if (granted) {
            running = true
            onStart()
        } else failure = "Sin permiso de cámara"
    }
    LaunchedEffect(lifecycle) {
        // Leaving the foreground ends the session. Returning requires a fresh tap to send photos.
        if (lifecycle != Lifecycle.State.RESUMED) {
            if (!asking) running = false
        } else if (provider == null || key == null) {
            failure = "Falta la clave de ${provider?.title ?: "IA"} en Retos"
        }
    }
    if (failure != null) {
        LaunchedEffect(Unit) {
            Toast.makeText(context, "${exercise.title} · Reto omitido · $failure", Toast.LENGTH_LONG).show()
            skip()
        }
        return
    }
    if (provider == null || key == null) return

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(
                if (exercise.landscape) Icons.Rounded.StayCurrentLandscape else Icons.Rounded.StayCurrentPortrait,
                contentDescription = null,
                modifier = Modifier.size(48.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                if (exercise.landscape) "Móvil en horizontal" else "Móvil en vertical",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Al empezar se enviarán fotos a ${provider.title} y se consumirá saldo.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    running = true
                    onStart()
                } else {
                    asking = true
                    request.launch(Manifest.permission.CAMERA)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Empezar", fontWeight = FontWeight.Bold) }
    }

    if (running && lifecycle == Lifecycle.State.RESUMED) Dialog(
        onDismissRequest = { running = false },
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        CameraSession(
            exercise, provider, key, owner, count, target,
            onRep = onRep,
            onFail = { failure = it },
            onExit = { running = false }
        )
    }
}

@Composable
private fun CameraSession(
    exercise: AiExercise,
    provider: VisionAi.Provider,
    key: String,
    owner: LifecycleOwner,
    count: Int,
    target: Int,
    onRep: () -> Unit,
    onFail: (String) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val rep by rememberUpdatedState(onRep)
    val fail by rememberUpdatedState(onFail)
    var front by remember { mutableStateOf(true) }
    var surface by remember { mutableStateOf<SurfaceRequest?>(null) }
    var countdown by remember { mutableIntStateOf(0) }
    var cue by remember { mutableStateOf("Abriendo cámara…") }
    // As in the test: what it sees right now, and how sure it is.
    var pose by remember { mutableStateOf<String?>(null) }
    var confidence by remember { mutableDoubleStateOf(0.0) }
    var watched by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Soundscape.prepare() }
    LaunchedEffect(count) {
        if (count == 0) return@LaunchedEffect
        flash = true
        delay(600)
        flash = false
    }
    var rotation by remember { mutableIntStateOf(Surface.ROTATION_0) }
    val analysis = remember(front) {
        ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
    }
    DisposableEffect(Unit) {
        val listener = phoneRotationListener(context) { rotation = it }
        listener.enable()
        onDispose { listener.disable() }
    }
    LaunchedEffect(analysis, rotation) { analysis.targetRotation = rotation }

    LaunchedEffect(owner, front) {
        val preview = Preview.Builder().build()
        val executor = Executors.newSingleThreadExecutor()
        val frames = Channel<ByteArray>(Channel.CONFLATED)
        val wanted = AtomicBoolean(false)
        val first = CompletableDeferred<Unit>()
        var cameras: ProcessCameraProvider? = null
        var watching = false
        try {
            withTimeout(8000) {
                val camera = ProcessCameraProvider.awaitInstance(context)
                cameras = camera
                preview.setSurfaceProvider { surface = it }
                analysis.setAnalyzer(executor) { image ->
                    image.use {
                        first.complete(Unit)
                        if (wanted.compareAndSet(true, false)) {
                            runCatching { toJpeg(it) }.getOrNull()?.let { bytes -> frames.trySend(bytes) }
                        }
                    }
                }
                val lens = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                camera.bindToLifecycle(owner, lens, preview, analysis)
                first.await()
            }
            cue = "Colócate"
            for (second in 5 downTo 1) {
                countdown = second
                delay(1000)
            }
            countdown = 0
            cue = "Buscándote…"
            pose = null
            watched = true
            watching = true
            val startedAt = SystemClock.elapsedRealtime()
            var progressAt = startedAt
            var stop: String? = null
            watchReps(
                exercise,
                clock = SystemClock::elapsedRealtime,
                frame = {
                    wanted.set(true)
                    withTimeout(3500) { frames.receive() }
                },
                ask = { photo ->
                    withTimeout(15000) {
                        runInterruptible(Dispatchers.IO) {
                            VisionAi.choose(provider, key, photo, exercise.instructions, exercise.criteria)
                        }
                    }
                }
            ) { answer, counted, counter ->
                val now = SystemClock.elapsedRealtime()
                pose = answer.choice
                confidence = answer.confidence
                if (counted) {
                    progressAt = now
                    // Heard from the floor, without looking at the screen.
                    Soundscape.bowl(0.5f)
                    rep()
                }
                cue = when {
                    answer.choice != "up" && answer.choice != "down" -> "Aléjate o gira el móvil"
                    answer.confidence !in 0.5..1.0 -> "Sigue…"
                    counter.needsUpright -> "Empieza de pie"
                    answer.choice == "up" -> "Baja"
                    else -> "Sube"
                }
                if (now - progressAt >= NO_REPS_MS) stop = "La IA no detecta repeticiones"
                else if (now - startedAt >= MAX_SESSION_MS) stop = "Límite de fotos alcanzado"
                stop == null
            }
            stop?.let { fail(it) }
        } catch (_: TimeoutCancellationException) {
            fail("La cámara o la IA no responde")
        } catch (e: CancellationException) {
            throw e
        } catch (e: VisionAi.AiError) {
            fail(
                when (e.code) {
                    402 -> "Sin saldo"
                    401, 403 -> "Revisa la clave de IA"
                    429 -> "Sin saldo o límite de uso"
                    else -> "IA no disponible"
                }
            )
        } catch (_: Exception) {
            fail(if (watching) "No se pudo consultar la IA" else "Cámara no disponible")
        } finally {
            watched = false
            analysis.clearAnalyzer()
            cameras?.unbind(preview, analysis)
            executor.shutdown()
            frames.close()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        surface?.let {
            CameraXViewfinder(
                surfaceRequest = it,
                implementationMode = ImplementationMode.EMBEDDED,
                modifier = Modifier.fillMaxSize()
            )
        }
        val lying = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
        CameraPanel(
            exercise, count, target, countdown, cue,
            status = if (watched) PoseStatus.of(pose, confidence) else null,
            confidence = confidence,
            flash = flash,
            rotation = rotation,
            hint = if (countdown > 0 && lying != exercise.landscape) {
                if (exercise.landscape) "Mejor con el móvil en horizontal" else "Mejor con el móvil en vertical"
            } else null
        )
        Row(
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalButton(onClick = {
                surface = null
                countdown = 0
                cue = "Abriendo cámara…"
                front = !front
            }) { Text("Girar cámara") }
            FilledTonalButton(onClick = onExit) { Text("Salir") }
        }
    }
}

/** What is read from the floor over the camera: the count, whether it sees you and what to do next. */
@Composable
internal fun CameraPanel(
    exercise: AiExercise,
    count: Int,
    target: Int,
    countdown: Int,
    cue: String,
    /** Null while it is not watching yet. */
    status: PoseStatus?,
    confidence: Double,
    flash: Boolean,
    rotation: Int,
    hint: String?
) {
    val seen = status?.takeIf { it != PoseStatus.LOOKING }
    Box(Modifier.fillMaxSize()) {
        // A frame seen at a glance: green or yellow, it sees you; orange, badly; red, not at all.
        if (seen != null) Box(Modifier.fillMaxSize().border(10.dp, seen.color))
        // Readable from the floor, also with the phone on its side.
        Column(
            Modifier
                .align(Alignment.Center)
                .rotate(textDegrees(rotation))
                .width(300.dp)
                .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(28.dp))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                if (countdown > 0) "$countdown" else "$count / $target",
                color = if (flash) PoseStatus.UP.color else Color.White,
                fontSize = 84.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
            if (status != null) {
                LinearProgressIndicator(
                    progress = { (count.toFloat() / target.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    color = PoseStatus.UP.color,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    modifier = Modifier.fillMaxWidth().height(8.dp)
                )
                Spacer(Modifier.height(12.dp))
            }
            if (seen != null) {
                StatusPill(seen.text(exercise, confidence, brief = true), seen.color, 18.sp)
                Spacer(Modifier.height(8.dp))
            }
            Text(cue, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (hint != null) Text(
                hint,
                color = Color(0xFFFFD27F),
                fontSize = 18.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}
