package com.sweak.qralarm.plus.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Affirmations
import com.sweak.qralarm.plus.mind.Gratitude
import com.sweak.qralarm.plus.mind.Guide
import com.sweak.qralarm.plus.mind.PracticeActivity
import com.sweak.qralarm.plus.mind.VisionBoard
import com.sweak.qralarm.plus.plan.DayPlans
import java.io.File

internal fun practicedToday(prefs: PlusPrefs, guide: Guide) =
    "${DayPlans.dayKey(prefs, 0)}/${guide.key}" in prefs.practiceDays

internal fun guideIcon(guide: Guide): ImageVector = when (guide) {
    Guide.MEDITATION -> Icons.Rounded.SelfImprovement
    Guide.BREATH -> Icons.Rounded.Air
    Guide.VISUALIZATION -> Icons.Rounded.Visibility
    Guide.AFFIRMATIONS -> Icons.Rounded.RecordVoiceOver
    Guide.VISION -> Icons.Rounded.AutoAwesome
    Guide.GRATITUDE -> Icons.Rounded.Favorite
}

/** "Entrena tu mente": the practices, the affirmations, the vision board and the gratitude journal. */
@Composable
internal fun MindScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    var version by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(prefs.practiceMinutes) }
    var affirmations by remember { mutableStateOf(prefs.affirmationsText) }
    val latest by rememberUpdatedState(affirmations)
    DisposableEffect(Unit) { onDispose { prefs.affirmationsText = latest } }
    val photos = remember(version) { VisionBoard.photos(context) }
    var removing by remember { mutableStateOf<File?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { VisionBoard.add(context, it) }
        if (uris.isNotEmpty()) version++
    }

    fun start(guide: Guide) {
        prefs.affirmationsText = affirmations
        PracticeActivity.launch(context, guide, minutes)
    }

    PlusScreenScaffold(title = "Entrena tu mente", onBack = scope.back) {
        item {
            SettingsGroup("Practica ahora") {
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Duración", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    listOf(5, 10, 15).forEach { m ->
                        FilterChip(
                            selected = minutes == m,
                            onClick = { minutes = m; prefs.practiceMinutes = m },
                            label = { Text(if (m == 5) "Exprés 5" else "$m min") }
                        )
                    }
                }
                listOf(Guide.MEDITATION, Guide.BREATH, Guide.VISUALIZATION, Guide.AFFIRMATIONS, Guide.VISION, Guide.GRATITUDE)
                    .forEach { guide ->
                        RowDivider()
                        PracticeRow(guide, remember(scope.version, version) { practicedToday(prefs, guide) }) { start(guide) }
                    }
            }
        }
        item {
            SettingsGroup("Tus afirmaciones") {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "En presente y en positivo, como algo que ya es verdad. Una por línea. Salen en «Buenos días» y en el vision board.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted()
                    )
                    Spacer(Modifier.padding(top = 8.dp))
                    OutlinedTextField(
                        value = affirmations,
                        onValueChange = { affirmations = it.take(3_000) },
                        placeholder = { Text("Cumplo lo que prometo.") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
                    )
                    Row(Modifier.padding(top = 6.dp)) {
                        TextButton(colors = dialogButtonColors(), onClick = {
                            val have = affirmations.lines().map { it.trim() }.toSet()
                            val extra = Affirmations.examples.filter { it !in have }
                            affirmations = (affirmations.trimEnd().lines().filter { it.isNotBlank() } + extra).joinToString("\n")
                            prefs.affirmationsText = affirmations
                        }) { Text("Añadir ejemplos") }
                        Spacer(Modifier.weight(1f))
                        TextButton(colors = dialogButtonColors(), onClick = { start(Guide.AFFIRMATIONS) }) { Text("Escucharlas") }
                    }
                }
            }
        }
        item {
            SettingsGroup("Vision board") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Fotos de lo que vas a conseguir: el sitio, el cuerpo, la casa, la gente. Toca una para quitarla.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted()
                    )
                    photos.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { file -> Thumb(file, Modifier.weight(1f)) { removing = file } }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { pick.launch(arrayOf("image/*")) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current)
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Añadir fotos")
                        }
                        if (photos.isNotEmpty()) OutlinedButton(
                            onClick = { start(Guide.VISION) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current)
                        ) { Text("Verlo") }
                    }
                }
            }
        }
        item {
            val days = remember(scope.version, version) { Gratitude.all(prefs).entries.sortedByDescending { it.key }.take(5) }
            SettingsGroup("Gratitud") {
                ValueSetting(
                    "Las de hoy",
                    if (Gratitude.today(prefs).isEmpty()) "Escribir" else "Editar",
                    description = "Tres cosas buenas. Entrena a tu cabeza a buscar lo que funciona."
                ) { start(Guide.GRATITUDE) }
                days.forEach { (day, lines) ->
                    RowDivider()
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(day, style = MaterialTheme.typography.labelMedium, color = muted())
                        lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
        item {
            Note(
                "Todo funciona sin internet y con la voz del móvil. En cualquier paso de tus rutinas puedes " +
                    "elegir una de estas guías en vez de música: la meditación de la mañana o la gratitud de la noche, por ejemplo."
            )
        }
    }

    removing?.let { file ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("¿Quitar esta foto?") },
            confirmButton = {
                TextButton(colors = dialogButtonColors(), onClick = { VisionBoard.remove(file); removing = null; version++ }) {
                    Text("Quitar", color = ErrorText)
                }
            },
            dismissButton = { TextButton(colors = dialogButtonColors(), onClick = { removing = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun PracticeRow(guide: Guide, done: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(guideIcon(guide))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(guide.title, style = MaterialTheme.typography.titleMedium)
            Text(guide.subtitle, style = MaterialTheme.typography.bodySmall, color = muted())
        }
        if (done) Icon(Icons.Rounded.CheckCircle, contentDescription = "Hecho hoy", tint = Ok)
    }
}

@Composable
private fun Thumb(file: File, modifier: Modifier, onClick: () -> Unit) {
    val bitmap = remember(file) {
        runCatching {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap()
        }.getOrNull()
    }
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    }
}
