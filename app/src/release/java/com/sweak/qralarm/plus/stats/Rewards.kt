package com.sweak.qralarm.plus.stats

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.alert.AlarmLike
import com.sweak.qralarm.plus.alert.ReminderActivity
import com.sweak.qralarm.plus.plan.DayPlans
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

/** What a reward counts. */
enum class RewardGoal(val key: String, val label: String) {
    DAYS("days", "Días ganados"),
    /** One daily commitment of Palabra dada: "Ordenar la habitación". */
    WORD("word", "Un compromiso"),
    ROUTINE("routine", "Rutina de mañana"),
    NIGHT("night", "Rutina de noche"),
    FAST("fast", "En pie rápido");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: DAYS
    }
}

/** Something you promise yourself for a number of good days. */
class Reward(
    val id: String,
    val text: String,
    /** Good days needed, never missing two in a row. */
    val days: Int,
    /** First day that counts. */
    val since: String,
    val earnedOn: String?,
    val enjoyed: Boolean,
    val goal: RewardGoal = RewardGoal.DAYS,
    /** FAST: up within these minutes. */
    val limitMinutes: Int = 5,
    /** What it is worth, in euros (0 = no amount): adds up in the piggy bank. */
    val amount: Int = 0,
    /** Starts again by itself once you have given it to yourself. */
    val auto: Boolean = false,
    /** A photo of it (a file in the app), revealed as you get closer. */
    val photo: String = "",
    /** Why you want it: read it when it gets hard. */
    val why: String = "",
    /** WORD: the Palabra dada commitment counted, and its text when it was chosen. */
    val wordId: Long = 0,
    val wordText: String = "",
    /** In a row: one miss and it starts again (else only two misses in a row do). */
    val strict: Boolean = false
) {
    val earned: Boolean get() = earnedOn != null

    fun copy(
        text: String = this.text, days: Int = this.days, since: String = this.since, earnedOn: String? = this.earnedOn,
        enjoyed: Boolean = this.enjoyed, goal: RewardGoal = this.goal, limitMinutes: Int = this.limitMinutes,
        amount: Int = this.amount, auto: Boolean = this.auto, photo: String = this.photo, why: String = this.why,
        wordId: Long = this.wordId, wordText: String = this.wordText, strict: Boolean = this.strict
    ) = Reward(id, text, days, since, earnedOn, enjoyed, goal, limitMinutes, amount, auto, photo, why, wordId, wordText, strict)

    /** "días ganados", "mañanas en pie en menos de 5 min"… */
    val unit: String
        get() = when (goal) {
            RewardGoal.DAYS -> "días ganados"
            RewardGoal.FAST -> "mañanas en pie en menos de $limitMinutes min"
            RewardGoal.ROUTINE -> "mañanas con la rutina hecha"
            RewardGoal.NIGHT -> "noches con la rutina hecha"
            RewardGoal.WORD -> "días con «${wordText.ifBlank { "tu compromiso" }}»"
        } + if (strict) " seguidos" else ""
}

class RewardProgress(val reward: Reward, val won: Int, /** Estimated day it is reached, at your recent pace. */ val eta: Long? = null) {
    val fraction: Float get() = if (reward.earned) 1f else (won.toFloat() / reward.days).coerceIn(0f, 1f)
    val left: Int get() = (reward.days - won).coerceAtLeast(0)
}

/** A reward already enjoyed. */
class Enjoyed(val text: String, val amount: Int, val at: Long, val photo: String = "")

/**
 * "Never miss twice": one day that slips is normal; two in a row is how a bad pattern starts.
 * Days won count towards your rewards, a single missed day changes nothing, and only two missed
 * days in a row start the count again.
 */
class RunStatus(
    /** Days won since the last time two were missed in a row (today included once it is won). */
    val won: Int,
    val best: Int,
    /** Yesterday slipped (and the day before did not): today decides. */
    val keyDay: Boolean,
    /** Two missed in a row ended yesterday: today a new run starts. */
    val freshStart: Boolean,
    val todayWon: Boolean
)

/** Everything the days add up to, for medals and the progress charts. */
class DayStats(
    val won: Int,
    val rescues: Int,
    val best: Int,
    val earned: Int,
    /** Days won in each of the last weeks (7-day blocks ending today), oldest first. */
    val weeksWon: List<Int>
)

