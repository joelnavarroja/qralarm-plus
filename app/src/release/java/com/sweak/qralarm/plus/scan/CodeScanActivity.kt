package com.sweak.qralarm.plus.scan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Size
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sweak.qralarm.core.designsystem.theme.QRAlarmTheme
import com.sweak.qralarm.core.domain.alarm.CodePolicy
import com.sweak.qralarm.core.domain.alarm.ScanSequence
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Scans a QR or bar code. With [EXTRA_EXPECTED] it only accepts that code (wrong codes are
 * ignored with a toast); without it, it returns the first code found (to register a new one).
 * Result: [Activity.RESULT_OK] with the code in [EXTRA_CODE].
 */
class CodeScanActivity : ComponentActivity() {

    private val prefs by lazy { com.sweak.qralarm.plus.PlusPrefs(this) }
    private lateinit var sequence: ScanSequence
    private var stepTitle by mutableStateOf<String?>(null)
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val done = AtomicBoolean(false)
    private var surfaceRequest by mutableStateOf<SurfaceRequest?>(null)
    private var camera by mutableStateOf<Camera?>(null)

    /** Zoomed in, the code is held far enough for the camera to focus: up close, thin bars blur. */
    private var zoom by mutableFloatStateOf(2f)
    private var torch by mutableStateOf(false)

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else {
            Toast.makeText(this, "Hace falta la cámara para escanear", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val expected = intent.getStringExtra(EXTRA_EXPECTED)
        sequence = ScanSequence(
            intent.getStringArrayListExtra(EXTRA_CHAIN) ?: listOfNotNull(expected),
            intent.getStringArrayListExtra(EXTRA_LABELS).orEmpty(),
            travel = intent.getBooleanExtra(EXTRA_TRAVEL, false),
            index = savedInstanceState?.getInt("position") ?: 0
        )
        stepTitle = sequence.title
        CodePolicy.scanning = stepTitle
        val title = intent.getStringExtra(EXTRA_TITLE)
            ?: if (expected == null) "Escanea el QR o código de barras que quieres usar" else "Escanea el código"

        setContent {
            QRAlarmTheme {
                Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clickable(remember { MutableInteractionSource() }, indication = null) { focus() }
                    ) {
                        surfaceRequest?.let {
                            CameraXViewfinder(
                                surfaceRequest = it,
                                implementationMode = ImplementationMode.EMBEDDED,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            Modifier
                                .align(Alignment.Center)
                                .size(260.dp)
                                .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                        )
                        Column(
                            Modifier
                                .align(Alignment.TopCenter)
                                .safeDrawingPadding()
                                .padding(24.dp)
                                .fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                stepTitle ?: title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "Si no lo lee, aléjate unos 20 cm y toca la pantalla para enfocar.",
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        Column(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .safeDrawingPadding()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (camera != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1f, 2f, 3f).forEach { z ->
                                    ScanChip("${z.toInt()}×", zoom == z) { zoom = z; applyZoom() }
                                }
                                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                                    ScanChip("Luz", torch) {
                                        torch = !torch
                                        camera?.cameraControl?.enableTorch(torch)
                                    }
                                }
                            }
                            TextButton(onClick = { finish() }) { Text("Cancelar", color = Color.White) }
                        }
                    }
                }
            }
        }

