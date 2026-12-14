package com.sweak.qralarm.plus.mind

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.border
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.routine.RoutineEngine
import com.sweak.qralarm.plus.routine.StepMode
import com.sweak.qralarm.plus.ui.PlusTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Runs one practice full screen, calm and wordless: a guided meditation or visualization (the
 * guidance as slow text, no robot voice), a breathing rhythm led by the circle and gentle
 * vibrations, the affirmations, the vision board or the gratitude journal. A singing bowl opens
 * and closes; rain, sea or a warm drone plays underneath if you want. Opened from "Entrena tu
 * mente" or by a routine step (a step waiting on this practice moves on when it is done).
 */
class PracticeActivity : ComponentActivity() {

    private var keyState by mutableStateOf<Pair<Guide, Int>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Soundscape.prepare()
        read(intent)
        setContent {
            PlusTheme {
                keyState?.let { (guide, minutes) ->
                    BackHandler { finish() }
                    Practice(guide, minutes, onDone = ::done, onClose = { finish() })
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

    private fun done(guide: Guide) {
        com.sweak.qralarm.plus.wake.WakeMission.onPractice(this, guide)
        val prefs = PlusPrefs(this)
        val cutoff = DayPlans.dayKey(prefs, -120)
        prefs.practiceDays = (prefs.practiceDays + "${DayPlans.dayKey(prefs, 0)}/${guide.key}").filter { it >= cutoff }.toSet()
        // A routine step that is this practice (and has no timer of its own) is done too.
        val snapshot = RoutineEngine.snapshot(this)
        val step = snapshot.step
        if (snapshot.active && snapshot.waitUntil <= 0 && step != null && step.mode != StepMode.TIMER &&
            Guide.of(step.mediaLink) == guide
        ) RoutineEngine.next(this)
    }

    override fun onDestroy() {
        // Gratitude plays nothing: it must not stop a pomodoro's background sound.
        if (keyState?.first != Guide.GRATITUDE) Soundscape.stopAmbient()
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

        /** Days in a row (up to today or yesterday) with any practice done. */
        fun streak(prefs: PlusPrefs): Int {
            val days = prefs.practiceDays.map { it.substringBefore('/') }.toSet()
            var offset = if (DayPlans.dayKey(prefs, 0) in days) 0 else -1
            var n = 0
            while (DayPlans.dayKey(prefs, offset) in days) { n++; offset-- }
            return n
        }
    }
}

private val Calm = Color(0xFF9FE3D6)
private val Sun = Color(0xFFF2C56B)
private val Ink = Color(0xFFF4F1EA)
private val Night1 = Color(0xFF0C2530)
private val Night2 = Color(0xFF1A1B3A)
private val Night3 = Color(0xFF2B1530)

@Composable
private fun Practice(guide: Guide, minutes: Int, onDone: (Guide) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val withSound = guide != Guide.GRATITUDE
    var ambient by remember { mutableIntStateOf(prefs.practiceAmbient.coerceIn(0, Soundscape.Ambient.entries.lastIndex)) }
    var haptics by remember { mutableStateOf(prefs.practiceHaptics) }
    var eyesClosed by remember { mutableStateOf(false) }
    var song by remember { mutableStateOf(prefs.practiceSong) }
    var choosing by remember { mutableStateOf(false) }
    val pickSong = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            song = uri.toString()
            prefs.practiceSong = song
            ambient = Soundscape.Ambient.SONG.ordinal
            prefs.practiceAmbient = ambient
        }
    }
    DisposableEffect(ambient, withSound, song) {
        if (withSound) Soundscape.startAmbient(context, Soundscape.Ambient.entries[ambient], song)
        onDispose { if (withSound) Soundscape.stopAmbient() }
    }

    // A slow drift of night colours behind everything.
    val drift = rememberInfiniteTransition(label = "drift")
    val shift by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Reverse), label = "shift")
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(lerp(Night1, Night2, shift), lerp(Night2, Night3, shift), Color(0xFF07090F))))
                drawCircle(
                    Brush.radialGradient(
                        listOf(Calm.copy(alpha = 0.10f + 0.06f * shift), Color.Transparent),
                        center = Offset(size.width * (0.3f + 0.4f * shift), size.height * 0.35f),
                        radius = size.width * 0.9f
                    )
                )
            }
    ) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(guide.title, style = MaterialTheme.typography.titleMedium, color = Ink.copy(alpha = 0.75f), modifier = Modifier.weight(1f))
                if (withSound) {
                    Box {
                        TextButton(onClick = { choosing = true }) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = "Música de fondo", tint = Calm, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(Soundscape.Ambient.entries[ambient].label, color = Calm)
                        }
                        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                            Soundscape.Ambient.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (option == Soundscape.Ambient.SONG) (if (song == null) "Elegir tu música…" else "Tu música (cambiar…)") else option.label,
                                            fontWeight = if (option.ordinal == ambient) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        choosing = false
                                        if (option == Soundscape.Ambient.SONG && (song == null || option.ordinal == ambient)) {
                                            pickSong.launch(arrayOf("audio/*"))
                                        } else {
                                            ambient = option.ordinal
                                            prefs.practiceAmbient = ambient
                                        }
                                    }
                                )
                            }
                        }
                    }
                    if (guide == Guide.BREATH || guide == Guide.MEDITATION || guide == Guide.VISUALIZATION) {
                        IconButton(onClick = { haptics = !haptics; prefs.practiceHaptics = haptics }) {
                            Icon(Icons.Rounded.Vibration, contentDescription = "Vibración guía", tint = if (haptics) Calm else Ink.copy(alpha = 0.3f))
                        }
                        IconButton(onClick = { eyesClosed = true }) {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = "Ojos cerrados", tint = Ink.copy(alpha = 0.7f))
                        }
                    }
                }
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Ink.copy(alpha = 0.7f)) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when (guide) {
                    Guide.MEDITATION, Guide.VISUALIZATION -> Guided(guide, minutes, haptics, onDone, onClose)
                    Guide.BREATH -> Breathing(minutes, haptics, onDone, onClose)
                    Guide.AFFIRMATIONS -> AffirmationsPlayer(onDone, onClose)
                    Guide.VISION -> VisionPlayer(onDone)
                    Guide.GRATITUDE -> GratitudePage(onDone, onClose)
                }
            }
        }
        if (eyesClosed) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f)).clickable { eyesClosed = false },
                contentAlignment = Alignment.BottomCenter
            ) {
                Text(
                    "Cierra los ojos: las vibraciones te guían.\nToca la pantalla para volver.",
                    color = Ink.copy(alpha = 0.35f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(48.dp)
                )
            }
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

/** The breathing orb: a glow that grows and shrinks, and a ring for how far the phase has gone. */
@Composable
private fun Orb(scale: Float, ring: Float?, label: String, sub: String) {
    Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2 * (0.55f + 0.4f * scale)
            drawCircle(Brush.radialGradient(listOf(Calm.copy(alpha = 0.32f), Calm.copy(alpha = 0.0f)), radius = r * 1.5f), radius = r * 1.5f)
            drawCircle(Brush.radialGradient(listOf(Calm.copy(alpha = 0.55f), Calm.copy(alpha = 0.12f)), radius = r), radius = r)
            if (ring != null) {
                val inset = 6.dp.toPx()
                drawCircle(Ink.copy(alpha = 0.08f), style = Stroke(2.dp.toPx()), radius = size.minDimension / 2 - inset)
                drawArc(
                    Ink.copy(alpha = 0.55f), -90f, 360f * ring, false,
                    topLeft = Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Crossfade(targetState = label, animationSpec = tween(600), label = "orb") {
                Text(it, fontSize = 30.sp, fontWeight = FontWeight.Light, color = Ink)
            }
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.titleSmall, color = Ink.copy(alpha = 0.6f))
        }
    }
}

