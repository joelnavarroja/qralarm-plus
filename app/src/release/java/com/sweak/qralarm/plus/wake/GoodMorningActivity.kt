package com.sweak.qralarm.plus.wake

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Affirmations
import com.sweak.qralarm.plus.mind.Quotes
import com.sweak.qralarm.plus.mind.Word
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.SettingsGroup
import com.sweak.qralarm.plus.ui.muted

/**
 * Right after the alarm is off for good (when no routine takes over): the streak of mornings up
 * at the first ring, today's goals and commitments, and a line to start with. Winning the morning
 * should feel like winning.
 */
class GoodMorningActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PlusTheme { GoodMorning(onClose = { finish() }) } }
    }

    companion object {
        fun launch(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(context, GoodMorningActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}

private val Sun = Color(0xFFF2B33D)

@Composable
private fun GoodMorning(onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val mornings = remember { WakeLog.load(prefs) }
    val today = mornings.lastOrNull()
    val clean = today?.isClean == true
    val streak = remember { WakeLog.streak(mornings) }
    val goals = remember { DayPlans.today(prefs).written }
    val word = remember { Word.items(prefs).filter { !it.weekly } }
    val line = remember {
        Affirmations.pick(prefs)?.let { "«$it»" }
            ?: Quotes.pick(com.sweak.qralarm.plus.mind.Quote.Tag.MORNING).let { "«${it.text}» — ${it.author}" }
    }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = Sun, modifier = Modifier.size(64.dp))
        Text("Buenos días", fontSize = 40.sp, fontWeight = FontWeight.Bold)
        Text(
            if (clean) "Arriba a la primera. Así empieza un ganador." else "Ya estás en pie: ahora, a por el día.",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        if (streak > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = Sun)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (streak == 1) "1 mañana ganada" else "$streak mañanas seguidas ganadas",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (goals.isNotEmpty()) {
            SettingsGroup("Tus objetivos de hoy") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    goals.forEachIndexed { i, g ->
                        Text(
                            "${i + 1}. ${g.text}" + (DayPlans.timeLabel(g)?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
        if (word.isNotEmpty()) {
            SettingsGroup("Tu palabra de hoy") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    word.forEach { w ->
                        Text(
                            (if (w.area.isNotBlank()) "${w.area}: " else "") + w.text +
                                (if (w.minimum.isNotBlank()) " (mínimo: ${w.minimum})" else ""),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
        Text(line, style = MaterialTheme.typography.bodyLarge, color = muted(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onClose,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().height(64.dp)
        ) { Text("A por el día", fontSize = 22.sp) }
    }
}
