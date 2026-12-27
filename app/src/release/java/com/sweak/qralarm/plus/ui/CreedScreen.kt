package com.sweak.qralarm.plus.ui

import androidx.compose.material3.Button
import android.content.Intent
import androidx.compose.ui.text.withStyle
import com.sweak.qralarm.plus.mind.CreedEntry
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MenuBook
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
            if (part == CreedPart.TESTAMENT) {
                Text("${part.title} ${Creed.testamentYear(year)}", style = MaterialTheme.typography.titleMedium)
            }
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
        VersionHistory(
            title = part.title + if (part == CreedPart.TESTAMENT) " ${Creed.testamentYear(year)}" else "",
            versions = versions,
            onRestore = if (readOnly) null else { v: CreedEntry ->
                Creed.save(prefs, part, v.text, year)
                saved = Creed.current(prefs, part, year)
                text = saved
                onSaved()
                showVersions = false
            },
            onClose = { showVersions = false }
        )
    }
}

/** A word of a version, and whether it was added since the previous one (or removed from it). */
private class DiffWord(val text: String, val kind: Int) // 0 same, 1 added, -1 removed

/** Word by word, what changed from [old] to [new] (longest common subsequence). */
private fun wordDiff(old: String, new: String): List<DiffWord> {
    val a = old.split(Regex("(?<=\\s)|(?=\\s)")).filter { it.isNotEmpty() }
    val b = new.split(Regex("(?<=\\s)|(?=\\s)")).filter { it.isNotEmpty() }
    if (a.size * b.size > 1_500_000) return listOf(DiffWord(new, 0))
    val lcs = Array(a.size + 1) { IntArray(b.size + 1) }
    for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
        lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
    }
    val out = ArrayList<DiffWord>()
    var i = 0
    var j = 0
    while (i < a.size || j < b.size) {
        when {
            i < a.size && j < b.size && a[i] == b[j] -> { out += DiffWord(b[j], 0); i++; j++ }
            j < b.size && (i == a.size || lcs[i][j + 1] >= lcs[i + 1][j]) -> { out += DiffWord(b[j], 1); j++ }
            else -> { out += DiffWord(a[i], -1); i++ }
        }
    }
    return out
}

private fun wordCount(text: String) = text.split(Regex("\\s+")).count { it.isNotBlank() }

private fun agoLabel(at: Long): String {
    val days = ((System.currentTimeMillis() - at) / 86_400_000L).toInt()
    return when {
        days <= 0 -> "hoy"
        days == 1 -> "ayer"
        days < 30 -> "hace $days días"
        days < 365 -> "hace ${days / 30} ${if (days / 30 == 1) "mes" else "meses"}"
        else -> "hace ${days / 365} ${if (days / 365 == 1) "año" else "años"}"
    }
}

/**
 * Every version of one part, newest first, as a timeline on paper: when, how long ago, how many
 * words came and went, and the words themselves marked (added in amber, removed struck through).
 */
