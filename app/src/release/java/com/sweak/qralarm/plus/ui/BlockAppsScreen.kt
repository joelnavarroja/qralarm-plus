package com.sweak.qralarm.plus.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.focus.BlockSchedule
import com.sweak.qralarm.plus.focus.BlockSchedules
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class BlockTime { START, END }

private const val START_SOON = "El bloqueo empieza pronto"

/** App blocking: its periods (like alarms), and the code that unlocks them for a few minutes. */
@Composable
internal fun BlockAppsScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val context = scope.context
    val editable = !scope.locked
    val hasCode = prefs.unlockCode.isNotBlank()
    val schedules = prefs.blockSchedules
    val activeModes = prefs.activeBlocks().filter { it.schedule.isMode }
    val firstEnd = activeModes.mapNotNull { it.end }.minOrNull()
    LaunchedEffect(firstEnd) {
        if (firstEnd != null) {
            kotlinx.coroutines.delay((firstEnd - prefs.trustedNow()).coerceAtLeast(0) + 200)
            scope.refresh()
        }
    }
    // Reads the installed apps now, so the picker opens with the list ready.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { AppBlocker.launchableApps(context) } }
    // The period being edited (a copy: nothing changes until "Guardar"), and whether it is new.
    var editing by remember { mutableStateOf<BlockSchedule?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var choosingTemplate by remember { mutableStateOf(false) }
    // Title, message and what to do on "OK" for a change that locks the settings right away.
    var confirmStart by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var changingCode by remember { mutableStateOf(false) }
    if (changingCode && editable) CodePicker({ changingCode = false }) {
        changingCode = false
        if (!prefs.isLocked()) {
            prefs.unlockCode = it.value
            Toast.makeText(context, "Código de desbloqueo guardado", Toast.LENGTH_SHORT).show()
            scope.refresh()
        }
    }
    /** Applies new periods; one that would start right away (and lock the settings) asks first. */
    fun commit(list: List<BlockSchedule>, enabled: Boolean = prefs.blockEnabled, after: () -> Unit = {}) {
        val apply = {
            prefs.blockSchedules = list
            prefs.blockEnabled = enabled
            GuardService.poke()
            after()
            scope.refresh()
        }
        val now = System.currentTimeMillis()
        val starting = if (enabled) list.mapNotNull { BlockSchedules.periodAt(it, prefs, now) } else emptyList()
        val window = prefs.blockLockBeforeMinutes * 60_000L
        val soon = if (enabled) list.mapNotNull { BlockSchedules.startWithin(it, prefs, now, window) }.minOrNull() else null
        when {
            // Already locked: only adding apps gets here, nothing new starts.
            prefs.isLocked(now) -> apply()
            starting.isNotEmpty() -> {
                val until = starting.filter { it.end != null }.maxByOrNull { it.end!! }
                    ?.let { "Hasta las ${com.sweak.qralarm.plus.sleep.Bedtime.timeLabel(it.end!! - prefs.clockOffset)}" }
                    ?: "Hasta que acabes la rutina"
                confirmStart = Triple(
                    "El bloqueo empieza ya",
                    "$until no podrás cambiar estos ajustes ni apagar la protección. " +
                        "Las apps solo se abrirán un rato con tu código.",
                    apply
                )
            }
            soon != null && !prefs.isLocked(now) -> confirmStart = Triple(
                START_SOON,
                "Empieza a las ${com.sweak.qralarm.plus.sleep.Bedtime.timeLabel(soon - prefs.clockOffset)}: desde ahora " +
                    "y hasta que acabe no podrás cambiar estos ajustes ni apagar la protección.",
                apply
            )
            else -> apply()
        }
    }

    editing?.let { original ->
        ScheduleEditor(
            scope = scope,
            original = original,
            isNew = editingIsNew,
            onSave = { saved ->
                val list = if (editingIsNew) prefs.blockSchedules + saved
                else prefs.blockSchedules.map { if (it.id == saved.id) saved else it }
                commit(list) { editing = null }
            },
            onDelete = {
                commit(prefs.blockSchedules.filter { it.id != original.id }) { editing = null }
            },
            onClose = { editing = null }
        )
        confirmStart?.let { (title, message, apply) -> StartNowDialog(title, message, { confirmStart = null }) { confirmStart = null; apply() } }
        return
    }

    PlusScreenScaffold("Bloquear apps", scope.back) {
        if (scope.locked) item { LockedBanner() }
        if (BlockSchedules.activeApps(prefs) != null) item { SettingsGroup { AddToBlockSetting(scope) } }
        item {
            SettingsGroup {
                SwitchSetting(
                    "Bloquear apps",
                    prefs.blockEnabled,
                    editable && hasCode,
                    if (hasCode) "Activa los horarios y modos de abajo. Necesitas la protección de accesibilidad para detectar las apps."
                    else "Primero registra el código de desbloqueo (abajo)."
                ) { commit(schedules, enabled = it) }
            }
        }
        item {
            SettingsGroup("Modos y horarios") {
                if (schedules.isEmpty()) {
                    Text(
                        "Ningún horario todavía. Añade uno: por la noche, en horas de trabajo, " +
                            "mientras haces una rutina…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted(),
                        modifier = Modifier.padding(16.dp)
                    )
                }
                schedules.forEachIndexed { index, schedule ->
                    if (index > 0) RowDivider()
                    ScheduleRow(schedule, editable, onToggle = { on ->
                        commit(schedules.map { if (it.id == schedule.id) it.copy(enabled = on) else it })
                    }) {
                        editingIsNew = false
                        editing = schedule
                    }
                    if (schedule.isMode && schedule.enabled) {
                        val active = activeModes.firstOrNull { it.schedule.id == schedule.id }
                        val until = active?.end?.let { com.sweak.qralarm.plus.sleep.Bedtime.timeLabel(it - prefs.clockOffset) }
                        val triggers = schedule.launchApps.joinToString(", ") { AppBlocker.cachedLabel(context, it) }
                        ActionSetting(
                            if (until == null) triggers.ifBlank { "Inicio manual" } else "En marcha hasta las $until",
                            when {
                                !prefs.blockEnabled -> "Activa «Bloquear apps» para usar este modo."
                                !GuardService.isRunning() -> "Activa la protección en Configuración inicial."
                                until != null -> "Puedes cambiar de app. El bloqueo sigue hasta la hora indicada."
                                triggers.isBlank() -> "Empieza cuando quieras."
                                else -> "Se activa al abrir cualquiera de estas apps."
                            },
                            "Iniciar", ok = null, enabled = until == null && prefs.blockEnabled && GuardService.isRunning()
                        ) {
                            confirmStart = Triple("¿Iniciar ${schedule.name}?",
                                "Bloquearás ${BlockSchedules.whatLabel(schedule)} durante ${schedule.durationMinutes} minutos. " +
                                    "Los ajustes quedarán protegidos hasta que acabe.") {
                                BlockSchedules.startMode(prefs, schedule, System.currentTimeMillis())
                                GuardService.poke()
                                scope.refresh()
                            }
                        }
                    }
                }
                RowDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Also during a block: a new period only blocks more.
                        .clickable { choosingTemplate = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Añadir modo u horario", style = MaterialTheme.typography.bodyLarge)
                        if (!editable) Text("Durante el bloqueo puedes añadir otros.", style = MaterialTheme.typography.bodySmall, color = muted())
                    }
                }
            }
        }
        item {
            SettingsGroup("Desbloqueo") {
                ActionSetting(
                    title = "Código de desbloqueo",
                    description = when {
                        !hasCode -> "Cualquier QR o código de barras. Mejor uno que esté lejos de la cama."
                        scope.locked -> "${savedLabel(prefs.unlockCode)}. Durante un bloqueo no se puede cambiar: así no vale cualquier código que tengas a mano."
                        else -> "${savedLabel(prefs.unlockCode)}. Si lo pierdes, cámbialo aquí fuera de las horas de bloqueo: el anterior deja de valer."
                    },
                    action = "Registrar",
                    ok = hasCode,
                    enabled = editable,
                    doneAction = "Cambiar"
                ) {
                    changingCode = true
                }
                MoreOptions("block_unlock") {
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
                        "Desbloqueos en cada bloqueo",
                        listOf(1, 2, 3, 0),
                        prefs.unlocksPerNight,
                        { if (it == 0) "Sin límite" else "$it" },
                        editable,
                        "La cuenta vuelve a cero cuando empieza otro bloqueo."
                    ) { prefs.unlocksPerNight = it; scope.refresh() }
                    RowDivider()
                    val before = prefs.blockLockBeforeMinutes
                    StepperSetting(
                        "Bloquear los ajustes antes",
                        if (before == 0) "No" else "$before min",
                        editable,
                        "Antes de que empiece cada horario, para que no puedas quitarlo en el último momento.",
                        canDecrease = before > 0,
                        canIncrease = before < 120,
                        onDecrease = { prefs.blockLockBeforeMinutes = (before - 5).coerceAtLeast(0); scope.refresh() },
                        onIncrease = { prefs.blockLockBeforeMinutes = (before + 5).coerceAtMost(120); scope.refresh() }
                    )
                }
            }
        }
        item {
            Note(
                "Sin atajos: mientras dura un bloqueo (y el rato antes) no se puede apagar la protección, cambiar los horarios " +
                    "ni la hora del móvil. La web de una app bloqueada (tiktok.com…) y sus versiones Lite " +
                    "también se bloquean, y la pantalla dividida o el vídeo flotante no sirven para colarla."
            )
        }
    }

    if (choosingTemplate) {
        // A new period starts with the apps already chosen elsewhere, the usual case.
        val apps = schedules.flatMap { it.packages }.toSet()
        TemplateDialog(
            templates = BlockSchedules.templates(apps),
            onDismiss = { choosingTemplate = false },
            onPick = { created ->
                choosingTemplate = false
                editingIsNew = true
                editing = created
            }
        )
    }
    confirmStart?.let { (title, message, apply) -> StartNowDialog(title, message, { confirmStart = null }) { confirmStart = null; apply() } }
}

