package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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

/** Settings of the pause before distracting apps. Locked: it can be made stricter, never looser. */
@Composable
internal fun PauseScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    val locked = scope.locked
    var picking by remember { mutableStateOf(false) }
    val apps = remember(scope.version) { prefs.pausePkgs }

    PlusScreenScaffold(title = "Pausa antes de abrir", onBack = scope.back) {
        if (locked) item { LockedBanner() }
        item {
            SettingsGroup {
                SwitchSetting(
                    title = "Pausa antes de abrir",
                    checked = prefs.pauseEnabled,
                    enabled = !prefs.pauseEnabled || !locked,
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
                    canDecrease = seconds > 5 && !locked,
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
                    canIncrease = grace < 60 && !locked,
                    onDecrease = { prefs.pauseGraceMinutes = grace - 5; scope.refresh() },
                    onIncrease = { prefs.pauseGraceMinutes = grace + 5; scope.refresh() }
                )
            }
        }
        item {
            val week = remember(scope.version) {
                val start = Calendar.getInstance().apply { timeInMillis = PauseGate.startOfToday(); add(Calendar.DAY_OF_YEAR, -6) }.timeInMillis
                PauseGate.count(prefs, start)
            }
            SettingsGroup("Últimos 7 días") {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    Stat("${week.first}", "veces no la abriste", Modifier.weight(1f))
                    Stat("${week.second}", "veces la abriste", Modifier.weight(1f))
                }
            }
        }
        item {
            Note("Necesita el servicio de protección activo. Durante un bloqueo manda el bloqueo: estas apps ni se abren.")
        }
    }

    if (picking) {
        AppPicker(
            selected = apps,
            fixed = if (locked) apps else emptySet(),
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
