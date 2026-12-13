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
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.sweak.qralarm.core.designsystem.theme.QRAlarmTheme
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Scans a QR or bar code. With [EXTRA_EXPECTED] it only accepts that code (wrong codes are
 * ignored with a toast); without it, it returns the first code found (to register a new one).
 * Result: [Activity.RESULT_OK] with the code in [EXTRA_CODE].
 */
class CodeScanActivity : ComponentActivity() {

    private val prefs by lazy { com.sweak.qralarm.plus.PlusPrefs(this) }
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val done = AtomicBoolean(false)
    private var surfaceRequest by mutableStateOf<SurfaceRequest?>(null)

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
        val title = intent.getStringExtra(EXTRA_TITLE)
            ?: if (expected == null) "Escanea el código que quieres usar" else "Escanea el código"

        setContent {
            QRAlarmTheme {
                Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) {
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
                                title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                        TextButton(
                            onClick = { finish() },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .safeDrawingPadding()
                                .padding(24.dp)
                        ) { Text("Cancelar", color = Color.White) }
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

    override fun onDestroy() {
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
                val backup = BackupCode.matches(prefs, code)
                when {
                    expected == null && backup && !allowBackup -> say("Ese es tu código de reserva: escanea otro")
                    expected == null || (code == expected && expected != BackupCode.ONLY) -> {
                        if (done.compareAndSet(false, true)) runOnUiThread { deliver(code) }
                    }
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
                    else -> say("Ese no es el código de este paso")
                }
            })
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (_: Throwable) {
                Toast.makeText(this, "No se pudo abrir la cámara", Toast.LENGTH_LONG).show()
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun deliver(code: String) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE))
        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_CODE, code))
        finish()
    }

    /**
     * Decodes the centre of each frame with ZXing; also tries the inverted image. Bar codes (1D)
     * misread easily, so they count only after [ONE_D_READS] identical reads in a row.
     */
    private class CodeAnalyzer(private val onCode: (String) -> Unit) : ImageAnalysis.Analyzer {
        private var lastOneD: String? = null
        private var oneDReads = 0
        private val reader = MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to BarcodeFormat.entries, DecodeHintType.TRY_HARDER to true))
        }

        override fun analyze(image: ImageProxy) {
            image.use { img ->
                if (img.planes.isEmpty()) return
                val plane = img.planes[0]
                val buffer = plane.buffer.apply { rewind() }
                val data = ByteArray(buffer.remaining()).also { buffer.get(it) }
                val size = (minOf(img.width, img.height) * 0.8f).toInt()
                val source = try {
                    PlanarYUVLuminanceSource(
                        data, plane.rowStride, img.height,
                        (img.width - size) / 2, (img.height - size) / 2, size, size, false
                    )
                } catch (_: IllegalArgumentException) {
                    return
                }
                val result = decode(source) ?: decode(source.invert()) ?: return
                if (result.barcodeFormat in TWO_D) {
                    onCode(result.text)
                    return
                }
                oneDReads = if (result.text == lastOneD) oneDReads + 1 else 1
                lastOneD = result.text
                if (oneDReads >= ONE_D_READS) onCode(result.text)
            }
        }

        private fun decode(source: com.google.zxing.LuminanceSource): com.google.zxing.Result? = try {
            reader.reset()
            reader.decode(BinaryBitmap(HybridBinarizer(source)))
        } catch (_: ReaderException) {
            null
        } catch (_: Throwable) {
            null
        }

        private companion object {
            const val ONE_D_READS = 3
            val TWO_D = setOf(BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC, BarcodeFormat.DATA_MATRIX, BarcodeFormat.PDF_417)
        }
    }

    /** For `registerForActivityResult`: input = expected code (null = any) to title; output = the code. */
    class Contract(private val allowBackup: Boolean = false) : ActivityResultContract<Pair<String?, String?>, String?>() {
        override fun createIntent(context: Context, input: Pair<String?, String?>) =
            intent(context, expected = input.first, title = input.second).putExtra(EXTRA_ALLOW_BACKUP, allowBackup)

        override fun parseResult(resultCode: Int, intent: Intent?): String? =
            if (resultCode == Activity.RESULT_OK) intent?.getStringExtra(EXTRA_CODE) else null
    }

    companion object {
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
