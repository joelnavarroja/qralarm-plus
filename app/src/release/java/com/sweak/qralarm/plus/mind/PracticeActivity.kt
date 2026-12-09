package com.sweak.qralarm.plus.mind

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.RingtoneManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.dialogButtonColors
import com.sweak.qralarm.plus.ui.muted
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Runs one practice full screen: a guided meditation or visualization (spoken by the phone's own
 * voice, with the text on screen too), a breathing rhythm, the affirmations, the vision board or
 * the gratitude page. Opened from "Entrena tu mente" or by a routine step.
 */
class PracticeActivity : ComponentActivity() {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var keyState by mutableStateOf<Pair<Guide, Int>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val t = tts ?: return@TextToSpeech
                val es = Locale("es", "ES")
                ttsReady = t.isLanguageAvailable(es) >= TextToSpeech.LANG_AVAILABLE
                if (ttsReady) {
                    t.language = es
                    t.setSpeechRate(0.9f)
                }
            }
        }
        read(intent)
        setContent {
            PlusTheme {
                keyState?.let { (guide, minutes) ->
                    Practice(guide, minutes, speak = ::speak, bell = ::bell, onDone = ::done, onClose = { finish() })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent) {
        val guide = Guide.of(intent.getStringExtra(EXTRA_GUIDE).orEmpty()) ?: Guide.MEDITATION
        val minutes = intent.getIntExtra(EXTRA_MINUTES, PlusPrefs(this).practiceMinutes).coerceIn(1, 60)
        keyState = guide to minutes
    }

    private fun speak(text: String) {
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, text.hashCode().toString())
    }

    private fun bell() {
        runCatching {
            RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play()
        }
    }

    private fun done(guide: Guide) {
        val prefs = PlusPrefs(this)
        val cutoff = DayPlans.dayKey(prefs, -120)
        prefs.practiceDays = (prefs.practiceDays + "${DayPlans.dayKey(prefs, 0)}/${guide.key}").filter { it >= cutoff }.toSet()
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_GUIDE = "guide"
        private const val EXTRA_MINUTES = "minutes"

        fun launch(context: Context, guide: Guide, minutes: Int? = null) {
            runCatching {
                context.startActivity(
                    Intent(context, PracticeActivity::class.java)
                        .putExtra(EXTRA_GUIDE, guide.key)
                        .apply { if (minutes != null) putExtra(EXTRA_MINUTES, minutes) }
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }
    }
}

private val Calm = Color(0xFF8FD3C8)
private val Sun = Color(0xFFF2B33D)

@Composable
private fun Practice(
    guide: Guide,
    minutes: Int,
    speak: (String) -> Unit,
    bell: () -> Unit,
    onDone: (Guide) -> Unit,
    onClose: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(guide.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (guide) {
                Guide.MEDITATION, Guide.VISUALIZATION -> Guided(guide, minutes, speak, bell, onDone)
                Guide.BREATH -> Breathing(minutes, speak, bell, onDone)
                Guide.AFFIRMATIONS -> AffirmationsPlayer(speak, onDone)
                Guide.VISION -> VisionPlayer(onDone)
                Guide.GRATITUDE -> GratitudePage(onDone, onClose)
            }
        }
        if (guide != Guide.GRATITUDE) {
            TextButton(colors = dialogButtonColors(), onClick = onClose) { Text("Terminar") }
        }
    }
}

/** Elapsed milliseconds since the composable started, ticking. */
@Composable
private fun rememberElapsed(key: Any, step: Long = 100L): Long {
    var start by remember(key) { mutableLongStateOf(System.currentTimeMillis()) }
    var now by remember(key) { mutableLongStateOf(start) }
    LaunchedEffect(key) {
        start = System.currentTimeMillis()
        while (true) {
            now = System.currentTimeMillis()
            delay(step)
        }
    }
    return now - start
}

@Composable
private fun BreathCircle(scale: Float, label: String, sub: String) {
    Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().scale(scale)) {
            drawCircle(Brush.radialGradient(listOf(Calm.copy(alpha = 0.45f), Calm.copy(alpha = 0.05f))))
            drawCircle(Calm.copy(alpha = 0.7f), style = Stroke(width = 2.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 30.sp, fontWeight = FontWeight.Light)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.titleMedium, color = Calm)
        }
    }
}

private fun clock(seconds: Long) = "%d:%02d".format(seconds / 60, seconds % 60)

