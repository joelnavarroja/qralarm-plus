package com.sweak.qralarm.plus.ui

import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.stats.Reward
import com.sweak.qralarm.plus.stats.RewardGoal
import com.sweak.qralarm.plus.stats.RewardProgress
import com.sweak.qralarm.plus.stats.Rewards
import com.sweak.qralarm.plus.stats.RunStatus

private val Flame = Color(0xFFFFB74D)
private val Prize = Color(0xFFFFC857)

/** The headline of a run: what today means for it. */
internal fun runLine(run: RunStatus): Pair<String, String> = when {
    run.keyDay && run.todayWon -> "¡Rescatado!" to
        "Ayer se escapó y hoy has respondido. Así es como se rompe un mal patrón antes de que empiece."
    run.keyDay -> "Hoy es día clave" to
        "Ayer se escapó, y no pasa nada. Lo que importa es no fallar dos seguidos: gana hoy y todo sigue en pie."
    run.freshStart -> "Nuevo comienzo" to
        "Hoy empieza un tramo nuevo. Tu mejor marca es ${run.best} ${if (run.best == 1) "día" else "días"}: a por ella."
    else -> "Nunca dos seguidos" to
        "Un día flojo se perdona. Dos seguidos, no: son el principio de un mal patrón."
}

/** Days won without missing two in a row, and what today means for them. */
@Composable
internal fun RunCard(run: RunStatus) {
    val (title, text) = runLine(run)
    val urgent = run.keyDay && !run.todayWon
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (urgent) Flame.copy(alpha = 0.22f) else plusCardColor(),
            contentColor = LocalContentColor.current
        )
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = Flame, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${run.won}", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    Text(
                        (if (run.won == 1) "día ganado" else "días ganados") + " sin fallar dos seguidos",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted()
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${run.best}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("tu mejor marca", style = MaterialTheme.typography.bodySmall, color = muted())
                }
            }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (urgent) Flame else if (run.keyDay) Ok else LocalContentColor.current,
                modifier = Modifier.padding(top = 16.dp)
            )
            Text(text, style = MaterialTheme.typography.bodyMedium, color = muted(), modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .background(LocalContentColor.current.copy(alpha = 0.12f), RoundedCornerShape(4.dp))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                .height(8.dp)
                .background(color, RoundedCornerShape(4.dp))
        )
    }
}

/** The reward's photo: grey and blurred at first, it comes into colour as you get closer. */
@Composable
internal fun RewardPhoto(name: String, reveal: Float, modifier: Modifier, rounded: Int = 20) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bitmap = remember(name) {
        runCatching {
            val file = Rewards.photoFile(context, name) ?: return@runCatching null
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 900) sample *= 2
            android.graphics.BitmapFactory.decodeFile(file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                ?.asImageBitmap()
        }.getOrNull()
    } ?: return
    val r = reveal.coerceIn(0f, 1f)
    val matrix = androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0.05f + 0.95f * r * r) }
    Box(modifier.clip(RoundedCornerShape(rounded.dp))) {
        androidx.compose.foundation.Image(
            bitmap,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(matrix),
            alpha = 0.55f + 0.45f * r,
            modifier = Modifier.fillMaxSize().blur(((1f - r) * 14f).dp)
        )
    }
}

private val dateFormat = java.text.SimpleDateFormat("d MMM", java.util.Locale("es", "ES"))

private fun euros(amount: Int) = "$amount €"

