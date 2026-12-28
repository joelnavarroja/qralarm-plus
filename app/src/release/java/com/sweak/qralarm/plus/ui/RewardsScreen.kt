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
import androidx.compose.ui.unit.sp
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
            com.sweak.qralarm.plus.mind.Photos.decode(file, sample)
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
private fun NextRewardCard(next: RewardProgress?, piggy: Int, enjoyed: Int, onEdit: (() -> Unit)? = null) {
    Card(
        Modifier.fillMaxWidth().then(if (onEdit != null) Modifier.clickable(onClick = onEdit) else Modifier),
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
    Column(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(horizontal = 16.dp, vertical = 14.dp)) {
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
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun RewardDialog(
    prefs: com.sweak.qralarm.plus.PlusPrefs, initial: Reward, isNew: Boolean, today: String,
    onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (Reward) -> Unit
) {
    var text by remember { mutableStateOf(initial.text) }
    var index by remember {
        mutableStateOf(Rewards.LENGTHS.indexOf(initial.days).takeIf { it >= 0 } ?: Rewards.LENGTHS.indexOf(7))
    }
    var goal by remember { mutableStateOf(initial.goal) }
    var limit by remember { mutableStateOf(initial.limitMinutes) }
    var strict by remember { mutableStateOf(initial.strict) }
    val words = remember { com.sweak.qralarm.plus.mind.Word.items(prefs).filter { !it.weekly } }
    var wordId by remember { mutableStateOf(initial.wordId.takeIf { id -> words.any { it.id == id } } ?: 0L) }
    var newWord by remember { mutableStateOf(if (words.isEmpty()) initial.wordText else "") }
    var amountIndex by remember { mutableStateOf(AMOUNTS.indexOfFirst { it >= initial.amount }.takeIf { it >= 0 } ?: 0) }
    var auto by remember { mutableStateOf(initial.auto) }
    var photo by remember { mutableStateOf(initial.photo) }
    var why by remember { mutableStateOf(initial.why) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) Rewards.importPhoto(context, uri)?.let { photo = it } }
    val chosenText = words.firstOrNull { it.id == wordId }?.text ?: newWord.trim()
    val preview = initial.copy(goal = goal, limitMinutes = limit, strict = strict, wordText = chosenText)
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
                if (isNew && text.isBlank()) {
                    var offset by remember { mutableStateOf(0) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Ideas de premios", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        TextButton(onClick = { offset = (offset + 3) % Rewards.PRIZE_IDEAS.size }) {
                            Text("Más ideas")
                        }
                    }
                    Rewards.PRIZE_IDEAS.drop(offset).take(3).forEach { idea ->
                        Text(idea, color = Prize, modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp)).background(Prize.copy(alpha = 0.12f))
                            .clickable { text = idea }.padding(10.dp))
                    }
                }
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
                Text("Qué cuenta", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RewardGoal.entries.forEach { g ->
                        androidx.compose.material3.FilterChip(
                            selected = goal == g,
                            onClick = {
                                goal = g
                            },
                            label = { Text(g.label) }
                        )
                    }
                }
                if (goal == RewardGoal.FAST) {
                    Stepper("En pie en menos de", "$limit min", limit > 1, limit < 30, { limit-- }, { limit++ })
                }
                if (goal == RewardGoal.WORD) {
                    if (words.isNotEmpty()) {
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            words.forEach { w ->
                                androidx.compose.material3.FilterChip(
                                    selected = wordId == w.id,
                                    onClick = { wordId = w.id; newWord = "" },
                                    label = { Text(w.text, maxLines = 1) }
                                )
                            }
                            androidx.compose.material3.FilterChip(
                                selected = wordId == 0L,
                                onClick = { wordId = 0L },
                                label = { Text("+ Otro") }
                            )
                        }
                    }
                    if (wordId == 0L) {
                        OutlinedTextField(
                            value = newWord,
                            onValueChange = { newWord = it.take(60) },
                            label = { Text("Qué vas a cumplir cada día") },
                            placeholder = { Text("Mantener la habitación ordenada") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        "Se marca en Palabra dada: cada día que lo marques, cuenta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted()
                    )
                }
                Stepper("Cuántos", Rewards.lengthLabel(Rewards.LENGTHS[index]), index > 0, index < Rewards.LENGTHS.lastIndex, { index-- }, { index++ })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Seguidos", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (strict) "Un día sin cumplir y vuelve a 0." else "Un fallo se perdona; dos seguidos, vuelve a 0.",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted()
                        )
                    }
                    Switch(checked = strict, onCheckedChange = { strict = it }, colors = plusSwitchColors())
                }
                Text(
                    "${Rewards.LENGTHS[index]} ${preview.unit}" + if (strict) "." else ", sin fallar dos seguidos.",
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
                enabled = text.isNotBlank() && (goal != RewardGoal.WORD || chosenText.isNotBlank()),
                onClick = {
                    val days = Rewards.LENGTHS[index]
                    // A commitment written here becomes a daily one in Palabra dada, where it is ticked.
                    val word = if (goal != RewardGoal.WORD) 0L else wordId.takeIf { it != 0L }
                        ?: System.currentTimeMillis().also { id ->
                            com.sweak.qralarm.plus.mind.Word.upsert(
                                prefs, com.sweak.qralarm.plus.mind.WordItem(id = id, area = "", text = chosenText)
                            )
                        }
                    // A new goal or rule counts from today; a new name or amount keeps the days done.
                    val rule = goal != initial.goal || limit != initial.limitMinutes ||
                        strict != initial.strict || word != initial.wordId
                    onSave(
                        initial.copy(
                            text = text.trim(), days = days, goal = goal, limitMinutes = limit,
                            amount = AMOUNTS[amountIndex], auto = auto, photo = photo, why = why.trim(),
                            wordId = word, wordText = if (word != 0L) chosenText else "", strict = strict,
                            // A reward already given starts a fresh round when what it asks for changes.
                            since = if ((rule || (initial.enjoyed && days != initial.days)) && !isNew) today else initial.since,
                            earnedOn = if (days > initial.days || rule || (initial.enjoyed && days != initial.days)) null else initial.earnedOn,
                            enjoyed = initial.enjoyed && !rule && days == initial.days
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

/** Three numbers on top: the run, the piggy bank and what you have already given yourself. */
@Composable
private fun RewardsHeader(run: RunStatus, piggy: Rewards.Piggy?, enjoyed: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HeaderTile("${run.won}", if (run.won == 1) "día ganado" else "días ganados", Flame, Modifier.weight(1f))
        HeaderTile(piggy?.let { euros(it.balance) } ?: "—", "en tu hucha", Prize, Modifier.weight(1f))
        HeaderTile("$enjoyed", if (enjoyed == 1) "premio disfrutado" else "premios disfrutados", Color(0xFF8FD6A0), Modifier.weight(1f))
    }
}

@Composable
private fun HeaderTile(value: String, label: String, color: Color, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.13f)).padding(horizontal = 12.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = muted(), textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** Today's hidden surprise: a teaser until the day is won, the treat once it is. */
@Composable
private fun SurpriseCard(hidden: String?, won: Boolean, onOpen: () -> Unit) {
    val revealed = hidden != null && won
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    if (revealed) listOf(Color(0xFFFFC94D), Color(0xFFFF8A3D)) else listOf(Color(0xFF6E4BD8), Color(0xFF3A2C7A))
                )
            )
            .clickable(onClick = onOpen)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (revealed) "🎉" else "🎁", fontSize = 34.sp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            val ink = if (revealed) Color(0xFF2A1400) else Color.White
            Text(
                when {
                    revealed -> "¡Sorpresa de hoy!"
                    hidden != null -> "Hoy hay una sorpresa escondida"
                    else -> "Hoy no toca sorpresa"
                },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink
            )
            Text(
                when {
                    revealed -> "$hidden. Te la has ganado: dátela hoy."
                    hidden != null -> "Gana el día y descubres cuál es."
                    else -> "Gana el día igual: mañana puede que sí."
                },
                style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.85f)
            )
        }
    }
}