@Composable
private fun StartNowDialog(title: String, message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(colors = dialogButtonColors(), onClick = onConfirm) {
                Text(if (title == START_SOON) "Guardar igualmente" else "Empezar ahora")
            }
        },
        dismissButton = { TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") } }
    )
}

/** A period in the list, like an alarm: its hours big, then name, days and what it blocks. */
@Composable
private fun ScheduleRow(schedule: BlockSchedule, editable: Boolean, onToggle: (Boolean) -> Unit, onClick: () -> Unit) {
    val color = if (schedule.enabled) LocalContentColor.current else muted()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                BlockSchedules.whenLabel(schedule),
                style = if (schedule.isRoutine) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = color
            )
            Text(BlockSchedules.summary(schedule), style = MaterialTheme.typography.bodyMedium, color = muted())
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = schedule.enabled, onCheckedChange = onToggle, enabled = editable, colors = plusSwitchColors())
    }
}

@Composable
private fun TemplateDialog(
    templates: List<Pair<BlockSchedule, String>>,
    onDismiss: () -> Unit,
    onPick: (BlockSchedule) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nuevo modo u horario") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                templates.forEach { (template, description) ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(template) }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(template.name, style = MaterialTheme.typography.bodyLarge)
                        Text(description, style = MaterialTheme.typography.bodySmall, color = muted())
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") } }
    )
}