        if (expected != null && !BackupCode.isSet(prefs) && expected == BackupCode.ONLY) {
            Toast.makeText(this, "No tienes código de reserva", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("position", sequence.position)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        CodePolicy.scanning = null
        analysisExecutor.shutdown()
        super.onDestroy()
    }

    private fun startCamera() {
        val expected = intent.getStringExtra(EXTRA_EXPECTED)
        val allowBackup = intent.getBooleanExtra(EXTRA_ALLOW_BACKUP, false)
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().apply {
                setSurfaceProvider { request -> surfaceRequest = request }
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                // The default 640x480 is too coarse for the thin bars of a product's bar code.
                .setResolutionSelector(
                    ResolutionSelector.Builder().setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    ).build()
                )
                .build()
            var lastWrongToast = 0L
            fun say(text: String, long: Boolean = false) {
                val now = System.currentTimeMillis()
                if (now - lastWrongToast < 3_000) return
                lastWrongToast = now
                runOnUiThread {
                    Toast.makeText(this, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
                }
            }
            analysis.setAnalyzer(analysisExecutor, CodeAnalyzer { code ->
                if (done.get()) return@CodeAnalyzer
                if (code.isBlank()) return@CodeAnalyzer
                val backup = BackupCode.matches(prefs, code)
                val result = if (expected == BackupCode.ONLY) ScanSequence.Result.WRONG else sequence.accept(code)
                when {
                    expected == null && backup && !allowBackup -> say("Ese es tu código de reserva, escanea otro")
                    result == ScanSequence.Result.REPEATED -> Unit
                    result == ScanSequence.Result.NEXT -> {
                        val label = sequence.title
                        CodePolicy.scanning = label
                        runOnUiThread { stepTitle = label; vibrate() }
                    }
                    result == ScanSequence.Result.COMPLETE -> {
                        if (done.compareAndSet(false, true)) runOnUiThread { deliver(code) }
                    }
                    backup && intent.getBooleanExtra(EXTRA_TEST, false) -> say("En la prueba no se usa el código de reserva")
                    backup && sequence.values.size > 1 -> say("Para usar la reserva, pulsa «Código de reserva»")
                    backup && BackupCode.usable(prefs) -> {
                        if (done.compareAndSet(false, true)) {
                            BackupCode.record(prefs)
                            val left = BackupCode.usesLeft(prefs)
                            runOnUiThread {
                                Toast.makeText(
                                    this,
                                    "Código de reserva usado · " +
                                        if (left == 0) "no te quedan más este mes" else "te queda $left este mes",
                                    Toast.LENGTH_LONG
                                ).show()
                                deliver(expected ?: code)
                            }
                        }
                    }
                    backup -> say(BackupCode.spentMessage(prefs), long = true)
                    else -> say("Ese no es el código")
                }
            })
            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                applyZoom()
            } catch (_: Throwable) {
                Toast.makeText(this, "No se pudo abrir la cámara", Toast.LENGTH_LONG).show()
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun applyZoom() {
        val camera = camera ?: return
        val max = camera.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
        camera.cameraControl.setZoomRatio(zoom.coerceIn(1f, maxOf(1f, max)))
    }

    /** Focuses on the centre, where the code is. */
    private fun focus() {
        val centre = SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(0.5f, 0.5f)
        camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(centre).build())
    }

    private fun vibrate() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun deliver(code: String) {
        vibrate()
        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_CODE, code))
        finish()
    }

    private class CodeAnalyzer(private val onCode: (String) -> Unit) : ImageAnalysis.Analyzer {
        private val reader = CodeReader()

        override fun analyze(image: ImageProxy) {
            image.use { img ->
                if (img.planes.isEmpty()) return
                val plane = img.planes[0]
                val buffer = plane.buffer.apply { rewind() }
                val data = ByteArray(buffer.remaining()).also { buffer.get(it) }
                reader.read(data, plane.rowStride, img.width, img.height)?.let(onCode)
            }
        }
    }

    /** For `registerForActivityResult`: input = expected code (null = any) to title; output = the code. */
    class Contract(private val allowBackup: Boolean = false) : ActivityResultContract<Pair<String?, String?>, String?>() {
        override fun createIntent(context: Context, input: Pair<String?, String?>): Intent {
            val prefs = com.sweak.qralarm.plus.PlusPrefs(context)
            // Registration and the emergency-only scanner always keep their original meaning.
            if (prefs.travelling && input.first != null && input.first != BackupCode.ONLY) {
                val title = if (prefs.travelCode == null) "Viaje · Escanea cualquier código" else "Escanea el código de viaje"
                return intent(context, prefs.travelCode, title)
            }
            return intent(context, input.first, input.second).putExtra(EXTRA_ALLOW_BACKUP, allowBackup)
        }

        override fun parseResult(resultCode: Int, intent: Intent?): String? =
            if (resultCode == Activity.RESULT_OK) intent?.getStringExtra(EXTRA_CODE) else null
    }

    class AlarmContract(private val test: Boolean = false) : ActivityResultContract<ScanSequence, String?>() {
        override fun createIntent(context: Context, input: ScanSequence): Intent =
            intent(context, input.current, input.title ?: "Escanea el código de la alarma").apply {
                putExtra(EXTRA_TEST, test)
                putExtra(EXTRA_TRAVEL, input.travel)
                putStringArrayListExtra(EXTRA_CHAIN, ArrayList(input.values))
                putStringArrayListExtra(EXTRA_LABELS, ArrayList(input.labels.map { it.orEmpty() }))
            }

        override fun parseResult(resultCode: Int, intent: Intent?) = Contract().parseResult(resultCode, intent)
    }

    companion object {
        private const val EXTRA_TRAVEL = "travel"
        private const val EXTRA_TEST = "test"
        private const val EXTRA_CHAIN = "chain"
        private const val EXTRA_LABELS = "labels"
        const val EXTRA_EXPECTED = "expected"
        const val EXTRA_TITLE = "title"
        const val EXTRA_CODE = "code"
        const val EXTRA_ALLOW_BACKUP = "allow_backup"

        fun intent(context: Context, expected: String?, title: String?) =
            Intent(context, CodeScanActivity::class.java).apply {
                if (expected != null) putExtra(EXTRA_EXPECTED, expected)
                if (title != null) putExtra(EXTRA_TITLE, title)
            }
    }
}

@androidx.compose.runtime.Composable
private fun ScanChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color(0x99000000),
            labelColor = Color.White,
            selectedContainerColor = Color.White,
            selectedLabelColor = Color.Black
        )
    )
}
