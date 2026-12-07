package com.sweak.qralarm.plus.mind

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.Wins
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.dialogButtonColors
import com.sweak.qralarm.plus.ui.muted
import com.sweak.qralarm.plus.ui.plusAccent
import java.util.UUID
import kotlin.random.Random

/**
 * Something got done: a short celebration (confetti, the day's wins, a line from someone who
 * knows) and the chance to keep the moment, with a feeling, a line and a photo. Doing is what
 * counts; feeling it is what makes you come back.
 */
class CelebrateActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) buzz()
        val kind = intent.getStringExtra(EXTRA_KIND) ?: KIND_GOAL
        val what = intent.getStringExtra(EXTRA_WHAT).orEmpty()
        setContent {
            PlusTheme {
                Celebration(kind, what, onClose = { finish() })
            }
        }
    }

    private fun buzz() = runCatching {
        getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 40, 60, 40, 60, 120), -1))
    }

    companion object {
        const val KIND_GOAL = "goal"
        const val KIND_ALL_GOALS = "day"
        const val KIND_MORNING = "morning"
        const val KIND_NIGHT = "night"
        const val KIND_CREED = "creed"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_WHAT = "what"

        /** Opens the celebration, unless the user turned celebrations off. */
        fun launch(context: Context, kind: String, what: String = "") {
            if (!PlusPrefs(context).celebrate) return
            runCatching {
                context.startActivity(
                    Intent(context, CelebrateActivity::class.java)
                        .putExtra(EXTRA_KIND, kind)
                        .putExtra(EXTRA_WHAT, what)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }

        /** A goal was ticked: the last one of the day gets the bigger celebration. */
        fun goalDone(context: Context, day: String, goalText: String) {
            val prefs = PlusPrefs(context)
            val plan = DayPlans.get(prefs, day).written
            launch(context, if (plan.isNotEmpty() && plan.all { it.done }) KIND_ALL_GOALS else KIND_GOAL, goalText)
        }
    }
}

private fun headline(kind: String) = when (kind) {
    CelebrateActivity.KIND_ALL_GOALS -> "¡Día redondo!"
    CelebrateActivity.KIND_MORNING -> "Mañana ganada"
    CelebrateActivity.KIND_NIGHT -> "Día cerrado"
    CelebrateActivity.KIND_CREED -> "Fiel a tu código"
    else -> "¡Hecho!"
}

private fun emoji(kind: String) = when (kind) {
    CelebrateActivity.KIND_ALL_GOALS -> "🏆"
    CelebrateActivity.KIND_MORNING -> "☀️"
    CelebrateActivity.KIND_NIGHT -> "🌙"
    CelebrateActivity.KIND_CREED -> "🧭"
    else -> "✅"
}

@Composable
private fun Celebration(kind: String, what: String, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val (accent, onAccent) = plusAccent()
    val wins = remember { Wins.forDay(prefs, DayPlans.dayKey(prefs, 0)) }
    val goals = remember { DayPlans.today(prefs).written }
    val streak = remember { Wins.streak(prefs) }
    val quote = remember { Quotes.pick(Quote.Tag.GROWTH, Quote.Tag.FOCUS, Quote.Tag.MIND, salt = 3) }
    var feeling by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val photoName = remember { "${UUID.randomUUID()}.jpg" }
    var photoTaken by remember { mutableStateOf(false) }
    val photo = remember(photoTaken) {
        if (!photoTaken) null else runCatching {
            val file = Moments.photoFile(context, photoName)
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeFile(file.path, opts)?.asImageBitmap()
        }.getOrNull()
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) photoTaken = true }
    val launchCamera = {
        runCatching { takePicture.launch(Moments.photoUri(context, Moments.photoFile(context, photoName))) }
            .onFailure { Toast.makeText(context, "No se ha podido abrir la cámara", Toast.LENGTH_SHORT).show() }
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera()
    }
    val hasSomething = feeling.isNotBlank() || note.isNotBlank() || photoTaken

    fun save() {
        Moments.add(
            prefs,
            Moment(
                at = System.currentTimeMillis(),
                kind = kind,
                title = what.ifBlank { headline(kind) },
                note = note.trim(),
                feeling = feeling,
                photo = if (photoTaken) photoName else ""
            )
        )
        Toast.makeText(context, "Momento guardado en tus victorias", Toast.LENGTH_SHORT).show()
        onClose()
    }

    Box(Modifier.fillMaxSize()) {
        Confetti(Modifier.fillMaxSize())
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            Text(emoji(kind), fontSize = 64.sp)
            Spacer(Modifier.height(8.dp))
            Text(headline(kind), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (what.isNotBlank()) {
                Text(what, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                // Progress, never a "0 of": right after doing something, show what is done.
                listOfNotNull(
                    if ((kind == CelebrateActivity.KIND_GOAL || kind == CelebrateActivity.KIND_ALL_GOALS) && goals.isNotEmpty())
                        "${goals.count { it.done }} de ${goals.size} objetivos de hoy" else null,
                    if (wins.achieved > 0) "${wins.achieved} de ${wins.possible} victorias" else null,
                    if (wins.won) "día ganado" else null,
                    if (streak > 1) "racha de $streak días" else null
                ).joinToString(" · "),
                style = MaterialTheme.typography.titleSmall,
                color = accent,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            Text(
                "«${quote.text}»",
                style = MaterialTheme.typography.bodyLarge,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center
            )
            Text("— ${quote.author}", style = MaterialTheme.typography.bodySmall, color = muted(), modifier = Modifier.padding(top = 4.dp))

            Spacer(Modifier.height(28.dp))
            Text("¿Cómo te sientes?", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Moments.FEELINGS.forEach { (icon, label) ->
                    val on = feeling == icon
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (on) accent.copy(alpha = 0.25f) else LocalContentColor.current.copy(alpha = 0.06f))
                            .border(1.dp, if (on) accent else Color.Transparent, RoundedCornerShape(16.dp))
                            .clickable { feeling = if (on) "" else icon }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(icon, fontSize = 26.sp)
                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(200) },
                placeholder = { Text("Una línea para recordarlo (opcional)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            if (photo != null) {
                Image(
                    photo,
                    contentDescription = "Tu foto",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(20.dp))
                )
                TextButton(colors = dialogButtonColors(), onClick = { launchCamera() }) { Text("Repetir la foto") }
            } else {
                OutlinedButton(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                        if (granted) launchCamera() else askCamera.launch(Manifest.permission.CAMERA)
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PhotoCamera, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Foto del momento")
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { if (hasSomething) save() else onClose() },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text(if (hasSomething) "Guardar el momento" else "Seguir", style = MaterialTheme.typography.titleMedium) }
            if (hasSomething) {
                TextButton(colors = dialogButtonColors(), onClick = onClose) { Text("No guardar") }
            }
        }
    }
}

private class Piece(val x: Float, val speed: Float, val size: Float, val spin: Float, val delay: Float, val color: Color)

/** A few seconds of falling confetti. */
@Composable
private fun Confetti(modifier: Modifier) {
    val colors = listOf(Color(0xFFFFD54F), Color(0xFFFF8A80), Color(0xFF8C9EFF), Color(0xFF80DEEA), Color(0xFF5BD08A), Color(0xFFB39DDB))
    val pieces = remember {
        List(70) {
            Piece(
                x = Random.nextFloat(),
                speed = 0.5f + Random.nextFloat() * 0.8f,
                size = 6f + Random.nextFloat() * 10f,
                spin = Random.nextFloat() * 720f - 360f,
                delay = Random.nextFloat() * 0.5f,
                color = colors.random()
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "confetti")
    val t by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(3_200, easing = LinearEasing)), label = "t")
    var finished by remember { mutableStateOf(false) }
    if (t > 0.97f) finished = true
    if (finished) return
    Canvas(modifier) {
        pieces.forEach { p ->
            val progress = ((t - p.delay) * p.speed * 1.6f).coerceAtLeast(0f)
            if (progress <= 0f || progress > 1.1f) return@forEach
            val x = p.x * size.width + kotlin.math.sin((progress * 6 + p.x * 10).toDouble()).toFloat() * 24f
            val y = -20f + progress * (size.height + 40f)
            rotate(p.spin * progress, Offset(x, y)) {
                drawRect(p.color.copy(alpha = 0.9f), Offset(x - p.size / 2, y - p.size / 4), Size(p.size, p.size / 2))
            }
        }
    }
}