/** One step of the road: a dot with the days left, joined to the next by a line. */
@Composable
private fun PathRow(progress: RewardProgress, last: Boolean, onEdit: () -> Unit) {
    val reward = progress.reward
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(horizontal = 16.dp)) {
        Box(Modifier.width(48.dp).height(if (last) 76.dp else 92.dp)) {
            if (!last) Box(Modifier.align(Alignment.TopCenter).padding(top = 46.dp).width(3.dp).height(46.dp).background(Prize.copy(alpha = 0.35f)))
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Prize.copy(alpha = 0.18f + 0.6f * progress.fraction)),
                contentAlignment = Alignment.Center
            ) {
                Text("${progress.left}", fontWeight = FontWeight.Bold, color = if (progress.fraction > 0.5f) Color(0xFF2A1400) else Color.White)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(top = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(reward.text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 2)
                if (reward.amount > 0) Text(euros(reward.amount), fontWeight = FontWeight.Bold, color = Prize)
            }
            Text(
                (if (progress.left == 1) "Te falta 1" else "Te faltan ${progress.left}") + " ${reward.unit}" +
                    (progress.eta?.let { " · hacia el ${dateFormat.format(java.util.Date(it))}" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = muted()
            )
            Spacer(Modifier.height(6.dp))
            ProgressBar(progress.fraction, Prize)
        }
        if (reward.photo.isNotBlank()) {
            Spacer(Modifier.width(10.dp))
            RewardPhoto(reward.photo, progress.fraction, Modifier.padding(top = 8.dp).size(48.dp), rounded = 12)
        }
    }
}

