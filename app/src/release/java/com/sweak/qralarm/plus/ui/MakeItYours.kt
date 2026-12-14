package com.sweak.qralarm.plus.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Affirmations
import com.sweak.qralarm.plus.mind.Creed
import com.sweak.qralarm.plus.mind.CreedPart
import com.sweak.qralarm.plus.mind.Journal
import com.sweak.qralarm.plus.mind.VisionBoard
import com.sweak.qralarm.plus.mind.Word
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.Rewards
import com.sweak.qralarm.plus.stats.WeeklyReview

private val Glow = Color(0xFFFFC94D)

/** One thing that makes the app yours: what it is, why it matters to you, done or not, where. */
private class Piece(val icon: ImageVector, val title: String, val why: String, val done: Boolean, val module: String)

/**
 * The app works with what you put in it: your vision, your words, your prizes. These are the
 * pieces, done or not; the next one to do is shown big, with why it helps. Gone once all are done.
 */
private fun pieces(context: android.content.Context, prefs: PlusPrefs): List<Piece> {
    val words = Word.items(prefs).filter { !it.weekly }
    return listOf(
        Piece(Icons.Rounded.AutoAwesome, "Tu vision board", "3 fotos de lo que vas a conseguir: las verás al despertar y en los avisos.",
            VisionBoard.photos(context).size >= 3, "mind"),
        Piece(Icons.Rounded.RecordVoiceOver, "Tus afirmaciones", "3 frases tuyas, en presente. Salen en Buenos días.",
            Affirmations.list(prefs).size >= 3, "mind"),
        Piece(Icons.Rounded.Explore, "Tus principios", "Quién quieres ser, en pocas líneas. Lo lees cada mañana.",
            Creed.current(prefs, CreedPart.PRINCIPLES).isNotBlank(), "creed"),
        Piece(Icons.Rounded.Handshake, "Palabra dada con mínimos", "Tus compromisos diarios, cada uno con su mínimo para los días malos.",
            words.isNotEmpty() && words.all { it.minimum.isNotBlank() }, "creed"),
        Piece(Icons.Rounded.CardGiftcard, "Un premio con foto", "Algo que deseas, que se revela día a día mientras cumples.",
            Rewards.load(prefs).any { it.photo.isNotBlank() }, "rewards"),
        Piece(Icons.Rounded.Flag, "Tus objetivos de la semana", "3 metas para esta semana; las de número se cuentan día a día.",
            WeeklyReview.current(prefs)?.goals?.isNotEmpty() == true, "review"),
        Piece(Icons.Rounded.WbSunny, "Para qué te levantas mañana", "Una línea que verás mientras suena la alarma.",
            com.sweak.qralarm.plus.wake.WakePurpose.get(prefs, DayPlans.dayKey(prefs, 1)).isNotBlank() ||
                com.sweak.qralarm.plus.wake.WakePurpose.get(prefs, DayPlans.dayKey(prefs, 0)).isNotBlank(), "plan"),
        Piece(Icons.Rounded.EditNote, "Tu primera bitácora", "3 líneas por la tarde: cierra el día y duerme mejor.",
            Journal.all(prefs).isNotEmpty(), "journal")
    )
}

@Composable
internal fun MakeItYoursCard(scope: ModuleScope) {
    val list = remember(scope.version) { pieces(scope.context, scope.prefs) }
    val done = list.count { it.done }
    if (done == list.size) {
        // All done once: the big moment, then the card goes for good.
        if (!scope.prefs.madeItYours) {
            scope.prefs.madeItYours = true
            com.sweak.qralarm.plus.mind.CelebrateActivity.launch(scope.context, com.sweak.qralarm.plus.mind.CelebrateActivity.KIND_ALL_GOALS, "Tu app ya es 100 % tuya")
        }
        return
    }
    val next = list.first { !it.done }
    val fraction by animateFloatAsState(done / list.size.toFloat(), tween(900), label = "yours")
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(listOf(Glow.copy(alpha = 0.22f), Color(0xFFFF8FA3).copy(alpha = 0.14f))),
                RoundedCornerShape(24.dp)
            )
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(64.dp)) {
                    val stroke = 6.dp.toPx()
                    drawCircle(Color.White.copy(alpha = 0.12f), style = Stroke(stroke))
                    drawArc(Glow, -90f, 360f * fraction, false, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                Text("${(fraction * 100).toInt()}%", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Haz tuya la app", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Funciona con lo que pones en ella. $done de ${list.size} hechas.",
                    style = MaterialTheme.typography.bodySmall, color = muted()
                )
            }
        }
        Spacer(Modifier.padding(top = 12.dp))
        // The next one, big: what and why.
        Column(
            Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(18.dp)).padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(next.icon, contentDescription = null, tint = Glow, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(next.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(next.why, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
            Button(
                onClick = { scope.open(next.module) },
                colors = ButtonDefaults.buttonColors(containerColor = Glow, contentColor = Color(0xFF2A1A00)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.padding(top = 10.dp)
            ) { Text("Hacerlo ahora · 1 min", fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.padding(top = 10.dp))
        // The rest, small: ticked or waiting, each one tappable.
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            list.filter { it !== next }.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { scope.open(p.module) }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(20.dp).background(if (p.done) Glow else Color.White.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (p.done) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(0xFF2A1A00), modifier = Modifier.size(14.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        p.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (p.done) muted() else Color.Unspecified,
                        textDecoration = if (p.done) TextDecoration.LineThrough else null
                    )
                }
            }
        }
    }
}