object Rewards {

    private const val KEEP_DAYS = 400
    /** Days closer than this are read live (a night routine can still finish after midnight). */
    private const val LIVE_DAYS = 2
    /** Palabra dada and night routines keep two months of ticks. */
    private const val KEEP_WORD_DAYS = 399
    private const val CHANNEL_ID = "plus_key_day"
    private const val NOTIFICATION_ID = 7_981
    private const val RC_FIRE = 7_982
    private const val RC_ALERT = 7_983
    private const val RC_EARNED = 7_984
    private const val EVENING_MINUTE = 20 * 60 + 30

    /** Steps for the − / + of a reward's length. */
    val LENGTHS = listOf(3, 5, 7, 10, 14, 21, 30, 45, 60, 90, 120, 180, 270, 365)

    fun lengthLabel(days: Int): String = when (days) {
        7 -> "1 semana"
        14 -> "2 semanas"
        21 -> "3 semanas"
        30 -> "1 mes"
        60 -> "2 meses"
        90 -> "3 meses"
        120 -> "4 meses"
        180 -> "6 meses"
        270 -> "9 meses"
        365 -> "1 año"
        else -> "$days días"
    }

    val EXAMPLES = listOf(
        "Tu desayuno favorito fuera" to 7,
        "30 € para darte un capricho" to 30,
        "Esa prenda que te gusta" to 180
    )

    // ---- Rewards ----

    fun load(prefs: PlusPrefs): List<Reward> = try {
        val array = JSONArray(prefs.rewardsJson ?: "[]")
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Reward(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                text = o.optString("text"),
                days = o.optInt("days", 30).coerceAtLeast(1),
                since = o.optString("since"),
                earnedOn = o.optString("earnedOn").ifBlank { null },
                enjoyed = o.optBoolean("enjoyed", false),
                goal = RewardGoal.of(o.optString("goal")),
                limitMinutes = o.optInt("limit", 5).coerceIn(1, 60),
                amount = o.optInt("amount", 0).coerceAtLeast(0),
                auto = o.optBoolean("auto", false),
                photo = o.optString("photo"),
                why = o.optString("why"),
                wordId = o.optLong("wordId", 0),
                wordText = o.optString("wordText"),
                strict = o.optBoolean("strict", false)
            )
        }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun save(prefs: PlusPrefs, rewards: List<Reward>) {
        prefs.rewardsJson = JSONArray().apply {
            rewards.forEach {
                put(JSONObject().apply {
                    put("id", it.id)
                    put("text", it.text)
                    put("days", it.days)
                    put("since", it.since)
                    put("earnedOn", it.earnedOn ?: "")
                    put("enjoyed", it.enjoyed)
                    put("goal", it.goal.key)
                    put("limit", it.limitMinutes)
                    put("amount", it.amount)
                    put("auto", it.auto)
                    put("photo", it.photo)
                    put("why", it.why)
                    put("wordId", it.wordId)
                    put("wordText", it.wordText)
                    put("strict", it.strict)
                })
            }
        }.toString()
    }

    fun newReward(prefs: PlusPrefs) = Reward(UUID.randomUUID().toString(), "", 7, DayPlans.dayKey(prefs, 0), null, false)

    /** Adds [reward] or saves the changes to it (what was counted is kept). */
    fun upsert(prefs: PlusPrefs, reward: Reward) {
        val all = load(prefs)
        save(prefs, if (all.any { it.id == reward.id }) all.map { if (it.id == reward.id) reward else it } else all + reward)
    }

    fun add(prefs: PlusPrefs, text: String, days: Int, amount: Int = 0) =
        upsert(prefs, newReward(prefs).copy(text = text.trim(), days = days, amount = amount))

    fun remove(prefs: PlusPrefs, id: String) = save(prefs, load(prefs).filterNot { it.id == id })

    // ---- Photos ----

    fun photoDir(context: Context) = java.io.File(context.filesDir, "rewards").apply { mkdirs() }

    /** Copies the picked image into the app (so it never disappears) and returns its file name. */
    fun importPhoto(context: Context, uri: android.net.Uri): String? = runCatching {
        val name = "${UUID.randomUUID()}.jpg"
        context.contentResolver.openInputStream(uri)?.use { input ->
            java.io.File(photoDir(context), name).outputStream().use { input.copyTo(it) }
        } ?: return null
        name
    }.getOrNull()

