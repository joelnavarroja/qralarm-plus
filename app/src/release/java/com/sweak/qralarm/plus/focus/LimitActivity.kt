package com.sweak.qralarm.plus.focus

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.ui.Calm
import com.sweak.qralarm.plus.ui.CalmMoment
import com.sweak.qralarm.plus.ui.CalmText
import com.sweak.qralarm.plus.ui.CalmTitle
import com.sweak.qralarm.plus.ui.MainChoice
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.QuietChoice
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Before an app with a time limit: how long? And when that time is over: a rest. */
class LimitActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render()
    }

    private fun render() {
        val pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: return finish()
        val prefs = PlusPrefs(this)
        val label = AppBlocker.cachedLabel(this, pkg)
        val state = AppLimit.state(prefs, pkg)
        if (state == AppLimit.State.FREE) return finish()
        val today = AppLimit.todayMillis(prefs, pkg)
        val nextGoal = DayPlans.today(prefs).written.firstOrNull { !it.done && it.text.isNotBlank() }
            ?.let { goal -> goal.text + (goal.nextStep?.let { " · ahora toca: ${it.text}" } ?: "") }
        setContent {
            PlusTheme {
                BackHandler { goHome() }
                if (state == AppLimit.State.REST) {
                    Rest(
                        label = label,
                        timeUp = intent.getBooleanExtra(EXTRA_TIME_UP, false),
                        restUntil = AppLimit.session(prefs, pkg)?.restUntil ?: 0L,
                        clockOffset = prefs.clockOffset,
                        today = today,
                        nextGoal = nextGoal,
                        onDone = { goHome() }
                    )
                } else {
                    Ask(
                        label = label,
                        initial = prefs.limitLastMinutes,
                        restMinutes = prefs.limitRestMinutes,
                        today = today,
                        onEnter = { minutes ->
                            AppLimit.start(this, prefs, pkg, minutes)
                            packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            finish()
                        },
                        onSkip = { goHome() }
                    )
                }
            }
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_TIME_UP = "time_up"
    }
}

@Composable
private fun Ask(
    label: String,
    initial: Int,
    restMinutes: Int,
    today: Long,
    onEnter: (Int) -> Unit,
    onSkip: () -> Unit
) {
    var minutes by remember { mutableIntStateOf(initial.coerceIn(1, 120)) }
    CalmMoment(
        choices = {
            MainChoice("Me quedo con lo mío", onClick = onSkip)
            QuietChoice("Entrar $minutes min") { onEnter(minutes) }
        }
    ) {
        CalmTitle("¿Cuánto rato en $label?")
        CalmText(if (today >= 60_000L) "Hoy llevas ${AppLimit.duration(today)}" else "Hoy aún está a cero")
        Spacer(Modifier.height(48.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            StepButton(Icons.Rounded.Remove, "Menos", enabled = minutes > 1) {
                minutes = if (minutes > 5) minutes - 5 else minutes - 1
            }
            Column(Modifier.width(150.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$minutes", fontSize = 72.sp, fontWeight = FontWeight.Light, color = Color.White)
                Text("minutos", style = MaterialTheme.typography.labelLarge, color = Calm)
            }
            StepButton(Icons.Rounded.Add, "Más", enabled = minutes < 120) {
                minutes = if (minutes < 5) minutes + 1 else minutes + 5
            }
        }
        Spacer(Modifier.height(16.dp))
        CalmText("Cuando acabe, $label se cierra y descansa $restMinutes min.")
    }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.White.copy(alpha = 0.12f), contentColor = Color.White),
        modifier = Modifier.size(64.dp)
    ) { Icon(icon, contentDescription = description, modifier = Modifier.size(32.dp)) }
}

@Composable
private fun Rest(
    label: String,
    timeUp: Boolean,
    restUntil: Long,
    clockOffset: Long,
    today: Long,
    nextGoal: String?,
    onDone: () -> Unit
) {
    var left by remember { mutableLongStateOf(restUntil - (System.currentTimeMillis() + clockOffset)) }
    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1_000)
            left = restUntil - (System.currentTimeMillis() + clockOffset)
        }
        onDone()
    }
    val back = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(restUntil - clockOffset))
    val seconds = (left.coerceAtLeast(0) + 999) / 1000
    CalmMoment(choices = { MainChoice("Vale", onClick = onDone) }) {
        CalmTitle(if (timeUp) "Se acabó tu rato en $label" else "$label está descansando")
        CalmText("Vuelve a estar disponible a las $back")
        Spacer(Modifier.height(36.dp))
        Text("%d:%02d".format(seconds / 60, seconds % 60), fontSize = 72.sp, fontWeight = FontWeight.Light, color = Color.White)
        Text("de descanso", style = MaterialTheme.typography.labelLarge, color = Calm)
        if (today >= 60_000L) CalmText("Hoy llevas ${AppLimit.duration(today)} en $label", Modifier.padding(top = 16.dp))
        if (nextGoal != null) CalmText("Hoy querías: $nextGoal")
    }
}
