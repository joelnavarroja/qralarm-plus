package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.vision.VisionAi
import com.sweak.qralarm.plus.wake.WakeTrial

@Composable
internal fun TrialSettings(scope: ModuleScope) {
    val prefs = scope.prefs
    val start = prefs.trialStarted
    val active = WakeTrial.active(prefs)
    val canChange = !scope.alarmLocked && !prefs.isWakeCheckPending()
    val hasKey = remember(scope.version) {
        runCatching { VisionAi.key(scope.context, VisionAi.Provider.OPENAI) }.getOrNull() != null
    }
    SettingsGroup("Prueba de 7 días · seguir en pie") {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Durante una semana te preguntaré a los 4 min de apagar la alarma o terminar los retos. " +
                "Si acabas de avanzar en la rutina, ya cuenta. Al terminar recuperas tu intervalo habitual.",
                style = MaterialTheme.typography.bodyMedium)
            if (start > 0) {
                val end = WakeTrial.end(start, prefs.trialStopped)
                val log = remember(scope.version) { WakeLog.load(prefs) }
                val trial = WakeTrial.summary(log, start, end, prefs.clockOffset)
                val before = WakeTrial.summary(log, WakeTrial.offset(start, -7), start, prefs.clockOffset)
                val date = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(end))
                Text(if (active) "Activa hasta el $date" else "Finalizada el $date", style = MaterialTheme.typography.titleMedium)
                Text("Volvió a sonar tras apagarla · ${trial.rerings}/${trial.mornings} mañanas. " +
                    "7 días anteriores · ${before.rerings}/${before.mornings}.")
                Text("Hasta empezar la rutina · " +
                    (trial.median?.let { "${WakeLog.timeLabel(it)} de mediana (${trial.routineSeconds.size} inicios)" } ?: "sin inicios registrados"))
                Text("Avisos respondidos · ${trial.responses}/${trial.checks} mañanas. " +
                    "Incidencias técnicas · ${trial.technical}.", color = muted(), style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(enabled = canChange, onClick = {
                if (!prefs.isAlarmLocked() && !prefs.isWakeCheckPending()) {
                    if (active) prefs.trialStopped = prefs.trustedNow() else WakeTrial.start(prefs)
                    scope.refresh()
                }
            }) { Text(if (active) "Terminar la prueba" else "Empezar 7 días") }
            if (!canChange) Text("Disponible fuera de la protección y de una comprobación en curso.", color = muted())
        }
        RowDivider()
        SwitchSetting("Foto opcional de las zapatillas", prefs.trialPhoto, canChange && (hasKey || prefs.trialPhoto),
            if (hasKey) "Solo durante la prueba. Revisa la foto antes de enviarla a OpenAI Decisions con tu clave. " +
                "Siempre puedes confirmar localmente, sin foto ni conexión."
            else "Si quieres usar Decisions, configura tu clave de OpenAI en Retos. La prueba funciona sin ella."
        ) { prefs.trialPhoto = it; scope.refresh() }
    }
}