@Composable
private fun VersionHistory(title: String, versions: List<CreedEntry>, onRestore: ((CreedEntry) -> Unit)?, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        var open by remember { mutableStateOf(versions.firstOrNull()?.at) }
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 12.dp)
                .background(Parchment, androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                .padding(top = 20.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("HISTORIAL", style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp, color = Ink.copy(alpha = 0.5f))
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, color = Ink)
                    Text(
                        "${versions.size} versiones · desde ${dateLabel(versions.last().at).substringBefore(",")}",
                        style = MaterialTheme.typography.bodySmall, color = Ink.copy(alpha = 0.6f)
                    )
                }
                TextButton(onClick = onClose) { Text("Cerrar", color = Ink) }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                items(versions.size) { index ->
                    val v = versions[index]
                    val previous = versions.getOrNull(index + 1)
                    val diff = remember(v.at) { previous?.let { wordDiff(it.text, v.text) } }
                    val added = diff?.count { it.kind == 1 && it.text.isNotBlank() } ?: wordCount(v.text)
                    val removed = diff?.count { it.kind == -1 && it.text.isNotBlank() } ?: 0
                    val expanded = open == v.at
                    Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                        // The timeline: a dot per version on a thin line.
                        Box(Modifier.width(22.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                            if (index < versions.lastIndex) Box(Modifier.padding(top = 14.dp).width(2.dp).fillMaxHeight().background(Ink.copy(alpha = 0.12f)))
                            Box(
                                Modifier.padding(top = 6.dp).size(if (index == 0) 14.dp else 10.dp)
                                    .background(if (index == 0) Amber else Ink.copy(alpha = 0.3f), androidx.compose.foundation.shape.CircleShape)
                            )
                        }
                        Column(
                            Modifier.weight(1f).padding(start = 8.dp, bottom = 18.dp)
                                .clickable { open = if (expanded) null else v.at }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(dateLabel(v.at), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Ink)
                                if (index == 0) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "ACTUAL", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Ink,
                                        modifier = Modifier.background(Amber, androidx.compose.foundation.shape.RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                agoLabel(v.at) + when {
                                    previous == null -> " · primera versión · ${wordCount(v.text)} palabras"
                                    else -> " · +$added / −$removed palabras"
                                },
                                style = MaterialTheme.typography.bodySmall, color = Ink.copy(alpha = 0.55f)
                            )
                            Spacer(Modifier.height(6.dp))
                            val body = androidx.compose.ui.text.buildAnnotatedString {
                                if (diff == null) append(v.text)
                                else diff.forEach { w ->
                                    when (w.kind) {
                                        1 -> withStyle(androidx.compose.ui.text.SpanStyle(background = Amber.copy(alpha = 0.45f))) { append(w.text) }
                                        -1 -> withStyle(
                                            androidx.compose.ui.text.SpanStyle(
                                                color = Color(0xFFB23B3B).copy(alpha = 0.7f),
                                                textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough
                                            )
                                        ) { append(w.text) }
                                        else -> append(w.text)
                                    }
                                }
                            }
                            Text(
                                body,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                                color = Ink,
                                maxLines = if (expanded) Int.MAX_VALUE else 3,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.White.copy(alpha = if (expanded) 0.55f else 0.3f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                            )
                            if (expanded && index > 0 && onRestore != null) {
                                TextButton(onClick = { onRestore(v) }) { Text("Volver a esta versión", color = Ink, fontWeight = FontWeight.SemiBold) }
                            } else if (!expanded) {
                                Text("Toca para leerla entera", style = MaterialTheme.typography.labelSmall, color = Ink.copy(alpha = 0.4f), modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun dateLabel(at: Long) = SimpleDateFormat("d MMM yyyy, HH:mm", Spanish).format(Date(at))

private val Ink = Color(0xFF16121F)
private val Parchment = Color(0xFFF3E9D2)
private val Amber = Color(0xFFE7B85C)

/**
 * "Mi código": reading first. A card on top with today's marks and «Leerlo ahora», which opens it
 * whole and big, to read it like a page; below, one part at a time to read or edit; the settings
 * folded away.
 */
@Composable
internal fun CreedScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    var refresh by remember { mutableIntStateOf(0) }
    val (morningRead, nightRead) = remember(scope.version, refresh) { Creed.readToday(prefs) }
    val streak = remember(scope.version, refresh) { Creed.streak(prefs) }
    val years = remember(scope.version, refresh) { (Creed.testamentYears(prefs) + Creed.year()).distinct().sortedDescending() }
    var year by remember(Creed.year()) { mutableIntStateOf(Creed.year()) }
    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var reading by remember { mutableStateOf(false) }

    PlusScreenScaffold(title = "Mi código", onBack = scope.back) {
        item {
            CreedHero(streak, morningRead, nightRead, empty = Creed.isEmpty(prefs)) { reading = true }
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Principios", "Palabra", "Testamento").forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = section == i,
                        onClick = { section = i },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = 3),
                        icon = {}
                    ) { Text(label, maxLines = 1) }
                }
            }
        }
        when (section) {
            0 -> item(key = "principles") {
                SettingsGroup { CreedView(CreedPart.PRINCIPLES) { refresh++ } }
            }
            1 -> item(key = "word") { WordBlock { refresh++; scope.refresh() } }
            else -> item(key = "testament-$year") {
                SettingsGroup {
                    if (years.size > 1) {
                        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            years.forEach { y -> FilterChip(selected = y == year, onClick = { year = y }, label = { Text(Creed.testamentYear(y).toString()) }) }
                        }
                    }
                    CreedView(CreedPart.TESTAMENT, year, readOnly = year != Creed.year()) { refresh++ }
                }
            }
        }
        item {
            SettingsGroup {
                MoreOptions("creed_settings", "En tus rutinas, frases y copia", divider = false) {
                    val night = remember(scope.version, refresh) { RoutineStore.load(prefs, RoutineKind.NIGHT) }
                    val morning = remember(scope.version, refresh) { RoutineStore.load(prefs, RoutineKind.MORNING) }
                    val inNight = night.any { it.mode == StepMode.CREED }
                    val inMorning = morning.any { it.mode == StepMode.CREED }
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
                    RowDivider()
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
                    RowDivider()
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
        }
        item {
            Note("Cada vez que guardas queda una versión con su fecha: puedes ver cómo cambian tus principios y tus testamentos año a año.")
        }
    }

    if (reading) {
        CreedReader(prefs, onClose = { reading = false }) {
            Creed.markRead(prefs)
            reading = false
            refresh++
            scope.refresh()
        }
    }
}

/** Today's marks, the streak and the button to read it all now. */
@Composable
private fun CreedHero(streak: Int, morning: Boolean, night: Boolean, empty: Boolean, onRead: () -> Unit) {
    androidx.compose.material3.Card(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = Ink, contentColor = Parchment),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(
                if (empty) "Escribe quién quieres ser" else "Quién has decidido ser",
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            Text(
                if (empty) "Tus principios, tu palabra y tu testamento. Empieza abajo por una línea."
                else "Léelo al despertar y antes de dormir. Lo que lees cada día acaba siendo lo que haces.",
                style = MaterialTheme.typography.bodyMedium,
                color = Parchment.copy(alpha = 0.75f),
                modifier = Modifier.padding(top = 6.dp)
            )
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                HeroMark("Mañana", morning)
                Spacer(Modifier.width(16.dp))
                HeroMark("Noche", night)
                Spacer(Modifier.weight(1f))
                if (streak > 0) {
                    Text(
                        if (streak == 1) "1 día" else "$streak días seguidos",
                        color = Amber,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                }
            }
            if (!empty) {
                Button(
                    onClick = onRead,
                    colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink),
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
                ) {
                    Icon(Icons.Rounded.MenuBook, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Leerlo ahora", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun HeroMark(label: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (done) Ok else Parchment.copy(alpha = 0.5f),
            modifier = Modifier.padding(end = 4.dp)
        )
        Text(label, color = Parchment)
    }
}

/** One part to read, nicely set; «Editar» turns it into the editor. */
@Composable
private fun CreedView(part: CreedPart, year: Int = Creed.year(), readOnly: Boolean = false, onSaved: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    var version by remember { mutableIntStateOf(0) }
    val text = remember(part, year, version) { Creed.current(prefs, part, year) }
    var editing by remember(part, year) { mutableStateOf(!readOnly && text.isBlank()) }
    if (editing && !readOnly) {
        CreedEditor(part, year) {
            version++
            editing = false
            onSaved()
        }
        if (text.isNotBlank()) {
            TextButton(
                colors = dialogButtonColors(),
                onClick = { version++; editing = false },
                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
            ) { Text("Volver a leerlo") }
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                part.title + if (part == CreedPart.TESTAMENT) " ${Creed.testamentYear(year)}" else "",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            if (!readOnly) {
                TextButton(colors = dialogButtonColors(), onClick = { editing = true }) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text("Editar")
                }
            }
        }
        CreedText(part, text.ifBlank { "(Vacío)" }, Modifier.padding(top = 8.dp))
    }
}

/** Principles one per line with a mark; other parts as flowing text. */
@Composable
private fun CreedText(part: CreedPart, text: String, modifier: Modifier = Modifier, big: Boolean = false, color: Color = Color.Unspecified) {
    val style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge
    val serif = style.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, lineHeight = style.fontSize * 1.4f)
    if (part != CreedPart.PRINCIPLES) {
        Text(text, style = serif, color = color, modifier = modifier)
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (big) 14.dp else 10.dp)) {
        text.lines().map { it.trim().trimStart('-', '•', '*', '·').trim() }.filter { it.isNotEmpty() }.forEach { line ->
            Row {
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .padding(top = 4.dp, end = 12.dp)
                        .width(3.dp)
                        .heightIn(min = 18.dp)
                        .background(Amber, androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                )
                Text(line, style = serif, color = color)
            }
        }
    }
}

