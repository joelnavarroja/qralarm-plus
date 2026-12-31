package com.sweak.qralarm.plus.focus

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.ui.duskNow
import com.sweak.qralarm.plus.ui.MainChoice
import com.sweak.qralarm.plus.ui.Mist
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.petals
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

    /** Left for another app (or the screen went off): the next pause starts afresh, for its own app. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    private fun render() {
        val pkg = intent.getStringExtra(EXTRA_PACKAGE) ?: return finish()
        val again = intent.getBooleanExtra(EXTRA_AGAIN, false)
        val soft = intent.getBooleanExtra(EXTRA_SOFT_BLOCK, false)
        val prefs = PlusPrefs(this)
        val label = AppBlocker.cachedLabel(this, pkg)
        val nextGoal = DayPlans.today(prefs).written.firstOrNull { !it.done && it.text.isNotBlank() }
            ?.let { goal -> goal.text + (goal.nextStep?.let { " · ahora toca: ${it.text}" } ?: "") }
        setContent {
            PlusTheme {
                BackHandler { stayOut(prefs, pkg) }
                androidx.compose.runtime.key(pkg) { Pause(
                    pkg = pkg,
                    label = label,
                    again = again,
                    soft = soft,
                    seconds = prefs.pauseSeconds,
                    graceMinutes = prefs.pauseGraceMinutes,
                    nextGoal = nextGoal,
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
                    onOpen = { exclude ->
                        if (exclude) prefs.excludeFromPause(pkg, true)
                        PauseGate.pass(prefs, pkg)
                        packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        finish()
                    }
                ) }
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

/** What the app is for this time: something concrete, or just the habit. */
private enum class Why { NONE, HABIT }

/**
 * First only the breath, nothing to read or count. When it is over, the choice comes in softly.
 */
@Composable
private fun Pause(
    pkg: String,
    label: String,
    again: Boolean,
    soft: Boolean,
    seconds: Int,
    graceMinutes: Int,
    nextGoal: String?,
    onStayOut: () -> Unit,
    onBreathe: () -> Unit,
    onGoal: () -> Unit,
    onOpen: (Boolean) -> Unit
) {
    var ready by remember { mutableStateOf(seconds <= 0) }
    var why by remember { mutableStateOf(Why.NONE) }
    LaunchedEffect(Unit) {
        delay(seconds * 1_000L)
        ready = true
    }
    // One slow breath: 4 s in, 6 s out.
    val breath = rememberInfiniteTransition(label = "breath")
    val t by breath.animateFloat(0f, 1f, infiniteRepeatable(tween(10_000, easing = LinearEasing)), label = "t")
    val inhaling = t < 0.4f
    val phase = if (inhaling) t / 0.4f else (t - 0.4f) / 0.6f
    val eased = ((1 - kotlin.math.cos(Math.PI * phase)) / 2).toFloat()
    val open = if (inhaling) eased else 1f - eased
    // The word fades out before it changes.
    val wordAlpha = (kotlin.math.sin(Math.PI * phase).toFloat() * 1.6f).coerceIn(0f, 1f)

    Column(
        Modifier
            .fillMaxSize()
            .background(duskNow())
            .safeDrawingPadding()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            com.sweak.qralarm.plus.ui.AppIcon(pkg, 24)
            Spacer(Modifier.size(10.dp))
            Text(
                when {
                    again -> "Llevas un rato en $label"
                    soft -> "Hora de desconectar"
                    else -> label
                },
                style = MaterialTheme.typography.titleSmall,
                color = Mist
            )
        }

        TextButton(onClick = { onOpen(true) }) {
            Text("No volver a pausar $label", color = Mist, textAlign = TextAlign.Center)
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                petals(open)
            }
            Text(
                if (inhaling) "Inspira" else "Suelta",
                fontSize = 26.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 1.5.sp,
                color = Color.White.copy(alpha = wordAlpha)
            )
        }

        // Room kept from the start, so nothing jumps when the choice appears.
        Box(Modifier.fillMaxWidth().heightIn(min = 250.dp), contentAlignment = Alignment.BottomCenter) {
            androidx.compose.animation.AnimatedVisibility(ready, enter = fadeIn(tween(900)), exit = fadeOut(tween(200))) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val habit = why == Why.HABIT
                    Text(
                        if (habit) "Pasa a todos. ¿Mejor esto?" else "¿Qué necesitas ahora?",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Light,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    if (nextGoal != null) Text(
                        "Hoy querías: $nextGoal",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Mist,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    Spacer(Modifier.height(20.dp))
                    if (habit) {
                        MainChoice("Respirar un minuto", onClick = onBreathe)
                        TextButton(onClick = if (nextGoal != null) onGoal else onStayOut) {
                            Text(if (nextGoal != null) "Ir a mi objetivo" else "Volver a lo mío", color = Color.White.copy(alpha = 0.85f))
                        }
                        TextButton(onClick = { onOpen(false) }) { Text("Abrir igualmente", color = Mist) }
                    } else {
                        MainChoice("Seguir con lo mío", onClick = onStayOut)
                        TextButton(onClick = { onOpen(false) }) {
                            Text("Algo concreto · abrir $graceMinutes min", color = Color.White.copy(alpha = 0.85f))
                        }
                        TextButton(onClick = { why = Why.HABIT }) { Text("Ha sido por costumbre", color = Mist) }
                    }
                }
            }
            if (!ready) TextButton(onClick = onStayOut) { Text("Seguir con lo mío", color = Mist) }
        }
    }
}

