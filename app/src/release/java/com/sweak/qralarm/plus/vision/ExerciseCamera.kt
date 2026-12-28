package com.sweak.qralarm.plus.vision

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** A missing key, denied camera or unavailable provider must never trap a ringing alarm. */
@Composable
internal fun ExerciseCamera(exercise: AiExercise, onRep: () -> Unit, onSkip: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val lifecycle by owner.lifecycle.currentStateAsState()
    val provider = remember { runCatching { exercise.provider(context) }.getOrNull() }
    val key = remember { provider?.let { runCatching { VisionAi.key(context, it) }.getOrNull() } }
    val skip by rememberUpdatedState(onSkip)
    val rep by rememberUpdatedState(onRep)
    var failure by remember { mutableStateOf<String?>(null) }
    var requested by rememberSaveable { mutableStateOf(false) }
    var allowed by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        if (!it) failure = "Sin permiso de cámara"
    }
    LaunchedEffect(lifecycle) {
        if (lifecycle != Lifecycle.State.RESUMED) return@LaunchedEffect
        if (provider == null || key == null) {
            failure = "Falta la clave de ${provider?.title ?: "IA"} en Retos"
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED) {
            allowed = true
        } else if (!requested) {
            requested = true
            request.launch(Manifest.permission.CAMERA)
        } else if (allowed) failure = "Sin permiso de cámara"
    }
    if (failure != null) {
        LaunchedEffect(Unit) {
            Toast.makeText(context, "${exercise.title} · Reto omitido · $failure", Toast.LENGTH_LONG).show()
            skip()
        }
        return
    }
    if (!allowed || provider == null || key == null || lifecycle != Lifecycle.State.RESUMED) return

    // Leaving the foreground disposes the session. Returning requires a fresh tap to send photos.
    key(owner) {
        var running by remember { mutableStateOf(false) }
        var front by remember { mutableStateOf(true) }
        var surface by remember { mutableStateOf<SurfaceRequest?>(null) }
        var cue by remember { mutableStateOf("Abriendo cámara…") }
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(owner, front) {
            val preview = Preview.Builder().build()
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            val executor = Executors.newSingleThreadExecutor()
            val frames = Channel<ByteArray>(Channel.CONFLATED)
            val requestedFrame = AtomicBoolean(false)
            val first = CompletableDeferred<Unit>()
            var cameras: ProcessCameraProvider? = null
            try {
                withTimeout(8000) {
                    val camera = ProcessCameraProvider.awaitInstance(context)
                    cameras = camera
                    preview.setSurfaceProvider { surface = it }
                    analysis.setAnalyzer(executor) { image ->
                        image.use {
                            first.complete(Unit)
                            if (requestedFrame.compareAndSet(true, false)) {
                                runCatching { toJpeg(it) }.getOrNull()?.let { bytes -> frames.trySend(bytes) }
                            }
                        }
                    }
                    val lens = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                    camera.bindToLifecycle(owner, lens, preview, analysis)
                    first.await()
                }
                ready = true
                cue = "Comprueba el encuadre"
                snapshotFlow { running }.first { it }
                for (second in 5 downTo 1) {
                    cue = "Colócate · $second"
                    delay(1000)
                }
                cue = "Comprobando la posición…"
                val detector = PoseCounter(requireUpright = exercise == AiExercise.HAMSTRINGS)
                var progressAt = SystemClock.elapsedRealtime()
                repeat(if (exercise == AiExercise.HAMSTRINGS) 360 else 200) {
                    val start = SystemClock.elapsedRealtime()
                    requestedFrame.set(true)
                    val photo = withTimeout(3500) { frames.receive() }
                    val answer = withTimeout(15000) {
                        runInterruptible(Dispatchers.IO) {
                            VisionAi.choose(provider, key, photo, exercise.instructions, exercise.criteria)
                        }
                    }
                    ensureActive()
                    if (detector.sample(answer.choice, answer.confidence, start)) {
                        progressAt = start
                        rep()
                    }
                    cue = when {
                        answer.confidence !in 0.5..1.0 -> "Mantén la posición un segundo"
                        detector.needsUpright -> "Empieza de pie"
                        answer.choice == "up" -> "Arriba · baja"
                        answer.choice == "down" -> "Abajo · sube"
                        else -> "No te veo · ajusta el encuadre"
                    }
                    if (start - progressAt >= 45000L) {
                        failure = "La IA no detecta repeticiones"
                        return@LaunchedEffect
                    }
                    delay((650 - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(0))
                }
                failure = "Límite de fotos alcanzado"
            } catch (_: TimeoutCancellationException) {
                failure = "La cámara o la IA no responde"
            } catch (e: CancellationException) {
                throw e
            } catch (e: VisionAi.AiError) {
                failure = when (e.code) {
                    402 -> "Sin saldo"
                    401, 403 -> "Revisa la clave de IA"
                    429 -> "Sin saldo o límite de uso"
                    else -> "IA no disponible"
                }
            } catch (_: Exception) {
                failure = if (running) "No se pudo consultar la IA" else "Cámara no disponible"
            } finally {
                analysis.clearAnalyzer()
                cameras?.unbind(preview, analysis)
                executor.shutdown()
                frames.close()
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
                surface?.let {
                    CameraXViewfinder(surfaceRequest = it, implementationMode = ImplementationMode.EMBEDDED,
                        modifier = Modifier.fillMaxSize())
                }
                Text(cue, color = Color.White, modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth().background(Color.Black.copy(alpha = 0.72f)).padding(8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            if (!running) {
                Text("Al empezar se enviarán fotos a " + provider.title + " y se consumirá saldo.",
                    style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = ready, onClick = { running = true }) { Text("Empezar") }
                    TextButton(enabled = ready, onClick = {
                        surface = null
                        ready = false
                        front = !front
                    }) { Text("Girar cámara") }
                }
            }
        }
    }
}
