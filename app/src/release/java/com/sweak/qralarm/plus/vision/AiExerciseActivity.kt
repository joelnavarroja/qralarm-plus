package com.sweak.qralarm.plus.vision

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.sweak.qralarm.core.designsystem.theme.QRAlarmTheme
import com.sweak.qralarm.plus.mind.Soundscape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.Executors

/** An exercise Jev can follow from photos: a rep is going from "down" to "up". */
enum class AiExercise(
    val key: String,
    val title: String,
    val unit: String,
    val setup: String,
    val instructions: String,
    val up: String,
    val down: String,
    val none: String,
    val upLabel: String,
    val downLabel: String,
    /** The phone sees the whole body better on its side (true) or standing up. */
    val landscape: Boolean = false,
    /** How often a photo is taken: fast exercises need more, or whole reps go by unseen. */
    val everyMs: Long = 650
) {
    TIBIAL(
        "tibial",
        "Elevaciones de tibial",
        "elevaciones",
        "Espalda contra la pared, pies un poco adelantados. Apoya el móvil en el suelo o en una silla a 1–2 m, " +
            "que se vean tus pies y espinillas.",
        "Photo of a person who may be doing tibialis raises: standing, back against a wall, lifting the front " +
            "of the feet while the heels stay on the floor. How are the person's feet right now?",
        "The toes and front of the feet are lifted off the floor, heels still on the floor",
        "Both feet are flat on the floor",
        "No standing person's feet are visible",
        "Puntas arriba",
        "Pies planos"
    ),
    HAMSTRINGS(
        "hamstrings",
        "Estirar isquiotibiales",
        "estiramientos",
        "Coloca el móvil de lado para que se te vea de cuerpo entero. Empieza de pie, inclínate hacia los pies y vuelve a erguirte. Mantén cada posición un segundo.",
        "Side view of a standing person performing a forward fold. Classify their current position. Only count standing poses with feet on the floor.",
        "Standing upright with torso vertical and hips extended",
        "Still standing with legs mostly straight, torso clearly folded forward at the hips and hands reaching down toward the feet. Touching the floor is not required",
        "Nobody clearly visible, partial view, sitting, kneeling, squatting, or ambiguous pose",
        "De pie",
        "Inclinado"
    ),
    PUSHUPS(
        "pushups",
        "Flexiones",
        "flexiones",
        "Pon el móvil en horizontal, en el suelo y apoyado contra la pared, con la pantalla hacia ti. " +
            "Tú de lado, a 1,5–2 m: que se te vea de la cabeza a los pies. Baja del todo y sube, sin prisa.",
        "Side photo of a person who may be doing push-ups on the floor. Which position is the person in?",
        "High push-up position: arms straight, body straight, supported on hands and toes",
        "Low push-up position: elbows bent, chest close to the floor",
        "Nobody in a push-up position (standing, sitting, lying without using the hands, or nobody visible)",
        "Arriba",
        "Abajo",
        landscape = true,
        everyMs = 350
    );

    fun provider(context: Context) =
        if (this == HAMSTRINGS) VisionAi.Provider.OPENAI else VisionAi.provider(context)

    val criteria get() = mapOf("up" to up, "down" to down, "none" to none)

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: TIBIAL
    }
}

/**
 * Counts an exercise with the camera and a decision model (Jev or OpenAI): a photo about every second, it says up / down /
 * nobody, and each down → up is a rep. A test for now, opened from the challenges' settings.
 */
class AiExerciseActivity : ComponentActivity() {
    private enum class Phase { SETUP, COUNTDOWN, RUNNING, DONE }

    private val analysisExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var pending: CompletableDeferred<ByteArray>? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var rotation by mutableIntStateOf(android.view.Surface.ROTATION_0)
    private val rotationListener by lazy {
        phoneRotationListener(this) {
            rotation = it
            analysis?.targetRotation = it
        }
    }
    private var job: Job? = null
    private lateinit var exercise: AiExercise
    private var target = 10
    private var key = ""
    private lateinit var provider: VisionAi.Provider