/**
 * One period: name, when (hours and days, or a routine) and what it blocks. Like an alarm, the
 * changes apply on "Guardar", so a half-edited period never starts (and locks) by surprise.
 */
@Composable
private fun ScheduleEditor(
    scope: ModuleScope,
    original: BlockSchedule,
    isNew: Boolean,
    onSave: (BlockSchedule) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val context = scope.context
    // A new period can be set up freely even during a block: it can only block more.
    val editable = !scope.locked || isNew
    var schedule by remember(original.id) { mutableStateOf(original) }
    val onChange: (BlockSchedule) -> Unit = { schedule = it }
    val changed = isNew || schedule != original
    // While locked, the only change allowed is blocking more apps (or pausing the rest).
    val onlyAdds = !isNew && schedule == original.copy(packages = schedule.packages, pauseRest = schedule.pauseRest) &&
        schedule.packages.containsAll(original.packages) && (schedule.pauseRest || !original.pauseRest)
    val canAdd = scope.locked && !schedule.blockAll && !isNew
    val problem = when {
        schedule.isMode && !schedule.blockAll && schedule.launchApps.any { it in schedule.packages } ->
            "Quita de la lista de bloqueadas las apps que activan este modo."
        schedule.isRoutine || schedule.isMode -> null
        schedule.days == 0 -> "Elige al menos un día."
        schedule.startMinute == schedule.endMinute -> "Pon horas distintas."
        else -> null
    } ?: if (!schedule.blockAll && schedule.packages.isEmpty()) "Elige al menos una app." else null
    var pickingTime by remember { mutableStateOf<BlockTime?>(null) }
    var pickingTrigger by remember { mutableStateOf(false) }
    var pickingApps by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf(false) }
    val close = { if (changed && (editable || canAdd)) { discarding = true } else { onClose() } }
    BackHandler(onBack = close)

    PlusScreenScaffold(
        if (!isNew) original.name else if (schedule.isMode) "Nuevo modo" else "Nuevo horario",
        close,
        actions = {
            TextButton(
                colors = dialogButtonColors(),
                enabled = changed && problem == null && (editable || (canAdd && onlyAdds)),
                onClick = { onSave(schedule) }
            ) { Text("Guardar") }
        }
    ) {
        if (scope.locked && !isNew) item { LockedBanner() }
        item {
            SettingsGroup {
                SwitchSetting("Activo", schedule.enabled, editable) { onChange(schedule.copy(enabled = it)) }
                RowDivider()
                ValueSetting("Nombre", schedule.name, editable) { renaming = true }
            }
        }
        item {
            SettingsGroup("Cuándo") {
                ChoiceSetting(
                    "Se activa",
                    listOf(BlockSchedule.MODE, BlockSchedule.HOURS, BlockSchedule.MORNING, BlockSchedule.NIGHT),
                    schedule.trigger,
                    {
                        when (it) {
                            BlockSchedule.MODE -> "Al abrir una app o a mano"
                            BlockSchedule.MORNING -> "Rutina de mañana"
                            BlockSchedule.NIGHT -> "Rutina de noche"
                            else -> "A unas horas"
                        }
                    },
                    editable,
                    if (schedule.isRoutine) "Mientras la haces. Al acabarla, las apps vuelven a abrirse." else null
                ) { onChange(schedule.copy(trigger = it)) }
                if (schedule.isMode) {
                    RowDivider()
                    ValueSetting(
                        "Apps que lo activan", if (schedule.launchApps.isEmpty()) "Manual" else "${schedule.launchApps.size}",
                        editable, schedule.launchApps.joinToString(", ") { AppBlocker.cachedLabel(context, it) }
                            .ifBlank { "Elige Dreamfit u otra app del gym. Vacío para iniciarlo solo a mano." }
                    ) { pickingTrigger = true }
                    RowDivider()
                    ChoiceSetting("Duración", listOf(15, 30, 45, 60, 75, 90, 120, 150, 180, 240),
                        schedule.durationMinutes, { "$it min" }, editable,
                        "El bloqueo continúa aunque salgas de la app. Abrirla otra vez no reinicia el tiempo. " +
                            "Las apps que lo activan quedan libres en este modo."
                    ) { onChange(schedule.copy(durationMinutes = it)) }
                } else if (!schedule.isRoutine) {
                    RowDivider()
                    DaysSetting(schedule.days, editable) { onChange(schedule.copy(days = it)) }
                    RowDivider()
                    ValueSetting("Desde", AppBlocker.minuteLabel(schedule.startMinute), editable) {
                        pickingTime = BlockTime.START
                    }
                    RowDivider()
                    ValueSetting(
                        "Hasta",
                        AppBlocker.minuteLabel(schedule.endMinute),
                        editable,
                        when {
                            schedule.endMinute == schedule.startMinute -> "Pon una hora distinta de la de inicio."
                            schedule.endMinute < schedule.startMinute -> "Del día siguiente."
                            else -> null
                        }
                    ) { pickingTime = BlockTime.END }
                }
            }
        }
        item {
            SettingsGroup("Qué bloquear") {
                ChoiceSetting(
                    "Bloquear",
                    listOf(false, true),
                    schedule.blockAll,
                    { if (it) "Todo el móvil" else "Solo las apps elegidas" },
                    editable,
                    if (schedule.blockAll) "Quedan libres el teléfono, el teclado, la pantalla de inicio y esta app." else null
                ) { onChange(schedule.copy(blockAll = it)) }
                if (!schedule.blockAll) {
                    RowDivider()
                    ValueSetting(
                        "Apps elegidas",
                        "${schedule.packages.size}",
                        editable || canAdd,
                        schedule.packages.take(3).joinToString(", ") { AppBlocker.cachedLabel(context, it) }
                            .ifBlank { "Ninguna todavía" } +
                            if (canAdd) ". Ahora solo puedes añadir más." else ""
                    ) { pickingApps = true }
                    RowDivider()
                    SwitchSetting(
                        "El resto, con pausa",
                        schedule.pauseRest,
                        editable || (canAdd && !schedule.pauseRest),
                        "Las demás apps no se bloquean, pero antes de abrirlas sale una pausa para pensarlo."
                    ) { onChange(schedule.copy(pauseRest = it)) }
                }
            }
        }
        if (problem != null && editable) {
            item { Text(problem, color = ErrorText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp)) }
        }
        if (!isNew) item {
            OutlinedButton(
                onClick = { deleting = true },
                enabled = editable,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (schedule.isMode) "Eliminar modo" else "Eliminar horario", color = if (editable) ErrorText else muted()) }
        }
    }

    pickingTime?.let { target ->
        TimeDialog(
            initialMinute = if (target == BlockTime.START) schedule.startMinute else schedule.endMinute,
            onDismiss = { pickingTime = null },
            onSave = { minute ->
                onChange(
                    if (target == BlockTime.START) schedule.copy(startMinute = minute)
                    else schedule.copy(endMinute = minute)
                )
                pickingTime = null
            }
        )
    }
    if (pickingTrigger) {
        AppPicker(selected = schedule.launchApps, title = "Apps que activan el modo",
            onDismiss = { pickingTrigger = false }, onSave = {
                onChange(schedule.copy(launchApps = it, packages = schedule.packages - it))
                pickingTrigger = false
            })
    }
    if (pickingApps) {
        AppPicker(
            selected = schedule.packages,
            fixed = if (editable) emptySet() else original.packages,
            onDismiss = { pickingApps = false },
            onSave = { onChange(schedule.copy(packages = it)); pickingApps = false }
        )
    }
    if (renaming) {
        NameDialog(schedule.name, onDismiss = { renaming = false }) {
            onChange(schedule.copy(name = it))
            renaming = false
        }
    }
    if (discarding) {
        AlertDialog(
            onDismissRequest = { discarding = false },
            title = { Text("¿Descartar los cambios?") },
            text = { Text("Lo que has cambiado en este bloqueo no se guardará.") },
            confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { discarding = false; onClose() }) { Text("Descartar") } },
            dismissButton = { TextButton(colors = dialogButtonColors(), onClick = { discarding = false }) { Text("Seguir editando") } }
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("¿Eliminar «${schedule.name}»?") },
            text = { Text("Se eliminará este bloqueo.") },
            confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { deleting = false; onDelete() }) { Text("Eliminar") } },
            dismissButton = { TextButton(colors = dialogButtonColors(), onClick = { deleting = false }) { Text("Cancelar") } }
        )
    }
}