    fun photoFile(context: Context, name: String): java.io.File? =
        name.takeIf { it.isNotBlank() }?.let { java.io.File(photoDir(context), it) }?.takeIf { it.exists() }

    /** The history keeps its own copy, so a repeated reward can change photo. */
    private fun keepPhoto(reward: Reward): String = reward.photo

    /** You gave it to yourself: into the history (and the piggy bank), and again if it repeats. */
    fun enjoy(prefs: PlusPrefs, id: String) {
        // Only once per round: a second tap (or a second celebration screen) changes nothing.
        val reward = load(prefs).firstOrNull { it.id == id }?.takeIf { it.earned && !it.enjoyed } ?: return
        prefs.rewardsHistoryJson = JSONArray(prefs.rewardsHistoryJson ?: "[]").apply {
            put(
                JSONObject().put("text", reward.text).put("amount", reward.amount).put("at", System.currentTimeMillis())
                    .put("photo", keepPhoto(reward))
            )
        }.toString()
        // Paid from the piggy bank, as far as it goes: never below zero.
        val balance = piggy(prefs)?.balance ?: 0
        if (reward.amount > 0 && balance > 0) prefs.piggySpent += minOf(reward.amount, balance)
        save(prefs, load(prefs).map {
            when {
                it.id != id -> it
                it.auto -> it.copy(since = nextRoundStart(prefs, it), earnedOn = null, enjoyed = false)
                else -> it.copy(enjoyed = true)
            }
        })
    }

    /** The same reward again, counting from today. */
    fun repeat(prefs: PlusPrefs, id: String) =
        save(prefs, load(prefs).map { if (it.id == id) it.copy(since = nextRoundStart(prefs, it), earnedOn = null, enjoyed = false) else it })

    /** A new round starts today, or tomorrow when today already counted for the round just won. */
    private fun nextRoundStart(prefs: PlusPrefs, reward: Reward): String {
        val today = DayPlans.dayKey(prefs, 0)
        return if (reward.earnedOn == today) DayPlans.dayKey(prefs, 1) else today
    }

    /** These earned rewards had their moment on screen: the evening check won't show them again. */
    fun markRevealed(prefs: PlusPrefs, rewards: List<Reward>) {
        if (rewards.isNotEmpty()) prefs.rewardRevealed = prefs.rewardRevealed + rewards.map { "${it.id}/${it.since}" }
    }

    fun enjoyedList(prefs: PlusPrefs): List<Enjoyed> = try {
        val array = JSONArray(prefs.rewardsHistoryJson ?: "[]")
        (0 until array.length()).map { i ->
            array.getJSONObject(i).let { Enjoyed(it.optString("text"), it.optInt("amount"), it.optLong("at"), it.optString("photo")) }
        }.sortedByDescending { it.at }
    } catch (_: Throwable) {
        emptyList()
    }

    /** Euros earned: the ones enjoyed plus the ones waiting to be enjoyed. */
    fun piggyBank(prefs: PlusPrefs): Int =
        enjoyedList(prefs).sumOf { it.amount } + load(prefs).filter { it.earned && !it.enjoyed }.sumOf { it.amount }

    // ---- Piggy bank ----

    /** Euros put aside for every day won: real money you keep for your rewards. */
    class Piggy(val perDay: Int, val saved: Int, val spent: Int) {
        val balance: Int get() = saved - spent
    }

    /** Days won from [since] on, today included once it is won. */
    fun wonSince(prefs: PlusPrefs, since: String): Int {
        val (days, todayWon) = history(prefs)
        return days.count { it.first >= since && it.second == 'W' } + if (todayWon && DayPlans.dayKey(prefs, 0) >= since) 1 else 0
    }

    fun piggy(prefs: PlusPrefs): Piggy? {
        if (prefs.piggyPerDay <= 0 && prefs.piggyBanked <= 0) return null
        val since = prefs.piggySince ?: DayPlans.dayKey(prefs, 0)
        return Piggy(prefs.piggyPerDay, prefs.piggyBanked + wonSince(prefs, since) * prefs.piggyPerDay, prefs.piggySpent)
    }