/** The reward closest to being reached, big: what today's effort is for. */
@Composable
private fun NextRewardCard(next: RewardProgress?, piggy: Int, enjoyed: Int) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Prize.copy(alpha = 0.16f), contentColor = LocalContentColor.current)
    ) {
        if (next != null && next.reward.photo.isNotBlank()) {
            Box {
                RewardPhoto(next.reward.photo, next.fraction, Modifier.fillMaxWidth().height(220.dp), rounded = 0)
                Text(
                    "Se revela al ${(next.fraction * 100).toInt()} %",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = Prize, modifier = Modifier.size(36.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Próximo premio", style = MaterialTheme.typography.labelLarge, color = muted())
                    Text(
                        next?.reward?.text ?: "Ninguno en marcha",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (next != null && next.reward.amount > 0) {
                    Text(euros(next.reward.amount), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Prize)
                }
            }
            if (next != null && next.reward.why.isNotBlank()) {
                Text(
                    "«${next.reward.why}»",
                    style = MaterialTheme.typography.bodyLarge,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            if (next != null) {
                Spacer(Modifier.height(14.dp))
                ProgressBar(next.fraction, Prize)
                Text(
                    "${next.won} de ${next.reward.days} ${next.reward.unit} · " +
                        (if (next.left == 1) "¡te falta 1!" else "te faltan ${next.left}") +
                        (next.eta?.let { " · a tu ritmo, hacia el ${dateFormat.format(java.util.Date(it))}" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            if (piggy > 0 || enjoyed > 0) {
                Text(
                    listOfNotNull(
                        if (piggy > 0) "Hucha: ${euros(piggy)} ganados" else null,
                        if (enjoyed > 0) "$enjoyed ${if (enjoyed == 1) "premio disfrutado" else "premios disfrutados"}" else null
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Prize,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun RewardRow(
    progress: RewardProgress,
    onEdit: () -> Unit,
    onEnjoy: () -> Unit,
    onRepeat: () -> Unit
) {
    val reward = progress.reward
    Column(Modifier.fillMaxWidth().clickable(enabled = !reward.earned, onClick = onEdit).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (reward.photo.isNotBlank()) {
                RewardPhoto(reward.photo, progress.fraction, Modifier.size(56.dp), rounded = 14)
            } else {
                Icon(
                    Icons.Rounded.CardGiftcard,
                    contentDescription = null,
                    tint = if (reward.earned) Prize else muted(),
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(reward.text, style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        reward.enjoyed -> "Disfrutado · ${Rewards.lengthLabel(reward.days)}"
                        reward.earned -> "¡Conseguido! Canjéalo: te lo has ganado"
                        else -> "${progress.won} de ${reward.days} ${reward.unit}" +
                            (progress.eta?.let { " · hacia el ${dateFormat.format(java.util.Date(it))}" } ?: "")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (reward.earned && !reward.enjoyed) Prize else muted()
                )
                if (reward.auto && !reward.enjoyed) {
                    Text("Se repite al dártelo", style = MaterialTheme.typography.labelSmall, color = muted())
                }
            }
            if (reward.amount > 0) {
                Text(euros(reward.amount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Prize)
            }
        }
        if (!reward.earned) {
            Spacer(Modifier.height(10.dp))
            ProgressBar(progress.fraction, Prize)
        }
        when {
            reward.enjoyed -> Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRepeat) { Text("Otra vez") }
                TextButton(colors = dialogButtonColors(), onClick = onEdit) { Text("Cambiar") }
            }
            reward.earned -> {
                val (container, content) = plusAccent()
                Button(
                    onClick = onEnjoy,
                    colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text("Canjear") }
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, canLess: Boolean, canMore: Boolean, less: () -> Unit, more: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = less, enabled = canLess) { Icon(Icons.Rounded.Remove, contentDescription = "Menos") }
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 76.dp)
        )
        IconButton(onClick = more, enabled = canMore) { Icon(Icons.Rounded.Add, contentDescription = "Más") }
    }
}

private val AMOUNTS = listOf(0, 5, 10, 15, 20, 25, 30, 40, 50, 60, 75, 100, 150, 200, 300, 500, 750, 1000)

@Composable
private fun RewardDialog(initial: Reward, isNew: Boolean, today: String, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (Reward) -> Unit) {
    var text by remember { mutableStateOf(initial.text) }
    var index by remember {
        mutableStateOf(Rewards.LENGTHS.indexOf(initial.days).takeIf { it >= 0 } ?: Rewards.LENGTHS.indexOf(7))
    }
    var goal by remember { mutableStateOf(initial.goal) }
    var limit by remember { mutableStateOf(initial.limitMinutes) }
    var amountIndex by remember { mutableStateOf(AMOUNTS.indexOfFirst { it >= initial.amount }.takeIf { it >= 0 } ?: 0) }
    var auto by remember { mutableStateOf(initial.auto) }
    var photo by remember { mutableStateOf(initial.photo) }
    var why by remember { mutableStateOf(initial.why) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) Rewards.importPhoto(context, uri)?.let { photo = it } }
    val preview = initial.copy(goal = goal, limitMinutes = limit)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Nuevo premio" else "Cambiar premio") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(60) },
                    label = { Text("Te regalarás…") },
                    placeholder = { Text("Esa prenda que te gusta") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    if (photo.isNotBlank()) {
                        RewardPhoto(photo, 1f, Modifier.size(64.dp), rounded = 14)
                        Spacer(Modifier.width(12.dp))
                    }
                    OutlinedButton(onClick = {
                        pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text(if (photo.isBlank()) "Añadir foto" else "Cambiar foto") }
                }
                Text(
                    "Una foto de lo que te vas a regalar: se irá revelando día a día.",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted()
                )
                OutlinedTextField(
                    value = why,
                    onValueChange = { why = it.take(120) },
                    label = { Text("Por qué lo quiero") },
                    placeholder = { Text("Para estrenarla el día que…") },
                    modifier = Modifier.fillMaxWidth()
                )
                // One score for everything: new rewards count days won. Older ones may still be switched to it.
                if (initial.goal != RewardGoal.DAYS) {
                Text("Qué cuenta", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    RewardGoal.entries.forEachIndexed { i, g ->
                        SegmentedButton(
                            selected = goal == g,
                            onClick = { goal = g },
                            shape = SegmentedButtonDefaults.itemShape(index = i, count = RewardGoal.entries.size),
                            label = { Text(g.label, maxLines = 1) }
                        )
                    }
                }
                if (goal == RewardGoal.FAST) {
                    Stepper("En pie en menos de", "$limit min", limit > 1, limit < 30, { limit-- }, { limit++ })
                }
                }
                Stepper("Cuántos", Rewards.lengthLabel(Rewards.LENGTHS[index]), index > 0, index < Rewards.LENGTHS.lastIndex, { index-- }, { index++ })
                Text(
                    "${Rewards.LENGTHS[index]} ${preview.unit}, sin fallar dos seguidos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted()
                )
                Stepper(
                    "Vale (para tu hucha)",
                    if (AMOUNTS[amountIndex] == 0) "—" else euros(AMOUNTS[amountIndex]),
                    amountIndex > 0, amountIndex < AMOUNTS.lastIndex, { amountIndex-- }, { amountIndex++ }
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Repetir al dártelo", style = MaterialTheme.typography.bodyMedium)
                        Text("Vuelve a empezar solo: un premio cada semana, cada mes…", style = MaterialTheme.typography.bodySmall, color = muted())
                    }
                    Switch(checked = auto, onCheckedChange = { auto = it }, colors = plusSwitchColors())
                }
            }
        },
        confirmButton = {
            TextButton(
                colors = dialogButtonColors(),
                enabled = text.isNotBlank(),
                onClick = {
                    val days = Rewards.LENGTHS[index]
                    // A new goal or rule counts from today; a new name or amount keeps the days done.
                    val rule = goal != initial.goal || limit != initial.limitMinutes
                    onSave(
                        initial.copy(
                            text = text.trim(), days = days, goal = goal, limitMinutes = limit,
                            amount = AMOUNTS[amountIndex], auto = auto, photo = photo, why = why.trim(),
                            since = if (rule && !isNew) today else initial.since,
                            earnedOn = if (days > initial.days || rule) null else initial.earnedOn
                        )
                    )
                }
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(colors = dialogButtonColors(), onClick = onDelete) { Text("Quitar", color = ErrorText) }
                TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
}

/**
 * The big moment: confetti, the photo in full colour, and the reward. [redeem] is set when this is
 * the redeeming (then the button gives it to you for real).
 */
@Composable
private fun RewardMoment(rewards: List<Reward>, redeem: (() -> Unit)?, onDismiss: () -> Unit) {
    val reward = rewards.first()
    val appear by androidx.compose.animation.core.animateFloatAsState(1f, androidx.compose.animation.core.tween(900), label = "in")
    var shown by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (shown) 1f else 0.6f,
        androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 180f),
        label = "pop"
    )
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f * appear)), contentAlignment = Alignment.Center) {
            com.sweak.qralarm.plus.mind.Confetti(Modifier.fillMaxSize())
            Card(
                Modifier.padding(24.dp).graphicsLayer(scaleX = scale, scaleY = scale),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2B1D12), contentColor = Color(0xFFFFE6B0))
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (reward.photo.isNotBlank()) {
                        RewardPhoto(reward.photo, 1f, Modifier.fillMaxWidth().height(260.dp), rounded = 0)
                    }
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (reward.photo.isBlank()) {
                            Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = Prize, modifier = Modifier.size(64.dp))
                        }
                        Text(
                            when {
                                redeem != null -> "¡Es tuyo!"
                                rewards.size == 1 -> "¡Premio conseguido!"
                                else -> "¡${rewards.size} premios conseguidos!"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                        rewards.forEach {
                            Text(
                                it.text + if (it.amount > 0) " · ${euros(it.amount)}" else "",
                                style = MaterialTheme.typography.titleLarge,
                                color = Prize,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        if (reward.why.isNotBlank()) {
                            Text(
                                "«${reward.why}»",
                                style = MaterialTheme.typography.bodyLarge,
                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                        Text(
                            if (redeem != null) "Cada mañana que te levantaste te ha traído hasta aquí. Disfrútalo sin culpa: es la promesa que te hiciste y la has cumplido."
                            else "Te lo has ganado día a día. Canjéalo cuando quieras: es la promesa que te hiciste.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                        Button(
                            onClick = { redeem?.invoke(); onDismiss() },
                            colors = ButtonDefaults.buttonColors(containerColor = Prize, contentColor = Color(0xFF2B1D12)),
                            modifier = Modifier.padding(top = 18.dp).fillMaxWidth().height(56.dp)
                        ) { Text(if (redeem != null) "¡Canjeado! A disfrutarlo" else "¡Genial!", fontWeight = FontWeight.Bold) }
                        if (redeem != null) {
                            TextButton(onClick = onDismiss) { Text("Todavía no", color = Color(0xFFFFE6B0)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RewardsScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val fresh = remember(scope.version) { mutableListOf<Reward>() }
    val rewards = remember(scope.version) { Rewards.progress(prefs, fresh) }
    val history = remember(scope.version) { Rewards.enjoyedList(prefs) }
    val piggy = remember(scope.version) { Rewards.piggyBank(prefs) }
    var celebrating by remember(scope.version) { mutableStateOf(fresh.toList()) }
    var redeeming by remember { mutableStateOf<Reward?>(null) }
    var editing by remember { mutableStateOf<Pair<Reward, Boolean>?>(null) }

    PlusScreenScaffold("Premios", scope.back) {
        item { NextRewardCard(rewards.filter { !it.reward.earned }.minByOrNull { it.left }, piggy, history.size) }

        item {
            SettingsGroup("Tus premios") {
                if (rewards.isEmpty()) {
                    Text(
                        "Prométete algo por cumplir: una semana, un mes, seis meses… Cuando llegues, la app te lo celebra y te lo das.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted(),
                        modifier = Modifier.padding(16.dp)
                    )
                    Text(
                        Rewards.EXAMPLES.joinToString("\n") { (text, days) -> "• ${Rewards.lengthLabel(days)}: $text" },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    TextButton(
                        colors = dialogButtonColors(),
                        onClick = {
                            Rewards.EXAMPLES.forEach { (text, days) -> Rewards.add(prefs, text, days, if (days == 30) 30 else 0) }
                            scope.refresh()
                        },
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                    ) { Text("Usar estos ejemplos") }
                }
                rewards.sortedWith(compareBy({ it.reward.enjoyed }, { !it.reward.earned }, { it.left }))
                    .forEachIndexed { i, progress ->
                        if (i > 0) RowDivider()
                        RewardRow(
                            progress,
                            onEdit = { editing = progress.reward to false },
                            onEnjoy = { redeeming = progress.reward },
                            onRepeat = { Rewards.repeat(prefs, progress.reward.id); scope.refresh() }
                        )
                    }
                RowDivider()
                TextButton(
                    colors = dialogButtonColors(),
                    onClick = { editing = Rewards.newReward(prefs) to true },
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Añadir premio")
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                SettingsGroup("Canjeados · tu muro de logros") {
                    history.take(20).forEachIndexed { i, e ->
                        if (i > 0) RowDivider()
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (e.photo.isNotBlank()) {
                                RewardPhoto(e.photo, 1f, Modifier.size(44.dp), rounded = 10)
                                Spacer(Modifier.width(12.dp))
                            }
                            Text(e.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            if (e.amount > 0) Text(euros(e.amount), fontWeight = FontWeight.SemiBold, color = Prize, modifier = Modifier.padding(end = 12.dp))
                            Text(dateFormat.format(java.util.Date(e.at)), style = MaterialTheme.typography.bodySmall, color = muted())
                        }
                    }
                }
            }
        }

        item {
            Note(
                "Los premios cuentan días ganados, la única puntuación de la app: ganas el día con más de la mitad de lo que toca hoy. " +
                    "Fallar un día no borra nada; dos seguidos, sí: ese premio vuelve a empezar. Por la tarde te avisa si hoy es día clave " +
                    "o si hoy puedes conseguir uno."
            )
        }
    }

    editing?.let { (reward, isNew) ->
        RewardDialog(
            reward, isNew, com.sweak.qralarm.plus.plan.DayPlans.dayKey(prefs, 0),
            onDismiss = { editing = null },
            onDelete = { Rewards.remove(prefs, reward.id); editing = null; scope.refresh() }
        ) {
            Rewards.upsert(prefs, it)
            editing = null
            scope.refresh()
        }
    }
    if (celebrating.isNotEmpty()) RewardMoment(celebrating, redeem = null) { celebrating = emptyList() }
    redeeming?.let { reward ->
        RewardMoment(listOf(reward), redeem = { Rewards.enjoy(prefs, reward.id); scope.refresh() }) { redeeming = null }
    }
}
