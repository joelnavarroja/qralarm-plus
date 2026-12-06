package com.sweak.qralarm.plus.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.routine.NightRoutine
import com.sweak.qralarm.plus.sleep.Bedtime
import com.sweak.qralarm.plus.update.Updater
import kotlinx.coroutines.launch

/* Screens of the simpler modules: a few settings each. */

@Composable
internal fun RingingScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val editable = !scope.locked
    PlusScreenScaffold("Mientras suena", scope.back) {
        if (scope.locked) item { LockedBanner() }
        item {
            SettingsGroup {
                SwitchSetting(
                    "No dejar salir de la alarma",
                    prefs.blockLeaveAlarm,
                    editable,
                    "Si abres otra app o vas al inicio, la alarma vuelve al frente."
                ) { prefs.blockLeaveAlarm = it; scope.refresh() }
                RowDivider()
                SwitchSetting(
                    "Cerrar el menú de apagado",
                    prefs.blockPowerMenu,
                    editable,
                    "También el panel de ajustes rápidos."
                ) { prefs.blockPowerMenu = it; scope.refresh() }
                RowDivider()
                SwitchSetting("No dejar bajar el volumen", prefs.blockVolumeDown, editable) {
                    prefs.blockVolumeDown = it; scope.refresh()
                }
                RowDivider()
                SwitchSetting(
                    "Volver a sonar tras reiniciar",
                    prefs.resumeAfterReboot,
                    editable,
                    "Si apagas el móvil mientras suena, sonará al encenderlo."
                ) { prefs.resumeAfterReboot = it; scope.refresh() }
            }
        }
        item {
            SettingsGroup("Seguridad") {
                ChoiceSetting(
                    "Liberar los bloqueos si suena más de",
                    listOf(30, 60, 90),
                    prefs.maxGuardMinutes,
                    { "$it min" },
                    editable
                ) { prefs.maxGuardMinutes = it; scope.refresh() }
            }
        }
        item { Note("Las llamadas de emergencia siempre funcionan.") }
    }
}

@Composable
internal fun WakeCheckScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    PlusScreenScaffold("¿Sigues despierto?", scope.back) {
        if (scope.locked) item { LockedBanner() }
        item {
            SettingsGroup {
                ChoiceSetting(
                    "Preguntar después de apagarla",
                    listOf(0, 3, 5, 10, 15),
                    prefs.wakeCheckMinutes,
                    { if (it == 0) "No" else "$it min" },
                    !scope.locked
                ) { prefs.wakeCheckMinutes = it; scope.refresh() }
            }
        }
        item {
            Note(
                "El móvil vibra y pregunta «¿Sigues despierto?». Si no lo tocas en 90 s, la alarma vuelve " +
                    "a sonar y hay que escanear el código otra vez. Si acabas de pulsar «Hecho» en la rutina, " +
                    "ya cuenta como despierto."
            )
        }
    }
}

@Composable
internal fun BedtimeScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    fun changed() {
        Bedtime.reschedule(scope.context, prefs.nextAlarmMillis)
        NightRoutine.reschedule(scope.context, prefs.nextAlarmMillis)
        scope.refresh()
    }
    PlusScreenScaffold("Hora de dormir", scope.back) {
        val next = prefs.nextAlarmMillis
        if (prefs.bedtimeEnabled && next > 0) {
            item {
                SettingsGroup {
                    Column(Modifier.padding(16.dp)) {
                        Text("Esta noche, a la cama a las", style = MaterialTheme.typography.bodyMedium, color = muted())
                        Text(
                            Bedtime.timeLabel(Bedtime.bedtimeFor(prefs, next)),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Alarma a las ${Bedtime.timeLabel(next)} · ${Bedtime.sleepLabel(prefs.sleepMinutes)} de sueño",
                            style = MaterialTheme.typography.bodyMedium,
                            color = muted()
                        )
                    }
                }
            }
        }
        item {
            SettingsGroup {
                SwitchSetting("Avisarme para ir a la cama", prefs.bedtimeEnabled) {
                    prefs.bedtimeEnabled = it; changed()
                }
                RowDivider()
                ChoiceSetting(
                    "Horas de sueño",
                    listOf(420, 450, 480, 510),
                    prefs.sleepMinutes,
                    { Bedtime.sleepLabel(it) },
                    prefs.bedtimeEnabled
                ) { prefs.sleepMinutes = it; changed() }
                RowDivider()
                ChoiceSetting(
                    "Primer aviso",
                    listOf(0, 15, 30, 45, 60),
                    prefs.bedtimeLeadMinutes,
                    { if (it == 0) "A la hora" else "$it min antes" },
                    prefs.bedtimeEnabled
                ) { prefs.bedtimeLeadMinutes = it; changed() }
            }
        }
        item { Note("Se cuenta hacia atrás desde tu próxima alarma, con 15 min para dormirte.") }
    }
}

