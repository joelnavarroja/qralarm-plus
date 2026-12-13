package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.stats.Compliance
import com.sweak.qralarm.plus.stats.WinKind

private val Good = Color(0xFF5BD08A)
private val Mid = Color(0xFFFFC94D)
private val Bad = Color(0xFFFF7A6B)

private fun rateColor(rate: Float) = when {
    rate >= 0.7f -> Good
    rate >= 0.4f -> Mid
    else -> Bad
}

@Composable
private fun RateBar(rate: Float) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.08f))) {
        Box(Modifier.fillMaxWidth(rate.coerceIn(0.02f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(rateColor(rate)))
    }
}

private fun pct(rate: Float) = "${(rate * 100).toInt()} %"

/**
 * What you keep and what you do not: per kind of win, per commitment of your word (the ones that
 * cost you most first), the goals left undone and the weekday that costs you most. Tap a row to
 * see the days it slipped.
 */
@Composable
internal fun ComplianceSection(scope: ModuleScope) {
    val prefs = scope.prefs
    var days by rememberSaveable { mutableStateOf(14) }
    val report = remember(scope.version, days) { Compliance.report(prefs, days) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }

    SettingsGroup("Qué cumples y qué no") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            listOf(7, 14, 30).forEachIndexed { i, n ->
                SegmentedButton(
                    selected = days == n,
                    onClick = { days = n },
                    shape = SegmentedButtonDefaults.itemShape(i, 3)
                ) { Text("$n días") }
            }
        }
        if (report.kinds.isEmpty()) {
            Text(
                "Aún no hay días terminados que contar. Vuelve mañana.",
                style = MaterialTheme.typography.bodyMedium, color = muted(),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            )
            return@SettingsGroup
        }

        // The one thing to look at first.
        val weakestWord = report.words.firstOrNull { it.rate < 0.6f }
        val weakestKind = report.kinds.minByOrNull { it.rate }?.takeIf { it.rate < 0.6f }
        val insight = when {
            weakestWord != null -> "Lo que más te cuesta: «${weakestWord.item.text}» (${pct(weakestWord.rate)})." +
                (weakestWord.item.minimum.takeIf { it.isNotBlank() }?.let { " Prueba con tu mínimo: $it." }
                    ?: " ¿Es realista tal cual? Hazlo más pequeño y cúmplelo.")
            weakestKind != null -> "Lo que más te cuesta: ${weakestKind.kind.title.lowercase()} (${pct(weakestKind.rate)})."
            else -> "Vas bien en todo: más del 60 % en cada cosa."
        }
        Text(
            insight,
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            color = if (weakestWord != null || weakestKind != null) Mid else Good,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
        )
        report.hardestWeekday?.let { (day, rate) ->
            Text(
                "Los $day te cuestan más: ganas el ${pct(rate)}" +
                    (report.bestWeekday?.let { (b, r) -> " (los $b, el ${pct(r)})" } ?: "") + ". Prepáralos la noche antes.",
                style = MaterialTheme.typography.bodySmall, color = muted(),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            )
        }

        report.kinds.forEach { k ->
            RowDivider()
            val key = k.kind.name
            val expanded = open == key
            Column(
                Modifier.fillMaxWidth().clickable { open = if (expanded) null else key }.padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(k.kind.icon(), contentDescription = null, tint = rateColor(k.rate), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(k.kind.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text("${k.done}/${k.applied} · ${pct(k.rate)}", style = MaterialTheme.typography.labelLarge, color = rateColor(k.rate))
                    Text(if (expanded) "  ▴" else "  ▾", color = muted())
                }
                Spacer(Modifier.height(6.dp))
                RateBar(k.rate)
                if (expanded) {
                    Spacer(Modifier.height(8.dp))
                    when {
                        k.kind == WinKind.WORD && report.words.isNotEmpty() -> report.words.forEach { w ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        w.item.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(pct(w.rate), style = MaterialTheme.typography.labelLarge, color = rateColor(w.rate))
                                }
                                Text(
                                    listOfNotNull(
                                        w.item.area.takeIf { it.isNotBlank() },
                                        if (w.item.weekly) "semanal" else null,
                                        "${w.done} de ${w.applied}",
                                        if (w.streak > 1) "racha de ${w.streak}" else null
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = muted()
                                )
                                Spacer(Modifier.height(4.dp))
                                RateBar(w.rate)
                                if (w.missed.isNotEmpty()) {
                                    Text(
                                        "No cumplida: " + w.missed.take(8).joinToString(", ") + if (w.missed.size > 8) "…" else "",
                                        style = MaterialTheme.typography.bodySmall, color = Bad.copy(alpha = 0.9f),
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                        k.kind == WinKind.GOALS && report.undoneGoals.isNotEmpty() -> {
                            Text("Se quedaron sin hacer:", style = MaterialTheme.typography.labelLarge, color = muted())
                            report.undoneGoals.take(12).forEach { (day, text) ->
                                Text("${Compliance.dayLabel(day)} · $text", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 3.dp))
                            }
                            // The same thing left undone again and again deserves a decision.
                            report.undoneGoals.groupingBy { it.second.lowercase() }.eachCount().filterValues { it >= 2 }.maxByOrNull { it.value }?.let { (text, n) ->
                                Text(
                                    "«$text» se ha quedado sin hacer $n veces: divídelo, ponle hora o suéltalo.",
                                    style = MaterialTheme.typography.bodySmall, color = Mid,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                        k.missed.isEmpty() -> Text("Ni un día fallado. ¡Sigue así!", style = MaterialTheme.typography.bodySmall, color = Good)
                        else -> k.missed.take(10).forEach { m ->
                            Text("${Compliance.dayLabel(m.day)} · ${m.detail}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 3.dp))
                        }
                    }
                    val target = when (k.kind) {
                        WinKind.WORD -> "creed" to "Ver mi palabra"
                        WinKind.GOALS -> "plan" to "Ir al plan"
                        WinKind.FOCUS -> "focus" to "Ir al pomodoro"
                        WinKind.NIGHT_ROUTINE -> "night" to "Rutina de noche"
                        WinKind.MORNING_ROUTINE -> "morning" to "Rutina de mañana"
                        WinKind.WAKE -> "mornings" to "Tus mañanas"
                        WinKind.JOURNAL -> "journal" to "Ir a la bitácora"
                    }
                    TextButton(colors = dialogButtonColors(), onClick = { scope.open(target.first) }) { Text(target.second) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
