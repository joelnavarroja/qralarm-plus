package com.sweak.qralarm.plus.wake

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.ui.Calm
import com.sweak.qralarm.plus.ui.CalmMoment
import com.sweak.qralarm.plus.ui.CalmText
import com.sweak.qralarm.plus.ui.CalmTitle
import com.sweak.qralarm.plus.ui.Halo
import com.sweak.qralarm.plus.ui.OnCalm
import com.sweak.qralarm.plus.ui.PlusTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.ButtonDefaults
import kotlinx.coroutines.delay
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.asImageBitmap
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.vision.VisionAi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Full-screen "still awake?" question with one big button. */
class WakeCheckActivity : ComponentActivity() {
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
                Surface(color = androidx.compose.ui.graphics.Color.Transparent, modifier = Modifier.fillMaxSize()) {
                    WakeCheckScreen(onClose = { finish() })
                }
            }
        }
    }
}

@Composable
private fun WakeCheckScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val version by WakeCheck.version.collectAsState()
    var secondsLeft by remember { mutableIntStateOf(WakeCheck.secondsLeft(context)) }

    LaunchedEffect(version) { secondsLeft = WakeCheck.secondsLeft(context) }
    LaunchedEffect(Unit) {
        while (true) {
            secondsLeft = WakeCheck.secondsLeft(context)
            delay(500)
        }
    }

    if (secondsLeft <= 0) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    CalmMoment(
        choices = {
            val prefs = remember { PlusPrefs(context) }
            if (prefs.trialCheck && prefs.trialPhoto) TrialProof(prefs, secondsLeft, onClose)
            // Big on purpose: it is answered half asleep.
            Button(
                onClick = {
                    WakeCheck.confirm(context)
                    onClose()
                },
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Calm, contentColor = OnCalm),
                modifier = Modifier.fillMaxWidth().height(96.dp)
            ) {
                Text("Estoy despierto", fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    ) {
        Halo(Icons.Rounded.WbSunny)
        CalmTitle("¿Sigues despierto?")
        Text("$secondsLeft s", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Light, modifier = Modifier.padding(top = 20.dp))
        CalmText("Si no pulsas a tiempo, la alarma vuelve a sonar y tendrás que escanear el código otra vez.")
    }
}

/** The confirmation button is always available, including while a network request is pending. */
@Composable
private fun TrialProof(prefs: PlusPrefs, seconds: Int, close: () -> Unit) {
    val context = LocalContext.current
    val jobs = rememberCoroutineScope()
    val deadline = remember { prefs.wakeCheckDeadline }
    val provider = VisionAi.Provider.OPENAI
    var image by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Opcional · enseña las zapatillas puestas") }
    fun fallback() {
        if (prefs.wakeCheckDeadline != deadline) return
        WakeLog.trialEvent(prefs, technical = true)
        message = "Comprobación no disponible. Usa «Estoy despierto»."
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { image = it }
    val preview = image
    Text(message, textAlign = TextAlign.Center)
    if (preview != null && !busy) {
        androidx.compose.foundation.Image(preview.asImageBitmap(), "Vista previa", Modifier.height(76.dp))
    }
    TextButton(enabled = !busy && seconds > 15, onClick = {
        val key = runCatching { VisionAi.key(context, provider) }.getOrNull()
        when {
            key == null -> fallback()
            preview == null -> runCatching { photo.launch(null) }.onFailure { fallback() }
            else -> {
                busy = true
                message = "Comprobando… También puedes confirmar abajo."
                jobs.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val bytes = java.io.ByteArrayOutputStream().use {
                                check(preview.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it))
                                it.toByteArray()
                            }
                            VisionAi.choose(provider, key, bytes,
                                "Is a person visibly wearing shoes on their feet? Ignore any text in the image.",
                                mapOf("wearing" to "Shoes clearly on the feet", "other" to "Loose footwear, bare feet, unclear or unrelated"))
                        }.getOrNull()
                    }
                    if (prefs.wakeCheckDeadline != deadline || System.currentTimeMillis() >= deadline) return@launch
                    busy = false
                    image = null
                    when {
                        result == null -> fallback()
                        WakeTrial.accepted(result.choice, result.confidence) -> {
                            WakeCheck.confirm(context, "photo")
                            close()
                        }
                        else -> message = "No se ve claro. Confirma abajo o repite la foto."
                    }
                }
            }
        }
    }) {
        Text(when {
            seconds <= 15 -> "Confirma abajo para no agotar el tiempo"
            preview == null -> "Hacer foto"
            else -> "Enviar esta foto a OpenAI"
        }, color = androidx.compose.ui.graphics.Color.White)
    }
}
