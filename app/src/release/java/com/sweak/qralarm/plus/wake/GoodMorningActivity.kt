package com.sweak.qralarm.plus.wake

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.scale
import com.sweak.qralarm.plus.mind.Confetti
import com.sweak.qralarm.plus.routine.RoutineEngine
import com.sweak.qralarm.plus.stats.WakeGame
import com.sweak.qralarm.plus.ui.LevelBar
import com.sweak.qralarm.plus.ui.MedalBadge
import com.sweak.qralarm.plus.ui.medalLine
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Affirmations
import com.sweak.qralarm.plus.mind.Quotes
import com.sweak.qralarm.plus.mind.Word
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.SettingsGroup
import com.sweak.qralarm.plus.ui.muted

/**
 * Right after the alarm is off for good: how long it took, the points it earned, a new record,
 * level or medal if there is one, today's goals and a line to start with. Getting up should feel
 * like winning. With a morning routine, it starts when this screen is closed.
 */
class GoodMorningActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PlusTheme { GoodMorning(withRoutine = pendingRoutine, onClose = { finish() }) } }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) startPendingRoutine(this)
    }

    companion object {
        @Volatile private var pendingRoutine = false
        @Volatile private var pendingAlarm: Long? = null

        /** [withRoutine]: the morning routine starts when this screen closes (or soon, on its own). */
        fun launch(context: Context, withRoutine: Boolean = false, alarmId: Long? = null) {
            pendingRoutine = withRoutine
            pendingAlarm = alarmId
            val ok = runCatching {
                context.startActivity(
                    Intent(context, GoodMorningActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.isSuccess
            if (!ok) startPendingRoutine(context)
        }

        /** Starts the morning routine this screen was holding, once. */
        fun startPendingRoutine(context: Context) {
            if (!pendingRoutine) return
            pendingRoutine = false
            RoutineEngine.resumeOrStart(context.applicationContext, pendingAlarm)
        }
    }
}

private val Sun = Color(0xFFF2B33D)

@Composable
private fun GoodMorning(withRoutine: Boolean, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val mornings = remember { WakeLog.load(prefs) }
    val today = mornings.lastOrNull()?.takeIf { it.isUp }
    val score = remember { if (today != null) WakeGame.scores(mornings).last() else null }
    val todayWins = remember { com.sweak.qralarm.plus.stats.Wins.forDay(prefs, DayPlans.dayKey(prefs, 0)) }
    val daysWon = remember { com.sweak.qralarm.plus.stats.Rewards.dayStats(prefs).won }
    val level = remember { WakeGame.dayLevel(daysWon) }
    val levelUp = remember { todayWins.won && WakeGame.dayLevel(daysWon - 1).number < level.number }
    val newMedals = remember { WakeGame.claimNew(prefs, mornings) }
    val dayRun = remember { runCatching { com.sweak.qralarm.plus.stats.Rewards.status(prefs) }.getOrNull() }
    val prize = remember { runCatching { com.sweak.qralarm.plus.stats.Rewards.next(prefs) }.getOrNull() }
    val goals = remember { DayPlans.today(prefs).written }
    val timedExtras = remember { DayPlans.today(prefs).extrasWritten.filter { it.hasTime }.sortedBy { it.minute } }
    val word = remember { Word.items(prefs).filter { !it.weekly } }
    // Last night, before sleeping: the good things written down, to start the day with them.
    val thankful = remember { com.sweak.qralarm.plus.mind.Gratitude.yesterday(prefs) }
    val weekGoals = remember { com.sweak.qralarm.plus.stats.WeeklyReview.current(prefs)?.goals.orEmpty() }
    val line = remember {
        Affirmations.pick(prefs)?.let { "«$it»" }
            ?: Quotes.pick(com.sweak.qralarm.plus.mind.Quote.Tag.MORNING).let { "«${it.text}» — ${it.author}" }
    }
    // What went well comes in one by one, like a game's score.
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val parts = score?.parts?.size ?: 0
        repeat(parts) { delay(450); shown = it + 1 }
    }
    val party = score?.record == true || levelUp || newMedals.isNotEmpty()
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        1f, 1.08f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "scale"
    )

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = Sun, modifier = Modifier.size(64.dp))
        Text("Buenos días", fontSize = 40.sp, fontWeight = FontWeight.Light)
        if (today != null && score != null) {
            Text(
                "En pie en ${WakeLog.timeLabel(today.secondsToGetUp ?: 0)}",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            if (score.record) {
                Text(
                    "¡NUEVO RÉCORD!",
                    color = Color(0xFF2A1A00),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                    modifier = Modifier
                        .scale(pulse)
                        .background(Sun, RoundedCornerShape(50))
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
            SettingsGroup {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${todayWins.achieved} de ${todayWins.possible}",
                        fontSize = 56.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Sun
                    )
                    Text("victorias de hoy", style = MaterialTheme.typography.bodyMedium, color = muted())
                    Text(
                        com.sweak.qralarm.plus.ui.dayLine(todayWins),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    score.parts.take(shown).forEach { (label, _) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("✓", fontWeight = FontWeight.Bold, color = Sun, modifier = Modifier.width(24.dp))
                            Text(label, modifier = Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LevelBar(level)
                    if (levelUp) {
                        Text(
                            "¡Subes a nivel ${level.number}: ${level.name}!",
                            fontWeight = FontWeight.Bold,
                            color = Sun,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        } else {
            Text("Ya estás en pie: ahora, a por el día.", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        com.sweak.qralarm.plus.ui.SleepQuestion(prefs)
        com.sweak.qralarm.plus.ui.VisionHero()
        if (newMedals.isNotEmpty()) {
            SettingsGroup(if (newMedals.size == 1) "¡Medalla nueva!" else "¡${newMedals.size} medallas nuevas!") {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    newMedals.forEach { state ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.scale(pulse)) { MedalBadge(state, 64.dp) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${state.medal.title} · ${state.tier?.label.orEmpty()}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(medalLine(state), style = MaterialTheme.typography.bodySmall, color = muted())
                            }
                        }
                    }
                }
            }
        }
        if (prize != null) {
            Column {
                if (prize.reward.photo.isNotBlank()) {
                    com.sweak.qralarm.plus.ui.RewardPhoto(
                        prize.reward.photo, prize.fraction,
                        Modifier.fillMaxWidth().height(160.dp).padding(bottom = 8.dp)
                    )
                }
                Text("Hacia tu premio", style = MaterialTheme.typography.labelLarge)
                Text(
                    "«${prize.reward.text}»: ${prize.won} de ${prize.reward.days} · " +
                        if (prize.left == 1) "¡te falta 1!" else "te faltan ${prize.left}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Sun
                )
            }
        }
        if (dayRun != null && (dayRun.keyDay || dayRun.freshStart)) {
            val (title, text) = com.sweak.qralarm.plus.ui.runLine(dayRun)
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Sun)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (thankful.isNotEmpty()) {
            SettingsGroup("Anoche dabas las gracias por") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    thankful.forEach { Text("· $it", style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        if (goals.isNotEmpty()) {
            SettingsGroup("Tus objetivos de hoy") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    goals.forEachIndexed { i, g ->
                        Text(
                            "${i + 1}. ${g.text}" + (DayPlans.timeLabel(g)?.let { " · $it" } ?: "") +
                                (g.nextStep?.let { " · primero: ${it.text}" } ?: ""),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
        if (timedExtras.isNotEmpty()) {
            SettingsGroup("Si te da tiempo") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    timedExtras.forEach { Text("· ${it.text} · ${DayPlans.timeLabel(it)}", style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        if (weekGoals.isNotEmpty()) {
            SettingsGroup("Tu semana: ${weekGoals.count { it.done }} de ${weekGoals.size}") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    weekGoals.forEach { g -> Text((if (g.done) "✓ " else "· ") + g.text + (g.tally?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        if (word.isNotEmpty()) {
            SettingsGroup("Tu palabra de hoy") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    word.forEach { w ->
                        Text(
                            (if (w.area.isNotBlank()) "${w.area}: " else "") + w.text +
                                (if (w.minimum.isNotBlank()) " (mínimo: ${w.minimum})" else ""),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
        Text(line, style = MaterialTheme.typography.bodyLarge, color = muted(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onClose,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().height(64.dp)
        ) { Text(if (withRoutine) "Empezar mi rutina" else "A por el día", fontSize = 22.sp) }
    }
    if (party) Confetti(Modifier.fillMaxSize())
    }
}
