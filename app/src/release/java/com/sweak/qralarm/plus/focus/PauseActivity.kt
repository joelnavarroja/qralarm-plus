package com.sweak.qralarm.plus.focus

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.ui.PlusTheme
import kotlinx.coroutines.delay

/** The pause before a distracting app: breathe, ask yourself what for, then decide. */
class PauseActivity : ComponentActivity() {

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
        val again = intent.getBooleanExtra(EXTRA_AGAIN, false)
        val soft = intent.getBooleanExtra(EXTRA_SOFT_BLOCK, false)
        val prefs = PlusPrefs(this)
        val label = AppBlocker.cachedLabel(this, pkg)
        val (closedToday, _) = PauseGate.count(prefs, PauseGate.startOfToday())
        val nextGoal = DayPlans.today(prefs).written.firstOrNull { !it.done && it.text.isNotBlank() }?.text
        setContent {
            PlusTheme {
                BackHandler { stayOut(prefs, pkg) }
                Pause(
                    label = label,
                    again = again,
                    soft = soft,
                    seconds = prefs.pauseSeconds,
                    graceMinutes = prefs.pauseGraceMinutes,
                    closedToday = closedToday,
                    nextGoal = nextGoal,
                    onStayOut = { stayOut(prefs, pkg) },
                    onOpen = {
                        PauseGate.pass(prefs, pkg)
                        packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        finish()
                    }
                )
            }
        }
    }

    private fun stayOut(prefs: PlusPrefs, pkg: String) {
        PauseGate.keptClosed(prefs, pkg)
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_AGAIN = "again"
        const val EXTRA_SOFT_BLOCK = "soft_block"
    }
}

private val Calm = Color(0xFF7FD8C8)
private val OnCalm = Color(0xFF10232A)

@Composable
private fun Pause(
    label: String,
    again: Boolean,
    soft: Boolean,
    seconds: Int,
    graceMinutes: Int,
    closedToday: Int,
    nextGoal: String?,
    onStayOut: () -> Unit,
    onOpen: () -> Unit
) {
    var left by remember { mutableIntStateOf(seconds) }
    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1_000)
            left--
        }
    }
    val breath = rememberInfiniteTransition(label = "breath")
    // 4 s in, 4 s out.
    val scale by breath.animateFloat(0.78f, 1.08f, infiniteRepeatable(tween(4_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "scale")

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(0.8f))
        Text(
            when {
                again -> "Llevas un rato en $label"
                soft -> "Es hora de desconectar"
                else -> "Vas a abrir $label"
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Text(
            when {
                again && soft -> "Es tarde: el día ya está ganado. Ciérralo tú."
                again -> "Tú mandas en tu tiempo. ¿Esto te acerca a tu objetivo?"
                soft -> "Descansar también es rendir: mañana vas a por todas."
                else -> "Respira y decide tú: ¿esto te acerca a lo que quieres?"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )
        Spacer(Modifier.height(40.dp))
        Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().scale(scale)) {
                drawCircle(Brush.radialGradient(listOf(Calm.copy(alpha = 0.35f), Calm.copy(alpha = 0.05f))))
                drawCircle(Calm.copy(alpha = 0.6f), style = Stroke(width = 2.dp.toPx()))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (left > 0) Text("$left", fontSize = 56.sp, fontWeight = FontWeight.Light, color = Color.White)
                else Text("Tú decides", style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(
                    if (scale < 0.93f) "Suelta" else "Inspira",
                    style = MaterialTheme.typography.labelLarge,
                    color = Calm
                )
            }
        }
        Spacer(Modifier.height(32.dp))
        if (nextGoal != null) {
            Text("Tu siguiente objetivo", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.5f))
            Text(
                nextGoal,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (closedToday > 0) {
            Text(
                "Hoy has ganado $closedToday ${if (closedToday == 1) "vez" else "veces"}. Vas fuerte.",
                style = MaterialTheme.typography.bodyMedium,
                color = Calm,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onStayOut,
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Calm, contentColor = OnCalm),
            modifier = Modifier.fillMaxWidth().height(58.dp)
        ) { Text("Me quedo con lo mío", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onOpen,
            enabled = left == 0,
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text(
                if (left > 0) "Abrir $label en $left s" else "Abrir $label $graceMinutes min",
                style = MaterialTheme.typography.titleSmall
            )
        }
    }
}
