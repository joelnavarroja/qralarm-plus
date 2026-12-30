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
import com.sweak.qralarm.plus.ui.CalmMoment
import com.sweak.qralarm.plus.ui.CalmQuote
import com.sweak.qralarm.plus.ui.CalmText
import com.sweak.qralarm.plus.ui.CalmTitle
import com.sweak.qralarm.plus.ui.Halo
import com.sweak.qralarm.plus.ui.MainChoice
import com.sweak.qralarm.plus.ui.Mist
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.QuietChoice
import com.sweak.qralarm.plus.ui.dialogButtonColors
import com.sweak.qralarm.plus.ui.muted
import com.sweak.qralarm.plus.ui.plusAccent

/**
 * A goal's time has come: shown full screen, like an alarm (over the lock screen too), with what
 * to do about it: start a pomodoro, mark it done, or be reminded a bit later.
 */
class GoalAlertActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // On while it rings; left unanswered, the screen closes (the notification stays) so it can turn off.
        if (AlarmLike.isRinging()) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        AlarmLike.onUnanswered(closeUnanswered)
        render()
    }

    private val closeUnanswered: () -> Unit = {
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!isFinishing) finish()
    }

    override fun onDestroy() {
        AlarmLike.removeOnUnanswered(closeUnanswered)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render()
    }

    private fun render() {
        val prefs = PlusPrefs(this)
        val day = intent.getStringExtra(EXTRA_DAY).orEmpty()
        val goalId = intent.getStringExtra(EXTRA_GOAL).orEmpty()
        val test = intent.getBooleanExtra(EXTRA_TEST, false)
        val early = intent.getBooleanExtra(EXTRA_EARLY, false)
        val dayPlan = DayPlans.get(prefs, day)
        val plan = dayPlan.written
        val extra = dayPlan.isExtra(goalId)
        // A test shows the goal at the time it is tested, not at its own time.
        val goal = if (test) Goal(id = goalId, text = intent.getStringExtra(EXTRA_TEXT) ?: "Tu objetivo", minute = intent.getIntExtra(EXTRA_MINUTE, -1))
        else dayPlan.tasks.firstOrNull { it.id == goalId }
        if (goal == null || (goal.done && !test)) {
            AlarmLike.silence(this) // already done meanwhile: nothing to remind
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
                        extra -> "Una de tus extras de hoy"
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
                            if (extra) CelebrateActivity.extraDone(this, goal.text) else CelebrateActivity.goalDone(this, day, goal.text)
                        } else {
                            val left = DayPlans.get(prefs, day).written.count { !it.done }
                            Toast.makeText(
                                this,
                                if (extra) "¡Hecho!" else if (left == 0) "¡Todo hecho por hoy!" else "¡Hecho! Te quedan $left",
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
        AlarmLike.silence(this)
        DayPlans.dismissReminder(this)
        finish()
    }

    companion object {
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
    CalmMoment(
        choices = {
            if (canFocus) MainChoice(
                if (early) "Empezar ya · $focusMinutes min" else "Empezar pomodoro · $focusMinutes min",
                Icons.Rounded.PlayArrow,
                onFocus
            )
            if (!test) {
                if (canFocus) QuietChoice("Ya está hecho", onClick = onDone)
                else MainChoice("Ya está hecho", Icons.Rounded.Check, onDone)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (!test && !early) QuietChoice("En ${DayPlans.SNOOZE_MINUTES} min", quiet = true, onClick = onLater)
                QuietChoice(if (test) "Cerrar" else if (early) "Vale, me preparo" else "Ahora no", quiet = true, onClick = onClose)
            }
        }
    ) {
        Halo(Icons.Rounded.Flag)
        Text(if (early) "En ${minutesUntil(goal)} min" else "Es la hora", style = MaterialTheme.typography.titleMedium, color = Mist)
        DayPlans.timeLabel(goal)?.let {
            Text(it, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Light)
        }
        Spacer(Modifier.height(12.dp))
        CalmTitle(goal.text)
        goal.nextStep?.let { CalmText("Primero: ${it.text}") }
        if (position.isNotBlank()) CalmText(position)
        if (quote != null) CalmQuote(quote)
    }
}

/** Minutes from now to [goal]'s time today (at least 1). */
private fun minutesUntil(goal: Goal): Int {
    val now = java.util.Calendar.getInstance()
    val nowMinute = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
    return (goal.minute - nowMinute).coerceAtLeast(1)
}