@Composable
private fun Guided(guide: Guide, minutes: Int, speak: (String) -> Unit, bell: () -> Unit, onDone: (Guide) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val cues = remember(guide, minutes) {
        if (guide == Guide.MEDITATION) Scripts.meditation(minutes) else Scripts.visualization(prefs, minutes)
    }
    val total = minutes * 60_000L
    val elapsed = rememberElapsed(guide to minutes)
    val second = (elapsed / 1000).toInt()
    var said by remember(guide, minutes) { mutableIntStateOf(-1) }
    val current = cues.lastOrNull { it.at <= second }
    LaunchedEffect(current) {
        val index = cues.indexOf(current)
        if (current != null && index > said) {
            said = index
            if (index == 0) bell()
            speak(current.text)
        }
    }
    val finished = elapsed >= total
    LaunchedEffect(finished) {
        if (finished) {
            bell()
            onDone(guide)
        }
    }
    // A slow breath, 5 s in and 5 s out, to follow with the eyes closed or open.
    val breath = (sin(2 * PI * (elapsed % 10_000L) / 10_000.0 - PI / 2) + 1) / 2
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        BreathCircle(0.7f + 0.3f * breath.toFloat(), if (finished) "Hecho" else clock(((total - elapsed).coerceAtLeast(0)) / 1000), "")
        Text(
            if (finished) "Bien hecho. Lleva esta calma a todo lo que hagas hoy." else current?.text.orEmpty(),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun Breathing(minutes: Int, speak: (String) -> Unit, bell: () -> Unit, onDone: (Guide) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    var chosen by remember { mutableIntStateOf(prefs.breathPattern.coerceIn(0, Breath.patterns.lastIndex)) }
    val pattern = Breath.patterns[chosen]
    val total = minutes * 60_000L
    val elapsed = rememberElapsed(chosen, 50L)
    val finished = elapsed >= total
    val inCycle = ((elapsed / 1000.0) % pattern.cycle)
    var acc = 0.0
    var phaseIndex = 0
    for ((i, p) in pattern.phases.withIndex()) {
        if (inCycle < acc + p.second) { phaseIndex = i; break }
        acc += p.second
    }
    val (label, seconds) = pattern.phases[phaseIndex]
    val progress = ((inCycle - acc) / seconds).toFloat().coerceIn(0f, 1f)
    val scale = when (label) {
        "Inspira" -> 0.6f + 0.4f * progress
        "Suelta" -> 1f - 0.4f * progress
        else -> if (pattern.phases.getOrNull(phaseIndex - 1)?.first == "Inspira") 1f else 0.6f
    }
    val cycleNo = (elapsed / 1000 / pattern.cycle).toInt()
    LaunchedEffect(phaseIndex, cycleNo) { if (!finished) speak(label) }
    LaunchedEffect(finished) { if (finished) { bell(); onDone(Guide.BREATH) } }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Breath.patterns.forEachIndexed { i, p ->
                FilterChip(selected = i == chosen, onClick = { chosen = i; prefs.breathPattern = i }, label = { Text(p.name) })
            }
        }
        Text(pattern.note, style = MaterialTheme.typography.bodyMedium, color = muted(), textAlign = TextAlign.Center)
        BreathCircle(
            if (finished) 0.8f else scale,
            if (finished) "Hecho" else label,
            if (finished) "" else "${(seconds - (inCycle - acc)).toInt().coerceAtLeast(0) + 1}"
        )
        Text(clock(((total - elapsed).coerceAtLeast(0)) / 1000), style = MaterialTheme.typography.titleMedium, color = muted())
    }
}

@Composable
private fun AffirmationsPlayer(speak: (String) -> Unit, onDone: (Guide) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val list = remember { Affirmations.list(prefs).ifEmpty { Affirmations.examples } }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(index) {
        if (index < list.size * 2) {
            speak(list[index % list.size])
            delay(7_000)
            index++
        } else onDone(Guide.AFFIRMATIONS)
    }
    Column(
        Modifier.fillMaxWidth().clickable { index++ },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text("Dilo en voz alta, como algo que ya es verdad", style = MaterialTheme.typography.bodyMedium, color = muted())
        Crossfade(targetState = list[index % list.size], label = "affirmation") { text ->
            Text(text, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Sun)
        }
        Text("${(index % list.size) + 1} de ${list.size} · toca para pasar", style = MaterialTheme.typography.bodySmall, color = muted())
    }
}

@Composable
private fun VisionPlayer(onDone: (Guide) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val photos = remember { VisionBoard.photos(context) }
    val lines = remember { Affirmations.list(prefs) }
    if (photos.isEmpty()) {
        Text(
            "Aún no hay fotos. Añádelas en «Entrena tu mente» → Vision board: lo que quieres conseguir, cómo quieres verte, dónde quieres estar.",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        return
    }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(index) {
        delay(6_000)
        if (index + 1 >= photos.size * 2) onDone(Guide.VISION)
        index++
    }
    val file = photos[index % photos.size]
    val bitmap = remember(file) {
        runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeFile(file.path, opts)?.asImageBitmap()
        }.getOrNull()
    }
    Column(
        Modifier.fillMaxSize().clickable { index++ },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
            bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
        if (lines.isNotEmpty()) {
            Text(lines[index % lines.size], fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Sun)
        }
        Text("Siéntelo como si ya fuera tuyo", style = MaterialTheme.typography.bodySmall, color = muted())
    }
}

@Composable
private fun GratitudePage(onDone: (Guide) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val saved = remember { Gratitude.today(prefs) }
    val fields = remember { List(3) { i -> mutableStateOf(saved.getOrElse(i) { "" }) } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Tres cosas buenas de hoy, por pequeñas que sean. Y por qué han pasado: muchas veces, por ti.",
            style = MaterialTheme.typography.titleMedium
        )
        fields.forEachIndexed { i, state ->
            OutlinedTextField(
                value = state.value,
                onValueChange = { state.value = it.take(200) },
                label = { Text("${i + 1}") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        val streak = remember { Gratitude.streak(prefs) }
        if (streak > 1) Text("$streak días seguidos", style = MaterialTheme.typography.labelLarge, color = Sun)
        Button(
            onClick = {
                Gratitude.save(prefs, fields.map { it.value })
                onDone(Guide.GRATITUDE)
                onClose()
            },
            enabled = fields.any { it.value.isNotBlank() },
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) { Text("Guardar") }
        TextButton(colors = dialogButtonColors(), onClick = onClose, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Ahora no") }
    }
}
