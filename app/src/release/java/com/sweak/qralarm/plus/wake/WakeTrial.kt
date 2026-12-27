package com.sweak.qralarm.plus.wake

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.stats.Morning
import java.util.Calendar

/** Overrides the interval only for checks scheduled during the trial. Prior settings are never overwritten. */
object WakeTrial {
    const val MINUTES = 4
    fun offset(start: Long, days: Int): Long = Calendar.getInstance().apply {
        timeInMillis = start
        add(Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    fun end(start: Long, stop: Long) = minOf(offset(start, 7), stop.takeIf { it > 0 } ?: Long.MAX_VALUE)

    fun active(prefs: PlusPrefs, now: Long = prefs.trustedNow()): Boolean =
        prefs.trialStarted > 0 && now in prefs.trialStarted until end(prefs.trialStarted, prefs.trialStopped)

    fun start(prefs: PlusPrefs) {
        prefs.trialStopped = 0
        prefs.trialStarted = prefs.trustedNow()
    }

    data class Summary(val mornings: Int, val rerings: Int, val routineSeconds: List<Long>,
        val checks: Int, val technical: Int, val responses: Int) {
        val median: Long? get() {
            if (routineSeconds.isEmpty()) return null
            val times = routineSeconds.sorted()
            return (times[(times.size - 1) / 2] + times[times.size / 2]) / 2
        }
    }

    fun summary(log: List<Morning>, from: Long, until: Long, clockOffset: Long = 0L): Summary {
        val up = log.filter { it.ringAt + clockOffset in from until until && it.dismissedAt > 0 && !it.recovered }
        return Summary(up.size, up.count { it.rangAgain },
            up.mapNotNull { m -> m.routineStarted.takeIf { it >= m.dismissedAt }?.let { (it - m.dismissedAt) / 1000 } },
            up.count { it.trialChecked }, up.count { it.trialTechnicalIssue }, up.count { it.trialResponse.isNotBlank() })
    }

    fun accepted(choice: String, confidence: Double) = choice == "wearing" && confidence >= 0.8
}
