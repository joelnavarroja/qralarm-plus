package com.sweak.qralarm.plus.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.mind.Moment
import com.sweak.qralarm.plus.mind.Moments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

/** "Tus momentos": what got done and how it felt, newest first, with their photos. */
@Composable
internal fun MomentsSection(scope: ModuleScope) {
    val context = scope.context
    var version by remember { mutableStateOf(0) }
    val moments = remember(scope.version, version) { Moments.load(scope.prefs).sortedByDescending { it.at } }
    var open by remember { mutableStateOf<Moment?>(null) }
    SettingsGroup("Tus momentos") {
        if (moments.isEmpty()) {
            Text(
                "Cuando cumplas un objetivo o acabes una rutina, guarda el momento: cómo te sentiste, una línea y, si quieres, " +
                    "una foto. Aquí los verás todos: es lo que más ganas da de repetir.",
                style = MaterialTheme.typography.bodyMedium,
                color = muted(),
                modifier = Modifier.padding(16.dp)
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(moments, key = { it.id }) { m -> MomentCard(m) { open = m } }
            }
        }
    }
    open?.let { m ->
        val photo by photoOf(m, sample = 2)
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(listOf(m.feeling, m.title).filter { it.isNotBlank() }.joinToString(" ")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(dateLabel(m.at), style = MaterialTheme.typography.labelMedium, color = muted())
                    photo?.let {
                        Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(16.dp)))
                    }
                    if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodyLarge)
                }
            },
            confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { open = null }) { Text("Cerrar") } },
            dismissButton = {
                TextButton(colors = dialogButtonColors(), onClick = {
                    Moments.delete(context, scope.prefs, m)
                    open = null
                    version++
                }) { Text("Borrar") }
            }
        )
    }
}

@Composable
private fun photoOf(m: Moment, sample: Int): androidx.compose.runtime.State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(null, m.id) {
    if (m.photo.isBlank()) return@produceState
    value = withContext(Dispatchers.IO) {
        runCatching {
            BitmapFactory.decodeFile(
                Moments.photoFile(context, m.photo).path,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )?.asImageBitmap()
        }.getOrNull()
    }
    }
}

@Composable
internal fun MomentCard(m: Moment, onClick: () -> Unit) {
    val photo by photoOf(m, sample = 8)
    Column(
        Modifier
            .width(140.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(LocalContentColor.current.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().height(110.dp).background(LocalContentColor.current.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            val p = photo
            if (p != null) Image(p, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(110.dp))
            else Text(m.feeling.ifBlank { "✨" }, fontSize = 36.sp)
        }
        Column(Modifier.padding(10.dp)) {
            Text(m.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(shortDate(m.at), style = MaterialTheme.typography.labelSmall, color = muted())
        }
    }
}

private fun dateLabel(at: Long) = SimpleDateFormat("EEEE d 'de' MMMM, HH:mm", Spanish).format(Date(at))
private fun shortDate(at: Long) = SimpleDateFormat("d MMM", Spanish).format(Date(at))
