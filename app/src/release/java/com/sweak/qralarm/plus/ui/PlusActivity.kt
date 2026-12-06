package com.sweak.qralarm.plus.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.app.activity.MainActivity
import com.sweak.qralarm.core.designsystem.theme.QRAlarmTheme
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.routine.RoutineEngine
import com.sweak.qralarm.plus.routine.RoutineStep
import com.sweak.qralarm.plus.routine.RoutineStore
import com.sweak.qralarm.plus.routine.StepMode
import com.sweak.qralarm.plus.sleep.Bedtime
import com.sweak.qralarm.plus.stats.Morning
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.update.UpdateScheduler
import com.sweak.qralarm.plus.update.Updater
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Settings of Despertar Plus: setup checklist, guards, routine editor and updates. */
class PlusActivity : ComponentActivity() {

    private val refresh: MutableIntState = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UpdateScheduler.ensureScheduled(this)
        setContent {
            QRAlarmTheme {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    PlusScreen(refreshKey = refresh.intValue)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh.intValue++
    }
}

@Composable
private fun PlusScreen(refreshKey: Int) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) } // bump to redraw after a change
    val key = refreshKey + tick
    fun changed() { tick++ }

    val locked = remember(key) { prefs.isInProtectionWindow() }
    val guardOn = remember(key) { GuardService.isRunning() }
    var steps by remember { mutableStateOf(RoutineStore.load(prefs)) }
    var editing by remember { mutableStateOf<Pair<Int, RoutineStep>?>(null) }
    var updateStatus by remember(key) { mutableStateOf(prefs.lastUpdateStatus) }
    val mornings = remember(key) { WakeLog.load(prefs) }

    fun bedtimeChanged() {
        Bedtime.reschedule(context, prefs.nextAlarmMillis)
        changed()
    }

    fun saveSteps(newSteps: List<RoutineStep>) {
        steps = newSteps
        RoutineStore.save(prefs, newSteps)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Despertar", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                if (guardOn) "Protección activa" else "Protección desactivada: actívala en «Configuración inicial»",
                color = if (guardOn) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
            )
            val next = prefs.nextAlarmMillis
            if (next > 0) {
                val format = DateFormat.getTimeInstance(DateFormat.SHORT)
                Text(
                    "Próxima alarma: ${format.format(Date(next))}" +
                        if (prefs.protectApp && prefs.protectHoursBefore > 0) {
                            " · protegida desde las ${format.format(Date(next - prefs.protectHoursBefore * 3_600_000L))}"
                        } else "",
                    style = MaterialTheme.typography.bodySmall
                )
                if (prefs.bedtimeEnabled) {
                    Text(
                        "A la cama a las ${Bedtime.timeLabel(Bedtime.bedtimeFor(prefs, next))} " +
                            "para dormir ${Bedtime.sleepLabel(prefs.sleepMinutes)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (locked) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Los bloqueos no se pueden cambiar ahora: estás en el horario protegido de la alarma.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // --- Mornings ----------------------------------------------------------------------
        item { MorningsCard(mornings) }

        // --- Setup -------------------------------------------------------------------------
        item { SectionTitle("Configuración inicial") }
        item {
            SetupRow(
                ok = guardOn,
                title = "Servicio de protección",
                detail = "Accesibilidad → Despertar · Protección → activar. Si sale en gris: " +
                    "Info de la app → menú ⋮ → «Permitir ajustes restringidos».",
                action = "Activar",
                onAction = { context.startActivity(GuardService.settingsIntent()) },
                secondary = "Info de la app",
                onSecondary = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    )
                }
            )
        }
        item {
            val ok = remember(key) {
                context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
            }
            SetupRow(
                ok = ok,
                title = "Batería sin restricciones",
                detail = "Para que Android no cierre la alarma ni la protección.",
                action = "Permitir",
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                        )
                    }
                }
            )
        }
        item {
            val ok = remember(key) { context.packageManager.canRequestPackageInstalls() }
            SetupRow(
                ok = ok,
                title = "Instalar actualizaciones",
                detail = "Permite que la app se actualice sola cada día.",
                action = "Permitir",
                onAction = {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    )
                }
            )
        }
        item {
            val count = remember(key) { prefs.powerMenuSignatures.size }
            SetupRow(
                ok = count > 0,
                title = "Menú de apagado",
                detail = if (count > 0) "Calibrado. Se cerrará mientras suene la alarma."
                else "Opcional: enseña a la app cómo es el menú de apagado de tu móvil. " +
                    "Pulsa «Calibrar» y abre el menú de apagado en los 30 s siguientes.",
                action = "Calibrar",
                onAction = {
                    if (!GuardService.isRunning()) {
                        Toast.makeText(context, "Activa primero el servicio de protección", Toast.LENGTH_LONG).show()
                    } else {
                        prefs.calibrateUntil = System.currentTimeMillis() + 30_000
                        Toast.makeText(context, "Abre ahora el menú de apagado", Toast.LENGTH_LONG).show()
                    }
                }
            )
        }
        item {
            SetupRow(
                ok = null,
                title = "Tus alarmas",
                detail = "Crea aquí la alarma con tu QR, sin aplazamientos. Si ya las tenías en QRAlarm: " +
                    "exporta una copia de seguridad allí e impórtala aquí, y desinstala la oficial.",
                action = "Abrir alarmas",
                onAction = { context.startActivity(Intent(context, MainActivity::class.java)) }
            )
        }

        // --- Guards while ringing ----------------------------------------------------------
        item { SectionTitle("Mientras suena la alarma") }
        item {
            Column {
                SwitchRow("No dejar salir de la pantalla de la alarma", prefs.blockLeaveAlarm, enabled = !locked) {
                    prefs.blockLeaveAlarm = it; changed()
                }
                SwitchRow("Cerrar el menú de apagado y el panel rápido", prefs.blockPowerMenu, enabled = !locked) {
                    prefs.blockPowerMenu = it; changed()
                }
                SwitchRow("No dejar bajar el volumen", prefs.blockVolumeDown, enabled = !locked) {
                    prefs.blockVolumeDown = it; changed()
                }
                SwitchRow("Volver a sonar si se apaga o reinicia el móvil", prefs.resumeAfterReboot, enabled = !locked) {
                    prefs.resumeAfterReboot = it; changed()
                }
                ChoiceRow(
                    title = "Liberar los bloqueos si suena más de",
                    options = listOf(30, 60, 90),
                    label = { "$it min" },
                    selected = prefs.maxGuardMinutes,
                    enabled = !locked
                ) { prefs.maxGuardMinutes = it; changed() }
                Text(
                    "Las llamadas de emergencia siempre están permitidas.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // --- After dismissing ---------------------------------------------------------------
        item { SectionTitle("Después de apagarla") }
        item {
            Column {
                ChoiceRow(
                    title = "Comprobar que sigo despierto a los",
                    options = listOf(0, 3, 5, 10, 15),
                    label = { if (it == 0) "No" else "$it min" },
                    selected = prefs.wakeCheckMinutes,
                    enabled = !locked
                ) { prefs.wakeCheckMinutes = it; changed() }
                Text(
                    "El móvil vibra y pregunta «¿Sigues despierto?». Si no pulsas en 90 s, la alarma " +
                        "vuelve a sonar y hay que escanear el código otra vez. Si acabas de pulsar " +
                        "«Hecho» en la rutina, cuenta como despierto.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // --- Bedtime -----------------------------------------------------------------------
        item { SectionTitle("Hora de dormir") }
        item {
            Column {
                SwitchRow("Avisarme para ir a la cama", prefs.bedtimeEnabled, enabled = true) {
                    prefs.bedtimeEnabled = it; bedtimeChanged()
                }
                ChoiceRow(
                    title = "Horas de sueño",
                    options = listOf(420, 450, 480, 510),
                    label = { Bedtime.sleepLabel(it) },
                    selected = prefs.sleepMinutes,
                    enabled = prefs.bedtimeEnabled
                ) { prefs.sleepMinutes = it; bedtimeChanged() }
                ChoiceRow(
                    title = "Primer aviso antes",
                    options = listOf(0, 15, 30, 45, 60),
                    label = { if (it == 0) "Solo a la hora" else "$it min" },
                    selected = prefs.bedtimeLeadMinutes,
                    enabled = prefs.bedtimeEnabled
                ) { prefs.bedtimeLeadMinutes = it; bedtimeChanged() }
                Text(
                    "Se calcula desde la próxima alarma. Cuenta unos 15 min para dormirte.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // --- App protection ----------------------------------------------------------------
        item { SectionTitle("Proteger la app") }
        item {
            Column {
                SwitchRow(
                    "Impedir forzar detención, desinstalar o desactivar la protección",
                    prefs.protectApp,
                    enabled = !locked
                ) { prefs.protectApp = it; changed() }
                ChoiceRow(
                    title = "Desde cuántas horas antes de la alarma",
                    options = listOf(0, 2, 4, 6, 8, 10, 12),
                    label = { if (it == 0) "Solo al sonar" else "$it h" },
                    selected = prefs.protectHoursBefore,
                    enabled = !locked && prefs.protectApp
                ) { prefs.protectHoursBefore = it; changed() }
            }
        }

        // --- Routine -----------------------------------------------------------------------
        item { SectionTitle("Rutina de mañana") }
        item {
            SwitchRow("Empezar la rutina al apagar la alarma", prefs.routineEnabled, enabled = true) {
                prefs.routineEnabled = it; changed()
            }
        }
        itemsIndexed(steps, key = { _, step -> step.id }) { index, step ->
            StepCard(
                index = index,
                step = step,
                canMoveUp = index > 0,
                canMoveDown = index < steps.lastIndex,
                onMoveUp = {
                    saveSteps(steps.toMutableList().apply { add(index - 1, removeAt(index)) })
                },
                onMoveDown = {
                    saveSteps(steps.toMutableList().apply { add(index + 1, removeAt(index)) })
                },
                onEdit = { editing = index to step },
                onDelete = { saveSteps(steps.toMutableList().apply { removeAt(index) }) }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    editing = steps.size to RoutineStep(title = "Nuevo paso", mode = StepMode.MANUAL, minutes = 5)
                }) { Text("Añadir paso") }
                Button(onClick = { RoutineEngine.start(context) }, enabled = steps.isNotEmpty()) {
                    Text("Probar rutina")
                }
            }
            TextButton(onClick = { saveSteps(RoutineStore.defaultSteps) }) {
                Text("Restablecer la rutina de ejemplo")
            }
        }

        // --- Updates -----------------------------------------------------------------------
        item { SectionTitle("Actualizaciones") }
        item {
            Column {
                Text("Versión instalada: ${remember { Updater.installedVersionName(context) }}")
                SwitchRow("Buscar e instalar actualizaciones cada día", prefs.autoUpdate, enabled = true) {
                    prefs.autoUpdate = it; changed()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = {
                        updateStatus = "Buscando…"
                        scope.launch { updateStatus = Updater.checkAndInstall(context, manual = true) }
                    }) { Text("Buscar ahora") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${Updater.REPO}/releases"))
                        )
                    }) { Text("Ver en GitHub") }
                }
                if (updateStatus.isNotBlank()) Text(updateStatus, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    editing?.let { (index, step) ->
        StepEditor(
            initial = step,
            onDismiss = { editing = null },
            onSave = { edited ->
                val list = steps.toMutableList()
                if (index < list.size) list[index] = edited else list.add(edited)
                saveSteps(list)
                editing = null
            }
        )
    }
}

@Composable
private fun MorningsCard(mornings: List<Morning>) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp)) {
            Text("Tus mañanas", style = MaterialTheme.typography.titleMedium)
            if (mornings.isEmpty()) {
                Text(
                    "Aquí verás cada mañana: cuánto tardas en levantarte, si aplazas y si haces la rutina.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
                return@Column
            }
            val streak = WakeLog.streak(mornings)
            val (clean, total) = WakeLog.cleanShare(mornings, days = 7)
            Text(
                "Racha: $streak ${if (streak == 1) "mañana" else "mañanas"} a la primera · " +
                    "últimos 7 días: $clean de $total",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(vertical = 4.dp)
            )
            val dayFormat = SimpleDateFormat("EEE d · HH:mm", Locale.getDefault())
            mornings.takeLast(7).asReversed().forEach { morning ->
                val parts = buildList {
                    add(morning.minutesToGetUp?.let { "en pie en $it min" } ?: "sin escanear")
                    add(if (morning.snoozes == 0) "sin aplazar" else "aplazada ${morning.snoozes}×")
                    if (morning.wakeChecksFailed > 0) add("volvió a sonar ${morning.wakeChecksFailed}×")
                    if (morning.routineDone) add("rutina ✓")
                }
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (morning.isClean) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                        contentDescription = if (morning.isClean) "A la primera" else "Con fallos",
                        tint = if (morning.isClean) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${dayFormat.format(Date(morning.ringAt))}: ${parts.joinToString(" · ")}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Column {
        Spacer(Modifier.height(8.dp))
        Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        HorizontalDivider(Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun SetupRow(
    ok: Boolean?,
    title: String,
    detail: String,
    action: String,
    onAction: () -> Unit,
    secondary: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ok != null) {
                    Icon(
                        if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                        contentDescription = if (ok) "Hecho" else "Pendiente",
                        tint = if (ok) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAction) { Text(action) }
                if (secondary != null && onSecondary != null) {
                    TextButton(onClick = onSecondary) { Text(secondary) }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun <T> ChoiceRow(
    title: String,
    options: List<T>,
    label: (T) -> String,
    selected: T,
    enabled: Boolean,
    onSelect: (T) -> Unit
) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(title)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(label(option)) },
                    enabled = enabled
                )
            }
        }
    }
}

@Composable
private fun StepCard(
    index: Int,
    step: RoutineStep,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${index + 1}. ${step.title}", style = MaterialTheme.typography.titleMedium)
                val parts = buildList {
                    add(if (step.mode == StepMode.TIMER) "${step.minutes} min" else "hasta pulsar Hecho")
                    if (step.mediaLink.isNotBlank()) add("con música")
                }
                Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onMoveUp, enabled = canMoveUp) { Icon(Icons.Filled.KeyboardArrowUp, "Subir") }
            IconButton(onClick = onMoveDown, enabled = canMoveDown) { Icon(Icons.Filled.KeyboardArrowDown, "Bajar") }
            IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Editar") }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Borrar") }
        }
    }
}

