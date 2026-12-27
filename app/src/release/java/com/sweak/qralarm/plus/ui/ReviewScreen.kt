package com.sweak.qralarm.plus.ui

import androidx.compose.material.icons.rounded.Remove
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.mind.Gratitude
import com.sweak.qralarm.plus.mind.Soundscape
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.Review
import com.sweak.qralarm.plus.stats.WeekGoal
import com.sweak.qralarm.plus.stats.WeekSummary
import com.sweak.qralarm.plus.stats.WeeklyReview
import com.sweak.qralarm.plus.stats.Rewards
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.mind.CelebrateActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextAlign

private val Gold = Color(0xFFFFC94D)
private const val STEPS = 5
private val SCORES = listOf("😣", "😕", "😐", "🙂", "🤩")
private val OBSTACLES = listOf(
    "Me acosté tarde", "El móvil", "Cansancio", "Imprevistos", "No planifiqué", "Poca motivación", "Demasiadas cosas a la vez"
)
private val INTENTIONS = listOf(
    "suene la alarma" to "me levanto sin mirar el móvil",
    "llegue a casa" to "dejo el móvil cargando fuera de mi cuarto",
    "sean las 23:00" to "apago pantallas y leo",
    "me siente a trabajar" to "planto un pomodoro antes de nada"
)

/**
 * Your week in one place: how it went, this week's goals and, on Sunday, the review that closes
 * it and plans the next one (look back, what went well, what held you back, one change and the
 * 3 goals). The Progress tab and the Day module open the same screen.
 */
@Composable
internal fun ReviewScreen(scope: ModuleScope, title: String = "Revisión semanal") {
    var reviewing by rememberSaveable { mutableStateOf(false) }
    if (reviewing) ReviewWizard(scope) { reviewing = false; scope.refresh() }
    else ReviewHub(scope, title) { reviewing = true }
}

private fun verdict(won: Int) = when {
    won >= 6 -> "Semana de campeón"
    won >= 4 -> "Buena semana"
    won >= 2 -> "Semana a medias: sin culpa, toca ajustar"
    else -> "Semana difícil. La siguiente empieza ahora"
}

