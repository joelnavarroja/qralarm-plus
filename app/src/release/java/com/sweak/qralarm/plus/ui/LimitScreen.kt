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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.focus.AppLimit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Apps with a time limit. An app in its time or resting cannot be taken off the list (nor the
 * module switched off) until its rest is over; during a lock nothing can be loosened.
 */
@Composable
internal fun LimitScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    val locked = scope.locked
    var picking by remember { mutableStateOf(false) }
    val apps = remember(scope.version) { prefs.limitPkgs }
    val busy = remember(scope.version) { AppLimit.busy(prefs) }

    PlusScreenScaffold(title = "Tiempo por app", onBack = scope.back) {
        if (locked) item { LockedBanner() }
        item {
            SettingsGroup {
                SwitchSetting(
                    title = "Tiempo por app",
                    checked = prefs.limitEnabled,
                    enabled = !prefs.limitEnabled || (!locked && busy.isEmpty()),
                    description = "No se bloquean: al abrirlas te pregunta cuánto rato quieres. " +
                        "Cuando se acaba, la app se cierra y descansa un rato."
                ) { prefs.limitEnabled = it; scope.refresh() }
                RowDivider()
                ValueSetting(
                    "Apps",
                    if (apps.isEmpty()) "Elegir" else "${apps.size}",
                    description = if (apps.isEmpty()) "Las que no quieres bloquear pero se te van de las manos (YouTube, Instagram…)."
                    else apps.joinToString(", ") { AppBlocker.cachedLabel(context, it) }
                ) { picking = true }
                RowDivider()
                val rest = prefs.limitRestMinutes
                StepperSetting(
                    title = "Descanso al acabar",
                    value = "$rest min",
                    description = "Lo que la app queda cerrada cuando se acaba tu tiempo.",
                    canDecrease = rest > 5 && !locked,
                    canIncrease = rest < 120,
                    onDecrease = { prefs.limitRestMinutes = rest - 5; scope.refresh() },
                    onIncrease = { prefs.limitRestMinutes = rest + 5; scope.refresh() }
                )
            }
        }
        if (apps.isNotEmpty()) {
            item {
                val now = prefs.trustedNow()
                SettingsGroup("Hoy") {
                    apps.sortedByDescending { AppLimit.todayMillis(prefs, it) }.forEachIndexed { i, pkg ->
                        if (i > 0) RowDivider()
                        val session = AppLimit.session(prefs, pkg)
                        val status = when (AppLimit.state(prefs, pkg, now)) {
                            AppLimit.State.FREE -> "abierta hasta las ${clock(session!!.freeUntil - prefs.clockOffset)}"
                            AppLimit.State.REST -> "descansa hasta las ${clock(session!!.restUntil - prefs.clockOffset)}"
                            AppLimit.State.ASK -> "7 días: ${AppLimit.duration(AppLimit.weekTotal(prefs, pkg))}"
                        }
                        UsageRow(AppBlocker.cachedLabel(context, pkg), status, AppLimit.duration(AppLimit.todayMillis(prefs, pkg)))
                    }
                }
            }
        }
        item {
            Note(
                "Necesita el servicio de protección activo. Un minuto antes del final te avisa. " +
                    "Mientras una app está en su rato o descansando no se puede quitar de la lista."
            )
        }
    }

    if (picking) {
        AppPicker(
            selected = apps,
            fixed = if (locked) apps else apps intersect busy,
            title = "Apps con tiempo",
            onDismiss = { picking = false },
            onSave = {
                prefs.limitPkgs = it
                if (it.isNotEmpty()) prefs.limitEnabled = true
                picking = false
                scope.refresh()
            }
        )
    }
}

private fun clock(millis: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

@Composable
private fun UsageRow(label: String, status: String, today: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(status, style = MaterialTheme.typography.bodySmall, color = muted())
        }
        Text(today, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}
