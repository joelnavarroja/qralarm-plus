package com.sweak.qralarm.plus.focus

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.clip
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
        val usage = AppUsage.day(prefs)[pkg]
        val reward = runCatching { com.sweak.qralarm.plus.stats.Rewards.next(prefs) }.getOrNull()
        setContent {
            PlusTheme {
                BackHandler { stayOut(prefs, pkg) }
                Pause(
                    pkg = pkg,
                    label = label,
                    again = again,
                    soft = soft,
                    seconds = prefs.pauseSeconds,
                    graceMinutes = prefs.pauseGraceMinutes,
                    closedToday = closedToday,
                    nextGoal = nextGoal,
                    usage = usage,
                    reward = reward,
                    onStayOut = { stayOut(prefs, pkg) },
                    onBreathe = {
                        PauseGate.keptClosed(prefs, pkg)
                        com.sweak.qralarm.plus.mind.PracticeActivity.launch(this, com.sweak.qralarm.plus.mind.Guide.BREATH, 1)
                        finish()
                    },
                    onGoal = {
                        PauseGate.keptClosed(prefs, pkg)
                        startActivity(
                            Intent(this, com.sweak.qralarm.plus.ui.PlusActivity::class.java)
                                .putExtra(com.sweak.qralarm.plus.ui.PlusActivity.EXTRA_OPEN, "plan")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        )
                        finish()
                    },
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
private val Sun = Color(0xFFF2C56B)

/** What the app is for this time: something concrete, or just the habit. */
private enum class Why { NONE, CONCRETE, HABIT }

@Composable
private fun Pause(
    pkg: String,
    label: String,
    again: Boolean,
    soft: Boolean,
    seconds: Int,
    graceMinutes: Int,
    closedToday: Int,
    nextGoal: String?,
    usage: AppUsage.Day?,
    reward: com.sweak.qralarm.plus.stats.RewardProgress?,
    onStayOut: () -> Unit,
    onBreathe: () -> Unit,
    onGoal: () -> Unit,
    onOpen: () -> Unit
) {
    var left by remember { mutableIntStateOf(seconds) }
    var why by remember { mutableStateOf(Why.NONE) }
    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1_000)
            left--
        }
    }
    // One slow breath: 4 s in, 6 s out.
    val breath = rememberInfiniteTransition(label = "breath")
    val t by breath.animateFloat(0f, 1f, infiniteRepeatable(tween(10_000, easing = LinearEasing)), label = "t")
    val inhaling = t < 0.4f
    val phase = if (inhaling) t / 0.4f else (t - 0.4f) / 0.6f
    val eased = ((1 - kotlin.math.cos(Math.PI * phase)) / 2).toFloat()
    val scale = if (inhaling) 0.72f + 0.34f * eased else 1.06f - 0.34f * eased
    val ring = if (seconds > 0) 1f - left / seconds.toFloat() else 1f

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(16.dp))
        com.sweak.qralarm.plus.ui.AppIcon(pkg, 44)
        Spacer(Modifier.height(12.dp))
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
        if (usage != null && usage.opens > 0) {
            Text(
                "Hoy: ${usage.opens} ${if (usage.opens == 1) "vez" else "veces"} · ${AppLimit.duration(usage.millis)}",
                style = MaterialTheme.typography.bodyMedium,
                color = Sun,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        Spacer(Modifier.height(28.dp))
        Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2 * 0.8f * scale
                drawCircle(Brush.radialGradient(listOf(Calm.copy(alpha = 0.40f), Calm.copy(alpha = 0.04f)), radius = r * 1.3f), radius = r * 1.3f)
                drawCircle(Calm.copy(alpha = 0.5f), radius = r, style = Stroke(1.5.dp.toPx()))
                val inset = 3.dp.toPx()
                drawArc(
                    Color.White.copy(alpha = 0.7f), -90f, 360f * ring, false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                )
            }
            Text(
                if (left > 0) (if (inhaling) "Inspira" else "Suelta") else "Tú decides",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Light,
                color = Color.White
            )
        }
        Spacer(Modifier.height(24.dp))
        // What you are really after today: the next goal, and the reward waiting at the end.
        if (nextGoal != null) {
            Text("Tu siguiente objetivo", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.5f))
            Text(nextGoal, style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
        }
        if (reward != null) {
            Row(
                Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.07f)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (reward.reward.photo.isNotBlank()) {
                    com.sweak.qralarm.plus.ui.RewardPhoto(reward.reward.photo, reward.fraction, Modifier.size(56.dp), rounded = 14)
                    Spacer(Modifier.size(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(reward.reward.text, style = MaterialTheme.typography.titleSmall, color = Sun)
                    Text(
                        if (reward.left == 0) "Ya es tuyo" else "Te faltan ${reward.left} ${reward.reward.unit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
            }
        }
        if (closedToday > 0) {
            Text(
                "Hoy has ganado $closedToday ${if (closedToday == 1) "vez" else "veces"} a la tentación.",
                style = MaterialTheme.typography.bodyMedium,
                color = Calm,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
        when {
            why == Why.HABIT -> {
                Text(
                    "Bien visto. En vez de eso:",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onBreathe,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Calm, contentColor = OnCalm),
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) { Text("Respirar 1 minuto", style = MaterialTheme.typography.titleMedium) }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = if (nextGoal != null) onGoal else onStayOut,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) { Text(if (nextGoal != null) "Ir a por mi objetivo" else "Volver a lo mío") }
                TextButton(onClick = onOpen) { Text("Abrir igualmente", color = Color.White.copy(alpha = 0.45f)) }
            }
            left > 0 || why == Why.NONE -> {
                Button(
                    onClick = onStayOut,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Calm, contentColor = OnCalm),
                    modifier = Modifier.fillMaxWidth().height(58.dp)
                ) { Text("Me quedo con lo mío", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(12.dp))
                if (left > 0) {
                    Text("Podrás abrirla en $left s", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.45f))
                } else {
                    Text("¿Para qué la abres?", style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.8f))
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { why = Why.CONCRETE; onOpen() },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) { Text("Algo concreto", textAlign = TextAlign.Center) }
                        OutlinedButton(
                            onClick = { why = Why.HABIT },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier.weight(1f).height(52.dp)
                        ) { Text("Por costumbre", textAlign = TextAlign.Center) }
                    }
                    Text(
                        "Con «algo concreto» se abre $graceMinutes min.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            else -> Unit
        }
        Spacer(Modifier.height(16.dp))
    }
}
