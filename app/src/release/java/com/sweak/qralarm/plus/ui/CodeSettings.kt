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

private const val NEW = "new"
private const val LOOK_UP = "look_up"
private const val VERIFY = "verify"

/** Shared by alarm, routine, water, travel and unlock settings. Registration completes before use. */
@Composable
internal fun CodePicker(
    onClose: () -> Unit,
    excluded: Set<String> = emptySet(),
    onPick: ((SavedCode) -> Unit)? = null
) {
    val context = LocalContext.current
    val jobs = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    // What the scanner is open for: a new code, to look one up, or to try the one just saved.
    var purpose by rememberSaveable { mutableStateOf(NEW) }
    var looked by rememberSaveable { mutableStateOf<String?>(null) }
    var savedValue by rememberSaveable { mutableStateOf<String?>(null) }
    fun finishSaved() {
        val item = SavedCode(savedValue ?: return, name)
        savedValue = null
        // One that is in the chain already was only being named.
        if (onPick != null && item.value !in excluded) onPick(item) else { code = null; editing = false }
    }
    fun back() {
        if (savedValue != null) finishSaved()
        else if (looked != null) looked = null
        else if (code == null) onClose() else {
            code = null
            editing = false
            error = false
        }
    }
    fun edit(item: SavedCode) {
        editing = true
        name = item.name
        code = item.value
        error = false
    }
    val codes by produceState<List<SavedCode>?>(null, revision) {
        value = runCatching { CodeBook.list(context) }.getOrElse { error = true; emptyList() }
    }
    val scan = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { value ->
        if (value != null && purpose == VERIFY) {
            Toast.makeText(context, "Se lee bien. «$name» está listo.", Toast.LENGTH_SHORT).show()
            finishSaved()
        } else if (value != null && purpose == LOOK_UP) looked = value
        else if (value != null) {
            val existing = codes?.find { it.value == value }
            when {
                value in excluded -> Toast.makeText(context, "Ese código ya está en la cadena", Toast.LENGTH_SHORT).show()
                existing != null && onPick != null && existing.name.isNotBlank() -> onPick(existing)
                existing != null && onPick == null -> edit(existing)
                else -> { code = value; name = "" }
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) back() },
        title = { Text(if (savedValue != null) "Guardado" else if (looked != null) "Comprobar un código" else if (code == null) "Mis códigos" else if (editing) "Cambiar nombre" else "Nombre del código") },
        text = {
            Column {
                if (error) Text("No se pudo acceder a los códigos. Vuelve a intentarlo.", color = ErrorText)
                val found = looked?.let { value -> codes?.find { it.value == value } }
                if (savedValue != null) {
                    Text(if (PlusPrefs(context).travelling) "«$name» ya está guardado." else "«$name» ya está guardado. Escanéalo otra vez para asegurarte de que se lee bien donde lo vas a usar.")
                } else if (looked != null) {
                    Text(
                        when {
                            found == null -> "Este código no está guardado."
                            found.name.isBlank() -> "Está guardado, pero sin nombre (${found.label})."
                            else -> "Está guardado como «${found.name}»."
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                } else if (code != null) {
                    OutlinedTextField(
                        name, { name = it.take(35) }, singleLine = true,
                        placeholder = { Text("Ej. Café de la cocina") },
                        label = { Text("Nombre") }, enabled = !busy
                    )
                    Text("Lo tendrás disponible en toda la app.", style = MaterialTheme.typography.bodySmall)
                } else {
                    OutlinedButton(
                        onClick = { purpose = NEW; scan.launch(null to "Escanea un QR o código de barras") },
                        enabled = codes != null, modifier = Modifier.fillMaxWidth()
                    ) { Text("Escanear uno nuevo") }
                    OutlinedButton(
                        onClick = { purpose = LOOK_UP; scan.launch(null to "Escanea el código que quieres comprobar") },
                        enabled = codes != null, modifier = Modifier.fillMaxWidth()
                    ) { Text("Comprobar si está guardado") }
                    if (codes == null) CircularProgressIndicator()
                    else if (codes.orEmpty().isEmpty()) Text("Aquí aparecerán tus códigos guardados.")
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(codes.orEmpty(), key = { it.value }) { saved ->
                            val used = saved.value in excluded
                            Row(Modifier.fillMaxWidth().clickable(enabled = !used) {
                                if (onPick == null) edit(saved)
                                // No name yet: it is asked for before using it.
                                else if (saved.name.isBlank()) { code = saved.value; name = "" }
                                else onPick(saved)
                            }
                                .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(saved.label, color = if (used) muted() else LocalContentColor.current)
                                    Text(if (used) "En la cadena" else "···${saved.value.takeLast(4)}",
                                        style = MaterialTheme.typography.bodySmall, color = muted())
                                }
                                TextButton(onClick = { edit(saved) }) {
                                    Text(if (saved.name.isBlank()) "Nombrar" else "Renombrar")
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            val value = code
            val lookedUp = looked
            if (savedValue != null) {
                // On a trip the scanner takes the travel code instead: it would prove nothing.
                if (!PlusPrefs(context).travelling) TextButton(onClick = {
                    purpose = VERIFY
                    scan.launch(savedValue to "Escanea «$name» para comprobarlo")
                }) { Text("Comprobar ahora") }
            } else if (lookedUp != null) {
                val found = codes?.find { it.value == lookedUp }
                if (found?.name.isNullOrBlank()) TextButton(onClick = {
                    looked = null
                    code = lookedUp
                    name = ""
                    editing = false
                }) { Text(if (found == null) "Guardarlo" else "Ponerle nombre") }
                else if (onPick != null && lookedUp !in excluded) TextButton(onClick = { found?.let(onPick) }) { Text("Usar este") }
            } else if (value != null) {
                TextButton(enabled = !busy && name.isNotBlank(), onClick = {
                    busy = true
                    val item = SavedCode(value, name.trim())
                    jobs.launch {
                        val ok = runCatching {
                            check(!BackupCode.matches(PlusPrefs(context), value))
                            Upstream.renameCode(context, value, item.name)
                            // Read back from storage: said to be saved only once it is really there.
                            check(CodeBook.list(context).any { it.value == value && it.name == item.name })
                        }.isSuccess
                        busy = false
                        if (!ok) error = true
                        else if (editing) {
                            revision++
                            back()
                        } else {
                            revision++
                            name = item.name
                            savedValue = value
                        }
                    }
                }) { Text(if (editing || onPick == null) "Guardar" else "Guardar y usar") }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { back() }) {
            Text(if (savedValue != null) (if (PlusPrefs(context).travelling) "Listo" else "Ahora no") else if (looked != null) "Volver" else if (code == null) "Cerrar" else "Cancelar")
        } }
    )
}

@Composable
private fun names(): Map<String, String> {
    val context = LocalContext.current
    val codes by remember(context) { Upstream.codeNames(context) }.collectAsState(initial = emptyList())
    return remember(codes) { codes.associate { it.value to it.name.orEmpty() } }
}

@Composable
internal fun savedLabel(value: String) = SavedCode(value, names()[value].orEmpty()).label

@Composable
internal fun MyCodes() {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Mis códigos · Guardar, comprobar o renombrar")
    }
    if (open) CodePicker(onClose = { open = false })
}

@Composable
internal fun TravelSetting(scope: ModuleScope) {
    val prefs = scope.prefs
    val editable = !scope.alarmLocked && !scope.locked
    var choose by rememberSaveable { mutableStateOf(false) }
    val active = prefs.travelling
    val code = prefs.travelCode
    val label = code?.let { savedLabel(it) }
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
    val names = names()
    val chain = if (alarm.isUsingCode) alarm.requiredCodes.map { SavedCode(it.value, names[it.value] ?: it.name.orEmpty()) }
        else emptyList()
    val test = rememberLauncherForActivityResult(CodeScanActivity.AlarmContract(test = true)) { result ->
        if (result != null) Toast.makeText(scope.context, "Prueba completada. Los códigos funcionan.", Toast.LENGTH_SHORT).show()
    }
    var target by rememberSaveable(id) { mutableStateOf<Int?>(null) }
    val enabled = editable && !scope.prefs.travelling && !alarm.isAlarmRunning
    SettingsGroup("Códigos para apagarla") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(when {
                scope.prefs.travelling -> "Modo viaje activo. Esta configuración de casa se conserva."
                chain.size > 1 -> "Se necesitan los ${chain.size} códigos en orden. La alarma se apaga con el último."
                chain.size == 1 -> "Solo hay un código. Añade otro para exigir ambos."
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
                enabled = editable,
                onClick = {
                    test.launch(com.sweak.qralarm.core.domain.alarm.CodePolicy.travelOverride()
                        ?: com.sweak.qralarm.core.domain.alarm.ScanSequence(chain.map { it.value }, chain.map { it.label }))
                },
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