@Composable
private fun WeekHero(week: WeekSummary.Week, lastWeek: Int?) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(Gold.copy(alpha = 0.20f), Color.White.copy(alpha = 0.04f))))
            .padding(20.dp)
    ) {
        Text(verdict(week.daysWon), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Gold)
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${week.daysWon}", fontSize = 56.sp, fontWeight = FontWeight.Bold)
            Text(" / 7 días ganados", style = MaterialTheme.typography.titleMedium, color = muted(), modifier = Modifier.padding(bottom = 10.dp))
        }
        if (lastWeek != null) {
            val diff = week.daysWon - lastWeek
            Text(
                when {
                    diff > 0 -> "▲ $diff más que la semana anterior"
                    diff < 0 -> "▼ ${-diff} menos que la anterior: esta se recupera"
                    else -> "Igual que la semana anterior"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (diff > 0) Ok else muted()
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { week.days.forEach { DayDot(it) } }
    }
}

@Composable
private fun ReviewHub(scope: ModuleScope, title: String, start: () -> Unit) {
    val prefs = scope.prefs
    val context = scope.context
    val week = remember(scope.version) { WeekSummary.compute(prefs) }
    val weeksWon = remember(scope.version) { runCatching { Rewards.dayStats(prefs, 8).weeksWon }.getOrDefault(emptyList()) }
    val planned = remember(scope.version) { WeeklyReview.planned(prefs) }
    val streak = remember(scope.version) { WeeklyReview.streak(prefs) }
    val avgUp = remember(scope.version) { WakeLog.averageSeconds(WakeLog.recent(WakeLog.load(prefs), 7), 7) }
    val history = remember(scope.version) { WeeklyReview.all(prefs).asReversed().take(8) }
    val sunday = remember { java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY }
    var pickingTime by remember { mutableStateOf(false) }
    val (accent, onAccent) = plusAccent()

    PlusScreenScaffold(title, scope.back) {
        item { WeekHero(week, weeksWon.getOrNull(weeksWon.size - 2)) }

        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(if (planned == null && sunday) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (planned != null) {
                    Text("Semana preparada ✓", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Gold)
                    Text(
                        (if (streak > 1) "$streak semanas seguidas revisando. " else "") +
                            (planned.score.takeIf { it > 0 }?.let { "Le pusiste ${SCORES[it - 1]} a la semana. " } ?: "") +
                            "Así se construye.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (planned.goals.isNotEmpty() && planned.week != WeeklyReview.thisWeek()) {
                        Text("La semana que viene:", style = MaterialTheme.typography.labelLarge, color = muted())
                        planned.goals.forEachIndexed { i, g -> Text("${i + 1}. ${g.text}", style = MaterialTheme.typography.bodyLarge) }
                        if (planned.treat.isNotBlank()) Text("🎁 Si los cumples: ${planned.treat}", style = MaterialTheme.typography.bodyMedium, color = Gold)
                    }
                    OutlinedButton(onClick = start, modifier = Modifier.fillMaxWidth()) { Text("Repasar la revisión") }
                } else {
                    Text(
                        if (sunday) "Hoy toca: cierra la semana" else "Revisión semanal",
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
                    )
                    Text(
                        "10 minutos: mira atrás sin juzgarte, quédate con lo que funcionó, cambia una cosa y elige 3 objetivos. " +
                            "Revisar es lo que convierte una mala semana en una lección.",
                        style = MaterialTheme.typography.bodyMedium, color = muted()
                    )
                    Button(
                        onClick = start,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) { Text("Empezar la revisión", style = MaterialTheme.typography.titleMedium) }
                    if (streak > 0) Text(if (streak == 1) "Llevas 1 semana revisada: no rompas la racha." else "Llevas $streak semanas seguidas: no rompas la racha.", style = MaterialTheme.typography.bodySmall, color = Gold)
                }
            }
        }

        item { WeekGoalsCard(scope) }

        item { ReasonPatterns(scope) }

        item { WeekLessons(prefs, WeeklyReview.thisWeek(), scope.version) }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile(avgUp?.let { WakeLog.timeLabel(it) } ?: "—", "de media en levantarte", Modifier.weight(1f))
                    StatTile(if (week.goals > 0) "${week.goalsDone}/${week.goals}" else "—", "objetivos del día", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("${week.pomodoros}", "pomodoros", Modifier.weight(1f))
                    StatTile("${week.pausesClosed}", "distracciones evitadas", Modifier.weight(1f))
                }
            }
        }

        week.best?.let { best ->
            item {
                SettingsGroup("Tu mejor día") {
                    Text(
                        "${longDay(best.key)}: ${best.wins.achieved} de ${best.wins.possible} victorias" +
                            if (best.goals > 0) ", ${best.goalsDone} de ${best.goals} objetivos" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
        if (week.moments.isNotEmpty()) item {
            SettingsGroup("Tus momentos de la semana") {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    week.moments.take(10).forEach { MomentCard(it) { scope.open("wins") } }
                }
            }
        }
        if (week.pending.isNotEmpty()) item {
            SettingsGroup("Se quedó pendiente") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    week.pending.forEach { Text("· $it", style = MaterialTheme.typography.bodyLarge) }
                    Text("¿Sigue importando? Llévalo a la revisión o suéltalo.", style = MaterialTheme.typography.bodySmall, color = muted())
                }
            }
        }

        if (weeksWon.size > 1 || history.isNotEmpty()) item {
            SettingsGroup("Tus semanas") {
                if (weeksWon.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().height(110.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        weeksWon.forEachIndexed { i, won ->
                            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$won", style = MaterialTheme.typography.labelSmall, color = muted())
                                Box(
                                    Modifier.fillMaxWidth().height((6 + won * 9).dp).clip(RoundedCornerShape(6.dp))
                                        .background(if (i == weeksWon.lastIndex) Gold else Gold.copy(alpha = 0.4f))
                                )
                            }
                        }
                    }
                    Text(
                        "Días ganados por semana: las últimas ${weeksWon.size}.",
                        style = MaterialTheme.typography.bodySmall, color = muted(),
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
                    )
                }
                history.forEach { r ->
                    RowDivider()
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            (r.score.takeIf { it > 0 }?.let { SCORES[it - 1] + "  " } ?: "") +
                                WeeklyReview.weekLabel(r.week).replaceFirstChar { it.uppercase() } +
                                if (r.goals.isNotEmpty()) " · ${r.goals.count { it.done }}/${r.goals.size} objetivos" else "",
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (r.wentWell.isNotBlank()) Text("Bien: ${r.wentWell}", style = MaterialTheme.typography.bodySmall, color = muted(), maxLines = 2)
                        if (r.change.isNotBlank()) Text("Cambio: ${r.change}", style = MaterialTheme.typography.bodySmall, color = muted(), maxLines = 2)
                    }
                }
            }
        }

        item {
            SettingsGroup("Aviso del domingo") {
                SwitchSetting(
                    title = "Avisarme el domingo",
                    checked = prefs.weekSummary,
                    description = "A pantalla completa, para cerrar la semana y preparar la siguiente."
                ) { prefs.weekSummary = it; WeekSummary.schedule(context); scope.refresh() }
                if (prefs.weekSummary) {
                    RowDivider()
                    ValueSetting("Hora", AppBlocker.minuteLabel(prefs.weekSummaryMinute)) { pickingTime = true }
                }
            }
        }
    }
    if (pickingTime) {
        TimeDialog(
            initialMinute = prefs.weekSummaryMinute,
            onDismiss = { pickingTime = false },
            onSave = { prefs.weekSummaryMinute = it; WeekSummary.schedule(context); pickingTime = false; scope.refresh() }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<String>, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            Text(
                o,
                style = MaterialTheme.typography.labelLarge,
                color = Gold,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Gold.copy(alpha = 0.12f))
                    .clickable { onPick(o) }.padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }
    }
}

