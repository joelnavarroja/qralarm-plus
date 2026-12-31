package com.sweak.qralarm.plus.plan

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.view.View
import android.widget.RemoteViews
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.mind.CelebrateActivity
import com.sweak.qralarm.plus.stats.Wins
import com.sweak.qralarm.plus.ui.PlusActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Home-screen widget: today's goals (tap one to tick it) and what comes next. */
class PlanWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = render(context, manager, ids)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DONE) {
            val day = intent.getStringExtra(EXTRA_DAY).orEmpty()
            val goalId = intent.getStringExtra(EXTRA_GOAL).orEmpty()
            val goal = DayPlans.get(PlusPrefs(context), day).goals.firstOrNull { it.id == goalId }
            if (goal != null && !goal.done) {
                DayPlans.setDone(context, day, goalId, true) // updates the widget too
                runCatching { CelebrateActivity.goalDone(context, day, goal.text) }
            }
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        private const val ACTION_DONE = "com.sweak.qralarm.plus.WIDGET_DONE"
        private const val EXTRA_DAY = "day"
        private const val EXTRA_GOAL = "goal"
        private val GOAL_VIEWS = intArrayOf(R.id.plus_widget_goal1, R.id.plus_widget_goal2, R.id.plus_widget_goal3)

        /** Asks the launcher to add the widget; false if it cannot (then it is added by hand). */
        fun pin(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            if (!manager.isRequestPinAppWidgetSupported) return false
            return manager.requestPinAppWidget(ComponentName(context, PlanWidget::class.java), null, null)
        }

        /** Redraws every widget on the home screen (after any change to the plan). */
        fun update(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = runCatching { manager.getAppWidgetIds(ComponentName(context, PlanWidget::class.java)) }.getOrNull() ?: return
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val prefs = PlusPrefs(context)
            val day = DayPlans.dayKey(prefs, 0)
            val goals = DayPlans.get(prefs, day).written
            val views = RemoteViews(context.packageName, R.layout.plus_widget)

            val date = SimpleDateFormat("EEE d MMM", Locale.forLanguageTag("es-ES")).format(Date(prefs.trustedNow()))
            views.setTextViewText(R.id.plus_widget_title, "Hoy · $date")
            val streak = runCatching { Wins.streak(prefs) }.getOrDefault(0)
            views.setTextViewText(
                R.id.plus_widget_badge,
                when {
                    goals.isNotEmpty() && goals.all { it.done } -> "¡Día redondo!"
                    goals.isNotEmpty() -> "${goals.count { it.done }}/${goals.size}"
                    streak > 1 -> "Racha $streak"
                    else -> ""
                }
            )

            GOAL_VIEWS.forEachIndexed { index, viewId ->
                val goal = goals.getOrNull(index)
                if (goal == null) {
                    views.setViewVisibility(viewId, View.GONE)
                    return@forEachIndexed
                }
                views.setViewVisibility(viewId, View.VISIBLE)
                val time = DayPlans.timeLabel(goal)?.let { "$it  " }.orEmpty()
                views.setTextViewText(viewId, (if (goal.done) "✓  " else "○  ") + time + goal.text +
                    if (!goal.done && goal.steps.isNotEmpty()) " · ${goal.steps.count { it.done }}/${goal.steps.size}" else "")
                views.setTextColor(viewId, if (goal.done) 0x80FFFFFF.toInt() else 0xFFFFFFFF.toInt())
                views.setInt(viewId, "setPaintFlags", if (goal.done) Paint.STRIKE_THRU_TEXT_FLAG or Paint.ANTI_ALIAS_FLAG else Paint.ANTI_ALIAS_FLAG)
                val tap = if (goal.done) open(context, "plan", 7_960 + index)
                else PendingIntent.getBroadcast(
                    context,
                    7_950 + index,
                    Intent(context, PlanWidget::class.java).setAction(ACTION_DONE).putExtra(EXTRA_DAY, day).putExtra(EXTRA_GOAL, goal.id),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(viewId, tap)
            }
            views.setViewVisibility(R.id.plus_widget_empty, if (goals.isEmpty()) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.plus_widget_next, nextLine(prefs, goals, DayPlans.get(prefs, day).tasks))
            views.setOnClickPendingIntent(R.id.plus_widget_root, open(context, "plan", 7_959))
            ids.forEach { runCatching { manager.updateAppWidget(it, views) } }
        }

        private fun open(context: Context, key: String, requestCode: Int): PendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            Intent(context, PlusActivity::class.java)
                .putExtra(PlusActivity.EXTRA_OPEN, key)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        /** What comes next: the next goal with a time, else the alarm. */
        private fun nextLine(prefs: PlusPrefs, goals: List<Goal>, tasks: List<Goal>): String {
            val minute = Calendar.getInstance().apply { timeInMillis = prefs.trustedNow() }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
            val next = tasks.filter { !it.done && it.hasTime && it.minute >= minute }.minByOrNull { it.minute }
            if (next != null) return "Siguiente: ${AppBlocker.minuteLabel(next.minute)} · ${next.text}"
            val alarm = prefs.nextAlarmMillis
            if (alarm > System.currentTimeMillis()) {
                val format = SimpleDateFormat(if (alarm - System.currentTimeMillis() < 20 * 3_600_000L) "HH:mm" else "EEE HH:mm", Locale.forLanguageTag("es-ES"))
                return "Despertador: ${format.format(Date(alarm))}"
            }
            return if (goals.isNotEmpty() && goals.all { it.done }) "Todo hecho por hoy" else ""
        }
    }
}