    private var surfaceRequest by mutableStateOf<SurfaceRequest?>(null)
    private var front by mutableStateOf(true)
    private var phase by mutableStateOf(Phase.SETUP)
    private var countdown by mutableIntStateOf(0)
    private var reps by mutableIntStateOf(0)
    private var label by mutableStateOf<String?>(null)
    private var confidence by mutableDoubleStateOf(0.0)
    private var shots by mutableIntStateOf(0)
    private var tokens by mutableLongStateOf(0L)
    private var lastMs by mutableLongStateOf(0L)
    private var model by mutableStateOf("")
    private var error by mutableStateOf<String?>(null)

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) bindCamera() else {
            Toast.makeText(this, "Hace falta la cámara para contar", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        exercise = AiExercise.of(intent.getStringExtra(EXTRA_EXERCISE))
        target = intent.getIntExtra(EXTRA_TARGET, 10).coerceIn(1, 100)
        provider = exercise.provider(this)
        key = VisionAi.key(this, provider) ?: run {
            Toast.makeText(this, "Primero pon tu clave de ${provider.title} en Retos", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        setContent { QRAlarmTheme { Screen() } }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            bindCamera()
        } else askCamera.launch(Manifest.permission.CAMERA)
    }

    override fun onStart() {
        super.onStart()
        rotationListener.enable()
    }

    override fun onStop() {
        rotationListener.disable()
        super.onStop()
    }

    override fun onDestroy() {
        job?.cancel()
        analysisExecutor.shutdown()
        super.onDestroy()
    }

    private fun bindCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val p = future.get().also { cameraProvider = it }
            val preview = Preview.Builder().build().apply { setSurfaceProvider { surfaceRequest = it } }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setTargetRotation(rotation)
                .build()
            this.analysis = analysis
            analysis.setAnalyzer(analysisExecutor) { image ->
                try {
                    val want = pending
                    if (want != null && !want.isCompleted) runCatching { toJpeg(image) }.getOrNull()?.let { want.complete(it) }
                } finally {
                    image.close()
                }
            }
            try {
                p.unbindAll()
                p.bindToLifecycle(
                    this,
                    if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            } catch (_: Throwable) {
                error = "No se pudo abrir esa cámara"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun start() {
        job?.cancel()
        reps = 0; shots = 0; tokens = 0; label = null; error = null
        job = lifecycleScope.launch {
            phase = Phase.COUNTDOWN
            for (s in 5 downTo 1) {
                countdown = s
                delay(1000)
            }
            phase = Phase.RUNNING
            try {
                watchReps(
                    exercise,
                    clock = SystemClock::elapsedRealtime,
                    frame = {
                        val photo = CompletableDeferred<ByteArray>().also { pending = it }
                        withTimeout(3500) { photo.await() }
                    },
                    ask = { photo ->
                        withTimeout(15000) {
                            runInterruptible(Dispatchers.IO) {
                                VisionAi.choose(provider, key, photo, exercise.instructions, exercise.criteria)
                            }
                        }
                    }
                ) { a, counted, _ ->
                    shots++
                    tokens += a.inputTokens
                    lastMs = a.millis
                    model = a.model
                    label = a.choice
                    confidence = a.confidence
                    if (counted) {
                        reps++
                        onRep()
                    }
                    reps < target && shots < MAX_SHOTS
                }
            } catch (_: TimeoutCancellationException) {
                error = "La cámara o la IA no responde"
            } catch (e: CancellationException) {
                throw e
            } catch (e: VisionAi.AiError) {
                error = e.message
            } catch (_: Exception) {
                error = "Sin conexión con ${provider.title}"
            }
            phase = Phase.DONE
            if (reps >= target) Soundscape.fanfare()
        }
    }

    private fun onRep() {
        runCatching {
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
        }
        Soundscape.bowl(0.5f)
    }

    private fun money(d: Double) = String.format(Locale.US, "%.5f $", d)

    @androidx.compose.runtime.Composable
    private fun Screen() {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                surfaceRequest?.let {
                    CameraXViewfinder(
                        surfaceRequest = it,
                        implementationMode = ImplementationMode.EMBEDDED,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (phase == Phase.RUNNING) 0.25f else 0.6f)))
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        exercise.title + " · ${provider.title}",
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.weight(1f))
                    when (phase) {
                        Phase.SETUP -> Setup()
                        Phase.COUNTDOWN -> Big("$countdown", "Colócate")
                        Phase.RUNNING -> Running()
                        Phase.DONE -> Done()
                    }
                    Spacer(Modifier.weight(1f))
                    error?.let {
                        Text(it, color = Color(0xFFFFB4A8), textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (shots > 0) {
                        Text(
                            "$shots fotos · $tokens tokens · ${money(VisionAi.cost(provider, tokens))}" +
                                (if (lastMs > 0) " · ${lastMs} ms" else "") +
                                (if (model.isNotBlank()) " · $model" else ""),
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Setup() {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (exercise.landscape) "Móvil en horizontal" else "Móvil en vertical", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(exercise.setup, color = Color.White, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                "La IA mira varias fotos por segundo. " +
                    "Las fotos se envían a ${provider.title} y no se guardan en el móvil.",
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = { start() }, shape = RoundedCornerShape(16.dp)) {
                Text("Empezar · $target ${exercise.unit}", fontSize = 18.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { front = !front; bindCamera() }) {
                    Text(if (front) "Usar la cámara de atrás" else "Usar la cámara de delante", color = Color.White)
                }
                TextButton(onClick = { finish() }) { Text("Cerrar", color = Color.White) }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Big(value: String, caption: String) {
        Column(Modifier.rotate(textDegrees(rotation)), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Black)
            Text(caption, color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
    }

    @androidx.compose.runtime.Composable
    private fun Running() {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Big("$reps/$target", exercise.unit)
            Spacer(Modifier.height(16.dp))
            val (text, color) = when (label) {
                "up" -> exercise.upLabel to Color(0xFF7FD8A0)
                "down" -> exercise.downLabel to Color(0xFFFFD27F)
                "none" -> "No te veo: ponte en la imagen" to Color(0xFFFFB4A8)
                else -> "Mirando…" to Color.White
            }
            Text(
                text + if (label != null) " · ${(confidence * 100).toInt()} %" else "",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.background(color, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = { job?.cancel(); phase = Phase.DONE }) { Text("Parar", color = Color.White) }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Done() {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Big(if (reps >= target) "¡$reps!" else "$reps", if (reps >= target) "${exercise.unit} hechas" else "de $target ${exercise.unit}")
            Spacer(Modifier.height(12.dp))
            if (shots > 0) {
                Text(
                    "Esta sesión: ${money(VisionAi.cost(provider, tokens))} (${tokens / shots} tokens por foto). " +
                        "Si ha contado mal alguna, dímelo para ajustar las preguntas.",
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { phase = Phase.SETUP },
                    colors = ButtonDefaults.buttonColors()
                ) { Text("Otra vez") }
                TextButton(onClick = { finish() }) { Text("Cerrar", color = Color.White) }
            }
        }
    }

    companion object {
        private const val EXTRA_EXERCISE = "exercise"
        private const val EXTRA_TARGET = "target"
        private const val MAX_SHOTS = 600

        fun start(context: Context, exercise: AiExercise, target: Int = 10) {
            context.startActivity(
                Intent(context, AiExerciseActivity::class.java)
                    .putExtra(EXTRA_EXERCISE, exercise.key)
                    .putExtra(EXTRA_TARGET, target)
            )
        }
    }
}

/** Upright, about 768 px on the long side (Jev wants each side between 280 and 1568). */
internal fun toJpeg(image: ImageProxy): ByteArray {
    val src = image.toBitmap()
    val long = maxOf(src.width, src.height).toFloat()
    val short = minOf(src.width, src.height).toFloat()
    var scale = minOf(1f, 768f / long)
    if (short * scale < 300f) scale = 300f / short
    val m = Matrix().apply {
        postRotate(image.imageInfo.rotationDegrees.toFloat())
        postScale(scale, scale)
    }
    val upright = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    return ByteArrayOutputStream().use {
        upright.compress(Bitmap.CompressFormat.JPEG, 80, it)
        it.toByteArray()
    }
}