private fun appendLine(state: MutableState<String>, text: String) {
    if (state.value.contains(text)) return
    state.value = (if (state.value.isBlank()) text else state.value.trimEnd() + "\n" + text).take(600)
}

@Composable
private fun ReviewWizard(scope: ModuleScope, close: () -> Unit) {
    val prefs = scope.prefs
    val week = remember { WeekSummary.compute(prefs) }
    val planning = remember { WeeklyReview.planningWeek() }
    val existing = remember { WeeklyReview.planned(prefs) }
    var previous by remember { mutableStateOf(WeeklyReview.previous(prefs)) }
    val gratitude = remember {
        val keys = (-6..0).map { DayPlans.dayKey(prefs, it) }.toSet()
        Gratitude.all(prefs).filterKeys { it in keys }.values.flatten().takeLast(6)
    }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var score by rememberSaveable { mutableIntStateOf(existing?.score ?: 0) }
    val well = rememberSaveable { mutableStateOf(existing?.wentWell.orEmpty()) }
    val held = rememberSaveable { mutableStateOf(existing?.heldBack.orEmpty()) }
    val split = existing?.change?.let { c ->
        if (c.startsWith("Cuando ") && ", voy a " in c) c.removePrefix("Cuando ").split(", voy a ", limit = 2) else listOf("", c)
    } ?: listOf("", "")
    val whenText = rememberSaveable { mutableStateOf(split[0]) }
    val doText = rememberSaveable { mutableStateOf(split.getOrElse(1) { "" }) }
    val treat = rememberSaveable { mutableStateOf(existing?.treat.orEmpty()) }
    val goals = remember { List(3) { i -> mutableStateOf(existing?.goals?.getOrNull(i)?.text.orEmpty()) } }

    fun save() {
        val w = whenText.value.trim()
        val d = doText.value.trim()
        WeeklyReview.put(
            prefs,
            Review(
                week = planning,
                wentWell = well.value.trim(),
                heldBack = held.value.trim(),
                change = if (w.isNotEmpty() && d.isNotEmpty()) "Cuando $w, voy a $d" else d.ifEmpty { w },
                goals = goals.map { it.value.trim() }.filter { it.isNotEmpty() }.mapIndexed { i, text ->
                    val kept = existing?.goals?.getOrNull(i)?.takeIf { it.text == text }
                    val target = kept?.target ?: WeeklyReview.guessTarget(text)
                    WeekGoal(text, kept?.done ?: false, target, kept?.count ?: 0)
                },
                at = System.currentTimeMillis(),
                score = score,
                treat = treat.value.trim()
            )
        )
        Soundscape.fanfare()
        CelebrateActivity.launch(scope.context, CelebrateActivity.KIND_WEEK_PLANNED, goals.firstOrNull { it.value.isNotBlank() }?.value.orEmpty())
    }

    PlusScreenScaffold("Revisión semanal", onBack = { if (step > 0) step-- else close() }) {
        item {
            Column {
                Text(
                    "Paso ${step + 1} de $STEPS · ${WeeklyReview.weekLabel(planning).replaceFirstChar { it.uppercase() }}",
                    style = MaterialTheme.typography.labelLarge, color = muted()
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { (step + 1) / STEPS.toFloat() }, color = Gold, modifier = Modifier.fillMaxWidth())
            }
        }
        when (step) {
            0 -> {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Mira atrás", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Sin juzgarte: solo mira lo que ha pasado.", style = MaterialTheme.typography.bodyMedium, color = muted())
                    }
                }
                item { WeekHero(week, null) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("¿Qué nota le pones a tu semana?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SCORES.forEachIndexed { i, face ->
                                val picked = score == i + 1
                                Box(
                                    Modifier.size(56.dp).clip(CircleShape)
                                        .background(if (picked) Gold.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.06f))
                                        .clickable { score = i + 1 },
                                    contentAlignment = Alignment.Center
                                ) { Text(face, fontSize = 28.sp) }
                            }
                        }
                    }
                }
                previous?.takeIf { it.goals.isNotEmpty() }?.let { prev ->
                    item {
                        SettingsGroup("¿Cumpliste los objetivos de la ${WeeklyReview.weekLabel(prev.week)}?") {
                            prev.goals.forEachIndexed { i, goal ->
                                if (i > 0) RowDivider()
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        WeeklyReview.toggleGoal(prefs, prev.week, i)
                                        previous = WeeklyReview.previous(prefs)
                                    }.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(checked = goal.done, onCheckedChange = null)
                                    Text(goal.text + (goal.tally?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                            if (prev.treat.isNotBlank()) {
                                Text(
                                    if (prev.allDone) "¡Te ganaste «${prev.treat}»! Dátelo." else "El premio era «${prev.treat}».",
                                    style = MaterialTheme.typography.bodyMedium, color = Gold,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                                )
                            }
                        }
                    }
                }
                if (gratitude.isNotEmpty()) item {
                    SettingsGroup("Esta semana diste las gracias por") {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            gratitude.forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
            }
            1 -> item {
                Question(
                    "¿Qué ha salido bien?",
                    "Lo que hiciste tú y te hizo avanzar. Celébralo: es lo que vas a repetir.",
                    well,
                    chips = listOfNotNull(
                        if (week.daysWon > 0) "Gané ${week.daysWon} ${if (week.daysWon == 1) "día" else "días"}" else null,
                        week.best?.let { "Mi mejor día fue el ${longDay(it.key).lowercase()}" },
                        if (week.pomodoros > 0) "Hice ${week.pomodoros} ${if (week.pomodoros == 1) "pomodoro" else "pomodoros"}" else null,
                        if (week.goalsDone > 0) "Cumplí ${week.goalsDone} ${if (week.goalsDone == 1) "objetivo" else "objetivos"} del día" else null,
                        if (week.pausesClosed > 0) "Evité ${week.pausesClosed} ${if (week.pausesClosed == 1) "distracción" else "distracciones"}" else null
                    ) + com.sweak.qralarm.plus.stats.Reasons.top(
                        com.sweak.qralarm.plus.stats.Reasons.week(prefs, WeeklyReview.thisWeek()).filter { !it.missed }
                    ).take(3).map { (r, n) -> "Me ayudó: ${r.lowercase()} (×$n)" }
                )
            }
            2 -> item {
                Question(
                    "¿Qué te ha frenado?",
                    "Sin culpa: un obstáculo visto es medio resuelto. ¿Qué pasó, cuándo y por qué?",
                    held,
                    // What you said on the days comes first: your real reasons, most frequent first.
                    chips = com.sweak.qralarm.plus.stats.Reasons.top(
                        com.sweak.qralarm.plus.stats.Reasons.week(prefs, WeeklyReview.thisWeek()).filter { it.missed }
                    ).take(4).map { (r, n) -> "$r (×$n)" } + OBSTACLES + week.pending.take(2).map { "Se quedó pendiente «$it»" }
                )
            }
            3 -> item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Un cambio para la semana que viene", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Uno solo y con cuándo. Decidir de antemano «cuando pase X, haré Y» hace mucho más probable que lo cumplas.",
                        style = MaterialTheme.typography.bodyMedium, color = muted()
                    )
                    OutlinedTextField(
                        value = whenText.value,
                        onValueChange = { whenText.value = it.replace('\n', ' ').take(120) },
                        label = { Text("Cuando…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = doText.value,
                        onValueChange = { doText.value = it.replace('\n', ' ').take(160) },
                        label = { Text("…voy a") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Ideas:", style = MaterialTheme.typography.labelLarge, color = muted())
                    Chips(INTENTIONS.map { (w, d) -> "Cuando $w, $d" }) { picked ->
                        INTENTIONS.firstOrNull { (w, d) -> "Cuando $w, $d" == picked }?.let { (w, d) -> whenText.value = w; doText.value = d }
                    }
                    if (held.value.isNotBlank()) Text("Lo que te frenó: ${held.value.lines().first()}", style = MaterialTheme.typography.bodySmall, color = Gold)
                }
            }
            else -> item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tus 3 objetivos de la semana", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Lo que, si lo consigues, hace que la semana haya valido la pena. Los verás en el inicio y en tu plan.",
                        style = MaterialTheme.typography.bodyMedium, color = muted()
                    )
                    goals.forEachIndexed { i, state ->
                        OutlinedTextField(
                            value = state.value,
                            onValueChange = { state.value = it.replace('\n', ' ').take(120) },
                            label = { Text("${i + 1}") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    val ideas = (week.pending + (previous?.goals?.filter { !it.done }?.map { it.text } ?: emptyList()))
                        .distinct().filter { idea -> goals.none { it.value.trim() == idea } }.take(4)
                    if (ideas.isNotEmpty()) {
                        Text("Pendientes que quizá sigan importando:", style = MaterialTheme.typography.labelLarge, color = muted())
                        Chips(ideas) { idea -> goals.firstOrNull { it.value.isBlank() }?.value = idea }
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = treat.value,
                        onValueChange = { treat.value = it.replace('\n', ' ').take(80) },
                        label = { Text("Si cumples los 3, te regalas…") },
                        placeholder = { Text("Una cena fuera, una tarde libre…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { if (step > 0) step-- else close() },
                    modifier = Modifier.weight(1f).height(54.dp)
                ) { Text(if (step > 0) "Atrás" else "Salir") }
                val (accent, onAccent) = plusAccent()
                Button(
                    onClick = { if (step == STEPS - 1) { save(); close() } else step++ },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                    modifier = Modifier.weight(1f).height(54.dp)
                ) { Text(if (step == STEPS - 1) "Guardar" else "Siguiente", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
private fun Question(title: String, subtitle: String, state: MutableState<String>, chips: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = muted())
        OutlinedTextField(
            value = state.value,
            onValueChange = { state.value = it.take(600) },
            minLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        if (chips.isNotEmpty()) {
            Text("Toca para añadir:", style = MaterialTheme.typography.labelLarge, color = muted())
            Chips(chips) { appendLine(state, it) }
        }
    }
}

/** This week's goals, to tick as they get done (review, plan, home). Nothing when no review set them. */
@Composable
internal fun WeekGoalsCard(scope: ModuleScope) {
    val prefs = scope.prefs
    val context = scope.context
    val review = remember(scope.version) { WeeklyReview.current(prefs) } ?: return
    if (review.goals.isEmpty() && review.change.isBlank()) return
    SettingsGroup("Esta semana · ${review.goals.count { it.done }} de ${review.goals.size}") {
        review.goals.forEachIndexed { i, goal ->
            if (i > 0) RowDivider()
            // Done now: the goal's own moment; the last one, the week's.
            fun celebrateIfDone() {
                val after = WeeklyReview.current(prefs)
                if (after?.goals?.getOrNull(i)?.done != true || goal.done) return
                CelebrateActivity.launch(
                    context,
                    if (after.allDone) CelebrateActivity.KIND_WEEK_ALL else CelebrateActivity.KIND_WEEK_GOAL,
                    if (after.allDone && review.treat.isNotBlank()) "Te has ganado: ${review.treat}" else goal.text
                )
            }
            if (goal.numeric) {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (if (goal.done) "✓ " else "") + goal.text,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (goal.done) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        androidx.compose.material3.IconButton(
                            onClick = { WeeklyReview.stepGoal(prefs, review.week, i, -1); scope.refresh() },
                            enabled = goal.count > 0
                        ) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Remove, contentDescription = "Uno menos") }
                        Text(goal.tally.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Gold)
                        androidx.compose.material3.FilledTonalButton(
                            onClick = {
                                WeeklyReview.stepGoal(prefs, review.week, i, 1)
                                // Every step is felt: a bowl; reaching the number, the celebration.
                                com.sweak.qralarm.plus.mind.Soundscape.bowl(0.6f)
                                celebrateIfDone()
                                scope.refresh()
                            },
                            modifier = Modifier.padding(start = 8.dp)
                        ) { Text("+1") }
                    }
                    // One block per time: the week fills up in front of you.
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(goal.target.coerceAtMost(30)) { k ->
                            Box(
                                Modifier.weight(1f).height(8.dp).background(
                                    if (k < goal.count) Gold else Gold.copy(alpha = 0.18f),
                                    androidx.compose.foundation.shape.RoundedCornerShape(4.dp)
                                )
                            )
                        }
                    }
                }
            } else Row(
                Modifier.fillMaxWidth().clickable {
                    WeeklyReview.toggleGoal(prefs, review.week, i)
                    celebrateIfDone()
                    scope.refresh()
                }.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = goal.done, onCheckedChange = null)
                Spacer(Modifier.width(4.dp))
                Text(goal.text, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (review.goals.isNotEmpty()) {
            LinearProgressIndicator(
                progress = { review.goals.sumOf { it.fraction.toDouble() }.toFloat() / review.goals.size },
                color = Gold,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
        if (review.treat.isNotBlank()) {
            Text(
                if (review.allDone) "🎉 ¡Te has ganado «${review.treat}»!" else "🎁 Si los cumples: ${review.treat}",
                style = MaterialTheme.typography.bodyMedium, color = Gold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
        if (review.change.isNotBlank()) {
            Text(
                "Tu cambio: ${review.change}",
                style = MaterialTheme.typography.bodySmall, color = muted(),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
            )
        }
    }
}
