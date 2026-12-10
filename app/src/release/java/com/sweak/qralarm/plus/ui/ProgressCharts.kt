package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.stats.DayStats
import com.sweak.qralarm.plus.stats.MedalState
import com.sweak.qralarm.plus.stats.MedalTier
import com.sweak.qralarm.plus.stats.Morning
import com.sweak.qralarm.plus.stats.WakeLog
import kotlin.math.abs

private const val DAY_MS = 86_400_000L

private fun average(mornings: List<Morning>): Long? =
    mornings.mapNotNull { it.secondsToGetUp }.takeIf { it.isNotEmpty() }?.average()?.toLong()

/** "1 min 20 s más rápido", or a kind line when it went the other way. */
private fun change(now: Long?, before: Long?): Pair<String, Boolean>? {
    if (now == null || before == null) return null
    val diff = before - now
    return when {
        abs(diff) < 5 -> "igual que antes" to true
        diff > 0 -> "${WakeLog.timeLabel(diff)} más rápido" to true
        else -> "${WakeLog.timeLabel(-diff)} más lento: toca apretar" to false
    }
}

@Composable
private fun CompareRow(label: String, now: Long?, before: Long?) {
    val c = change(now, before) ?: return
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                "${before?.let { WakeLog.timeLabel(it) }} → ${now?.let { WakeLog.timeLabel(it) }}",
                style = MaterialTheme.typography.bodySmall,
                color = muted()
            )
        }
        Text(
            (if (c.second) "▼ " else "▲ ") + c.first,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (c.second) Ok else SunGold
        )
    }
}

/** Time to get up of the last mornings as bars (lower is better), with your average. */
@Composable
private fun TimeBars(mornings: List<Morning>) {
    val last = mornings.filter { it.isUp }.takeLast(21)
    if (last.size < 2) return
    val values = last.map { it.secondsToGetUp!!.coerceAtMost(15 * 60L) }
    val top = maxOf(values.max(), 60L).toFloat()
    val avg = values.average().toFloat()
    val colors = values.map { speedColor(it) }
    val axis = LocalContentColor.current.copy(alpha = 0.35f)
    Canvas(Modifier.fillMaxWidth().height(120.dp).padding(top = 8.dp)) {
        val slot = size.width / values.size
        val bar = slot * 0.62f
        values.forEachIndexed { i, v ->
            val h = (v / top) * size.height
            drawRoundRect(
                colors[i],
                topLeft = Offset(i * slot + (slot - bar) / 2, size.height - h),
                size = Size(bar, h.coerceAtLeast(3f)),
                cornerRadius = CornerRadius(bar / 3)
            )
        }
        val y = size.height - avg / top * size.height
        drawLine(axis, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
    }
    Text(
        "Tus últimas ${last.size} mañanas: cuanto más baja la barra, antes te levantaste. Línea: tu media.",
        style = MaterialTheme.typography.bodySmall,
        color = muted()
    )
}

/** Days won per week, the last weeks. */
@Composable
private fun WeekBars(weeks: List<Int>) {
    if (weeks.all { it == 0 }) return
    val fill = Ok
    val track = LocalContentColor.current.copy(alpha = 0.1f)
    Canvas(Modifier.fillMaxWidth().height(80.dp).padding(top = 8.dp)) {
        val slot = size.width / weeks.size
        val bar = slot * 0.55f
        weeks.forEachIndexed { i, w ->
            val x = i * slot + (slot - bar) / 2
            drawRoundRect(track, Offset(x, 0f), Size(bar, size.height), CornerRadius(bar / 4))
            val h = w / 7f * size.height
            if (h > 0) drawRoundRect(if (i == weeks.lastIndex) fill else fill.copy(alpha = 0.7f), Offset(x, size.height - h), Size(bar, h), CornerRadius(bar / 4))
        }
    }
    Text(
        "Días ganados por semana (de 7), las últimas ${weeks.size}. La de la derecha es esta.",
        style = MaterialTheme.typography.bodySmall,
        color = muted()
    )
}

/** How you are improving: time to get up now against before, the charts, and what you have built. */
@Composable
internal fun ImprovementCard(mornings: List<Morning>, days: DayStats, medals: List<MedalState>, now: Long = System.currentTimeMillis()) {
    val up = mornings.filter { it.isUp }
    SettingsGroup("Tu mejoría") {
        Column(Modifier.padding(16.dp)) {
            if (up.size < 2) {
                Text("Con un par de mañanas más verás aquí cómo mejoras.", style = MaterialTheme.typography.bodyMedium, color = muted())
            } else {
                val week = mornings.filter { it.ringAt >= now - 7 * DAY_MS }
                val prevWeek = mornings.filter { it.ringAt in (now - 14 * DAY_MS) until (now - 7 * DAY_MS) }
                val month = mornings.filter { it.ringAt >= now - 30 * DAY_MS }
                val prevMonth = mornings.filter { it.ringAt in (now - 60 * DAY_MS) until (now - 30 * DAY_MS) }
                CompareRow("Esta semana / la anterior", average(week), average(prevWeek))
                CompareRow("Este mes / el anterior", average(month), average(prevMonth))
                if (up.size >= 10) CompareRow("Ahora / tus primeras mañanas", average(up.takeLast(7)), average(up.take(7)))
                TimeBars(mornings)
            }
            WeekBars(days.weeksWon)
            val won = medals.count { it.tier != null }
            val gold = medals.count { (it.tier?.ordinal ?: -1) >= MedalTier.GOLD.ordinal }
            Text(
                "${days.won} días ganados · mejor marca ${days.best} · $won de ${medals.size} medallas" +
                    (if (gold > 0) " ($gold de oro o más)" else "") +
                    (if (days.rescues > 0) " · ${days.rescues} ${if (days.rescues == 1) "día clave rescatado" else "días clave rescatados"}" else ""),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}
