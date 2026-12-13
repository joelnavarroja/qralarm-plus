package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Word
import com.sweak.qralarm.plus.stats.Sleep

private val Minimum = Color(0xFFFFC56B)

/**
 * "¿Cómo has dormido?" in one tap. After a bad night the day turns into a "día de mínimos":
 * each daily commitment asks only for its minimum, and that still counts. Better that than zero.
 */
@Composable
internal fun SleepQuestion(prefs: PlusPrefs, onChange: () -> Unit = {}) {
    var night by remember { mutableStateOf(Sleep.today(prefs)) }
    val words = remember { Word.items(prefs).filter { !it.weekly } }
    SettingsGroup(if (night == Sleep.Night.BAD) "Hoy es día de mínimos" else "¿Cómo has dormido?") {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Sleep.Night.entries.forEach { n ->
                    val selected = night == n
                    Column(
                        Modifier
                            .weight(1f)
                            .background(
                                if (selected) Minimum.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.06f),
                                RoundedCornerShape(16.dp)
                            )
                            .clickable {
                                Sleep.set(prefs, n)
                                night = n
                                onChange()
                            }
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(n.emoji, fontSize = 26.sp)
                        Text(n.label, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            when (night) {
                Sleep.Night.BAD -> {
                    Text(
                        "Has dormido mal: hoy vale con lo mínimo, y el día cuenta igual. Lo que rompe un hábito es el cero, no un día flojo.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    words.forEach { w ->
                        Text(
                            if (w.minimum.isNotBlank()) "· ${w.text} → ${w.minimum}" else "· ${w.text} → ponle un mínimo en Palabra dada",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (w.minimum.isNotBlank()) Minimum else muted()
                        )
                    }
                }
                Sleep.Night.SO -> Text("Hazlo entero si puedes; si no, el mínimo también cuenta.", style = MaterialTheme.typography.bodyMedium, color = muted())
                Sleep.Night.GOOD -> Text("¡Bien! Hoy vas a por todo.", style = MaterialTheme.typography.bodyMedium, color = muted())
                null -> Text(
                    "Si has dormido mal, hoy cada compromiso pide solo su mínimo. Sin culpa.",
                    style = MaterialTheme.typography.bodySmall, color = muted(), textAlign = TextAlign.Start
                )
            }
        }
    }
}