@Composable
private fun StepEditor(initial: RoutineStep, onDismiss: () -> Unit, onSave: (RoutineStep) -> Unit) {
    var title by remember { mutableStateOf(initial.title) }
    var instructions by remember { mutableStateOf(initial.instructions) }
    var mode by remember { mutableStateOf(initial.mode) }
    var minutes by remember { mutableStateOf(initial.minutes.coerceAtLeast(1).toString()) }
    var link by remember { mutableStateOf(initial.mediaLink) }
    var volume by remember { mutableStateOf(initial.volumePercent.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paso de la rutina") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nombre") }, singleLine = true)
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Qué hacer (opcional)") },
                    minLines = 2
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = mode == StepMode.TIMER, onClick = { mode = StepMode.TIMER }, label = { Text("Temporizador") })
                    FilterChip(selected = mode == StepMode.MANUAL, onClick = { mode = StepMode.MANUAL }, label = { Text("Hasta pulsar Hecho") })
                }
                if (mode == StepMode.TIMER) {
                    OutlinedTextField(
                        value = minutes,
                        onValueChange = { minutes = it.filter(Char::isDigit).take(3) },
                        label = { Text("Minutos") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    label = { Text("Enlace de música (opcional)") },
                    placeholder = { Text("https://open.spotify.com/playlist/…") },
                    singleLine = true
                )
                if (link.isNotBlank()) {
                    Text("Volumen de la música: ${volume.toInt()} %")
                    Slider(value = volume, onValueChange = { volume = it }, valueRange = 5f..100f)
                    Text(
                        "La música empieza sola y se pausa al acabar el paso.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initial.copy(
                            title = title.ifBlank { "Paso" },
                            instructions = instructions.trim(),
                            mode = mode,
                            minutes = minutes.toIntOrNull()?.coerceIn(1, 240) ?: 5,
                            mediaLink = link.trim(),
                            volumePercent = volume.toInt()
                        )
                    )
                }
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