private fun clock(seconds: Long) = "%d:%02d".format(seconds / 60, seconds % 60)

/** The end of a practice: the bowl, a word, the streak, and back. */
@Composable
private fun Finished(text: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val streak = remember { PracticeActivity.streak(PlusPrefs(context)) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Orb(0.6f, null, "Hecho", "")
        Text(text, style = MaterialTheme.typography.titleLarge, color = Ink, textAlign = TextAlign.Center)
        if (streak > 1) Text("$streak días seguidos entrenando tu mente", color = Sun, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onClose,
            colors = ButtonDefaults.buttonColors(containerColor = Calm, contentColor = Night1),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().height(54.dp)
        ) { Text("Seguir", style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun Guided(guide: Guide, minutes: Int, haptics: Boolean, onDone: (Guide) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val cues = remember(guide, minutes) {
        if (guide == Guide.MEDITATION) Scripts.meditation(minutes) else Scripts.visualization(prefs, minutes)
    }
    val total = minutes * 60_000L
    val elapsed = rememberElapsed(guide to minutes)
    val second = (elapsed / 1000).toInt()
    val current = cues.lastOrNull { it.at <= second }
    val finished = elapsed >= total
    LaunchedEffect(Unit) { Soundscape.bowl() }
    LaunchedEffect(finished) {
        if (finished) {
            Soundscape.bowl()
            onDone(guide)
        }
    }
    // A slow breath, 5 s in and 5 s out, to follow with the eyes or, closed, with the vibrations.
    val phase = (elapsed / 5_000L).toInt()
    LaunchedEffect(phase, haptics) {
        if (haptics && !finished && second >= 3) {
            if (phase % 2 == 0) Soundscape.inhale(context) else Soundscape.exhale(context)
        }
    }
    if (finished) {
        Finished(
            if (guide == Guide.MEDITATION) "Lleva esta calma a lo que hagas ahora." else "Ya sabes quién eres. Ve a demostrarlo.",
            onClose
        )
        return
    }
    val breath = (sin(2 * PI * (elapsed % 10_000L) / 10_000.0 - PI / 2) + 1) / 2
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(28.dp)) {
        Orb(breath.toFloat(), elapsed.toFloat() / total, if (breath > 0.5) "Inspira" else "Suelta", clock(((total - elapsed).coerceAtLeast(0)) / 1000))
        Crossfade(targetState = current?.text.orEmpty(), animationSpec = tween(1_400), label = "cue") { text ->
            Text(
                text,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Light,
                lineHeight = 32.sp,
                color = Ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().height(140.dp)
            )
        }
    }
}

@Composable
private fun Breathing(minutes: Int, haptics: Boolean, onDone: (Guide) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    var chosen by remember { mutableIntStateOf(prefs.breathPattern.coerceIn(0, Breath.patterns.lastIndex)) }
    val pattern = Breath.patterns[chosen]
    val total = minutes * 60_000L
    val elapsed = rememberElapsed(chosen, 40L)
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
    // Eased, so the orb moves like lungs do, not like a clock.
    val eased = ((1 - kotlin.math.cos(PI * progress)) / 2).toFloat()
    val scale = when (label) {
        "Inspira" -> eased
        "Suelta" -> 1f - eased
        else -> if (pattern.phases.getOrNull(phaseIndex - 1)?.first == "Inspira") 1f else 0f
    }
    val cycleNo = (elapsed / 1000 / pattern.cycle).toInt()
    LaunchedEffect(Unit) { Soundscape.bowl() }
    LaunchedEffect(phaseIndex, cycleNo) {
        if (!finished && haptics) when (label) {
            "Inspira" -> Soundscape.inhale(context)
            "Suelta" -> Soundscape.exhale(context)
            else -> Soundscape.hold(context)
        }
    }
    LaunchedEffect(finished) { if (finished) { Soundscape.bowl(); onDone(Guide.BREATH) } }
    if (finished) {
        Finished("Tu cuerpo ya está en calma. Quédate con esta sensación.", onClose)
        return
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Breath.patterns.forEachIndexed { i, p ->
                FilterChip(
                    selected = i == chosen,
                    onClick = { chosen = i; prefs.breathPattern = i },
                    label = { Text(p.name) },
                    colors = FilterChipDefaults.filterChipColors(
                        labelColor = Ink.copy(alpha = 0.7f),
                        selectedContainerColor = Calm.copy(alpha = 0.25f),
                        selectedLabelColor = Ink
                    )
                )
            }
        }
        Text(pattern.note, style = MaterialTheme.typography.bodyMedium, color = Ink.copy(alpha = 0.6f), textAlign = TextAlign.Center)
        Orb(scale, progress, label, "${(seconds - (inCycle - acc)).toInt().coerceAtLeast(0) + 1}")
        Text(clock(((total - elapsed).coerceAtLeast(0)) / 1000), style = MaterialTheme.typography.titleMedium, color = Ink.copy(alpha = 0.5f))
    }
}

@Composable
private fun AffirmationsPlayer(onDone: (Guide) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val list = remember { Affirmations.list(prefs).ifEmpty { Affirmations.today() } }
    var index by remember { mutableIntStateOf(0) }
    val finished = index >= list.size * 2
    LaunchedEffect(index) {
        if (index == 0) Soundscape.bowl(0.5f)
        if (!finished) {
            delay(8_000)
            index++
        } else onDone(Guide.AFFIRMATIONS)
    }
    if (finished) {
        Finished("Lo que te dices, lo acabas haciendo.", onClose)
        return
    }
    Column(
        Modifier.fillMaxWidth().clickable { index++ },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        Text("Dilo en voz alta, despacio, como algo que ya es verdad", style = MaterialTheme.typography.bodyMedium, color = Ink.copy(alpha = 0.6f), textAlign = TextAlign.Center)
        Crossfade(targetState = list[index % list.size], animationSpec = tween(1_200), label = "affirmation") { text ->
            Text(text, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Sun)
        }
        Text("${(index % list.size) + 1} de ${list.size} · toca para pasar", style = MaterialTheme.typography.bodySmall, color = Ink.copy(alpha = 0.4f))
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
            color = Ink,
            textAlign = TextAlign.Center
        )
        return
    }
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(index) {
        delay(7_000)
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
        Crossfade(targetState = bitmap, animationSpec = tween(1_200), modifier = Modifier.weight(1f), label = "vision") { image ->
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
                image?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
        }
        if (lines.isNotEmpty()) {
            Text(lines[index % lines.size], fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Sun)
        }
        Text("Siéntelo como si ya fuera tuyo", style = MaterialTheme.typography.bodySmall, color = Ink.copy(alpha = 0.5f))
    }
}

/** The questions of the journal: something good, someone, something you did. */
private val GRATITUDE_PROMPTS = listOf(
    "Algo bueno que ha pasado hoy",
    "Alguien a quien dar las gracias",
    "Algo que has hecho bien tú"
)

private val GratitudeEmoji = listOf("☀️", "🤝", "💪")

/**
 * Three good things, written like a page of a diary: a warm glow on top, three numbered cards that
 * light up as they are filled, a letter from a past day, and the three of them shown back when saved.
 */
@Composable
private fun GratitudePage(onDone: (Guide) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val saved = remember { Gratitude.today(prefs) }
    val fields = remember { List(3) { i -> mutableStateOf(saved.getOrElse(i) { "" }) } }
    // A day from at least a week ago, to read again: what you were thankful for then.
    val memory = remember { Gratitude.memory(prefs) }
    var done by remember { mutableStateOf(false) }
    val morning = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) in 4..14 }
    val filled = fields.count { it.value.isNotBlank() }
    val glow = rememberInfiniteTransition(label = "glow")
    val breathe by glow.animateFloat(0.85f, 1.1f, infiniteRepeatable(tween(3_000), RepeatMode.Reverse), label = "breathe")

    if (done) {
        val streak = remember { Gratitude.streak(prefs) }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.size(120.dp).scale(breathe).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Sun, Sun.copy(alpha = 0.35f), Color.Transparent))),
                contentAlignment = Alignment.Center
            ) { Text("🙏", fontSize = 48.sp) }
            Text("Gracias", fontSize = 40.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = Ink)
            Text(
                if (morning) "Llévatelo contigo hoy." else "Mañana, al despertar, lo vuelves a leer.",
                style = MaterialTheme.typography.titleMedium, color = Ink.copy(alpha = 0.8f), textAlign = TextAlign.Center
            )
            if (streak > 1) {
                Text(
                    "🔥 $streak días seguidos dando las gracias",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Night1,
                    modifier = Modifier.clip(CircleShape).background(Sun).padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            fields.mapIndexedNotNull { i, f -> f.value.trim().takeIf { it.isNotEmpty() }?.let { i to it } }.forEach { (i, text) ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Sun.copy(alpha = 0.12f)).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(GratitudeEmoji[i], fontSize = 24.sp)
                    Spacer(Modifier.width(12.dp))
                    Text(text, style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Serif, color = Ink)
                }
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onClose,
                colors = ButtonDefaults.buttonColors(containerColor = Sun, contentColor = Night1),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text("Seguir", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        }
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // A warm sun that breathes, brighter with each line written.
        Box(
            Modifier.size(96.dp).scale(breathe).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Sun.copy(alpha = 0.55f + 0.15f * filled), Sun.copy(alpha = 0.15f), Color.Transparent))),
            contentAlignment = Alignment.Center
        ) { Text(if (morning) "🌅" else "🌙", fontSize = 40.sp) }
        Text("Tres cosas buenas", fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, color = Ink, textAlign = TextAlign.Center)
        Text(
            if (morning) "Empieza el día con lo bueno. Por pequeño que sea: muchas veces ha pasado por ti."
            else "Antes de cerrar el día, quédate con lo bueno. Por pequeño que sea: muchas veces ha pasado por ti.",
            style = MaterialTheme.typography.bodyLarge, color = Ink.copy(alpha = 0.75f), textAlign = TextAlign.Center
        )
        // 1 · 2 · 3, lit as they are written.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { i ->
                Box(Modifier.size(width = 28.dp, height = 6.dp).clip(CircleShape).background(if (fields[i].value.isNotBlank()) Sun else Ink.copy(alpha = 0.15f)))
            }
        }
        fields.forEachIndexed { i, state ->
            val lit = state.value.isNotBlank()
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (lit) Sun.copy(alpha = 0.13f) else Ink.copy(alpha = 0.05f))
                    .border(1.dp, if (lit) Sun.copy(alpha = 0.7f) else Ink.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).background(if (lit) Sun else Ink.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (lit) Text("✓", color = Night1, fontWeight = FontWeight.Bold)
                        else Text(GratitudeEmoji[i], fontSize = 15.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(GRATITUDE_PROMPTS[i], style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = if (lit) Sun else Ink.copy(alpha = 0.7f))
                }
                androidx.compose.material3.TextField(
                    value = state.value,
                    onValueChange = { state.value = it.take(200) },
                    placeholder = { Text("Escríbelo aquí…", color = Ink.copy(alpha = 0.35f), fontFamily = FontFamily.Serif) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif, color = Ink),
                    colors = androidx.compose.material3.TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = Sun
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (memory != null) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Night2.copy(alpha = 0.9f), Calm.copy(alpha = 0.12f))))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("✉️  UNA CARTA DEL ${memory.first.uppercase()}", style = MaterialTheme.typography.labelMedium, letterSpacing = 1.sp, color = Calm)
                memory.second.forEach {
                    Text("«$it»", style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, color = Ink.copy(alpha = 0.9f))
                }
            }
        }
        Button(
            onClick = {
                Gratitude.save(prefs, fields.map { it.value })
                Soundscape.bowl(0.6f)
                onDone(Guide.GRATITUDE)
                done = true
            },
            enabled = filled > 0,
            colors = ButtonDefaults.buttonColors(containerColor = Sun, contentColor = Night1),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().height(58.dp)
        ) { Text(if (filled == 3) "Guardar mis tres ✨" else "Guardar en mi diario", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        TextButton(onClick = onClose) { Text("Ahora no", color = Ink.copy(alpha = 0.6f)) }
    }
}

/** "3 de diciembre" for a day key. */
internal fun gratitudeDayLabel(day: String): String = runCatching {
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day)!!
    SimpleDateFormat("d 'de' MMMM", Locale("es", "ES")).format(date)
}.getOrDefault(day)
