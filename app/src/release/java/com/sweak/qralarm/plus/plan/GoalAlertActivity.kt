package com.sweak.qralarm.plus.plan

import androidx.compose.ui.text.font.FontStyle
import com.sweak.qralarm.plus.mind.CelebrateActivity
import com.sweak.qralarm.plus.mind.Quotes
import com.sweak.qralarm.plus.mind.Quote
import com.sweak.qralarm.plus.alert.AlarmLike
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.ui.PlusActivity
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.dialogButtonColors
import com.sweak.qralarm.plus.ui.muted
import com.sweak.qralarm.plus.ui.plusAccent

/**
 * A goal's time has come: shown full screen, like an alarm (over the lock screen too), with what
 * to do about it: start a pomodoro, mark it done, or be reminded a bit later.
 */
class GoalAlertActivity : ComponentActivity() {

    private val ringer by lazy { AlarmLike.Ringer(this) }

    /** Left or answered: a recreated screen (rotation, theme…) does not ring again. */
    private var silenced = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        silenced = savedInstanceState?.getBoolean(KEY_SILENCED) ?: false
        if (!silenced) ringer.start(DayPlans.CHANNEL)
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_SILENCED, silenced)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            ringer.stop()
            silenced = true
        }
    }

    override fun onDestroy() {
        ringer.stop()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ringer.start(DayPlans.CHANNEL)
        render()
    }

    private fun render() {
        val prefs = PlusPrefs(this)
        val day = intent.getStringExtra(EXTRA_DAY).orEmpty()
        val goalId = intent.getStringExtra(EXTRA_GOAL).orEmpty()
        val test = intent.getBooleanExtra(EXTRA_TEST, false)
        val early = intent.getBooleanExtra(EXTRA_EARLY, false)
        val plan = DayPlans.get(prefs, day).written
        // A test shows the goal at the time it is tested, not at its own time.
        val goal = if (test) Goal(id = goalId, text = intent.getStringExtra(EXTRA_TEXT) ?: "Tu objetivo", minute = intent.getIntExtra(EXTRA_MINUTE, -1))
        else plan.firstOrNull { it.id == goalId }
        if (goal == null || (goal.done && !test)) {
            finish()
            return
        }
        val position = plan.indexOfFirst { it.id == goal.id }
        setContent {
            PlusTheme {
                BackHandler { close() }
                GoalAlert(
                    goal = goal,
                    early = early,
                    position = when {
                        test -> "Prueba: así te avisará a la hora de cada objetivo, con botones para empezar un pomodoro, marcarlo hecho o posponerlo."
                        position >= 0 -> "Objetivo ${position + 1} de ${plan.size} de hoy"
                        else -> ""
                    },
                    quote = if (test) null else Quotes.pickIfOn(prefs, Quote.Tag.FOCUS, Quote.Tag.MORNING, salt = 1),
                    focusMinutes = prefs.focusMinutes,
                    canFocus = !test && (!Pomodoro.isRunning(prefs) || prefs.focusPhase == Pomodoro.BREAK),
                    test = test,
                    onFocus = {
                        Pomodoro.start(this, goal.text, goal.id)
                        startActivity(
                            Intent(this, PlusActivity::class.java)
                                .putExtra(PlusActivity.EXTRA_OPEN, "focus")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        )
                        close()
                    },
                    onDone = {
                        DayPlans.setDone(this, day, goal.id, true)
                        if (prefs.celebrate) {
                            CelebrateActivity.goalDone(this, day, goal.text)
                        } else {
                            val left = DayPlans.get(prefs, day).written.count { !it.done }
                            Toast.makeText(
                                this,
                                if (left == 0) "¡Todo hecho por hoy!" else "¡Hecho! Te quedan $left",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        close()
                    },
                    onLater = {
                        DayPlans.snooze(this, day, goal.id)
                        Toast.makeText(this, "Te lo recuerdo en ${DayPlans.SNOOZE_MINUTES} min", Toast.LENGTH_SHORT).show()
                        close()
                    },
                    onClose = { close() }
                )
            }
        }
    }

    private fun close() {
        ringer.stop()
        DayPlans.dismissReminder(this)
        finish()
    }

    companion object {
        private const val KEY_SILENCED = "silenced"
        private const val EXTRA_DAY = "day"
        private const val EXTRA_GOAL = "goal"
        private const val EXTRA_TEST = "test"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_MINUTE = "minute"
        private const val EXTRA_EARLY = "early"

        fun intent(context: Context, day: String, goal: Goal, test: Boolean = false, early: Boolean = false): Intent =
            Intent(context, GoalAlertActivity::class.java)
                .putExtra(EXTRA_EARLY, early)
                .putExtra(EXTRA_DAY, day)
                .putExtra(EXTRA_GOAL, goal.id)
                .putExtra(EXTRA_TEST, test)
                .putExtra(EXTRA_TEXT, goal.text)
                .putExtra(EXTRA_MINUTE, goal.minute)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}

@Composable
private fun GoalAlert(
    goal: Goal,
    early: Boolean,
    position: String,
    quote: Quote?,
    focusMinutes: Int,
    canFocus: Boolean,
    test: Boolean,
    onFocus: () -> Unit,
    onDone: () -> Unit,
    onLater: () -> Unit,
    onClose: () -> Unit
) {
    val (accent, onAccent) = plusAccent()
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .size(84.dp)
                .background(LocalContentColor.current.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(42.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(if (early) "En ${minutesUntil(goal)} min" else "Es la hora", style = MaterialTheme.typography.titleMedium, color = muted())
        DayPlans.timeLabel(goal)?.let {
            Text(it, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            goal.text,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Text(
            position,
            style = MaterialTheme.typography.bodyMedium,
            color = muted(),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )
        if (quote != null) {
            Spacer(Modifier.height(28.dp))
            Text(
                "«${quote.text}»",
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center,
                color = muted()
            )
            Text("— ${quote.author}", style = MaterialTheme.typography.bodySmall, color = muted(), modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.weight(1.3f))

        if (canFocus) {
            Button(
                onClick = onFocus,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (early) "Empezar ya · $focusMinutes min" else "Empezar pomodoro · $focusMinutes min", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(12.dp))
        }
        if (!test) {
            OutlinedButton(
                onClick = onDone,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Ya está hecho", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (!test && !early) TextButton(colors = dialogButtonColors(), onClick = onLater) { Text("En ${DayPlans.SNOOZE_MINUTES} min") }
            TextButton(colors = dialogButtonColors(), onClick = onClose) { Text(if (test) "Cerrar" else if (early) "Vale, me preparo" else "Ahora no") }
        }
    }
}

/** Minutes from now to [goal]'s time today (at least 1). */
private fun minutesUntil(goal: Goal): Int {
    val now = java.util.Calendar.getInstance()
    val nowMinute = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
    return (goal.minute - nowMinute).coerceAtLeast(1)
}
