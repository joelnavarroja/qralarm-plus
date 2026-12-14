package com.sweak.qralarm.plus.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Affirmations
import com.sweak.qralarm.plus.mind.VisionBoard

/**
 * Your vision, first thing: one photo of the board (a different one each day) with one of your
 * affirmations over it. With no photos yet, the way to add the first one, right here.
 */
@Composable
internal fun VisionHero() {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    var version by remember { mutableIntStateOf(0) }
    val photos = remember(version) { VisionBoard.photos(context) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris ->
        uris.forEach { VisionBoard.add(context, it) }
        if (uris.isNotEmpty()) version++
    }
    if (photos.isEmpty()) {
        Column(
            Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(20.dp)).padding(16.dp)
        ) {
            Text("¿Hacia dónde vas?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Añade fotos de lo que vas a conseguir: cómo quieres verte, dónde quieres estar. Las verás cada mañana.",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            )
            Button(
                onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFC94D), contentColor = Color(0xFF2A1A00))
            ) { Text("Añadir mis fotos", fontWeight = FontWeight.Bold) }
        }
        return
    }
    val file = photos[Math.floorMod((System.currentTimeMillis() / 86_400_000L).toInt(), photos.size)]
    val bitmap = remember(file) {
        runCatching {
            android.graphics.BitmapFactory.decodeFile(file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
        }.getOrNull()
    } ?: return
    val line = remember { Affirmations.pick(prefs) ?: "Hacia esto vas. Hoy, un paso más." }
    Box(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(24.dp))) {
        Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(240.dp))
        Box(
            Modifier.fillMaxWidth().height(240.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
        )
        Text(
            "«$line»",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)
        )
    }
}
