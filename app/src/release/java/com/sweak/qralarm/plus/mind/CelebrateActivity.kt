package com.sweak.qralarm.plus.mind

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.material3.MaterialTheme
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
        // Heard too, not only seen: a bowl for every win (the day won adds its fanfare).
        Soundscape.bowl(0.7f)
    }

    companion object {
        const val KIND_GOAL = "goal"
        const val KIND_ALL_GOALS = "day"
        const val KIND_MORNING = "morning"
        const val KIND_NIGHT = "night"
        const val KIND_CREED = "creed"
        const val KIND_EXTRA = "extra"
        const val KIND_WEEK_GOAL = "week_goal"
        const val KIND_WEEK_ALL = "week_all"
        const val KIND_WEEK_PLANNED = "week_planned"
        const val KIND_WORD = "word"
        const val KIND_WORD_ALL = "word_all"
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

        /** A commitment of Palabra dada kept: the last one of the day gets the bigger celebration. */
        fun wordDone(context: Context, item: WordItem) {
            val prefs = PlusPrefs(context)
            val daily = Word.items(prefs).filter { !it.weekly }
            val all = !item.weekly && daily.isNotEmpty() && daily.all { Word.isDone(prefs, it) }
            launch(context, if (all) KIND_WORD_ALL else KIND_WORD, item.text)
        }

        /** Ticks [item] and, when it becomes kept, celebrates it. */
        fun toggleWord(context: Context, item: WordItem) {
            val prefs = PlusPrefs(context)
            Word.toggle(prefs, item)
            if (Word.isDone(prefs, item)) wordDone(context, item)
        }

        /** Ticks one moment of [item]; the celebration waits for the last one. */
        fun toggleWordMoment(context: Context, item: WordItem, index: Int) {
            val prefs = PlusPrefs(context)
            val before = Word.isDone(prefs, item)
            Word.toggleMoment(prefs, item, index)
            if (!before && Word.isDone(prefs, item)) wordDone(context, item)
        }

        /** One of the "if there is time" extras: a smaller win, still felt. */
        fun extraDone(context: Context, goalText: String) = launch(context, KIND_EXTRA, goalText)
    }
}

private fun headline(kind: String) = when (kind) {
    CelebrateActivity.KIND_ALL_GOALS -> "¡Día redondo!"
    CelebrateActivity.KIND_MORNING -> "Mañana ganada"
    CelebrateActivity.KIND_NIGHT -> "Día cerrado"
    CelebrateActivity.KIND_CREED -> "Fiel a tu código"
    CelebrateActivity.KIND_EXTRA -> "¡Y encima esto!"
    CelebrateActivity.KIND_WEEK_GOAL -> "Objetivo de la semana"
    CelebrateActivity.KIND_WEEK_ALL -> "¡Semana cumplida!"
    CelebrateActivity.KIND_WEEK_PLANNED -> "Semana preparada"
    CelebrateActivity.KIND_WORD -> "Palabra cumplida"
    CelebrateActivity.KIND_WORD_ALL -> "¡Has cumplido tu palabra!"
    else -> "¡Hecho!"
}

/** Each kind of win has its own colour and symbol. */
private fun tint(kind: String) = when (kind) {
    CelebrateActivity.KIND_ALL_GOALS -> Color(0xFFFFC94D)
    CelebrateActivity.KIND_MORNING -> Color(0xFFFFB067)
    CelebrateActivity.KIND_NIGHT -> Color(0xFFB9A4FF)
    CelebrateActivity.KIND_CREED -> Color(0xFF6FD6E8)
    CelebrateActivity.KIND_EXTRA -> Color(0xFF7FD8C9)
    CelebrateActivity.KIND_WEEK_GOAL, CelebrateActivity.KIND_WEEK_PLANNED -> Color(0xFFFF9EC7)
    CelebrateActivity.KIND_WEEK_ALL -> Color(0xFFFFC94D)
    CelebrateActivity.KIND_WORD -> Color(0xFF9FD3FF)
    CelebrateActivity.KIND_WORD_ALL -> Color(0xFFFFC94D)
    else -> Color(0xFF5BD08A)
}

private fun symbol(kind: String): ImageVector = when (kind) {
    CelebrateActivity.KIND_ALL_GOALS -> Icons.Rounded.EmojiEvents
    CelebrateActivity.KIND_MORNING -> Icons.Rounded.WbSunny
    CelebrateActivity.KIND_NIGHT -> Icons.Rounded.NightsStay
    CelebrateActivity.KIND_CREED -> Icons.Rounded.Explore
    CelebrateActivity.KIND_WEEK_ALL, CelebrateActivity.KIND_WORD_ALL -> Icons.Rounded.EmojiEvents
    else -> Icons.Rounded.Check
}

