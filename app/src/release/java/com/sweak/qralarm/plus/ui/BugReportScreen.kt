package com.sweak.qralarm.plus.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.stats.MorningDiary
import com.sweak.qralarm.plus.update.Updater

/** Where reports go: the app's own GitHub issues. */
private const val ISSUES = "https://github.com/joelnavarroja/qralarm-plus/issues/new"

/**
 * «Reportar un fallo»: what happened, in your words, plus what helps to find it (version, phone,
 * the last things the alarm log saw). Sent as a GitHub issue, or copied to paste anywhere.
 */
@Composable
internal fun BugReportScreen(scope: ModuleScope) {
    val context = scope.context
    var what by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf("") }
    val (accent, onAccent) = plusAccent()

    fun report(): String = buildString {
        appendLine("**Qué pasa:** ${what.trim()}")
        if (steps.isNotBlank()) appendLine("\n**Cómo llegar a ello:** ${steps.trim()}")
        appendLine("\n---")
        appendLine("Versión: ${runCatching { Updater.installedVersionName(context) }.getOrDefault("?")}")
        appendLine("Móvil: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
        appendLine("Protección: ${runCatching { com.sweak.qralarm.plus.guard.GuardWatch.status(context) }.getOrDefault("?")}")
        val diary = MorningDiary.events(scope.prefs).takeLast(15)
        if (diary.isNotEmpty()) {
            appendLine("\nÚltimo registro de la alarma:")
            diary.forEach { appendLine("- " + MorningDiary.label(it)) }
        }
    }

    PlusScreenScaffold("Reportar un fallo", scope.back) {
        item {
            SettingsGroup("¿Qué ha fallado?") {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Cuéntalo como lo vivirías: qué hacías, qué esperabas y qué pasó. Se añaden solos la versión, el móvil y el último registro de la alarma.",
                        style = MaterialTheme.typography.bodySmall, color = muted()
                    )
                    OutlinedTextField(
                        value = what, onValueChange = { what = it.take(1_500) },
                        label = { Text("Qué pasa") }, minLines = 3, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = steps, onValueChange = { steps = it.take(1_000) },
                        label = { Text("Cómo llegar a ello (opcional)") }, minLines = 2, modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val title = what.trim().lineSequence().first().take(70)
                            val url = "$ISSUES?title=${Uri.encode("Fallo: $title")}&body=${Uri.encode(report().take(6_000))}"
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        },
                        enabled = what.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) { Text("Enviarlo (GitHub)") }
                    OutlinedButton(
                        onClick = {
                            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Fallo de Despertar", report()))
                            Toast.makeText(context, "Copiado: pégalo donde quieras", Toast.LENGTH_SHORT).show()
                        },
                        enabled = what.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Copiar el informe") }
                }
            }
        }
    }
}
