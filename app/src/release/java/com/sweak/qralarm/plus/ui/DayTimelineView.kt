package com.sweak.qralarm.plus.ui

import com.sweak.qralarm.plus.mind.CelebrateActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.plan.DayPlan
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.plan.DayTimeline
import com.sweak.qralarm.plus.plan.TimelineItem
import com.sweak.qralarm.plus.plan.TimelineKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun kindColor(kind: TimelineKind): Color = when (kind) {
    TimelineKind.ALARM -> Color(0xFFFFB74D)
    TimelineKind.MORNING_ROUTINE -> Color(0xFFFFD54F)
    TimelineKind.GOAL -> Color(0xFF8C9EFF)
    TimelineKind.FOCUS -> Color(0xFFFF8A80)
    TimelineKind.BLOCK -> Color(0xFFB39DDB)
    TimelineKind.REVIEW -> Color(0xFF80DEEA)
    TimelineKind.NIGHT_ROUTINE -> Color(0xFF9FA8DA)
    TimelineKind.BEDTIME -> Color(0xFF7986CB)
}

private fun kindIcon(kind: TimelineKind): ImageVector = when (kind) {
    TimelineKind.ALARM -> Icons.Rounded.Alarm
    TimelineKind.MORNING_ROUTINE -> Icons.Rounded.WbSunny
    TimelineKind.GOAL -> Icons.Rounded.Flag
    TimelineKind.FOCUS -> Icons.Rounded.Timer
    TimelineKind.BLOCK -> Icons.Rounded.Block
    TimelineKind.REVIEW -> Icons.Rounded.EditNote
    TimelineKind.NIGHT_ROUTINE -> Icons.Rounded.NightsStay
    TimelineKind.BEDTIME -> Icons.Rounded.Bedtime
}

private fun hhmm(millis: Long) = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

/** "1 h 20 min", "45 min". */
private fun span(ms: Long): String {
    val minutes = ((ms + 59_999) / 60_000).toInt()
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m min"
        m == 0 -> "$h h"
        else -> "$h h $m min"
    }
}

/** What the line shows between items: the moment now, or a free stretch. */
private sealed interface Row_
private class ItemRow(val item: TimelineItem) : Row_
private object NowRow : Row_
private class FreeRow(val ms: Long) : Row_

/** Free stretches this long, from now on, are shown: time that is still yours to plan. */
private const val FREE_MIN_MS = 90 * 60_000L

/**
 * The day as a vertical line, like a planner: each moment with its time, a coloured dot and how
 * it went. Today shows where "now" is and the free stretches ahead; goals tick from here.
 */
@Composable
internal fun DayTimelineView(scope: ModuleScope, offset: Int, plan: DayPlan, onChanged: () -> Unit) {
    val prefs = scope.prefs
    val context = scope.context
    val items = remember(offset, scope.version, plan) { DayTimeline.build(prefs, offset, plan) }
    val now = remember(scope.version) { prefs.trustedNow() }
    val isToday = offset == 0
    val untimed = plan.tasks.filter { !it.hasTime }

    val rows = remember(items, now) {
        buildList<Row_> {
            var nowShown = !isToday
            var cursor = if (isToday) now else Long.MIN_VALUE
            items.forEach { item ->
                if (!nowShown && item.start > now) {
                    add(NowRow)
                    nowShown = true
                }
                if (isToday && item.start > now) {
                    val gap = item.start - cursor
                    if (cursor > Long.MIN_VALUE && gap >= FREE_MIN_MS) add(FreeRow(gap))
                }
                add(ItemRow(item))
                if (item.start >= now || item.isNow(now)) cursor = maxOf(cursor, item.end ?: item.start)
            }
            if (!nowShown && items.isNotEmpty()) add(NowRow)
        }
    }

    Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
        if (items.isEmpty()) {
            Text(
                if (isToday) "Nada a la vista hoy. Pon hora a tus tareas y aparecerán aquí, con el despertador, " +
                    "los bloqueos y la hora de dormir."
                else "Mañana aún está en blanco. Pon hora a tus tareas para verlas en su sitio.",
                style = MaterialTheme.typography.bodyMedium,
                color = muted(),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        rows.forEachIndexed { index, row ->
            val last = index == rows.lastIndex
            when (row) {
                is ItemRow -> TimelineRow(
                    item = row.item,
                    now = now,
                    past = isToday && (row.item.end ?: row.item.start) <= now,
                    last = last,
                    onToggle = row.item.goal?.let { goal ->
                        if (offset == 0) {
                            {
                                val day = DayPlans.dayKey(prefs, 0)
                                DayPlans.setDone(context, day, goal.id, !goal.done)
                                if (!goal.done) {
                                    if (row.item.extra) CelebrateActivity.extraDone(context, goal.text)
                                    else CelebrateActivity.goalDone(context, day, goal.text)
                                }
                                onChanged()
                            }
                        } else null
                    }
                )
                NowRow -> NowMarker(now)
                is FreeRow -> FreeStretch(row.ms)
            }
        }
        if (untimed.isNotEmpty()) {
            Text(
                "Sin hora: " + untimed.joinToString(" · ") { it.text } + ". Ponles hora arriba y tendrán su sitio.",
                style = MaterialTheme.typography.bodySmall,
                color = muted(),
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp)
            )
        }
    }
}

