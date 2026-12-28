package com.sweak.qralarm.plus.mind

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.stats.RewardProgress
import com.sweak.qralarm.plus.ui.RewardPhoto
import kotlinx.coroutines.launch
import kotlin.math.*

/** Replays only the visual reveal. Completing a task does not itself grant an extra day. */
@Composable
internal fun RewardShowcase(prizes: List<RewardProgress>, accent: Color, wins: Int, needed: Int) {
    val pager = rememberPagerState(pageCount = { prizes.size.coerceAtLeast(1) })
    val jobs = rememberCoroutineScope()
    HorizontalPager(state = pager, pageSpacing = 10.dp, modifier = Modifier.fillMaxWidth()) { page ->
        val progress = prizes.getOrNull(page)
        val reward = progress?.reward
        val earned = reward?.earned ?: (wins >= needed)
        val gold = if (earned) Color(0xFFFFDA75) else accent
        val total = reward?.days ?: needed
        val count = if (earned) total else (progress?.won ?: wins).coerceIn(0, total)
        val fraction = count.toFloat() / total.coerceAtLeast(1)
        val reveal = remember { Animatable(0f) }
        LaunchedEffect(pager.settledPage, page) {
            if (pager.settledPage == page && reveal.value == 0f) {
                reveal.animateTo(1f, tween(1250, delayMillis = 140, easing = FastOutSlowInEasing))
            }
        }
        val shell = RoundedCornerShape(24.dp)
        Column(
            Modifier.fillMaxWidth().clip(shell)
                .background(Brush.linearGradient(listOf(lerp(Color(0xFF17132B), gold, 0.18f), Color(0xFF19172B))))
                .border(1.dp, gold.copy(alpha = 0.45f), shell).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(64.dp).background(gold.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(if (earned) Icons.Rounded.EmojiEvents else Icons.Rounded.CardGiftcard,
                            null, tint = gold, modifier = Modifier.size(34.dp))
                        if (reward != null && reward.photo.isNotBlank()) {
                            RewardPhoto(reward.photo, reveal.value * fraction, Modifier.fillMaxSize(), rounded = 32)
                        }
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        val t = reveal.value
                        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(Color.White.copy(alpha = 0.13f), style = stroke)
                        drawArc(gold, -90f, 360f * t * fraction, false, style = stroke)
                        val burst = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
                        if (burst > 0f && burst < 1f) repeat(12) { i ->
                            val angle = (PI * i / 6).toFloat()
                            val radius = size.width * (0.51f + burst * 0.20f)
                            val position = center + Offset(cos(angle), sin(angle)) * radius
                            val r = sin(PI * burst).toFloat() * (if (i % 2 == 0) 4.dp else 2.dp).toPx()
                            drawLine(gold, position - Offset(0f,r), position + Offset(0f,r), 1.6.dp.toPx())
                            drawLine(gold, position - Offset(r,0f), position + Offset(r,0f), 1.6.dp.toPx())
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(when {
                        reward == null -> "VICTORIAS DE HOY"
                        earned -> "PREMIO CONSEGUIDO"
                        total - count == 1 -> "A UN PASO"
                        else -> "TU PREMIO"
                    }, color = gold, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp)
                    Text(reward?.text ?: if (earned) "Día ganado" else "Ganar el día",
                        color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(reward?.unit ?: "Victorias para ganar el día", color = Color(0xFFE0DDEB),
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Canvas(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape)) {
                drawRect(Color.White.copy(alpha = 0.13f))
                val x = size.width * fraction * reveal.value
                if (x > 0f) {
                    drawRect(Brush.horizontalGradient(listOf(gold.copy(alpha = 0.70f), gold), endX = x),
                        size = size.copy(width = x))
                    drawCircle(Color.White, size.height * 0.36f, Offset(x, center.y))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$count de $total", color = Color.White, fontWeight = FontWeight.Bold)
                Text(when {
                    earned -> if (reward == null) "¡Lo lograste!" else "¡Es tuyo!"
                    total - count == 1 -> "Falta 1"
                    else -> "Faltan ${total - count}"
                }, color = gold, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (prizes.size > 1) {
        TextButton(onClick = { jobs.launch { pager.animateScrollToPage((pager.currentPage + 1) % prizes.size) } }) {
            Text("Premio ${pager.currentPage + 1} de ${prizes.size}    ·    Ver siguiente →", color = accent)
        }
    }
}

/** Reveal the actual reward selected by the daily draw, without rerolling it. */
@Composable
internal fun SurpriseUnwrap(text: String) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(text) { t.animateTo(1f, tween(650, delayMillis = 900)) }
    Box(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp))
        .background(Color(0xFF33213C)).padding(14.dp), contentAlignment = Alignment.Center) {
        Text("Sorpresa de hoy", color = Color.White, fontWeight = FontWeight.Bold,
            modifier = Modifier.graphicsLayer { alpha = 1 - t.value; translationY = -size.height * t.value })
        Row(Modifier.graphicsLayer { alpha = t.value; translationY = size.height * (1 - t.value) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.CardGiftcard, contentDescription = "Sorpresa", tint = Color(0xFFFFDA75))
            Text(text, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}
