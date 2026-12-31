package com.sweak.qralarm.plus.ui

import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.mind.Word
import com.sweak.qralarm.plus.mind.WordItem

/**
 * "Palabra dada" as a checklist: what you committed to do every day and every week, each with its
 * area, time and minimum. Ticking one is keeping your word.
 */
@Composable
internal fun WordSection(onChange: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    var version by remember { mutableIntStateOf(0) }
    val items = remember(version) { Word.items(prefs) }
    var editing by remember { mutableStateOf<WordItem?>(null) }
    fun changed() { version++; onChange() }

    val minimumDay = remember(version) { com.sweak.qralarm.plus.stats.Sleep.minimumDay(prefs) }
    val morning = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 14 }
    if (minimumDay || (morning && com.sweak.qralarm.plus.stats.Sleep.today(prefs) == null)) {
        SleepQuestion(prefs) { changed() }
        Spacer(Modifier.padding(top = 12.dp))
    }
    Note("Toca el círculo para marcar que lo has cumplido (también desde «Hoy»). Los diarios se reinician cada día; los semanales, cada lunes.")
    Spacer(Modifier.padding(top = 8.dp))
    listOf(false to "Cada día", true to "Esta semana").forEach { (weekly, title) ->
        val group = items.filter { it.weekly == weekly }.sortedBy { if (it.minute < 0) Int.MAX_VALUE else it.minute }
        val done = remember(version) { group.count { Word.isDone(prefs, it) } }
        SettingsGroup(if (group.isEmpty()) title else "$title · $done de ${group.size}") {
            group.forEachIndexed { index, item ->
                if (index > 0) RowDivider()
                WordRow(prefs, version, item, remember(version) { Word.isDone(prefs, item) }, minimumDay && !item.weekly,
                    onMoment = { com.sweak.qralarm.plus.mind.CelebrateActivity.toggleWordMoment(context, item, it); changed() },
                    onToggle = { com.sweak.qralarm.plus.mind.CelebrateActivity.toggleWord(context, item); changed() },
                    onEdit = { editing = item })
            }
            if (group.isNotEmpty()) RowDivider()
            Row(
                Modifier.fillMaxWidth().clickable {
                    editing = WordItem(id = System.currentTimeMillis(), area = "", text = "", weekly = weekly)
                }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = muted())
                Spacer(Modifier.width(12.dp))
                Text(if (weekly) "Añadir compromiso semanal" else "Añadir compromiso diario", color = muted())
            }
        }
        Spacer(Modifier.padding(top = 12.dp))
    }

    editing?.let { item ->
        WordDialog(
            item = item,
            isNew = items.none { it.id == item.id },
            onDismiss = { editing = null },
            onSave = { Word.upsert(prefs, it); editing = null; changed() },
            onDelete = { Word.remove(prefs, item.id); editing = null; changed() }
        )
    }
}

@Composable
private fun WordRow(
    prefs: PlusPrefs,
    version: Int,
    item: WordItem,
    done: Boolean,
    minimumDay: Boolean,
    onMoment: (Int) -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onToggle) {
            Icon(
                if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (done) "Hecho" else "Por hacer",
                tint = if (done) Ok else muted()
            )
        }
        Column(Modifier.weight(1f)) {
            if (item.area.isNotBlank()) {
                Text(item.area.uppercase(), style = MaterialTheme.typography.labelSmall, color = muted())
            }
            Text(
                item.text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                textDecoration = if (done) TextDecoration.LineThrough else null
            )
            if (minimumDay && item.minimum.isNotBlank()) {
                Text("Hoy vale con: ${item.minimum}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = androidx.compose.ui.graphics.Color(0xFFFFC56B))
            }
            val details = listOfNotNull(
                item.minute.takeIf { it >= 0 && item.moments.isEmpty() }?.let { AppBlocker.minuteLabel(it) },
                item.minimum.takeIf { it.isNotBlank() && !minimumDay }?.let { "mínimo: $it" }
            )
            if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted())
            WordMoments(prefs, item, version, Modifier.padding(top = 6.dp), onMoment)
        }
    }
}

