package com.sweak.qralarm.plus.focus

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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.core.designsystem.theme.QRAlarmTheme
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.scan.CodeScanActivity

/** Shown instead of a blocked app: go back to the home screen, or scan the code to use it a while. */
class BlockActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent {
            QRAlarmTheme {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    BlockScreen(
                        blockedPackage = intent.getStringExtra(EXTRA_PACKAGE),
                        onLeave = { goHome() },
                        onUnlocked = { pkg -> openUnlocked(pkg) }
                    )
                }
            }
        }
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
        Text(
            "Hasta las ${AppBlocker.minuteLabel(prefs.blockEndMinute)}. ¿De verdad lo necesitas ahora, " +
                "o es cansancio? Mejor deja el móvil y vete a dormir.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(40.dp))
        Button(onClick = onLeave, modifier = Modifier.fillMaxWidth().height(64.dp)) {
            Text("Dejarlo", fontSize = 22.sp)
        }
        Spacer(Modifier.height(12.dp))
        if (prefs.unlockCode.isNotBlank()) {
            OutlinedButton(
                onClick = { scan.launch(prefs.unlockCode to "Escanea tu código para usarlo ${prefs.unlockMinutes} min") },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Escanear el código para usarlo ${prefs.unlockMinutes} min") }
        }
    }
}