@Composable
internal fun ProtectScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val editable = !scope.locked
    PlusScreenScaffold("Proteger la app", scope.back) {
        if (scope.locked) item { LockedBanner() }
        item {
            SettingsGroup {
                SwitchSetting(
                    "Proteger la app",
                    prefs.protectApp,
                    editable,
                    "Impide forzar la detención, desinstalarla o apagar la protección."
                ) { prefs.protectApp = it; scope.refresh() }
                RowDivider()
                ChoiceSetting(
                    "Desde cuándo",
                    listOf(0, 2, 4, 8, 12),
                    prefs.protectHoursBefore,
                    { if (it == 0) "Al sonar" else "$it h antes" },
                    editable && prefs.protectApp
                ) { prefs.protectHoursBefore = it; scope.refresh() }
            }
        }
        item {
            Note(
                "Así no puedes desactivarla de noche medio dormido. También se protege durante " +
                    "«¿Sigues despierto?» y los códigos de la rutina. Mientras está protegida no se puede " +
                    "cambiar la hora ni abrir las opciones de desarrollador, y si alguien apaga la " +
                    "protección, salta un aviso. Las horas de bloqueo de apps siempre están protegidas."
            )
        }
    }
}

@Composable
internal fun UpdatesScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val context = scope.context
    val coroutines = rememberCoroutineScope()
    var status by remember { mutableStateOf(prefs.lastUpdateStatus) }
    PlusScreenScaffold("Actualizaciones", scope.back) {
        item {
            SettingsGroup {
                Column(Modifier.padding(16.dp)) {
                    Text("Versión instalada", style = MaterialTheme.typography.bodyMedium, color = muted())
                    Text(
                        Updater.installedVersionName(context),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (status.isNotBlank()) {
                        Text(status, style = MaterialTheme.typography.bodySmall, color = muted())
                    }
                }
                RowDivider()
                SwitchSetting(
                    "Actualizar sola cada día",
                    prefs.autoUpdate,
                    description = "Nunca mientras suena ni en las 2 h antes de la alarma."
                ) { prefs.autoUpdate = it; scope.refresh() }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        status = "Buscando…"
                        coroutines.launch { status = Updater.checkAndInstall(context, manual = true) }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Buscar ahora") }
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${Updater.REPO}/releases"))
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Ver en GitHub") }
            }
        }
    }
}

@Composable
internal fun SetupScreen(scope: ModuleScope) {
    val context = scope.context
    val items = remember(scope.version) { setupItems.filter { it.visible(context) } }
    PlusScreenScaffold("Configuración inicial", scope.back) {
        item { Note("Se hace una vez. Si algo se desactiva, aquí lo verás en rojo.") }
        item {
            SettingsGroup {
                items.forEachIndexed { index, setup ->
                    if (index > 0) RowDivider()
                    ActionSetting(
                        title = setup.title,
                        description = setup.description,
                        action = setup.action,
                        ok = setup.ok(context, scope.prefs)
                    ) { setup.onAction(context, scope.prefs) }
                }
            }
        }
    }
}