/** The moments of a commitment done several times a day, each one to tick on its own. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun WordMoments(prefs: PlusPrefs, item: WordItem, version: Int, modifier: Modifier = Modifier, onToggle: (Int) -> Unit) {
    if (item.moments.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item.moments.forEachIndexed { index, minute ->
            val done = remember(version, item) { Word.isMomentDone(prefs, item, index) }
            androidx.compose.runtime.key(item.id, minute) {
                MiniWin(done, from = 20.dp) {
                    androidx.compose.material3.FilterChip(
                        selected = done,
                        onClick = { onToggle(index) },
                        label = { Text("${Word.momentName(minute)} · ${AppBlocker.minuteLabel(minute)}") },
                        leadingIcon = if (done) ({ Icon(Icons.Rounded.CheckCircle, contentDescription = "Hecho", tint = Ok) }) else null
                    )
                }
            }
        }
    }
}

private val DEFAULT_MOMENTS = listOf(8 * 60, 14 * 60, 21 * 60)
private const val MAX_MOMENTS = 6

@Composable
private fun WordDialog(item: WordItem, isNew: Boolean, onDismiss: () -> Unit, onSave: (WordItem) -> Unit, onDelete: () -> Unit) {
    var area by remember { mutableStateOf(item.area) }
    var text by remember { mutableStateOf(item.text) }
    var minimum by remember { mutableStateOf(item.minimum) }
    var minute by remember { mutableIntStateOf(item.minute) }
    var weekly by remember { mutableStateOf(item.weekly) }
    var pickingTime by remember { mutableStateOf(false) }
    var times by remember { mutableStateOf(item.moments) }
    // Which moment is being given an hour (times.size = a new one).
    var pickingMoment by remember { mutableStateOf<Int?>(null) }
    val several = !weekly && times.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Nuevo compromiso" else "Compromiso") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(area, { area = it.take(40) }, label = { Text("Área") },
                    placeholder = { Text("Salud, trabajo, pareja…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(text, { text = it.take(200) }, label = { Text("Qué harás") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(minimum, { minimum = it.take(80) }, label = { Text("Mínimo") },
                    placeholder = { Text("Lo mínimo que cuenta como cumplido") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (!weekly) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false to "Una vez", true to "Varias al día").forEachIndexed { i, (many, label) ->
                        SegmentedButton(
                            selected = several == many,
                            onClick = { times = if (!many) emptyList() else times.ifEmpty { DEFAULT_MOMENTS } },
                            shape = SegmentedButtonDefaults.itemShape(index = i, count = 2),
                            label = { Text(label) }
                        )
                    }
                }
                if (several) {
                    times.forEachIndexed { i, t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Word.momentName(t), Modifier.weight(1f))
                            TextButton(colors = dialogButtonColors(), onClick = { pickingMoment = i }) { Text(AppBlocker.minuteLabel(t)) }
                            if (times.size > 2) TextButton(colors = dialogButtonColors(), onClick = { times = times - t }) { Text("Quitar") }
                        }
                    }
                    if (times.size < MAX_MOMENTS) TextButton(colors = dialogButtonColors(), onClick = { pickingMoment = times.size }) { Text("Añadir momento") }
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("¿A qué hora?", Modifier.weight(1f))
                    TextButton(colors = dialogButtonColors(), onClick = { pickingTime = true }) {
                        Text(if (minute >= 0) AppBlocker.minuteLabel(minute) else "Elegir hora")
                    }
                    if (minute >= 0) TextButton(colors = dialogButtonColors(), onClick = { minute = -1 }) { Text("Quitar") }
                }
                Text("Cada cuánto", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false to "Cada día", true to "Cada semana").forEachIndexed { i, (w, label) ->
                        SegmentedButton(
                            selected = weekly == w,
                            onClick = { weekly = w },
                            shape = SegmentedButtonDefaults.itemShape(index = i, count = 2),
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                colors = dialogButtonColors(),
                enabled = text.isNotBlank(),
                onClick = { onSave(item.copy(area = area.trim(), text = text.trim(), minimum = minimum.trim(), 
                    minute = if (several) times.first() else minute, weekly = weekly, times = if (several) times else emptyList())) }
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(colors = dialogButtonColors(), onClick = onDelete) { Text("Eliminar", color = ErrorText) }
                TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
    if (pickingTime) {
        TimeDialog(if (minute >= 0) minute else 8 * 60, onDismiss = { pickingTime = false }) { minute = it; pickingTime = false }
    }
    pickingMoment?.let { i ->
        TimeDialog(times.getOrNull(i) ?: (17 * 60), onDismiss = { pickingMoment = null }) { picked ->
            val changed = (times.filterIndexed { j, _ -> j != i } + picked).distinct().sorted()
            if (changed.size >= 2) times = changed
            pickingMoment = null
        }
    }
}
