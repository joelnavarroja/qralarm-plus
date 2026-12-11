package com.sweak.qralarm.plus.stats

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.mind.Confetti
import com.sweak.qralarm.plus.mind.Soundscape
import com.sweak.qralarm.plus.ui.PlusActivity
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.RewardPhoto
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * A reward reached, as the moment it deserves: the photo uncovers itself, a fanfare, confetti,
 * the reason you wanted it and what it took. Then: give it to yourself.
 */
class RewardRevealActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val id = intent.getStringExtra(EXTRA_ID).orEmpty()
        val half = intent.getIntExtra(EXTRA_HALF, -1)
        val prefs = PlusPrefs(this)
        val reward = Rewards.load(prefs).firstOrNull { it.id == id } ?: return finish()
        if (savedInstanceState == null) Soundscape.fanfare()
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        setContent {
            PlusTheme {
                Reveal(
                    reward = reward,
                    half = half,
                    daysWon = runCatching { Rewards.dayStats(prefs).won }.getOrDefault(0),
                    onEnjoy = {
                        Rewards.enjoy(prefs, reward.id)
                        open("rewards")
                    },
                    onLater = { open("rewards") }
                )
            }
        }
    }

    private fun open(key: String) {
        startActivity(
            Intent(this, PlusActivity::class.java)
                .putExtra(PlusActivity.EXTRA_OPEN, key)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        finish()
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_HALF = "half"
        private const val NOTIFICATION_ID = 7_960
        private const val CHANNEL_ID = "plus_reward_reveal"

        fun intent(context: Context, reward: Reward, half: Int = -1): Intent =
            Intent(context, RewardRevealActivity::class.java)
                .putExtra(EXTRA_ID, reward.id)
                .putExtra(EXTRA_HALF, half)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** A reward was reached: its screen now (or as soon as the phone is looked at). */
        fun show(context: Context, reward: Reward, half: Int = -1) {
            val screen = intent(context, reward, half)
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                android.app.NotificationChannel(CHANNEL_ID, "Premio conseguido", NotificationManager.IMPORTANCE_HIGH)
            )
            val open = PendingIntent.getActivity(context, reward.id.hashCode(), screen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            runCatching {
                manager.notify(
                    NOTIFICATION_ID,
                    NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_qralarm)
                        .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
                        .setContentTitle(if (half >= 0) "¡Mitad del camino!" else "¡Lo has conseguido!")
                        .setContentText(if (half >= 0) "Ya puedes ver la mitad de «${reward.text}»." else "«${reward.text}» es tuyo. Toca para verlo.")
                        .setPriority(NotificationCompat.PRIORITY_MAX)
                        .setContentIntent(open)
                        .setFullScreenIntent(open, true)
                        .setAutoCancel(true)
                        .build()
                )
            }
            if (GuardService.isRunning()) runCatching { context.startActivity(screen) }
        }
    }
}

private val Gold = Color(0xFFFFC94D)

@Composable
private fun Reveal(reward: Reward, half: Int, daysWon: Int, onEnjoy: () -> Unit, onLater: () -> Unit) {
    val halfway = half >= 0
    val reveal = remember { Animatable(0f) }
    val title = remember { Animatable(0f) }
    val rest = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(300)
        reveal.animateTo(if (halfway) 0.5f else 1f, tween(3_200, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(900)
        title.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        rest.animateTo(1f, tween(1_200))
    }
    val since = remember(reward.since) {
        runCatching {
            SimpleDateFormat("d 'de' MMMM", Locale("es", "ES")).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(reward.since)!!)
        }.getOrDefault(reward.since)
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            if (reward.photo.isNotBlank()) {
                RewardPhoto(reward.photo, reveal.value, Modifier.fillMaxWidth().height(300.dp).scale(0.92f + 0.08f * reveal.value), rounded = 28)
            }
            Text(
                if (halfway) "¡MITAD DEL CAMINO!" else "¡ES TUYO!",
                fontSize = 44.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Gold,
                modifier = Modifier.scale(0.6f + 0.4f * title.value).alpha(title.value)
            )
            Text(
                reward.text,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(title.value)
            )
            Column(Modifier.alpha(rest.value), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (halfway) "Llevas $half de ${reward.days} ${reward.unit} desde el $since. Ya ves la mitad: la otra mitad es tuya si sigues así."
                    else "Te lo prometiste el $since. ${reward.days} ${reward.unit} después, lo has cumplido." +
                        if (daysWon > reward.days) " Ya llevas $daysWon días ganados en total." else "",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                if (reward.why.isNotBlank()) {
                    Text(
                        "Lo querías porque: «${reward.why}»",
                        style = MaterialTheme.typography.titleMedium,
                        fontStyle = FontStyle.Italic,
                        textAlign = TextAlign.Center,
                        color = Gold
                    )
                }
                Text(
                    "Esto lo has hecho tú, día a día. Acuérdate de cómo se siente: es lo que te espera la próxima vez.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                if (halfway) Button(
                    onClick = onLater,
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color(0xFF2A1A00)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().height(60.dp)
                ) { Text("A por la otra mitad", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                else Button(
                    onClick = onEnjoy,
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color(0xFF2A1A00)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().height(60.dp)
                ) { Text(if (reward.amount > 0) "Me lo doy · ${reward.amount} €" else "Me lo doy", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                if (!halfway) TextButton(onClick = onLater) { Text("Más adelante") }
            }
        }
        Confetti(Modifier.fillMaxSize())
    }
}