/** No rewards yet: a small, a medium and a big one, so there is always one close. */
@Composable
private fun LadderBuilder(onCreate: (List<Pair<String, Int>>) -> Unit) {
    val steps = listOf(7 to "Pequeño · 1 semana", 30 to "Mediano · 1 mes", 90 to "Grande · 3 meses")
    val texts = remember { steps.map { mutableStateOf("") } }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Ponte una escalera de premios: uno cerca para no perder el ritmo, uno a un mes y uno grande que de verdad te ilusione.",
            style = MaterialTheme.typography.bodyMedium, color = muted()
        )
        steps.forEachIndexed { i, (_, label) ->
            OutlinedTextField(
                value = texts[i].value,
                onValueChange = { texts[i].value = it.replace('\n', ' ').take(80) },
                label = { Text(label) },
                placeholder = { Text(Rewards.EXAMPLES.getOrNull(i)?.first ?: "") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        val (accent, onAccent) = plusAccent()
        Button(
            onClick = {
                onCreate(steps.mapIndexed { i, (days, _) -> texts[i].value.trim().ifEmpty { Rewards.EXAMPLES[i].first } to days })
            },
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Crear mi escalera") }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SurprisesGroup(scope: ModuleScope) {
    val prefs = scope.prefs
    val pool = remember(scope.version) { Rewards.surprises(prefs) }
    var adding by remember { mutableStateOf("") }
    SettingsGroup("Sorpresas") {
        Text(
            "Elige tus caprichos favoritos. Algunos días ganados se abrirá un regalo al azar de esta lista.",
            style = MaterialTheme.typography.bodySmall, color = muted(),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
        )
        val odds = prefs.surpriseOdds
        StepperSetting(
            "Una sorpresa cada",
            if (odds <= 0) "Nunca" else "$odds días",
            canDecrease = odds > 0, canIncrease = odds < 7,
            onDecrease = { prefs.surpriseOdds = if (odds <= 2) 0 else odds - 1; scope.refresh() },
            onIncrease = { prefs.surpriseOdds = if (odds <= 0) 2 else odds + 1; scope.refresh() }
        )
        RowDivider()
        pool.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("🎁  $item", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { Rewards.setSurprises(prefs, pool - item); scope.refresh() }) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Quitar")
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = adding,
                onValueChange = { adding = it.replace('\n', ' ').take(60) },
                placeholder = { Text("Añadir un capricho") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                enabled = adding.isNotBlank(),
                onClick = { Rewards.setSurprises(prefs, pool + adding); adding = ""; scope.refresh() }
            ) { Icon(Icons.Rounded.Add, contentDescription = "Añadir") }
        }
        val options = Rewards.SURPRISE_IDEAS.filter { it !in pool }
        var offset by remember(pool) { mutableStateOf(0) }
        val ideas = (options.drop(offset) + options.take(offset)).take(6)
        if (options.size > 6 && pool.size < Rewards.MAX_SURPRISES) {
            TextButton(onClick = { offset = (offset + 6) % options.size }) { Text("Ver otras sorpresas") }
        }
        if (ideas.isNotEmpty() && pool.size < Rewards.MAX_SURPRISES) {
            androidx.compose.foundation.layout.FlowRow(
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ideas.forEach { idea ->
                    Text(
                        "+ $idea",
                        style = MaterialTheme.typography.labelLarge,
                        color = Prize,
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Prize.copy(alpha = 0.12f))
                            .clickable { Rewards.setSurprises(prefs, pool + idea); scope.refresh() }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PiggyGroup(scope: ModuleScope, piggy: Rewards.Piggy?) {
    val prefs = scope.prefs
    var spending by remember { mutableStateOf(false) }
    SettingsGroup("Hucha") {
        Text(
            "Cada día ganado aparta dinero de verdad para tus premios. Al canjear un premio con precio, sale de aquí.",
            style = MaterialTheme.typography.bodySmall, color = muted(),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
        )
        val per = prefs.piggyPerDay
        StepperSetting(
            "Por cada día ganado",
            if (per == 0) "Nada" else euros(per),
            canDecrease = per > 0, canIncrease = per < 50,
            onDecrease = { Rewards.setPiggyPerDay(prefs, per - 1); scope.refresh() },
            onIncrease = { Rewards.setPiggyPerDay(prefs, per + 1); scope.refresh() }
        )
        if (piggy != null) {
            RowDivider()
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${euros(piggy.balance)} ahorrados", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Prize)
                    Text("${euros(piggy.saved)} ganados · ${euros(piggy.spent)} gastados", style = MaterialTheme.typography.bodySmall, color = muted())
                }
                TextButton(colors = dialogButtonColors(), onClick = { spending = true }) { Text("Gastar") }
            }
        }
    }
    if (spending && piggy != null) {
        var amount by remember { mutableStateOf(minOf(10, piggy.balance.coerceAtLeast(1))) }
        AlertDialog(
            onDismissRequest = { spending = false },
            title = { Text("Sacar de la hucha") },
            text = {
                val max = piggy.balance.coerceAtLeast(0)
                Stepper("Cantidad", euros(amount), amount > 1, amount < max, { amount = (amount - 1).coerceAtLeast(1) }, { amount = (amount + if (amount >= 20) 5 else 1).coerceAtMost(max) })
            },
            confirmButton = {
                TextButton(colors = dialogButtonColors(), enabled = piggy.balance > 0, onClick = { Rewards.spend(prefs, amount); spending = false; scope.refresh() }) { Text("Gastar") }
            },
            dismissButton = { TextButton(colors = dialogButtonColors(), onClick = { spending = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
internal fun RewardsScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val fresh = remember(scope.version) { mutableListOf<Reward>() }
    val rewards = remember(scope.version) { Rewards.progress(prefs, fresh) }
    val history = remember(scope.version) { Rewards.enjoyedList(prefs) }
    val run = remember(scope.version) { Rewards.status(prefs) }
    val piggy = remember(scope.version) { Rewards.piggy(prefs) }
    val hidden = remember(scope.version) { Rewards.hiddenSurprise(prefs) }
    val hasPool = remember(scope.version) { Rewards.surprises(prefs).isNotEmpty() }
    var celebrating by remember(scope.version) {
        // Celebrated here: the evening check must not show them a second time.
        Rewards.markRevealed(prefs, fresh)
        mutableStateOf(fresh.toList())
    }
    var redeeming by remember { mutableStateOf<Reward?>(null) }
    var editing by remember { mutableStateOf<Pair<Reward, Boolean>?>(null) }
    val active = rewards.filter { !it.reward.earned }.sortedBy { it.left }
    val ready = rewards.filter { it.reward.earned && !it.reward.enjoyed }
    val done = rewards.filter { it.reward.enjoyed }

    PlusScreenScaffold("Premios", scope.back) {
        item { RewardsHeader(run, piggy, history.size) }
        if (hasPool && prefs.surpriseOdds > 0) item { SurpriseCard(hidden, run.todayWon) { scope.open("wins") } }

        if (ready.isNotEmpty()) item {
            SettingsGroup("Listos para darte") {
                ready.forEachIndexed { i, p ->
                    if (i > 0) RowDivider()
                    RewardRow(p, onEdit = { editing = p.reward to false }, onEnjoy = { redeeming = p.reward }, onRepeat = {})
                }
            }
        }

        if (active.isNotEmpty()) item { NextRewardCard(active.first(), 0, 0) { editing = active.first().reward to false } }

        item {
            SettingsGroup(if (rewards.isEmpty()) "Tu escalera de premios" else if (active.size > 1) "Y después" else "Tu camino") {
                if (rewards.isEmpty()) {
                    LadderBuilder { list ->
                        list.forEachIndexed { i, (text, days) -> Rewards.add(prefs, text, days, if (i == 1) 30 else 0) }
                        scope.refresh()
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                    val later = active.drop(1)
                    later.forEachIndexed { i, p -> PathRow(p, last = i == later.lastIndex) { editing = p.reward to false } }
                    if (later.isEmpty()) {
                        Text(
                            if (active.isEmpty()) "Ningún premio en marcha. Ponte el siguiente: siempre uno cerca."
                            else "Pon uno más grande para después: siempre uno cerca y otro que te ilusione.",
                            style = MaterialTheme.typography.bodyMedium, color = muted(), modifier = Modifier.padding(16.dp)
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
        }

        item { SurprisesGroup(scope) }
        item { PiggyGroup(scope, piggy) }

        if (done.isNotEmpty()) item {
            SettingsGroup("Para repetir") {
                done.forEachIndexed { i, p ->
                    if (i > 0) RowDivider()
                    RewardRow(
                        p,
                        onEdit = { editing = p.reward to false },
                        onEnjoy = {},
                        onRepeat = { Rewards.repeat(prefs, p.reward.id); scope.refresh() }
                    )
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                SettingsGroup("Tu muro de logros") {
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
                "Los premios cuentan días ganados: ganas el día con más de la mitad de lo que toca hoy. " +
                    "Fallar un día no borra nada; dos seguidos, sí: ese premio vuelve a empezar (o uno, si lo pones «Seguidos»). " +
                    "También puede contar un solo compromiso, como ordenar la habitación. Por la tarde te avisa si hoy es día clave, " +
                    "si hoy puedes conseguir uno o si te ha tocado una sorpresa."
            )
        }
    }

    editing?.let { (reward, isNew) ->
        RewardDialog(
            prefs, reward, isNew, com.sweak.qralarm.plus.plan.DayPlans.dayKey(prefs, 0),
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
