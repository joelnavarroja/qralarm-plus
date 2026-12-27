package com.sweak.qralarm.plus.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.core.domain.alarm.Alarm
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.scan.BackupCode
import com.sweak.qralarm.plus.scan.CodeBook
import com.sweak.qralarm.plus.scan.CodeScanActivity
import com.sweak.qralarm.plus.scan.SavedCode
import com.sweak.qralarm.plus.Upstream
import kotlinx.coroutines.launch

/** Shared by alarm, routine, water, travel and unlock settings. Registration completes before use. */
@Composable
internal fun CodePicker(
    onClose: () -> Unit,
    excluded: Set<String> = emptySet(),
    onPick: (SavedCode) -> Unit
) {
    val context = LocalContext.current
    val jobs = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val codes by produceState<List<SavedCode>?>(null) {
        value = runCatching { CodeBook.list(context) }.getOrElse { error = true; emptyList() }
    }
    val scan = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { value ->
        if (value != null) {
            val existing = codes?.find { it.value == value }
            when {
                value in excluded -> Toast.makeText(context, "Ese código ya está en la cadena", Toast.LENGTH_SHORT).show()
                existing != null -> onPick(existing)
                else -> { code = value; name = "" }
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(if (code == null) "Mis códigos" else "Nombre del código") },
        text = {
            Column {
                if (error) Text("No se pudo acceder a los códigos. Vuelve a intentarlo.", color = ErrorText)
                if (code != null) {
                    OutlinedTextField(
                        name, { name = it.take(35) }, singleLine = true,
                        placeholder = { Text("Ej. Café de la cocina") },
                        label = { Text("Nombre") }, enabled = !busy
                    )
                    Text("Lo tendrás disponible en toda la app.", style = MaterialTheme.typography.bodySmall)
                } else {
                    OutlinedButton(
                        onClick = { scan.launch(null to "Escanea un QR o código de barras") },
                        enabled = codes != null, modifier = Modifier.fillMaxWidth()
                    ) { Text("Escanear uno nuevo") }
                    if (codes == null) CircularProgressIndicator()
                    else if (codes.orEmpty().isEmpty()) Text("Aquí aparecerán tus códigos guardados.")
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(codes.orEmpty(), key = { it.value }) { saved ->
                            val used = saved.value in excluded
                            Row(Modifier.fillMaxWidth().clickable(enabled = !used) { onPick(saved) }
                                .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(saved.label, color = if (used) muted() else LocalContentColor.current)
                                    Text(if (used) "En la cadena" else "···${saved.value.takeLast(4)}",
                                        style = MaterialTheme.typography.bodySmall, color = muted())
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            code?.let { value ->
                TextButton(enabled = !busy && name.isNotBlank(), onClick = {
                    busy = true
                    val item = SavedCode(value, name.trim())
                    jobs.launch {
                        val ok = runCatching {
                            check(!BackupCode.matches(PlusPrefs(context), value))
                            Upstream.rememberCode(context, value, item.name)
                        }.isSuccess
                        busy = false
                        if (ok) onPick(item) else error = true
                    }
                }) { Text("Guardar y usar") }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancelar") } }
    )
}

@Composable
internal fun TravelSetting(scope: ModuleScope) {
    val prefs = scope.prefs
    val editable = !scope.alarmLocked && !scope.locked
    var choose by rememberSaveable { mutableStateOf(false) }
    val active = prefs.travelling
    val code = prefs.travelCode
    val label by produceState<String?>(null, code) {
        if (code != null) value = Upstream.savedCodes(scope.context).find { it.second == code }?.first
    }
    SettingsGroup {
        SwitchSetting("Modo viaje", active, editable,
            when {
                !editable -> "Se puede cambiar fuera de los periodos de protección y bloqueo."
                active -> "Sustituye los códigos de casa en alarmas, rutinas, lavabo, bloqueos y enfoque. Desactívalo al volver."
                else -> "Fuera de casa puedes usar un único código local sin cambiar tus cadenas."
            }
        ) { if (!prefs.isLocked()) { prefs.travelling = it; scope.refresh() } }
        if (active) {
            RowDivider()
            ActionSetting("Durante el viaje", if (code == null) "Basta un QR o código de barras cualquiera en cada comprobación."
                else "Solo el código de viaje · " + (label ?: "···${code.takeLast(4)}"),
                "Elegir", ok = if (code != null) true else null, enabled = editable, doneAction = "Cambiar") { choose = true }
            if (code != null) TextButton(enabled = editable, onClick = {
                if (!prefs.isLocked()) { prefs.travelCode = null; scope.refresh() }
            }) { Text("Aceptar cualquier código") }
        }
    }
    if (choose && editable) CodePicker({ choose = false }) {
        choose = false
        if (!prefs.isLocked()) { prefs.travelCode = it.value; scope.refresh() }
    }
}

@Composable
internal fun AlarmCodes(scope: ModuleScope, alarm: Alarm, editable: Boolean, save: (List<SavedCode>) -> Unit) {
    val id = alarm.alarmId
    val chain = CodeBook.home(scope.prefs, id, alarm.assignedCode?.value.takeIf { alarm.isUsingCode }, alarm.assignedCode?.name)
    val test = rememberLauncherForActivityResult(CodeScanActivity.AlarmContract(test = true)) { result ->
        if (result != null) Toast.makeText(scope.context, "Prueba completada. Los códigos funcionan.", Toast.LENGTH_SHORT).show()
    }
    var target by rememberSaveable(id) { mutableStateOf<Int?>(null) }
    val enabled = editable && !scope.prefs.travelling && !alarm.isAlarmRunning
    SettingsGroup("Códigos para apagarla") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(when {
                scope.prefs.travelling -> "Modo viaje activo. Esta configuración de casa se conserva."
                chain.isNotEmpty() -> "Escanea todos en orden. La alarma se apaga al completar la cadena."
                alarm.isUsingCode -> "Ahora sirve cualquier código. Elige uno para empezar una cadena."
                else -> "Esta alarma se apaga sin código."
            }, color = muted(), style = MaterialTheme.typography.bodyMedium)
            if (!scope.prefs.travelling) chain.forEachIndexed { index, item ->
                Text("${index + 1}. ${item.label}", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    if (index > 0) TextButton(enabled = enabled, onClick = {
                        save(chain.toMutableList().apply { add(index - 1, removeAt(index)) })
                    }) { Text("Subir") }
                    TextButton(enabled = enabled, onClick = { target = index }) { Text("Cambiar") }
                    if (chain.size > 1) TextButton(enabled = enabled, onClick = {
                        save(chain.filterIndexed { i, _ -> i != index })
                    }) { Text("Quitar") }
                }
            }
            if (!scope.prefs.travelling) OutlinedButton(
                enabled = enabled, onClick = { target = chain.size }, modifier = Modifier.fillMaxWidth()
            ) { Text(if (chain.isEmpty()) "Elegir código" else "Añadir otro código") }
            if (alarm.isUsingCode && !alarm.isAlarmRunning) TextButton(
                onClick = { test.launch(CodeBook.route(scope.prefs, id, alarm.assignedCode?.value, alarm.assignedCode?.name)) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Probar sin que suene") }
        }
    }
    val index = target
    if (index != null && enabled && index in 0..chain.size) {
        CodePicker({ target = null }, chain.map { it.value }.toSet()) { next ->
            target = null
            save(chain.toMutableList().apply { if (index == size) add(next) else set(index, next) })
        }
    }
}