    /** A new rate counts from now on: what was saved at the old one stays saved. */
    fun setPiggyPerDay(prefs: PlusPrefs, euros: Int) {
        val today = DayPlans.dayKey(prefs, 0)
        prefs.piggySince?.let { prefs.piggyBanked += wonSince(prefs, it) * prefs.piggyPerDay }
        // Today, once won, is already in the bank: the new rate starts tomorrow.
        prefs.piggySince = if (status(prefs).todayWon) DayPlans.dayKey(prefs, 1) else today
        prefs.piggyPerDay = euros.coerceIn(0, 100)
    }

    /** Money taken out of the piggy bank by hand (something bought outside the rewards). */
    fun spend(prefs: PlusPrefs, euros: Int) { prefs.piggySpent += euros.coerceIn(0, (piggy(prefs)?.balance ?: 0).coerceAtLeast(0)) }

    // ---- Surprises ----

    const val MAX_SURPRISES = 30

    val PRIZE_IDEAS = listOf(
        "Una escapada en tren", "Un desayuno junto al mar", "Una entrada para un concierto",
        "Una clase de cerámica", "Una sesión de escalada", "Una cena con amigos",
        "Una tarde de spa", "Un libro de mi lista", "Un día de playa sin móvil",
        "Entradas para un monólogo", "Una sesión de fotos", "Material para mi afición",
        "Una excursión a un pueblo nuevo", "Una noche de cine en casa", "Un domingo sin horarios"
    )

    val SURPRISE_IDEAS = listOf(
        "Un capítulo de tu serie sin culpa", "Tu café o batido favorito", "Ese dulce que te gusta",
        "30 min de videojuego", "Un baño o ducha larga", "Pedir tu comida favorita",
        "Una tarde libre de pendientes", "Un libro o cómic nuevo", "Una canción nueva en bucle",
        "Un paseo para ver el atardecer", "Elegir la película de esta noche", "20 min para dibujar",
        "Un desayuno en la terraza", "Una siesta corta", "Un picnic improvisado",
        "Media hora para tocar música", "Una partida de cartas con amigos", "Un helado de dos sabores",
        "Ir a una exposición", "Tiempo para volver a ese proyecto personal", "Una ruta nueva en bici",
        "Leer al sol media hora", "Probar una receta nueva", "Un paseo con mi podcast favorito",
        "Una tarde de fotos por el barrio", "Probar una cafetería nueva", "Una noche de juegos de mesa",
        "Una hora en modo avión", "Una entrada de cine", "Un ramo de flores"
    )