private val OnTint = Color(0xFF15112B)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Celebration(kind: String, what: String, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val tint = tint(kind)
    val wins = remember { Wins.forDay(prefs, DayPlans.dayKey(prefs, 0)) }
    val goals = remember { DayPlans.today(prefs).written }
    val streak = remember { Wins.streak(prefs) }
    // This win is the one that wins the day: its own moment, once a day.
    val dayJustWon = remember {
        val today = DayPlans.dayKey(prefs, 0)
        (wins.won && prefs.dayWonShown != today).also { if (it) { prefs.dayWonShown = today; Soundscape.fanfare() } }
    }
    val totalWon = remember { runCatching { com.sweak.qralarm.plus.stats.Rewards.dayStats(prefs).won }.getOrDefault(0) }
    val prize = remember { if (dayJustWon) runCatching { com.sweak.qralarm.plus.stats.Rewards.next(prefs) }.getOrNull() else null }
    val quote = remember { Quotes.pick(Quote.Tag.GROWTH, Quote.Tag.FOCUS, Quote.Tag.MIND, salt = 3) }
    var keeping by rememberSaveable { mutableStateOf(false) }
    var feeling by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val photoName = rememberSaveable { "${UUID.randomUUID()}.jpg" }
    var photoTaken by rememberSaveable { mutableStateOf(false) }
    val photo = remember(photoTaken) {
        if (!photoTaken) null else runCatching {
            val file = Moments.photoFile(context, photoName)
            Photos.decode(file, sample = 4)?.asImageBitmap()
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
    // Progress, never a "0 of": right after doing something, show what is done.
    val extras = remember { DayPlans.today(prefs).extrasWritten }
    val stats = remember {
        listOfNotNull(
            if ((kind == CelebrateActivity.KIND_GOAL || kind == CelebrateActivity.KIND_ALL_GOALS) && goals.isNotEmpty())
                "${goals.count { it.done }}/${goals.size} objetivos" else null,
            if (kind == CelebrateActivity.KIND_EXTRA && extras.isNotEmpty()) "${extras.count { it.done }}/${extras.size} extras" else null,
            if (kind == CelebrateActivity.KIND_WORD || kind == CelebrateActivity.KIND_WORD_ALL)
                Word.progress(prefs).first.let { (d, t) -> if (t > 0) "$d/$t de tu palabra" else null } else null,
            if (wins.achieved > 0) "${wins.achieved}/${wins.possible} victorias" else null,
            if (wins.won) "Día ganado" else null,
            if (streak > 1) "Racha de $streak días" else null
        )
    }
    // What this win means for the day: how close the day is, or what winning it brought.
    val needed = (wins.possible / 2 + 1 - wins.achieved).coerceAtLeast(0)
    val meaning = remember {
        when {
            wins.won || wins.possible == 0 -> null
            kind == CelebrateActivity.KIND_WEEK_PLANNED || kind == CelebrateActivity.KIND_WEEK_ALL -> null
            needed == 1 -> "Te falta 1 victoria para ganar el día"
            else -> "Te faltan $needed victorias para ganar el día"
        }
    }
    val hiddenSurprise = remember { runCatching { com.sweak.qralarm.plus.stats.Rewards.hiddenSurprise(prefs) }.getOrNull() }
    val surprise = remember { if (dayJustWon) hiddenSurprise else null }
    val piggyPerDay = remember { prefs.piggyPerDay }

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
        // A glow of the win's colour behind the badge.
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height * 0.24f)
            drawCircle(
                Brush.radialGradient(listOf(tint.copy(alpha = 0.30f), tint.copy(alpha = 0.08f), Color.Transparent), center, size.width * 0.85f),
                radius = size.width * 0.85f,
                center = center
            )
        }
        Confetti(Modifier.fillMaxSize())
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(if (keeping) 12.dp else 56.dp))
            Badge(tint, symbol(kind), small = keeping)
            Spacer(Modifier.height(if (keeping) 16.dp else 28.dp))
            Text(
                headline(kind),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            if (what.isNotBlank()) {
                Text(
                    what,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (stats.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    stats.forEach { label ->
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = tint,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(tint.copy(alpha = 0.14f))
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
            if (meaning != null) {
                Spacer(Modifier.height(14.dp))
                Text(
                    meaning + if (hiddenSurprise != null) " · hoy hay sorpresa 🎁" else "",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }
            if (dayJustWon) {
                Spacer(Modifier.height(22.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFFFFC94D), Color(0xFFFF8A3D))))
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("¡DÍA GANADO!", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF2A1400))
                    Text(
                        "Llevas $totalWon ${if (totalWon == 1) "día ganado" else "días ganados"}" +
                            (if (streak > 1) " · racha de $streak" else "") + ".",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color(0xFF2A1400),
                        textAlign = TextAlign.Center
                    )
                    if (surprise != null) {
                        Text(
                            "🎁 Sorpresa: $surprise",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF2A1400),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (piggyPerDay > 0) {
                        Text(
                            "+$piggyPerDay € a tu hucha",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF2A1400),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    if (prize != null) {
                        Text(
                            if (prize.left == 0) "«${prize.reward.text}» ya es tuyo."
                            else "Un paso más hacia «${prize.reward.text}»: te ${if (prize.left == 1) "falta 1" else "faltan ${prize.left}"}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF2A1400),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
            if (!keeping) {
                Spacer(Modifier.height(32.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("“", fontSize = 40.sp, lineHeight = 40.sp, color = tint, fontWeight = FontWeight.Bold)
                    Text(
                        quote.text,
                        style = MaterialTheme.typography.bodyLarge,
                        fontStyle = FontStyle.Italic,
                        color = Color.White.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        quote.author.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                Spacer(Modifier.height(36.dp))
                Button(
                    onClick = onClose,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = OnTint),
                    modifier = Modifier.fillMaxWidth().height(58.dp)
                ) { Text("Seguir", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(12.dp))
                // Keep it: a photo of now, or a line of how it feels. One tap, in plain sight.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            keeping = true
                            val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                android.content.pm.PackageManager.PERMISSION_GRANTED
                            if (granted) launchCamera() else askCamera.launch(Manifest.permission.CAMERA)
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f).height(52.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) { Text("📸  Foto del momento", fontWeight = FontWeight.SemiBold) }
                    androidx.compose.material3.OutlinedButton(
                        onClick = { keeping = true },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f).height(52.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) { Text("✍️  Cómo me siento", fontWeight = FontWeight.SemiBold) }
                }
                if (kind != CelebrateActivity.KIND_WEEK_PLANNED) {
                    Spacer(Modifier.height(18.dp))
                    Text("¿Qué te ayudó?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = tint)
                    Spacer(Modifier.height(6.dp))
                    com.sweak.qralarm.plus.ui.ReasonPicker(
                        prefs, DayPlans.dayKey(prefs, 0), "won:$kind:${what.take(40)}", what.ifBlank { headline(kind) }, missed = false
                    )
                }
            } else {
                Spacer(Modifier.height(24.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(18.dp)
                ) {
                    Text("¿Cómo te sientes?", style = MaterialTheme.typography.titleSmall, color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Moments.FEELINGS.forEach { (icon, _) ->
                            val on = feeling == icon
                            Box(
                                Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(if (on) tint.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.06f))
                                    .border(2.dp, if (on) tint else Color.Transparent, CircleShape)
                                    .clickable { feeling = if (on) "" else icon },
                                contentAlignment = Alignment.Center
                            ) { Text(icon, fontSize = 24.sp) }
                        }
                    }
                    Text(
                        Moments.FEELINGS.firstOrNull { it.first == feeling }?.second ?: "Elige uno (o ninguno)",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (feeling.isNotBlank()) tint else Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(200) },
                        placeholder = { Text("Una línea para recordarlo") },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    if (photo != null) {
                        Box {
                            Image(
                                photo,
                                contentDescription = "Tu foto",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(16.dp))
                            )
                            TextButton(
                                onClick = { launchCamera() },
                                colors = ButtonDefaults.textButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White),
                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                            ) { Text("Repetir") }
                        }
                    } else {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                                .clickable {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                    if (granted) launchCamera() else askCamera.launch(Manifest.permission.CAMERA)
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = Color.White.copy(alpha = 0.85f))
                            Spacer(Modifier.width(10.dp))
                            Text("Hacer una foto", style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { if (hasSomething) save() else onClose() },
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = tint, contentColor = OnTint),
                    modifier = Modifier.fillMaxWidth().height(58.dp)
                ) { Text(if (hasSomething) "Guardar el momento" else "Seguir", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                TextButton(colors = dialogButtonColors(), onClick = onClose) { Text("No guardar") }
            }
        }
    }
}

/** The symbol of the win in a glowing disc: pops in, then a soft ring keeps pulsing out. */
@Composable
private fun Badge(tint: Color, icon: ImageVector, small: Boolean) {
    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f)) }
    val pulse = rememberInfiniteTransition(label = "pulse")
    val ring by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1_800, easing = LinearEasing)), label = "ring")
    val disc = if (small) 76.dp else 112.dp
    Box(Modifier.size(disc * 1.7f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = disc.toPx() / 2
            drawCircle(tint.copy(alpha = 0.35f * (1 - ring)), radius = r * (1f + 0.7f * ring), style = Stroke(width = 3.dp.toPx()))
            drawCircle(tint.copy(alpha = 0.12f), radius = r * 1.22f)
        }
        Box(
            Modifier
                .size(disc)
                .scale(pop.value)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(tint, lerp(tint, Color.Black, 0.25f)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = OnTint, modifier = Modifier.size(disc * 0.55f))
        }
    }
}

private class Piece(val x: Float, val speed: Float, val size: Float, val spin: Float, val delay: Float, val color: Color)

/** A few seconds of falling confetti. */
@Composable
internal fun Confetti(modifier: Modifier) {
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