/** The days a period starts on, as round toggles (L M X J V S D) plus quick picks. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DaysSetting(days: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val (accent, onAccent) = plusAccent()
    val content = LocalContentColor.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Días", style = MaterialTheme.typography.bodyLarge, color = if (enabled) content else muted().copy(alpha = 0.5f))
        Text(
            if (days == 0) "Elige al menos un día." else BlockSchedule.daysLabel(days),
            style = MaterialTheme.typography.bodySmall,
            color = if (days == 0) ErrorText else muted()
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BlockSchedule.DAY_LETTERS.forEachIndexed { index, letter ->
                val on = days and (1 shl index) != 0
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (on) accent else content.copy(alpha = 0.06f))
                        .border(1.dp, if (on) accent else content.copy(alpha = 0.3f), CircleShape)
                        .clickable(enabled = enabled) { onChange(days xor (1 shl index)) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(letter, color = if (on) onAccent else content, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                BlockSchedule.ALL_DAYS to "Todos",
                BlockSchedule.WEEKDAYS to "Laborables",
                BlockSchedule.WEEKEND to "Fin de semana"
            ).forEach { (mask, label) ->
                FilterChip(selected = days == mask, onClick = { onChange(mask) }, label = { Text(label) }, enabled = enabled)
            }
        }
    }
}

@Composable
private fun NameDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nombre del bloqueo") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(30) },
                singleLine = true,
                placeholder = { Text("Noche, trabajo, estudio…") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(colors = dialogButtonColors(), enabled = name.isNotBlank(), onClick = { onSave(name.trim()) }) {
                Text("Guardar")
            }
        },
        dismissButton = { TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
internal fun AppPicker(
    selected: Set<String>,
    onDismiss: () -> Unit,
    /** Apps that stay ticked: during a block, apps can be added but not taken out. */
    fixed: Set<String> = emptySet(),
    title: String = "Apps que bloquear",
    onSave: (Set<String>) -> Unit
) {
    val context = LocalContext.current
    // Shown at once from the last read; read again in the background (apps come and go).
    val apps by produceState(AppBlocker.cachedApps(), context) {
        value = withContext(Dispatchers.IO) { AppBlocker.launchableApps(context) }
    }
    var chosen by remember { mutableStateOf(selected) }
    var query by remember { mutableStateOf("") }
    // Chosen apps first, then the rest alphabetically.
    val shown = remember(apps, query) {
        apps.orEmpty()
            .filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
            .sortedBy { it.packageName !in selected }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$title (${chosen.size})") },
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
                if (fixed.isNotEmpty()) {
                    Text(
                        "Durante el bloqueo puedes añadir apps, no quitarlas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted(),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (shown.isNotEmpty()) {
                        val names = shown.map { it.packageName }
                        val all = chosen.containsAll(names)
                        TextButton(
                            colors = dialogButtonColors(),
                            onClick = { chosen = if (all) chosen - (names.toSet() - fixed) else chosen + names }
                        ) {
                            Text(
                                when {
                                    all && query.isBlank() -> "Quitar todas"
                                    all -> "Quitar estas"
                                    query.isBlank() -> "Seleccionar todas"
                                    else -> "Seleccionar estas (${names.size})"
                                }
                            )
                        }
                    }
                    // Reuse a list already made elsewhere: its apps are added to these.
                    val sources = remember { appListsElsewhere(context) }
                    val useful = sources.filter { !chosen.containsAll(it.second) }
                    if (useful.isNotEmpty()) {
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            TextButton(colors = dialogButtonColors(), onClick = { menu = true }) { Text("Copiar de…") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                useful.forEach { (name, pkgs) ->
                                    DropdownMenuItem(
                                        text = { Text("$name (${pkgs.size})") },
                                        onClick = { chosen = chosen + pkgs; menu = false }
                                    )
                                }
                            }
                        }
                    }
                }
                if (apps == null) {
                    Box(Modifier.fillMaxWidth().height(380.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else LazyColumn(Modifier.height(380.dp).padding(top = 8.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        val isChosen = app.packageName in chosen
                        val isFixed = app.packageName in fixed
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isFixed) {
                                    chosen = if (isChosen) chosen - app.packageName else chosen + app.packageName
                                }
                                .padding(vertical = 2.dp)
                        ) {
                            Checkbox(
                                checked = isChosen,
                                enabled = !isFixed,
                                onCheckedChange = { on ->
                                    chosen = if (on) chosen + app.packageName else chosen - app.packageName
                                }
                            )
                            AppIcon(app.packageName)
                            Spacer(Modifier.width(12.dp))
                            Text(app.label)
                        }
                    }
                    if (shown.isEmpty()) item {
                        Text("Ninguna app se llama así.", color = muted(), modifier = Modifier.padding(16.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { onSave(chosen + fixed) }) { Text("Guardar") } },
        dismissButton = { TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") } }
    )
}

/** App lists made in other places (each block, the pause, the time limits), to copy from. */
private fun appListsElsewhere(context: android.content.Context): List<Pair<String, Set<String>>> {
    val prefs = com.sweak.qralarm.plus.PlusPrefs(context)
    val lists = prefs.blockSchedules.filter { !it.blockAll && it.packages.isNotEmpty() }.map { "Bloqueo «${it.name}»" to it.packages } +
        listOf("Pausa antes de abrir" to prefs.pausePkgs, "Tiempo por app" to prefs.limitPkgs)
    return lists.filter { it.second.isNotEmpty() }
}

private val iconCache = LruCache<String, ImageBitmap>(200)

/** An app's icon, read in the background and kept for the next time. */
@Composable
internal fun AppIcon(packageName: String, size: Int = 32) {
    val context = LocalContext.current
    val icon by produceState(iconCache.get(packageName), packageName) {
        if (value == null) value = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap()
                    .also { iconCache.put(packageName, it) }
            } catch (_: Throwable) {
                null
            }
        }
    }
    val current = icon
    if (current != null) Image(current, contentDescription = null, modifier = Modifier.size(size.dp))
    else Spacer(Modifier.size(size.dp))
}

/**
 * During a block, "Bloquear otra app ya": the app you have just caught yourself running to
 * (LinkedIn while Instagram is blocked) joins the blocks in force at once. Only adding: an app
 * cannot leave a block until it ends.
 */
@Composable
internal fun AddToBlockSetting(scope: ModuleScope) {
    val prefs = scope.prefs
    val context = scope.context
    val current = remember(scope.version) { BlockSchedules.activeApps(prefs) } ?: return
    var picking by remember { mutableStateOf(false) }
    ActionSetting(
        title = "Bloquear otra app ya",
        description = "¿Te has ido a otra app para distraerte? Añádela a este bloqueo. " +
            "Quitar apps no se puede hasta que acabe.",
        action = "Añadir",
        ok = null
    ) { picking = true }
    if (picking) {
        AppPicker(
            selected = current,
            fixed = current,
            onDismiss = { picking = false },
            onSave = { chosen ->
                picking = false
                val added = chosen - current
                if (BlockSchedules.addToActive(prefs, added)) {
                    GuardService.poke()
                    Toast.makeText(
                        context,
                        if (added.size == 1) "${AppBlocker.cachedLabel(context, added.first())} bloqueada ya"
                        else "${added.size} apps más bloqueadas",
                        Toast.LENGTH_SHORT
                    ).show()
                    scope.refresh()
                }
            }
        )
    }
}
