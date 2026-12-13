package com.sweak.qralarm.plus.alert

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.mind.Quote
import com.sweak.qralarm.plus.mind.Quotes
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.ui.PlusActivity
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.dialogButtonColors
import com.sweak.qralarm.plus.ui.muted
import com.sweak.qralarm.plus.ui.plusAccent

/**
 * A reminder shown like an alarm (pomodoro over, evening review, bedtime): full screen, ringing
 * until answered, with what to do about it.
 */
class ReminderActivity : ComponentActivity() {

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
        val kind = intent.getStringExtra(EXTRA_KIND).orEmpty()
        val quote = when (kind) {
            KIND_FOCUS -> Quotes.pickIfOn(prefs, Quote.Tag.FOCUS, Quote.Tag.GROWTH, salt = 3)
            else -> Quotes.pickIfOn(prefs, Quote.Tag.NIGHT, Quote.Tag.GROWTH, salt = 2)
        }
        setContent {
            PlusTheme {
                BackHandler { close() }
                Reminder(
                    kind = kind,
                    title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
                    text = intent.getStringExtra(EXTRA_TEXT).orEmpty(),
                    quote = quote,
                    primary = intent.getStringExtra(EXTRA_PRIMARY),
                    secondary = intent.getStringExtra(EXTRA_SECONDARY),
                    closeLabel = intent.getStringExtra(EXTRA_CLOSE) ?: "Entendido",
                    onPrimary = { act(intent.getStringExtra(EXTRA_PRIMARY_ACTION)) },
                    onSecondary = { act(intent.getStringExtra(EXTRA_SECONDARY_ACTION)) },
                    onClose = { close() }
                )
            }
        }
    }

    private fun act(action: String?) {
        val prefs = PlusPrefs(this)
        when {
            action == ACTION_FOCUS -> {
                Pomodoro.start(this, prefs.focusTask, prefs.focusGoalId)
                open("focus")
            }
            action == ACTION_FOCUS_DONE -> Pomodoro.markTaskDone(this)
            action == ACTION_JOURNAL_PAPER -> com.sweak.qralarm.plus.mind.Journal.save(
                prefs, com.sweak.qralarm.plus.mind.JournalEntry(day = com.sweak.qralarm.plus.plan.DayPlans.dayKey(prefs, 0), paper = true)
            )
            action == ACTION_CARRY -> {
                DayPlans.carry(this)
                open(DayPlans.PLAN_TOMORROW)
            }
            action == ACTION_ROUTINE -> com.sweak.qralarm.plus.routine.RoutineEngine.answerAlert(this)
            action == ACTION_SNOOZE_ROUTINE -> com.sweak.qralarm.plus.routine.RoutineEngine.snooze(this)
            action != null && action.startsWith(ACTION_OPEN) -> open(action.removePrefix(ACTION_OPEN))
        }
        close()
    }

    private fun open(key: String) {
        startActivity(
            Intent(this, PlusActivity::class.java)
                .putExtra(PlusActivity.EXTRA_OPEN, key)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }

    private fun close() {
        AlarmLike.silence(this)
        val id = intent.getIntExtra(EXTRA_NOTIFICATION, 0)
        if (id != 0) getSystemService(NotificationManager::class.java).cancel(id)
        finish()
    }

    /** One way to answer: a label and what it does ([ACTION_FOCUS], [ACTION_CARRY] or [open]). */
    data class Answer(val label: String, val action: String)

    companion object {
        const val KIND_FOCUS = "focus"
        const val KIND_REVIEW = "review"
        const val KIND_BEDTIME = "bedtime"
        const val KIND_WEEK = "week"
        const val KIND_ROUTINE = "routine"
        const val KIND_KEY_DAY = "keyday"
        const val KIND_JOURNAL = "journal"

        const val ACTION_FOCUS = "focus"
        /** Ticks what the pomodoro was for, and celebrates it. */
        const val ACTION_FOCUS_DONE = "focus_done"
        const val ACTION_CARRY = "carry"
        /** The journal was written on paper tonight: it counts. */
        const val ACTION_JOURNAL_PAPER = "journal_paper"
        /** Opens the running routine and starts its step's music or guide. */
        const val ACTION_ROUTINE = "routine"
        /** The night routine's step comes back in a few minutes. */
        const val ACTION_SNOOZE_ROUTINE = "routine_snooze"
        private const val ACTION_OPEN = "open:"

        fun open(key: String) = ACTION_OPEN + key

        private const val EXTRA_KIND = "kind"
        private const val EXTRA_CHANNEL = "channel"
        private const val EXTRA_NOTIFICATION = "notification"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_PRIMARY = "primary"
        private const val EXTRA_PRIMARY_ACTION = "primary_action"
        private const val EXTRA_SECONDARY = "secondary"
        private const val EXTRA_SECONDARY_ACTION = "secondary_action"
        private const val EXTRA_CLOSE = "close"

        fun intent(
            context: Context,
            kind: String,
            channel: String,
            notificationId: Int,
            title: String,
            text: String,
            primary: Answer? = null,
            secondary: Answer? = null,
            close: String? = null
        ): Intent = Intent(context, ReminderActivity::class.java)
            .putExtra(EXTRA_KIND, kind)
            .putExtra(EXTRA_CHANNEL, channel)
            .putExtra(EXTRA_NOTIFICATION, notificationId)
            .putExtra(EXTRA_TITLE, title)
            .putExtra(EXTRA_TEXT, text)
            .putExtra(EXTRA_PRIMARY, primary?.label)
            .putExtra(EXTRA_PRIMARY_ACTION, primary?.action)
            .putExtra(EXTRA_SECONDARY, secondary?.label)
            .putExtra(EXTRA_SECONDARY_ACTION, secondary?.action)
            .putExtra(EXTRA_CLOSE, close)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}

@androidx.compose.runtime.Composable
private fun Reminder(
    kind: String,
    title: String,
    text: String,
    quote: Quote?,
    primary: String?,
    secondary: String?,
    closeLabel: String,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit,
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
            Icon(
                when (kind) {
                    ReminderActivity.KIND_FOCUS -> Icons.Rounded.Timer
                    ReminderActivity.KIND_BEDTIME -> Icons.Rounded.Bedtime
                    ReminderActivity.KIND_WEEK -> Icons.Rounded.DateRange
                    ReminderActivity.KIND_KEY_DAY -> Icons.Rounded.EmojiEvents
                    ReminderActivity.KIND_JOURNAL -> Icons.Rounded.EditNote
                    else -> Icons.Rounded.NightsStay
                },
                contentDescription = null,
                modifier = Modifier.size(42.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (text.isNotBlank()) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = muted(),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        if (quote != null) {
            Spacer(Modifier.height(28.dp))
            Text("«${quote.text}»", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center, color = muted())
            Text("— ${quote.author}", style = MaterialTheme.typography.bodySmall, color = muted(), modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.weight(1.3f))
        if (primary != null) {
            Button(
                onClick = onPrimary,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text(primary, style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.height(12.dp))
        }
        if (secondary != null) {
            OutlinedButton(
                onClick = onSecondary,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(secondary, style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.height(8.dp))
        }
        TextButton(colors = dialogButtonColors(), onClick = onClose) { Text(closeLabel) }
    }
}
