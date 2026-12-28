package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.focus.PauseGate
import java.util.Calendar

/** Settings of the pause before distracting apps: always editable (a block or the alarm has nothing to do with it). */
@Composable
internal fun PauseScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    var picking by remember { mutableStateOf(false) }
    val apps = remember(scope.version) { prefs.pausePkgs }

    val excluded = prefs.pauseExcluded
    val recent = remember(scope.version) {
        val start = Calendar.getInstance().apply {
            timeInMillis = PauseGate.startOfToday()
            add(Calendar.DAY_OF_YEAR, -6)
        }.timeInMillis
        PauseGate.entries(prefs).filter { it.at >= start }.groupBy { it.pkg }
    }
    val packages = remember(recent, apps, excluded) {
        (recent.keys + apps + excluded).sortedWith(compareBy<String> { it in excluded }
            .thenByDescending { recent[it]?.size ?: 0 }
            .thenBy { AppBlocker.cachedLabel(context, it) })
    }

    PlusScreenScaffold(title = "Pausa antes de abrir", onBack = scope.back) {
        if (!com.sweak.qralarm.plus.guard.GuardService.isRunning()) item { ProtectionStatus(scope) }
        item {
            SettingsGroup {
                SwitchSetting(
                    title = "Pausa antes de abrir",
                    checked = prefs.pauseEnabled,
                    description = "Fuera de los bloqueos: unos segundos para respirar y pensar para qué la abres. " +
                        "Si sigues, se abre libre un rato."
                ) { prefs.pauseEnabled = it; scope.refresh() }
                RowDivider()
                ValueSetting(
                    "Apps",
                    if (apps.isEmpty()) "Elegir" else "${apps.size}",
                    description = if (apps.isEmpty()) "Las que abres sin pensar (LinkedIn, Instagram…)."
                    else apps.joinToString(", ") { AppBlocker.cachedLabel(context, it) }
                ) { picking = true }
                RowDivider()
                val seconds = prefs.pauseSeconds
                StepperSetting(
                    title = "Duración de la pausa",
                    value = "$seconds s",
                    canDecrease = seconds > 5,
                    canIncrease = seconds < 30,
                    onDecrease = { prefs.pauseSeconds = seconds - 5; scope.refresh() },
                    onIncrease = { prefs.pauseSeconds = seconds + 5; scope.refresh() }
                )
                RowDivider()
                val grace = prefs.pauseGraceMinutes
                StepperSetting(
                    title = "Luego, libre durante",
                    value = "$grace min",
                    description = "Pasado ese rato, si sigues dentro, vuelve a preguntarte.",
                    canDecrease = grace > 5,
                    canIncrease = grace < 60,
                    onDecrease = { prefs.pauseGraceMinutes = grace - 5; scope.refresh() },
                    onIncrease = { prefs.pauseGraceMinutes = grace + 5; scope.refresh() }
                )
            }
        }
        item {
            val week = recent.values.flatten()
            SettingsGroup("Últimos 7 días") {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    Stat(week.count { !it.opened }.toString(), "veces no la abriste", Modifier.weight(1f))
                    Stat(week.count { it.opened }.toString(), "veces la abriste", Modifier.weight(1f))
                }
            }
        }
        item {
            Note("Pausas respondidas por app. «No pausar» también se aplica a los horarios que pausan el resto de apps. Los bloqueos y límites de tiempo se mantienen.")
        }
        items(packages, key = { it }) { pkg ->
            val history = recent[pkg].orEmpty()
            val exempt = pkg in excluded
            SettingsGroup {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(pkg, 32)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(AppBlocker.cachedLabel(context, pkg), fontWeight = FontWeight.SemiBold)
                        Text(if (exempt) "Sin pausas" else if (pkg in apps) "En tu lista" else "Fuera de tu lista",
                            style = MaterialTheme.typography.labelMedium, color = muted())
                        Text("${history.size} pausas · ${history.count { it.opened }} aperturas",
                            style = MaterialTheme.typography.bodySmall, color = muted())
                    }
                    TextButton(onClick = {
                        prefs.excludeFromPause(pkg, !exempt)
                        scope.refresh()
                    }) { Text(if (exempt) "Restaurar" else "No pausar") }
                }
            }
        }
    }

    if (picking) {
        AppPicker(
            selected = apps,
            fixed = emptySet(),
            title = "Apps con pausa",
            onDismiss = { picking = false },
            onSave = {
                prefs.pausePkgs = it
                if (it.isNotEmpty()) prefs.pauseEnabled = true
                picking = false
                scope.refresh()
            }
        )
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = muted())
    }
}
