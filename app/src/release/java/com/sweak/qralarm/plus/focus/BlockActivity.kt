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
import com.sweak.qralarm.plus.ui.PlusTheme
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("$appName está en pausa", fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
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
        Text(
            "$until. $nudge",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        val quote = remember { Quotes.pickIfOn(prefs, Quote.Tag.FOCUS, Quote.Tag.MIND, Quote.Tag.GROWTH) }
        if (quote != null) {
            Spacer(Modifier.height(28.dp))
            Text(
                "«${quote.text}»",
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(0.85f)
            )
            Text(
                "— ${quote.author}",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(0.65f).padding(top = 4.dp)
            )
        }
        Spacer(Modifier.height(40.dp))
        Button(onClick = onLeave, modifier = Modifier.fillMaxWidth().height(64.dp)) {
            Text("Dejarlo", fontSize = 22.sp)
        }
        Spacer(Modifier.height(12.dp))
        if (prefs.unlockCode.isNotBlank()) {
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
                Text(
                    "Ya has usado los ${prefs.unlocksPerNight} desbloqueos de este bloqueo.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            } else {
                OutlinedButton(
                    onClick = { scan.launch(prefs.unlockCode to "Escanea tu código para usarlo ${prefs.unlockMinutes} min") },
                    enabled = wait == 0,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (wait > 0) "Podrás escanear el código en $wait s"
                        else "Escanear el código para usarlo ${prefs.unlockMinutes} min"
                    )
                }
                if (left != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (left == 1) "Te queda 1 desbloqueo en este bloqueo" else "Te quedan $left desbloqueos en este bloqueo",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }
            }
            var lostHelp by remember { mutableStateOf(false) }
            val endReason = remember { AppBlocker.blockEnd(prefs)?.asReason() ?: "cuando acabe el bloqueo" }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { lostHelp = true }, colors = dialogButtonColors()) { Text("¿Has perdido el código?") }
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
    }
}