/** It all, big and calm, to read like a page; «Lo he leído» at the end counts it. */
@Composable
private fun CreedReader(prefs: PlusPrefs, onClose: () -> Unit, onRead: () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .background(Ink)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 40.dp)
            ) {
                Text(
                    "Mi código",
                    style = MaterialTheme.typography.displaySmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                    color = Parchment
                )
                Text(
                    "Despacio. En voz baja si puedes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Parchment.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 6.dp, bottom = 24.dp)
                )
                val principles = Creed.current(prefs, CreedPart.PRINCIPLES)
                if (principles.isNotBlank()) {
                    ReaderTitle(CreedPart.PRINCIPLES.title)
                    CreedText(CreedPart.PRINCIPLES, principles, big = true, color = Parchment)
                }
                val words = com.sweak.qralarm.plus.mind.Word.items(prefs)
                val wordNotes = Creed.current(prefs, CreedPart.WORD)
                if (words.isNotEmpty() || wordNotes.isNotBlank()) {
                    ReaderTitle(CreedPart.WORD.title)
                    // Daily and weekly apart, in the same order as the checklist.
                    listOf(false to "Cada día", true to "Cada semana").forEach { (weekly, label) ->
                        val group = words.filter { it.weekly == weekly }.sortedBy { if (it.minute < 0) Int.MAX_VALUE else it.minute }
                        if (group.isNotEmpty()) Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            color = Parchment.copy(alpha = 0.6f),
                            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
                        )
                        group.forEach { w ->
                            Text(
                                "· " + w.text + if (w.minimum.isNotBlank()) " (como mínimo: ${w.minimum})" else "",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif),
                                color = Parchment,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                    }
                    if (wordNotes.isNotBlank()) CreedText(CreedPart.WORD, wordNotes, color = Parchment.copy(alpha = 0.85f))
                }
                val testament = Creed.current(prefs, CreedPart.TESTAMENT)
                if (testament.isNotBlank()) {
                    ReaderTitle("${CreedPart.TESTAMENT.title} ${Creed.testamentYear()}")
                    CreedText(CreedPart.TESTAMENT, testament, big = true, color = Parchment)
                }
                Spacer(Modifier.padding(top = 32.dp))
                Button(
                    onClick = onRead,
                    colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) { Text("Lo he leído", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text("Cerrar", color = Parchment.copy(alpha = 0.7f))
                }
            }
        }
    }
}

@Composable
private fun ReaderTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = Amber,
        modifier = Modifier.padding(top = 20.dp, bottom = 10.dp)
    )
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
