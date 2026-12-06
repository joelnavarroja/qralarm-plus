package com.sweak.qralarm.plus.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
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
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.routine.NightRoutine
import com.sweak.qralarm.plus.routine.RoutineKind
import com.sweak.qralarm.plus.scan.CodeScanActivity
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
    var morningSteps by remember { mutableStateOf(RoutineStore.load(prefs, RoutineKind.MORNING)) }
    var nightSteps by remember { mutableStateOf(RoutineStore.load(prefs, RoutineKind.NIGHT)) }
    var editing by remember { mutableStateOf<Triple<RoutineKind, Int, RoutineStep>?>(null) }
    var pickingApps by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf<TimeTarget?>(null) }
    val registerUnlockCode = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { code ->
        if (code != null) {
            prefs.unlockCode = code
            Toast.makeText(context, "Código de desbloqueo guardado", Toast.LENGTH_SHORT).show()
            tick++
        }
    }
    var updateStatus by remember(key) { mutableStateOf(prefs.lastUpdateStatus) }
    val mornings = remember(key) { WakeLog.load(prefs) }

    fun bedtimeChanged() {
        Bedtime.reschedule(context, prefs.nextAlarmMillis)
        NightRoutine.reschedule(context, prefs.nextAlarmMillis)
        changed()
    }

    fun stepsOf(kind: RoutineKind) = if (kind == RoutineKind.NIGHT) nightSteps else morningSteps

    fun saveSteps(kind: RoutineKind, newSteps: List<RoutineStep>) {
        if (kind == RoutineKind.NIGHT) nightSteps = newSteps else morningSteps = newSteps
        RoutineStore.save(prefs, newSteps, kind)
    }

    fun LazyListScope.routineSteps(kind: RoutineKind) {
        val steps = stepsOf(kind)
        itemsIndexed(steps, key = { _, step -> kind.key + step.id }) { index, step ->
            StepCard(
                index = index,
                step = step,
                kind = kind,
                canMoveUp = index > 0,
                canMoveDown = index < steps.lastIndex,
                onMoveUp = { saveSteps(kind, steps.toMutableList().apply { add(index - 1, removeAt(index)) }) },
                onMoveDown = { saveSteps(kind, steps.toMutableList().apply { add(index + 1, removeAt(index)) }) },
                onEdit = { editing = Triple(kind, index, step) },
                onDelete = { saveSteps(kind, steps.toMutableList().apply { removeAt(index) }) }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    editing = Triple(kind, steps.size, RoutineStep(title = "Nuevo paso", mode = StepMode.MANUAL, minutes = 5))
                }) { Text("Añadir paso") }
                Button(onClick = { RoutineEngine.start(context, kind) }, enabled = steps.isNotEmpty() && !prefs.routineActive) {
                    Text("Probar")
                }
            }
            TextButton(onClick = { saveSteps(kind, RoutineStore.defaults(kind)) }) {
                Text("Restablecer la rutina de ejemplo")
            }
        }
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
        item {
            MorningsCard(mornings) { morning, reason ->
                WakeLog.setReason(prefs, morning.ringAt, reason)
                changed()
            }
        }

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

        // --- Morning routine --------------------------------------------------------------
        item { SectionTitle("Rutina de mañana") }
        item {
            Column {
                SwitchRow("Empezar la rutina al apagar la alarma", prefs.routineEnabled, enabled = true) {
                    prefs.routineEnabled = it; changed()
                }
                Text(
                    "Para una cadena de códigos (baño → cocina → …) añade pasos «Escanear código»: " +
                        "si no lo escaneas a tiempo, la alarma vuelve a sonar.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        routineSteps(RoutineKind.MORNING)

        // --- Night routine ----------------------------------------------------------------
        item { SectionTitle("Rutina de noche") }
        item {
            Column {
                SwitchRow("Empezar la rutina de noche", prefs.nightRoutineEnabled, enabled = true) {
                    prefs.nightRoutineEnabled = it; bedtimeChanged()
                }
                ChoiceRow(
                    title = "Cuándo",
                    options = listOf(true, false),
                    label = { if (it) "Con el aviso de dormir" else "A una hora fija" },
                    selected = prefs.nightStartMinute < 0,
                    enabled = prefs.nightRoutineEnabled
                ) { auto ->
                    prefs.nightStartMinute = if (auto) -1 else 22 * 60 + 30
                    bedtimeChanged()
                }
                if (prefs.nightStartMinute >= 0) {
                    OutlinedButton(onClick = { pickingTime = TimeTarget.NIGHT }, enabled = prefs.nightRoutineEnabled) {
                        Text("A las ${AppBlocker.minuteLabel(prefs.nightStartMinute)}")
                    }
                }
                val nextNight = prefs.nightScheduledAt
                if (prefs.nightRoutineEnabled && nextNight > 0) {
                    Text("Próxima: ${Bedtime.timeLabel(nextNight)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        routineSteps(RoutineKind.NIGHT)

        // --- App blocking -------------------------------------------------------------------
        item { SectionTitle("Bloquear apps") }
        item {
            Column {
                val hasCode = prefs.unlockCode.isNotBlank()
                SwitchRow(
                    "Bloquear apps de ${AppBlocker.minuteLabel(prefs.blockStartMinute)} a ${AppBlocker.minuteLabel(prefs.blockEndMinute)}",
                    prefs.blockEnabled,
                    enabled = !locked && hasCode
                ) { prefs.blockEnabled = it; changed() }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickingTime = TimeTarget.BLOCK_START }, enabled = !locked) {
                        Text("Desde ${AppBlocker.minuteLabel(prefs.blockStartMinute)}")
                    }
                    OutlinedButton(onClick = { pickingTime = TimeTarget.BLOCK_END }, enabled = !locked) {
                        Text("Hasta ${AppBlocker.minuteLabel(prefs.blockEndMinute)}")
                    }
                }
                ChoiceRow(
                    title = "Qué bloquear",
                    options = listOf(false, true),
                    label = { if (it) "Todo el móvil" else "Solo las apps elegidas" },
                    selected = prefs.blockAll,
                    enabled = !locked
                ) { prefs.blockAll = it; changed() }
                if (!prefs.blockAll) {
                    OutlinedButton(onClick = { pickingApps = true }, enabled = !locked) {
                        Text("Elegir apps (${prefs.blockedPackages.size})")
                    }
                }
                ChoiceRow(
                    title = "Al escanear el código, usarlas durante",
                    options = listOf(5, 10, 15, 30),
                    label = { "$it min" },
                    selected = prefs.unlockMinutes,
                    enabled = !locked
                ) { prefs.unlockMinutes = it; changed() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (hasCode) "Código de desbloqueo guardado" else "Primero registra un código de desbloqueo",
                        modifier = Modifier.weight(1f),
                        color = if (hasCode) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                    )
                    OutlinedButton(
                        onClick = { registerUnlockCode.launch(null to "Escanea el código que usarás para desbloquear") },
                        enabled = !locked
                    ) { Text(if (hasCode) "Cambiar" else "Registrar") }
                }
                Text(
                    "«Todo el móvil» deja libres el teléfono, el teclado, la pantalla de inicio y esta app. " +
                        "Pon el código lejos de la cama (por ejemplo, junto al cargador fuera del cuarto).",
                    style = MaterialTheme.typography.bodySmall
                )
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

    editing?.let { (kind, index, step) ->
        StepEditor(
            initial = step,
            kind = kind,
            onDismiss = { editing = null },
            onSave = { edited ->
                val list = stepsOf(kind).toMutableList()
                if (index < list.size) list[index] = edited else list.add(edited)
                saveSteps(kind, list)
                editing = null
            }
        )
    }

    if (pickingApps) {
        AppPicker(
            selected = prefs.blockedPackages,
            onDismiss = { pickingApps = false },
            onSave = { prefs.blockedPackages = it; pickingApps = false; changed() }
        )
    }

    pickingTime?.let { target ->
        val initial = when (target) {
            TimeTarget.NIGHT -> prefs.nightStartMinute.coerceAtLeast(0)
            TimeTarget.BLOCK_START -> prefs.blockStartMinute
            TimeTarget.BLOCK_END -> prefs.blockEndMinute
        }
        TimeDialog(
            initialMinute = initial,
            onDismiss = { pickingTime = null },
            onSave = { minute ->
                when (target) {
                    TimeTarget.NIGHT -> { prefs.nightStartMinute = minute; bedtimeChanged() }
                    TimeTarget.BLOCK_START -> prefs.blockStartMinute = minute
                    TimeTarget.BLOCK_END -> prefs.blockEndMinute = minute
                }
                pickingTime = null
                changed()
            }
        )
    }
}

@Composable
private fun MorningsCard(mornings: List<Morning>, onReason: (Morning, String) -> Unit) {
    var asking by remember { mutableStateOf<Morning?>(null) }
    asking?.let { morning ->
        ReasonDialog(morning, onDismiss = { asking = null }) { reason ->
            onReason(morning, reason)
            asking = null
        }
    }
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
            val reasons = WakeLog.topReasons(mornings)
            if (reasons.isNotEmpty()) {
                Text(
                    "Lo que más falla (14 días): " + reasons.take(3).joinToString(", ") { "${it.first} ×${it.second}" },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            val dayFormat = SimpleDateFormat("EEE d · HH:mm", Locale.getDefault())
            mornings.takeLast(7).asReversed().forEach { morning ->
                val parts = buildList {
                    add(morning.minutesToGetUp?.let { "en pie en $it min" } ?: "sin escanear")
                    add(if (morning.snoozes == 0) "sin aplazar" else "aplazada ${morning.snoozes}×")
                    if (morning.wakeChecksFailed > 0) add("volvió a sonar ${morning.wakeChecksFailed}×")
                    if (morning.routineDone) add("rutina ✓")
                    if (morning.reason.isNotBlank()) add("motivo: ${morning.reason}")
                    else if (!morning.isClean) add("toca para apuntar por qué")
                }
                Row(
                    Modifier
                        .clickable(enabled = !morning.isClean) { asking = morning }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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

/** "Why did this morning go wrong?": a quick answer or my own words. */
@Composable
private fun ReasonDialog(morning: Morning, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(morning.reason) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Qué pasó esta mañana?") },
        text = {
            Column {
                WakeLog.REASONS.forEach { reason ->
                    FilterChip(
                        selected = text == reason,
                        onClick = { text = reason },
                        label = { Text(reason) }
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(60) },
                    label = { Text("U otro motivo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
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
    kind: RoutineKind,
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
                    when (step.mode) {
                        StepMode.TIMER -> add("${step.minutes} min")
                        StepMode.MANUAL -> add("hasta pulsar Hecho")
                        StepMode.SCAN -> {
                            add("escanear código")
                            if (step.code.isBlank()) add("sin código registrado")
                            else if (kind == RoutineKind.MORNING && step.minutes > 0) add("en ${step.minutes} min o vuelve a sonar")
                        }
                    }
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
private fun StepEditor(
    initial: RoutineStep,
    kind: RoutineKind,
    onDismiss: () -> Unit,
    onSave: (RoutineStep) -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var instructions by remember { mutableStateOf(initial.instructions) }
    var mode by remember { mutableStateOf(initial.mode) }
    var minutes by remember {
        mutableStateOf(
            (if (initial.mode == StepMode.SCAN) initial.minutes.coerceAtLeast(0) else initial.minutes.coerceAtLeast(1)).toString()
        )
    }
    var code by remember { mutableStateOf(initial.code) }
    val registerCode = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { scanned ->
        if (scanned != null) code = scanned
    }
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
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = mode == StepMode.TIMER, onClick = { mode = StepMode.TIMER }, label = { Text("Temporizador") })
                    FilterChip(selected = mode == StepMode.MANUAL, onClick = { mode = StepMode.MANUAL }, label = { Text("Hasta pulsar Hecho") })
                    FilterChip(selected = mode == StepMode.SCAN, onClick = { mode = StepMode.SCAN }, label = { Text("Escanear código") })
                }
                if (mode == StepMode.SCAN) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (code.isBlank()) "Sin código: registra el QR o código de barras de este sitio"
                            else "Código registrado",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = { registerCode.launch(null to "Escanea el código de este paso") }) {
                            Text(if (code.isBlank()) "Registrar" else "Cambiar")
                        }
                    }
                }
                if (mode == StepMode.TIMER || (mode == StepMode.SCAN && kind == RoutineKind.MORNING)) {
                    OutlinedTextField(
                        value = minutes,
                        onValueChange = { minutes = it.filter(Char::isDigit).take(3) },
                        label = {
                            Text(if (mode == StepMode.SCAN) "Minutos para escanearlo (0 = sin límite)" else "Minutos")
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    if (mode == StepMode.SCAN) {
                        Text(
                            "Si no lo escaneas a tiempo, la alarma vuelve a sonar y luego la rutina sigue aquí.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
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
                            minutes = if (mode == StepMode.SCAN) {
                                minutes.toIntOrNull()?.coerceIn(0, 240) ?: 0
                            } else {
                                minutes.toIntOrNull()?.coerceIn(1, 240) ?: 5
                            },
                            code = code,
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

private enum class TimeTarget { NIGHT, BLOCK_START, BLOCK_END }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initialMinute: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = initialMinute / 60, initialMinute = initialMinute % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onSave(state.hour * 60 + state.minute) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun AppPicker(selected: Set<String>, onDismiss: () -> Unit, onSave: (Set<String>) -> Unit) {
    val context = LocalContext.current
    val apps = remember { AppBlocker.launchableApps(context) }
    var chosen by remember { mutableStateOf(selected) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Apps que bloquear") },
        text = {
            LazyColumn(Modifier.height(420.dp)) {
                items(apps, key = { it.packageName }) { app ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = app.packageName in chosen,
                            onCheckedChange = { on ->
                                chosen = if (on) chosen + app.packageName else chosen - app.packageName
                            }
                        )
                        Text(app.label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(chosen) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
