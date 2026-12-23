package com.sweak.qralarm.plus.focus

import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontStyle
import com.sweak.qralarm.plus.mind.Quotes
import com.sweak.qralarm.plus.mind.Quote
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.ui.CalmMoment
import com.sweak.qralarm.plus.ui.CalmQuote
import com.sweak.qralarm.plus.ui.CalmText
import com.sweak.qralarm.plus.ui.CalmTitle
import com.sweak.qralarm.plus.ui.Halo
import com.sweak.qralarm.plus.ui.MainChoice
import com.sweak.qralarm.plus.ui.PlusTheme
import com.sweak.qralarm.plus.ui.QuietChoice
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.SelfImprovement
import com.sweak.qralarm.plus.ui.dialogButtonColors
import kotlinx.coroutines.delay
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.scan.CodeScanActivity

/** Shown instead of a blocked app: go back to the home screen, or scan the code to use it a while. */
class BlockActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent {
            PlusTheme {
                Surface(color = androidx.compose.ui.graphics.Color.Transparent, modifier = Modifier.fillMaxSize()) {
                    BlockScreen(
                        blockedPackage = intent.getStringExtra(EXTRA_PACKAGE),
                        onLeave = { goHome() },
                        onUnlocked = { pkg -> openUnlocked(pkg) }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        GuardService.instance?.hideCover()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun openUnlocked(pkg: String?) {
        val launch = pkg?.let { packageManager.getLaunchIntentForPackage(it) }
        if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "package"
    }
}

@androidx.compose.runtime.Composable
private fun BlockScreen(blockedPackage: String?, onLeave: () -> Unit, onUnlocked: (String?) -> Unit) {
    val context = LocalContext.current
    val prefs = PlusPrefs(context)
    val appName = blockedPackage?.let { AppBlocker.label(context, it) } ?: "Esta app"
    val scan = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { code ->
        if (code != null) {
            AppBlocker.unlock(context)
            onUnlocked(blockedPackage)
        }
    }

    CalmMoment(
        choices = {
            MainChoice("Volver a lo mío", onClick = onLeave)
            if (prefs.unlockCode.isNotBlank()) Unlock(prefs) {
                scan.launch(prefs.unlockCode to "Escanea tu código para usarlo ${prefs.unlockMinutes} min")
            }
        }
    ) {
        Halo(if (AppBlocker.isNightBlock(prefs)) Icons.Rounded.Bedtime else Icons.Rounded.SelfImprovement)
        CalmTitle("$appName está en pausa")
        val until = remember { AppBlocker.blockEnd(prefs)?.asUntil() ?: "Por ahora" }
        val nudge = remember {
            when {
                Pomodoro.period(prefs, System.currentTimeMillis()) != null && prefs.activeBlocks().size == 1 -> {
                    val left = (Pomodoro.remainingMs(prefs) + 59_999) / 60_000
                    val task = prefs.focusTask.takeIf { it.isNotBlank() }?.let { "Vuelve a «$it»" } ?: "Vuelve a lo tuyo"
                    "Estás en un pomodoro: quedan $left min. $task; el descanso llega enseguida."
                }
                AppBlocker.isNightBlock(prefs) -> "Los que ganan mañana se acuestan hoy. Deja el móvil: tu descanso es parte del trabajo."
                prefs.activeBlocks().any { it.schedule.isRoutine } -> "Acaba la rutina primero: después tendrás el móvil para ti."
                else -> "Tú decides en qué va tu atención. Vuelve a lo tuyo y ciérralo."
            }
        }
        CalmText("$until. $nudge")
        val quote = remember { Quotes.pickIfOn(prefs, Quote.Tag.FOCUS, Quote.Tag.MIND, Quote.Tag.GROWTH) }
        if (quote != null) CalmQuote(quote)
    }
}

/** The way in with the code: possible, but slower than leaving. */
@androidx.compose.runtime.Composable
private fun Unlock(prefs: PlusPrefs, onScan: () -> Unit) {
    val left = remember { AppBlocker.unlocksLeft(prefs) }
    // A short wait: the craving often passes before the code can be scanned.
    var wait by remember { mutableIntStateOf(prefs.unlockWaitSeconds) }
    LaunchedEffect(Unit) {
        while (wait > 0) {
            delay(1_000)
            wait--
        }
    }
    if (left == 0) {
        CalmText("Ya has usado los ${prefs.unlocksPerNight} desbloqueos de este bloqueo.")
    } else {
        QuietChoice(
            if (wait > 0) "Podrás escanear el código en $wait s"
            else "Escanear el código · ${prefs.unlockMinutes} min" +
                (left?.let { if (it == 1) " · te queda 1" else " · te quedan $it" } ?: ""),
            enabled = wait == 0,
            onClick = onScan
        )
    }
    var lostHelp by remember { mutableStateOf(false) }
    val endReason = remember { AppBlocker.blockEnd(prefs)?.asReason() ?: "cuando acabe el bloqueo" }
    QuietChoice("¿Has perdido el código?", quiet = true) { lostHelp = true }
    if (lostHelp) {
        AlertDialog(
            onDismissRequest = { lostHelp = false },
            title = { Text("Si has perdido el código") },
            text = {
                Text(
                    "Mientras dura el bloqueo no se puede cambiar: si se pudiera, valdría cualquier código " +
                        "que tengas a mano. ${endReason.replaceFirstChar { it.uppercase() }} las apps vuelven a " +
                        "abrirse solas; entonces registra uno nuevo en Despertar › Bloquear apps › Código de " +
                        "desbloqueo. Mientras tanto, el teléfono y Despertar siguen funcionando."
                )
            },
            confirmButton = {
                TextButton(onClick = { lostHelp = false }, colors = dialogButtonColors()) { Text("Entendido") }
            }
        )
    }
}