    fun surprises(prefs: PlusPrefs): List<String> = runCatching {
        val a = JSONArray(prefs.surprisesJson ?: "[]")
        (0 until a.length()).map { a.getString(it) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    fun setSurprises(prefs: PlusPrefs, list: List<String>) {
        prefs.surprisesJson = JSONArray().apply { list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_SURPRISES).forEach { put(it) } }.toString()
    }

    private fun mix(x: Long): Long {
        var z = x + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    /**
     * The surprise hidden in [day], fixed for the day and unknown until it is won: a reward that
     * comes when you do not expect it keeps you going more than one you can count on.
     */
    fun hiddenSurprise(prefs: PlusPrefs, day: String = DayPlans.dayKey(prefs, 0)): String? {
        val pool = surprises(prefs)
        val odds = prefs.surpriseOdds
        if (pool.isEmpty() || odds <= 0) return null
        val roll = mix(prefs.surpriseSeed xor day.hashCode().toLong()) and Long.MAX_VALUE
        if (roll % odds != 0L) return null
        return pool[((roll / odds) % pool.size).toInt()]
    }

    /** Today's surprise, once today is won. */
    fun surpriseToday(prefs: PlusPrefs): String? =
        hiddenSurprise(prefs)?.takeIf { Wins.forDay(prefs, DayPlans.dayKey(prefs, 0)).won }

    // ---- Days ----

    private fun outcome(day: DayWins): Char = when {
        day.possible == 0 -> '-'
        day.won -> 'W'
        else -> 'M'
    }

    private fun loadLedger(prefs: PlusPrefs): MutableMap<String, Char> = try {
        val o = JSONObject(prefs.dayLedgerJson ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it).firstOrNull() ?: '-' }.toMutableMap()
    } catch (_: Throwable) {
        mutableMapOf()
    }

    /** Every finished day, oldest first: settled days from the ledger, the last ones read live. */
    private fun history(prefs: PlusPrefs): Pair<List<Pair<String, Char>>, Boolean> {
        val ledger = loadLedger(prefs)
        val days = Wins.lastDays(prefs, 61)
        val todayWon = days.last().won
        val live = mutableMapOf<String, Char>()
        var changed = false
        days.dropLast(1).forEachIndexed { i, day ->
            val offset = i - (days.size - 1)
            if (offset >= -LIVE_DAYS) live[day.day] = outcome(day)
            else if (day.day !in ledger) {
                ledger[day.day] = outcome(day)
                changed = true
            }
        }
        val cutoff = DayPlans.dayKey(prefs, -KEEP_DAYS)
        if (changed || ledger.keys.any { it < cutoff }) {
            prefs.dayLedgerJson = JSONObject().apply {
                ledger.filterKeys { it >= cutoff }.forEach { (k, v) -> put(k, v.toString()) }
            }.toString()
        }
        val all = (ledger.filterKeys { it >= cutoff } + live).toSortedMap().toList()
        return all to todayWon
    }

    /** Replays days from [from]: days won, reset when two are missed in a row (one, if [strict]). */
    private class Replay(days: List<Pair<String, Char>>, from: String?, todayWon: Boolean, strict: Boolean = false) {
        var won = 0
        var best = 0
        var lastMissed = false
        var brokeOn: String? = null

        init {
            days.filter { from == null || it.first >= from }.forEach { (day, o) ->
                when (o) {
                    'W' -> { won++; lastMissed = false }
                    'M' -> if (lastMissed || strict) {
                        best = maxOf(best, won)
                        won = 0
                        lastMissed = false
                        brokeOn = day
                    } else lastMissed = true
                }
            }
            if (todayWon) won++
            best = maxOf(best, won)
        }
    }

    fun status(prefs: PlusPrefs): RunStatus {
        val (days, todayWon) = history(prefs)
        val replay = Replay(days, null, todayWon)
        val yesterday = DayPlans.dayKey(prefs, -1)
        return RunStatus(
            won = replay.won,
            best = maxOf(replay.best, prefs.bestRun).also { if (it > prefs.bestRun) prefs.bestRun = it },
            keyDay = replay.lastMissed,
            freshStart = replay.brokeOn == yesterday,
            todayWon = todayWon
        )
    }

    fun dayStats(prefs: PlusPrefs, weeks: Int = 8): DayStats {
        val (days, todayWon) = history(prefs)
        val outcomes = days.map { it.second }.filter { it != '-' } + if (todayWon) listOf('W') else emptyList()
        val rescues = outcomes.zipWithNext().count { (a, b) -> a == 'M' && b == 'W' }
        val byDay = days.toMap()
        val weeksWon = (weeks - 1 downTo 0).map { w ->
            (0..6).count { d ->
                val offset = -(w * 7 + d)
                if (offset == 0) todayWon else byDay[DayPlans.dayKey(prefs, offset)] == 'W'
            }
        }
        val replay = Replay(days, null, todayWon)
        return DayStats(
            won = outcomes.count { it == 'W' },
            rescues = rescues,
            best = maxOf(replay.best, prefs.bestRun),
            earned = load(prefs).count { it.earned },
            weeksWon = weeksWon
        )
    }

    /** Mornings as good (W) or not (M) for [reward]; today's only once it is settled. */
    private fun morningDays(prefs: PlusPrefs, reward: Reward, mornings: List<Morning>, today: String): List<Pair<String, Char>> =
        mornings.mapNotNull { m ->
            val day = FocusLog.dayKey(m.ringAt + prefs.clockOffset)
            val good = when (reward.goal) {
                RewardGoal.FAST -> (m.secondsToGetUp ?: Long.MAX_VALUE) <= reward.limitMinutes * 60L
                else -> m.routineDone
            }
            when {
                good -> day to 'W'
                day == today -> null // still being played
                else -> day to 'M'
            }
        }.toMap().toSortedMap().toList()

    /** Every day from [since] (two months at most) as done (W) or not (M); today only once done. */
    private fun dailyDays(prefs: PlusPrefs, since: String, done: (String) -> Boolean): List<Pair<String, Char>> =
        (KEEP_WORD_DAYS downTo 0).mapNotNull { back ->
            val day = DayPlans.dayKey(prefs, -back)
            when {
                day < since -> null
                done(day) -> day to 'W'
                back == 0 -> null // still being played
                else -> day to 'M'
            }
        }

    /** Good days per day lately (last 14), to guess when a reward is reached. */
    private fun pace(list: List<Pair<String, Char>>, from: String, since: String): Double {
        val start = maxOf(from, since)
        val days = list.count { it.first >= start }.coerceIn(1, 14)
        return list.count { it.first >= start && it.second == 'W' } / days.toDouble()
    }

    /** Every reward with its days; marks the ones just earned and returns them in [newlyEarned]. */
    fun progress(prefs: PlusPrefs, newlyEarned: MutableList<Reward>? = null): List<RewardProgress> {
        val rewards = load(prefs)
        if (rewards.isEmpty()) return emptyList()
        val (days, todayWon) = history(prefs)
        val today = DayPlans.dayKey(prefs, 0)
        val from14 = DayPlans.dayKey(prefs, -14)
        val mornings by lazy { WakeLog.load(prefs) }
        val now = prefs.trustedNow()
        var changed = false
        val result = rewards.map { reward ->
            val list: List<Pair<String, Char>>
            val won = if (reward.goal == RewardGoal.DAYS) {
                list = days + if (todayWon) listOf(today to 'W') else emptyList()
                Replay(days, reward.since, todayWon && today >= reward.since, reward.strict).won
            } else {
                list = when (reward.goal) {
                    RewardGoal.WORD -> dailyDays(prefs, reward.since) { "$it/${reward.wordId}" in prefs.wordDone }
                    RewardGoal.NIGHT -> dailyDays(prefs, reward.since) { it in prefs.nightDoneDays }
                    else -> morningDays(prefs, reward, mornings, today)
                }
                Replay(list, reward.since, false, reward.strict).won
            }
            val left = reward.days - won
            val rate = pace(list, from14, reward.since)
            val eta = if (!reward.earned && left > 0 && rate > 0) now + (left / rate * 86_400_000L).toLong() else null
            if (!reward.earned && won >= reward.days) {
                changed = true
                val earned = reward.copy(earnedOn = today, enjoyed = false)
                newlyEarned?.add(earned)
                RewardProgress(earned, won)
            } else RewardProgress(reward, won, eta)
        }
        if (changed) save(prefs, result.map { it.reward })
        return result
    }

    /** The reward in progress closest to being reached. */
    fun next(prefs: PlusPrefs): RewardProgress? =
        progress(prefs).filter { !it.reward.enjoyed }.minByOrNull { it.left }

    // ---- Evening check ----

    private fun fireIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, RC_FIRE, Intent(context, KeyDayReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Every evening: rewards just earned, and a heads-up on a key day not won yet. */
    fun schedule(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        val at = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, EVENING_MINUTE / 60)
            set(Calendar.MINUTE, EVENING_MINUTE % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fireIntent(context))
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fireIntent(context))
        }
    }

    private fun channel(context: Context): NotificationManager {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Día clave y premios", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Cuando ayer se escapó y hoy decide, y cuando consigues un premio."
            }
        )
        return manager
    }

    fun evening(context: Context) {
        val prefs = PlusPrefs(context)
        // Already in bed: a fanfare can wait. What was earned is still there tomorrow evening.
        if (com.sweak.qralarm.plus.routine.NightRoutine.resting(prefs)) return
        // Every reward earned and not yet celebrated: also the ones marked during the day by
        // [progress] (the home card, the good-morning screen…), which never got their moment.
        val all = progress(prefs).map { it.reward }
        val recent = DayPlans.dayKey(prefs, -3)
        val earned = all.filter { r ->
            r.earned && !r.enjoyed && "${r.id}/${r.since}" !in prefs.rewardRevealed && (r.earnedOn ?: "") >= recent
        }
        if (earned.isNotEmpty()) prefs.rewardRevealed = prefs.rewardRevealed + earned.map { "${it.id}/${it.since}" }
        var shown = false
        // Half-way there: a first look at the photo, once per reward (and per round of it).
        if (earned.isEmpty()) {
            progress(prefs).firstOrNull { p ->
                !p.reward.earned && p.reward.days >= 4 && p.won * 2 >= p.reward.days && "${p.reward.id}/${p.reward.since}" !in prefs.rewardHalfShown
            }?.let { half ->
                prefs.rewardHalfShown = prefs.rewardHalfShown + "${half.reward.id}/${half.reward.since}"
                RewardRevealActivity.show(context, half.reward, half = half.won)
                shown = true
            }
        }
        if (earned.isNotEmpty()) shown = true
        if (earned.size == 1) {
            // One reward: its own moment, with the photo uncovering itself and a fanfare.
            RewardRevealActivity.show(context, earned.first())
        } else if (earned.isNotEmpty()) {
            channel(context)
            val title = if (earned.size == 1) "¡Premio conseguido!" else "¡${earned.size} premios conseguidos!"
            val text = earned.joinToString(" · ") { it.text } + ". Te lo has ganado: dátelo."
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qralarm)
                .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
            val screen = ReminderActivity.intent(
                context, ReminderActivity.KIND_KEY_DAY, CHANNEL_ID, NOTIFICATION_ID + 1, title, text,
                primary = ReminderActivity.Answer("Ver mis premios", ReminderActivity.open("rewards")),
                close = "Genial"
            )
            AlarmLike.show(context, NOTIFICATION_ID + 1, builder, screen, RC_EARNED, canRepeat = false)
        }

        // One alarm-like moment a night: a second one would replace the first at once.
        if (shown) return
        val today = DayPlans.dayKey(prefs, 0)
        surpriseToday(prefs)?.takeIf { prefs.surpriseShownDay != today }?.let { surprise ->
            prefs.surpriseShownDay = today
            channel(context)
            val title = "¡Sorpresa! Hoy te has ganado…"
            val text = "$surprise. Día ganado: dátelo hoy."
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qralarm)
                .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
            val screen = ReminderActivity.intent(
                context, ReminderActivity.KIND_KEY_DAY, CHANNEL_ID, NOTIFICATION_ID + 3, title, text,
                primary = ReminderActivity.Answer("Ver mis premios", ReminderActivity.open("rewards")),
                close = "¡A disfrutarla!"
            )
            AlarmLike.show(context, NOTIFICATION_ID + 3, builder, screen, RC_EARNED + 2, canRepeat = false)
            return
        }
        val run = status(prefs)
        val near = progress(prefs).firstOrNull { !it.reward.earned && it.left == 1 && it.reward.goal == RewardGoal.DAYS }
        if (near != null && !run.todayWon && !run.keyDay) {
            channel(context)
            val title = "Hoy puedes conseguir «${near.reward.text}»"
            val text = "Te falta un día ganado. Gana hoy y es tuyo."
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qralarm)
                .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setTimeoutAfter(4 * 3_600_000L)
            val screen = ReminderActivity.intent(
                context, ReminderActivity.KIND_KEY_DAY, CHANNEL_ID, NOTIFICATION_ID + 2, title, text,
                primary = ReminderActivity.Answer("Ganar el día", ReminderActivity.open("wins")),
                close = "Luego"
            )
            AlarmLike.show(context, NOTIFICATION_ID + 2, builder, screen, RC_EARNED + 1, canRepeat = false)
        }
        if (run.keyDay && !run.todayWon) {
            channel(context)
            val today = Wins.forDay(prefs, DayPlans.dayKey(prefs, 0))
            val needed = today.needed.coerceAtLeast(1)
            val title = "Hoy es día clave"
            val prize = next(prefs)?.reward?.text?.let { " y seguir hacia «$it»" }.orEmpty()
            val text = "Ayer se escapó, y no pasa nada. Lo que cuenta es no fallar dos seguidos: " +
                "te ${if (needed == 1) "falta 1 victoria" else "faltan $needed victorias"} para ganar hoy" +
                (if (run.won > 0) ", mantener tus ${run.won} días" else "") + prize + "."
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qralarm)
                .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setTimeoutAfter(4 * 3_600_000L)
            val screen = ReminderActivity.intent(
                context, ReminderActivity.KIND_KEY_DAY, CHANNEL_ID, NOTIFICATION_ID, title, text,
                primary = ReminderActivity.Answer("Ganar el día", ReminderActivity.open("wins")),
                close = "Luego"
            )
            AlarmLike.show(context, NOTIFICATION_ID, builder, screen, RC_ALERT, canRepeat = false)
        }
    }
}

class KeyDayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Rewards.evening(context)
        Rewards.schedule(context)
    }
}