private val TIME_WIDTH = 52.dp
private val RAIL_WIDTH = 32.dp
private val DOT = 32.dp

@Composable
private fun TimelineRow(item: TimelineItem, now: Long, past: Boolean, last: Boolean, onToggle: (() -> Unit)?) {
    val color = kindColor(item.kind)
    val running = item.isNow(now)
    val lineColor = LocalContentColor.current.copy(alpha = 0.14f)
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .alpha(if (past && item.done != false) 0.6f else 1f)
            .then(if (onToggle != null) Modifier.clickable(onClick = onToggle) else Modifier)
    ) {
        Column(Modifier.width(TIME_WIDTH).padding(top = 6.dp), horizontalAlignment = Alignment.End) {
            Text(hhmm(item.start), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            item.end?.let {
                Text(hhmm(it), style = MaterialTheme.typography.labelSmall, color = muted())
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .width(RAIL_WIDTH)
                .fillMaxHeight()
                .drawBehind {
                    // From under the dot down to the next one: the dots are never crossed.
                    if (!last) {
                        val x = size.width / 2
                        drawLine(lineColor, Offset(x, DOT.toPx() + 2.dp.toPx()), Offset(x, size.height), 2.dp.toPx())
                    }
                }
        ) {
            Box(
                Modifier
                    .size(DOT)
                    .background(color.copy(alpha = if (running || item.done == true) 0.9f else 0.22f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    kindIcon(item.kind),
                    contentDescription = null,
                    tint = if (running || item.done == true) Color(0xFF1B1838) else color,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(top = 4.dp, bottom = if (last) 4.dp else 18.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    textDecoration = if (item.goal != null && item.done == true) TextDecoration.LineThrough else null
                ),
                fontWeight = if (running) FontWeight.SemiBold else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (running && item.end != null) "${item.detail} · quedan ${span(item.end - now)}" else item.detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (item.done == false && past) ErrorText else muted()
            )
        }
        when {
            onToggle != null -> Checkbox(checked = item.done == true, onCheckedChange = { onToggle() })
            item.done == true -> Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = "Hecho",
                tint = Ok,
                modifier = Modifier.padding(top = 6.dp, end = 12.dp).size(20.dp)
            )
        }
    }
}

@Composable
private fun NowMarker(now: Long) {
    val (accent, _) = plusAccent()
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            hhmm(now),
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.width(TIME_WIDTH)
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.width(RAIL_WIDTH).height(16.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(10.dp).background(accent, CircleShape))
        }
        Box(Modifier.weight(1f).height(2.dp).background(accent.copy(alpha = 0.7f)))
        Text("Ahora", style = MaterialTheme.typography.labelMedium, color = accent, modifier = Modifier.padding(start = 8.dp, end = 8.dp))
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun FreeStretch(ms: Long) {
    val lineColor = LocalContentColor.current.copy(alpha = 0.14f)
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(TIME_WIDTH + 10.dp))
        Box(
            Modifier
                .width(RAIL_WIDTH)
                .fillMaxHeight()
                .drawBehind {
                    val x = size.width / 2
                    drawLine(
                        lineColor, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))
                    )
                }
        )
        Spacer(Modifier.width(12.dp))
        Text("${span(ms)} libres", style = MaterialTheme.typography.bodySmall, color = muted())
    }
}

/** Home: what comes next today, in one line; opens the plan. */
@Composable
internal fun NextUpLine(scope: ModuleScope) {
    val prefs = scope.prefs
    val next = remember(scope.version) { DayTimeline.next(prefs) } ?: return
    val now = prefs.trustedNow()
    RowDivider()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { scope.open("plan") }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val color = kindColor(next.kind)
        Box(Modifier.size(28.dp).background(color.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(kindIcon(next.kind), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                "A las ${hhmm(next.start)} · en ${span(next.start - now)}",
                style = MaterialTheme.typography.labelMedium,
                color = muted(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(next.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("Tu día", style = MaterialTheme.typography.labelLarge, color = muted())
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = muted())
    }
}
