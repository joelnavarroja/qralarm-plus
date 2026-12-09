package com.sweak.qralarm.plus.ui

import androidx.compose.material3.Button
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Creed
import com.sweak.qralarm.plus.mind.CreedPart
import com.sweak.qralarm.plus.routine.RoutineKind
import com.sweak.qralarm.plus.routine.RoutineStore
import com.sweak.qralarm.plus.routine.StepMode
import java.text.SimpleDateFormat
import java.util.Date

/**
 * One part of "Mi código", editable. Saved with "Guardar" (and when leaving, if changed): each
 * save is a new version, the old ones stay. [readOnly] for a past year's testament.
 */
@Composable
internal fun CreedEditor(part: CreedPart, year: Int = Creed.year(), readOnly: Boolean = false, onSaved: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    var saved by remember(part, year) { mutableStateOf(Creed.current(prefs, part, year)) }
    var text by remember(part, year) { mutableStateOf(saved) }
    var showVersions by remember { mutableStateOf(false) }
    val versions = remember(saved, part, year) { Creed.versions(prefs, part, year) }
    val latest by rememberUpdatedState(text)
    DisposableEffect(part, year) {
        onDispose { if (!readOnly && latest != Creed.current(prefs, part, year)) Creed.save(prefs, part, latest, year) }
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (readOnly) {
            Text(text.ifBlank { "(Vacío)" }, style = MaterialTheme.typography.bodyLarge)
        } else {
            Text(part.hint, style = MaterialTheme.typography.bodySmall, color = muted())
            Spacer(Modifier.padding(top = 8.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(4_000) },
                placeholder = { Text("Escríbelo como lo escribirías a mano") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    versions.isEmpty() -> "Sin guardar todavía"
                    else -> "Guardado el ${dateLabel(versions.first().at)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = muted(),
                modifier = Modifier.weight(1f)
            )
            if (versions.size > 1) {
                TextButton(colors = dialogButtonColors(), onClick = { showVersions = true }) { Text("${versions.size} versiones") }
            }
            if (!readOnly && text != saved) {
                val (accent, onAccent) = plusAccent()
                Button(
                    onClick = {
                        Creed.save(prefs, part, text, year)
                        saved = text
                        onSaved()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                ) { Text("Guardar") }
            }
        }
    }
    if (showVersions) {
        AlertDialog(
            onDismissRequest = { showVersions = false },
            title = { Text(part.title + if (part == CreedPart.TESTAMENT) " $year" else "") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(versions) { v ->
                        Column {
                            Text(dateLabel(v.at), style = MaterialTheme.typography.labelMedium, color = muted())
                            Text(v.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { showVersions = false }) { Text("Cerrar") } }
        )
    }
}

private fun dateLabel(at: Long) = SimpleDateFormat("d MMM yyyy, HH:mm", Spanish).format(Date(at))

@Composable
internal fun CreedScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    var refresh by remember { mutableIntStateOf(0) }
    val (morningRead, nightRead) = remember(scope.version, refresh) { Creed.readToday(prefs) }
    val streak = remember(scope.version, refresh) { Creed.streak(prefs) }
    val years = remember(scope.version, refresh) { (Creed.testamentYears(prefs) + Creed.year()).distinct().sortedDescending() }
    var year by remember { mutableIntStateOf(Creed.year()) }

    PlusScreenScaffold(title = "Mi código", onBack = scope.back) {
        item {
            SettingsGroup {
                Column(Modifier.padding(16.dp)) {
                    Text("Hoy", style = MaterialTheme.typography.labelLarge, color = muted())
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ReadMark("Mañana", morningRead)
                        Spacer(Modifier.width(20.dp))
                        ReadMark("Noche", nightRead)
                        Spacer(Modifier.weight(1f))
                        if (streak > 0) Text("$streak ${if (streak == 1) "día" else "días seguidos"}", style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.padding(top = 10.dp))
                    OutlinedButton(
                        onClick = {
                            Creed.markRead(prefs)
                            refresh++
                            scope.refresh()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Lo he leído (o escrito a mano)") }
                }
            }
        }
        item { SettingsGroup(CreedPart.PRINCIPLES.title) { CreedEditor(CreedPart.PRINCIPLES) { refresh++ } } }
        item { WordBlock { refresh++; scope.refresh() } }
        item {
            SettingsGroup("${CreedPart.TESTAMENT.title} · $year") {
                if (years.size > 1) {
                    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        years.forEach { y -> FilterChip(selected = y == year, onClick = { year = y }, label = { Text("$y") }) }
                    }
                }
                CreedEditor(CreedPart.TESTAMENT, year, readOnly = year != Creed.year()) { refresh++ }
            }
        }
        item {
            val night = remember(scope.version, refresh) { RoutineStore.load(prefs, RoutineKind.NIGHT) }
            val morning = remember(scope.version, refresh) { RoutineStore.load(prefs, RoutineKind.MORNING) }
            val inNight = night.any { it.mode == StepMode.CREED }
            val inMorning = morning.any { it.mode == StepMode.CREED }
            SettingsGroup("En tus rutinas") {
                SwitchSetting(
                    title = "Leerlo en la rutina de mañana",
                    checked = inMorning,
                    enabled = !inMorning || !scope.alarmLocked,
                    description = "Un paso al empezar el día: lo lees (o lo retocas) antes de mirar nada más."
                ) { on ->
                    val steps = if (on) listOf(RoutineStore.creedStep(RoutineKind.MORNING)) + morning else morning.filter { it.mode != StepMode.CREED }
                    RoutineStore.save(prefs, steps, RoutineKind.MORNING)
                    refresh++
                    scope.refresh()
                }
                RowDivider()
                SwitchSetting(
                    title = "Leerlo en la rutina de noche",
                    checked = inNight,
                    enabled = !inNight || !scope.alarmLocked,
                    description = "Antes de dormir: ¿has sido fiel a tu palabra hoy?" +
                        if (!prefs.nightRoutineEnabled) " (La rutina de noche está desactivada.)" else ""
                ) { on ->
                    val steps = if (on) night + RoutineStore.creedStep(RoutineKind.NIGHT) else night.filter { it.mode != StepMode.CREED }
                    RoutineStore.save(prefs, steps, RoutineKind.NIGHT)
                    refresh++
                    scope.refresh()
                }
            }
        }
        item {
            SettingsGroup("Motivación") {
                SwitchSetting(
                    title = "Frases de inspiración",
                    checked = prefs.quotesEnabled,
                    description = "Una frase de alguien que sabe del tema en los bloqueos, los avisos y el repaso de la noche."
                ) { prefs.quotesEnabled = it; scope.refresh() }
                RowDivider()
                SwitchSetting(
                    title = "Celebrar lo que haces",
                    checked = prefs.celebrate,
                    description = "Al cumplir un objetivo o acabar una rutina: un momento para sentirlo y, si quieres, guardarlo con una foto."
                ) { prefs.celebrate = it; scope.refresh() }
            }
        }
        item {
            SettingsGroup {
                ValueSetting("Guardar una copia", "Compartir", description = "Todo en texto, para tenerlo también fuera del móvil.") {
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_SUBJECT, "Mi código")
                                    .putExtra(Intent.EXTRA_TEXT, Creed.export(prefs)),
                                "Guardar una copia"
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
        }
        item {
            Note(
                "Lo que escribes a mano cada mañana y cada noche, guardado aquí para siempre. Cada vez que guardas " +
                    "queda una versión con su fecha: puedes ver cómo han cambiado tus principios y tus testamentos año a año."
            )
        }
    }
}

/** "Palabra dada": the checklist, and the old free text (if any) as notes under it. */
@Composable
internal fun WordBlock(onChange: () -> Unit = {}) {
    val context = LocalContext.current
    val hasNotes = remember { Creed.current(PlusPrefs(context), CreedPart.WORD).isNotBlank() }
    Column {
        Text(
            CreedPart.WORD.title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
        )
        Text(
            "Acciones a las que te has comprometido. Márcalas al cumplirlas.",
            style = MaterialTheme.typography.bodySmall,
            color = muted(),
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
        )
        WordSection(onChange)
        if (hasNotes) SettingsGroup("Notas") { CreedEditor(CreedPart.WORD) }
    }
}

@Composable
private fun ReadMark(label: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (done) Ok else muted()
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
