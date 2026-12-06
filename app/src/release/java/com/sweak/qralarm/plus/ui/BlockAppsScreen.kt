package com.sweak.qralarm.plus.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.scan.CodeScanActivity

private enum class BlockTime { START, END }

/** App blocking: when, what, and the code that unlocks it for a few minutes. */
@Composable
internal fun BlockAppsScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val context = scope.context
    val editable = !scope.locked
    val hasCode = prefs.unlockCode.isNotBlank()
    var pickingTime by remember { mutableStateOf<BlockTime?>(null) }
    var pickingApps by remember { mutableStateOf(false) }
    val registerCode = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { code ->
        if (code != null) {
            prefs.unlockCode = code
            Toast.makeText(context, "Código de desbloqueo guardado", Toast.LENGTH_SHORT).show()
            scope.refresh()
        }
    }

    PlusScreenScaffold("Bloquear apps", scope.back) {
        if (scope.locked) item { LockedBanner() }
        item {
            SettingsGroup {
                SwitchSetting(
                    "Bloquear apps",
                    prefs.blockEnabled,
                    editable && hasCode,
                    if (hasCode) "Abren una pantalla de pausa en lugar de la app."
                    else "Primero registra el código de desbloqueo (abajo)."
                ) { prefs.blockEnabled = it; scope.refresh() }
            }
        }
        item {
            SettingsGroup("Horario") {
                ValueSetting("Desde", AppBlocker.minuteLabel(prefs.blockStartMinute), editable) {
                    pickingTime = BlockTime.START
                }
                RowDivider()
                ValueSetting("Hasta", AppBlocker.minuteLabel(prefs.blockEndMinute), editable) {
                    pickingTime = BlockTime.END
                }
            }
        }
        item {
            SettingsGroup("Qué bloquear") {
                ChoiceSetting(
                    "Bloquear",
                    listOf(false, true),
                    prefs.blockAll,
                    { if (it) "Todo el móvil" else "Solo las apps elegidas" },
                    editable,
                    if (prefs.blockAll) "Quedan libres el teléfono, el teclado, la pantalla de inicio y esta app." else null
                ) { prefs.blockAll = it; scope.refresh() }
                if (!prefs.blockAll) {
                    RowDivider()
                    ValueSetting(
                        "Apps elegidas",
                        "${prefs.blockedPackages.size}",
                        editable,
                        prefs.blockedPackages.take(3).joinToString(", ") { AppBlocker.label(context, it) }
                            .ifBlank { "Ninguna todavía" }
                    ) { pickingApps = true }
                }
            }
        }
        item {
            SettingsGroup("Desbloqueo") {
                ActionSetting(
                    title = "Código de desbloqueo",
                    description = if (hasCode) "Guardado. Escanéalo para usar las apps un rato."
                    else "Cualquier QR o código de barras. Mejor uno que esté lejos de la cama.",
                    action = if (hasCode) "Cambiar" else "Registrar",
                    ok = hasCode,
                    enabled = editable
                ) { registerCode.launch(null to "Escanea el código que usarás para desbloquear") }
                RowDivider()
                ChoiceSetting(
                    "Al escanearlo, usarlas durante",
                    listOf(5, 10, 15, 30),
                    prefs.unlockMinutes,
                    { "$it min" },
                    editable
                ) { prefs.unlockMinutes = it; scope.refresh() }
                RowDivider()
                ChoiceSetting(
                    "Esperar antes de poder escanear",
                    listOf(0, 15, 30, 60),
                    prefs.unlockWaitSeconds,
                    { if (it == 0) "Nada" else "$it s" },
                    editable,
                    "El antojo suele pasar antes de que acabe la espera."
                ) { prefs.unlockWaitSeconds = it; scope.refresh() }
                RowDivider()
                ChoiceSetting(
                    "Desbloqueos por noche",
                    listOf(1, 2, 3, 0),
                    prefs.unlocksPerNight,
                    { if (it == 0) "Sin límite" else "$it" },
                    editable
                ) { prefs.unlocksPerNight = it; scope.refresh() }
            }
        }
        item {
            Note(
                "Sin atajos: durante estas horas no se puede apagar la protección ni cambiar la hora, " +
                    "la web de una app bloqueada (tiktok.com…) y sus versiones Lite también se bloquean, " +
                    "y la pantalla dividida o el vídeo flotante no sirven para colarla."
            )
        }
    }

    pickingTime?.let { target ->
        TimeDialog(
            initialMinute = if (target == BlockTime.START) prefs.blockStartMinute else prefs.blockEndMinute,
            onDismiss = { pickingTime = null },
            onSave = { minute ->
                if (target == BlockTime.START) prefs.blockStartMinute = minute else prefs.blockEndMinute = minute
                pickingTime = null
                scope.refresh()
            }
        )
    }

    if (pickingApps) {
        AppPicker(
            selected = prefs.blockedPackages,
            onDismiss = { pickingApps = false },
            onSave = { prefs.blockedPackages = it; pickingApps = false; scope.refresh() }
        )
    }
}

@Composable
private fun AppPicker(selected: Set<String>, onDismiss: () -> Unit, onSave: (Set<String>) -> Unit) {
    val context = LocalContext.current
    val apps = remember { AppBlocker.launchableApps(context) }
    var chosen by remember { mutableStateOf(selected) }
    var query by remember { mutableStateOf("") }
    // Chosen apps first, then the rest alphabetically.
    val shown = apps
        .filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
        .sortedBy { it.packageName !in selected }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Apps que bloquear (${chosen.size})") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Buscar") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(Modifier.height(380.dp).padding(top = 8.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        val isChosen = app.packageName in chosen
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    chosen = if (isChosen) chosen - app.packageName else chosen + app.packageName
                                }
                        ) {
                            Checkbox(
                                checked = isChosen,
                                onCheckedChange = { on ->
                                    chosen = if (on) chosen + app.packageName else chosen - app.packageName
                                }
                            )
                            Text(app.label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { onSave(chosen) }) { Text("Guardar") } },
        dismissButton = { TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") } }
    )
}
