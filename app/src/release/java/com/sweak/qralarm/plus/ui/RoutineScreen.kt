package com.sweak.qralarm.plus.ui

import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.routine.NightRoutine
import com.sweak.qralarm.plus.routine.RoutineEngine
import com.sweak.qralarm.plus.routine.RoutineKind
import com.sweak.qralarm.plus.routine.RoutineStep
import com.sweak.qralarm.plus.routine.RoutineStore
import com.sweak.qralarm.plus.routine.StepMode
import com.sweak.qralarm.plus.scan.CodeScanActivity
import com.sweak.qralarm.plus.sleep.Bedtime

/** Morning or night routine: when it starts, and its steps (add, edit, reorder, try it). */
@Composable
internal fun RoutineScreen(scope: ModuleScope, kind: RoutineKind) {
    val prefs = scope.prefs
    val context = scope.context
    val steps = remember(scope.version, kind) { RoutineStore.load(prefs, kind) }
    var editing by remember { mutableStateOf<Pair<Int, RoutineStep>?>(null) }
    var picking by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    // Locked (near the alarm, during a block) only what helps escape it stays fixed: switching
    // the routine off, the example reset and, in the morning, the code steps. The rest is editable.
    val locked = scope.alarmLocked
    val editable = !locked
    fun guarded(step: RoutineStep) = locked && kind == RoutineKind.MORNING && (step.mode == StepMode.SCAN || step.mode == StepMode.MOVE)

    fun save(newSteps: List<RoutineStep>) {
        RoutineStore.save(prefs, newSteps, kind)
        scope.refresh()
    }

    fun nightChanged() {
        NightRoutine.reschedule(context, prefs.nextAlarmMillis)
        scope.refresh()
    }

    PlusScreenScaffold(
        title = kind.label,
        onBack = scope.back,
        actions = {
            if (editable) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Más") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Restablecer la rutina de ejemplo") },
                        onClick = { menu = false; save(RoutineStore.defaults(kind)) }
                    )
                }
            }
        }
    ) {
        if (locked) item {
            Note(
                if (kind == RoutineKind.MORNING) "Ahora puedes cambiar y añadir pasos, pero no apagar la rutina ni tocar los pasos de escanear (${alarmLockReason(prefs)})."
                else "Ahora puedes cambiar y añadir pasos, pero no apagar la rutina (${alarmLockReason(prefs)})."
            )
        }
        item {
            SettingsGroup {
                if (kind == RoutineKind.MORNING) {
                    SwitchSetting(
                        "Empezar al apagar la alarma",
                        prefs.routineEnabled,
                        enabled = editable || !prefs.routineEnabled, // switching it on is always fine
                        description = "Al escanear el código de la alarma empieza el primer paso."
                    ) { prefs.routineEnabled = it; scope.refresh() }
                } else {
                    SwitchSetting(
                        "Empezar cada noche",
                        prefs.nightRoutineEnabled,
                        enabled = editable || !prefs.nightRoutineEnabled,
                        description = if (prefs.nightRoutineEnabled && prefs.nightScheduledAt > 0) {
                            "Próxima: ${Bedtime.timeLabel(prefs.nightScheduledAt)}"
                        } else null
                    ) { prefs.nightRoutineEnabled = it; nightChanged() }
                    RowDivider()
                    ChoiceSetting(
                        "Cuándo",
                        listOf(true, false),
                        prefs.nightStartMinute < 0,
                        { if (it) "Con el aviso de dormir" else "A una hora fija" },
                        prefs.nightRoutineEnabled
                    ) { auto ->
                        prefs.nightStartMinute = if (auto) -1 else 22 * 60 + 30
                        nightChanged()
                    }
                    if (prefs.nightStartMinute >= 0) {
                        RowDivider()
                        ValueSetting(
                            "Hora",
                            com.sweak.qralarm.plus.focus.AppBlocker.minuteLabel(prefs.nightStartMinute),
                            prefs.nightRoutineEnabled
                        ) { picking = true }
                    }
                }
            }
        }

        item {
            SettingsGroup("Pasos") {
                if (steps.isEmpty()) {
                    Text(
                        "Sin pasos. Añade el primero.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted(),
                        modifier = Modifier.padding(16.dp)
                    )
                }
                steps.forEachIndexed { index, step ->
                    if (index > 0) RowDivider()
                    StepRow(
                        index = index,
                        step = step,
                        kind = kind,
                        editable = true,
                        canDelete = !guarded(step),
                        canMoveUp = index > 0,
                        canMoveDown = index < steps.lastIndex,
                        onEdit = { editing = index to step },
                        onMoveUp = { save(steps.toMutableList().apply { add(index - 1, removeAt(index)) }) },
                        onMoveDown = { save(steps.toMutableList().apply { add(index + 1, removeAt(index)) }) },
                        onDelete = { save(steps.toMutableList().apply { removeAt(index) }) }
                    )
                }
            }
        }

        if (kind == RoutineKind.MORNING) item {
            SettingsGroup {
                ActionSetting(
                    "Retos para apagar la alarma",
                    if (com.sweak.qralarm.plus.wake.WakeMission.isEnabled(prefs))
                        "Sentadillas, luz, agua fría, gratitud… van antes de la rutina: sin ellos la alarma no se calla."
                    else "Sentadillas, luz o agua fría obligatorias para que la alarma se calle.",
                    "Configurar",
                    ok = null
                ) { scope.open("missions") }
            }
        }

        if (kind == RoutineKind.NIGHT && steps.none { com.sweak.qralarm.plus.mind.Guide.of(it.mediaLink) == com.sweak.qralarm.plus.mind.Guide.GRATITUDE }) item {
            SettingsGroup("Idea") {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Cierra el día con gratitud", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tres cosas buenas de hoy. Mañana, al apagar la alarma, las vuelves a leer: empiezas el día con ellas.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted()
                    )
                    OutlinedButton(onClick = {
                        // Before the phone goes out of the room (the scan), so it is still at hand.
                        val at = steps.indexOfFirst { it.mode == StepMode.SCAN }.takeIf { it >= 0 } ?: steps.size
                        save(steps.toMutableList().apply { add(at, RoutineStore.gratitudeStep()) })
                    }) { Text("Añadir a mi rutina de noche") }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = {
                        editing = steps.size to RoutineStep(title = "Nuevo paso", mode = StepMode.MANUAL, minutes = 5)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Añadir paso")
                }
                val running = prefs.routineActive
                FilledTonalButton(
                    onClick = {
                        if (running) {
                            context.startActivity(
                                android.content.Intent(context, com.sweak.qralarm.plus.routine.RoutineActivity::class.java)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } else {
                            RoutineEngine.start(context, kind)
                        }
                    },
                    enabled = steps.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (running) "En marcha" else "Empezar ya")
                }
            }
        }

        item {
            Note(
                if (kind == RoutineKind.MORNING) {
                    "Para una cadena de códigos (baño → cocina → …) añade pasos «Escanear»: si no lo " +
                        "escaneas a tiempo, la alarma vuelve a sonar. Toca un paso para editarlo."
                } else {
                    "Por ejemplo: deja el móvil cargando fuera del cuarto y escanea el código del cargador; " +
                        "después, sin móvil, dientes, diario y a la cama. Toca un paso para editarlo."
                }
            )
        }
    }

    editing?.let { (index, step) ->
        StepEditor(
            initial = step,
            kind = kind,
            lockCode = guarded(step),
            onDelete = if (index < steps.size && !guarded(step)) {
                { save(steps.toMutableList().apply { removeAt(index) }); editing = null }
            } else null,
            onDismiss = { editing = null },
            onSave = { edited ->
                val list = steps.toMutableList()
                if (index < list.size) list[index] = edited else list.add(edited)
                save(list)
                editing = null
            }
        )
    }

    if (picking) {
        TimeDialog(
            initialMinute = prefs.nightStartMinute.coerceAtLeast(0),
            onDismiss = { picking = false },
            onSave = { minute -> prefs.nightStartMinute = minute; picking = false; nightChanged() }
        )
    }
}

private fun stepIcon(step: RoutineStep): ImageVector = when (step.mode) {
    StepMode.TIMER -> Icons.Rounded.Timer
    StepMode.MANUAL -> Icons.Rounded.TouchApp
    StepMode.SCAN -> Icons.Rounded.QrCodeScanner
    StepMode.PLAN -> Icons.Rounded.Flag
    StepMode.CREED -> Icons.Rounded.Explore
    StepMode.MOVE -> Icons.Rounded.FitnessCenter
}

private fun stepDetail(step: RoutineStep, kind: RoutineKind): String = buildList {
    when (step.mode) {
        StepMode.TIMER -> add("${step.minutes} min")
        StepMode.MANUAL -> add("hasta pulsar «Hecho»")
        StepMode.PLAN -> add(if (kind == RoutineKind.NIGHT) "objetivos de mañana" else "objetivos de hoy")
        StepMode.CREED -> add("leer mi código")
        StepMode.SCAN -> {
            add(if (step.code.isBlank()) "escanear · falta registrar el código" else "escanear código")
            if (kind == RoutineKind.MORNING && step.minutes > 0) add("${step.minutes} min o vuelve a sonar")
        }
        StepMode.MOVE -> {
            add("${step.reps} ${com.sweak.qralarm.plus.routine.Exercise.of(step.exercise).unit}")
            if (kind == RoutineKind.MORNING && step.minutes > 0) add("${step.minutes} min o vuelve a sonar")
        }
    }
    val guide = com.sweak.qralarm.plus.mind.Guide.of(step.mediaLink)
    if (guide != null) add("guía: ${guide.title.lowercase()}")
    else if (step.mediaLink.isNotBlank()) add(if (step.mediaName.isNotBlank()) "♪ ${step.mediaName}" else "♪ Spotify")
}.joinToString(" · ").let { detail ->
    when {
        kind == RoutineKind.NIGHT && step.atMinute >= 0 -> "a las ${AppBlocker.minuteLabel(step.atMinute)} · $detail"
        step.waitMinutes > 0 -> "tras ${step.waitMinutes} min · $detail"
        else -> detail
    }
}

@Composable
private fun StepRow(
    index: Int,
    step: RoutineStep,
    kind: RoutineKind,
    editable: Boolean,
    canDelete: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = editable, onClick = onEdit)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(LocalContentColor.current.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("${index + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(step.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(stepIcon(step), contentDescription = null, tint = muted(), modifier = Modifier.size(14.dp))
                if (step.mediaLink.isNotBlank()) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = muted(), modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(4.dp))
                Text(stepDetail(step, kind), style = MaterialTheme.typography.bodySmall, color = muted())
            }
        }
        if (editable) {
            IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Subir", tint = if (canMoveUp) LocalContentColor.current else muted().copy(alpha = 0.3f))
            }
            IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Bajar", tint = if (canMoveDown) LocalContentColor.current else muted().copy(alpha = 0.3f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StepEditor(
    initial: RoutineStep,
    kind: RoutineKind,
    /** Near the alarm: a code step keeps its mode, code and time limit (name, notes, music can change). */
    lockCode: Boolean = false,
    /** Null for a new step, or one that cannot be taken out now. */
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (RoutineStep) -> Unit
) {
    var title by remember { mutableStateOf(initial.title) }
    var instructions by remember { mutableStateOf(initial.instructions) }
    var mode by remember { mutableStateOf(initial.mode) }
    var minutes by remember {
        mutableStateOf(
            (if (initial.mode == StepMode.SCAN || initial.mode == StepMode.MOVE) initial.minutes.coerceAtLeast(0) else initial.minutes.coerceAtLeast(1)).toString()
        )
    }
    var code by remember { mutableStateOf(initial.code) }
    var exercise by remember { mutableStateOf(com.sweak.qralarm.plus.routine.Exercise.of(initial.exercise)) }
    var reps by remember { mutableStateOf(initial.reps.coerceAtLeast(1)) }
    var nudge by remember { mutableStateOf(initial.nudge) }
    val registerCode = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { scanned ->
        if (scanned != null) code = scanned
    }
    var link by remember { mutableStateOf(initial.mediaLink) }
    var mediaName by remember { mutableStateOf(initial.mediaName) }
    var pickingMusic by remember { mutableStateOf(false) }
    val editorContext = androidx.compose.ui.platform.LocalContext.current
    val coroutines = androidx.compose.runtime.rememberCoroutineScope()
    var pickingCode by remember { mutableStateOf(false) }
    // Every code already in use: QRAlarm's saved ones and the other routine steps'.
    val savedCodes by androidx.compose.runtime.produceState(emptyList<Pair<String, String>>()) {
        val prefs = com.sweak.qralarm.plus.PlusPrefs(editorContext)
        val fromSteps = RoutineKind.entries.flatMap { k -> RoutineStore.load(prefs, k) }
            .filter { it.code.isNotBlank() }.map { it.title to it.code }
        val fromAlarms = com.sweak.qralarm.plus.Upstream.savedCodes(editorContext)
            .map { (name, value) -> (name?.takeIf { it.isNotBlank() } ?: "Código de alarma ···${value.takeLast(4)}") to value }
        value = (fromSteps + fromAlarms).distinctBy { it.second }
    }
    // Music already used in any step, to put it on this one too.
    val usedMusic = remember {
        val prefs = com.sweak.qralarm.plus.PlusPrefs(editorContext)
        RoutineKind.entries.flatMap { k -> RoutineStore.load(prefs, k) }
            .filter { it.mediaLink.isNotBlank() && !com.sweak.qralarm.plus.mind.Guide.isGuide(it.mediaLink) }
            .distinctBy { it.mediaLink.trim() }
    }
    val pickSong = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                editorContext.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            link = uri.toString()
            mediaName = runCatching {
                editorContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()?.substringBeforeLast('.') ?: "Canción del móvil"
        }
    }
    var volume by remember { mutableStateOf(initial.volumePercent.toFloat()) }
    var atMinute by remember { mutableStateOf(initial.atMinute) }
    var wait by remember { mutableStateOf(initial.waitMinutes) }
    // 0 right after the previous step, 1 after a wait, 2 at its own time (night)
    var start by remember { mutableStateOf(if (kind == RoutineKind.NIGHT && initial.atMinute >= 0) 2 else if (initial.waitMinutes > 0) 1 else 0) }
    var pickingTime by remember { mutableStateOf(false) }
    val modes = listOf(StepMode.TIMER to "Tiempo", StepMode.MANUAL to "Hecho", StepMode.SCAN to "Código", StepMode.MOVE to "Mover", StepMode.PLAN to "Plan")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.title == "Nuevo paso") "Nuevo paso" else "Editar paso") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Cómo se pasa al siguiente", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { i, (value, label) ->
                        SegmentedButton(
                            selected = mode == value,
                            enabled = !lockCode,
                            onClick = { mode = value },
                            shape = SegmentedButtonDefaults.itemShape(index = i, count = modes.size),
                            icon = {}
                        ) {
                            Text(
                                label,
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp)
                            )
                        }
                    }
                }
                Text(
                    when (mode) {
                        StepMode.TIMER -> "Pasa solo cuando acaba el tiempo."
                        StepMode.MANUAL -> "Pasa cuando pulsas «Hecho»."
                        StepMode.SCAN -> "Pasa cuando escaneas el código de este sitio."
                        StepMode.MOVE -> "Pasa cuando el móvil cuenta las ${exercise.unit} con sus sensores, en silencio. No vale tocar «Hecho»."
                        StepMode.PLAN -> if (kind == RoutineKind.NIGHT) {
                            "Escribes los 3 objetivos de mañana, cada uno con su hora si quieres."
                        } else {
                            "Escribes o repasas los 3 objetivos de hoy, cada uno con su hora si quieres."
                        }
                        StepMode.CREED -> "Lees tus principios, tu palabra dada y tu testamento; puedes retocarlos ahí mismo."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = muted()
                )
                if (lockCode) {
                    Text(
                        "Cerca de la alarma, el código y su tiempo no se cambian. El nombre, las notas y la música, sí.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted()
                    )
                }
                if (mode == StepMode.SCAN) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (code.isBlank()) "Falta registrar el código" else "Código registrado ✓",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (!lockCode) OutlinedButton(onClick = { registerCode.launch(null to "Escanea el QR o código de barras de este paso") }) {
                            Text(if (code.isBlank()) "Registrar" else "Cambiar")
                        }
                    }
                    if (!lockCode && savedCodes.any { it.second != code }) Box {
                        TextButton(colors = dialogButtonColors(), onClick = { pickingCode = true }) { Text("Usar uno que ya tienes") }
                        DropdownMenu(expanded = pickingCode, onDismissRequest = { pickingCode = false }) {
                            savedCodes.filter { it.second != code }.forEach { (name, value) ->
                                DropdownMenuItem(text = { Text(name) }, onClick = { code = value; pickingCode = false })
                            }
                        }
                    }
                }
                if (mode == StepMode.MOVE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.sweak.qralarm.plus.routine.Exercise.entries.forEach { e ->
                            androidx.compose.material3.FilterChip(
                                selected = exercise == e,
                                enabled = !lockCode,
                                onClick = {
                                    exercise = e
                                    reps = if (e == com.sweak.qralarm.plus.routine.Exercise.STEPS) 50 else 10
                                    if (title.isBlank() || title == "Nuevo paso" || com.sweak.qralarm.plus.routine.Exercise.entries.any { it.label == title }) title = e.label
                                },
                                label = { Text(e.label) }
                            )
                        }
                    }
                    val stepSize = if (exercise == com.sweak.qralarm.plus.routine.Exercise.STEPS) 10 else 1
                    val most = if (exercise == com.sweak.qralarm.plus.routine.Exercise.STEPS) 500 else 60
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(exercise.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        // Near the alarm: more, never fewer.
                        TextButton(colors = dialogButtonColors(), enabled = !lockCode && reps > stepSize, onClick = { reps = (reps - stepSize).coerceAtLeast(stepSize) }) { Text("−", fontSize = 22.sp) }
                        Text("$reps", style = MaterialTheme.typography.titleMedium)
                        TextButton(colors = dialogButtonColors(), enabled = reps < most, onClick = { reps = (reps + stepSize).coerceAtMost(most) }) { Text("+", fontSize = 22.sp) }
                    }
                    Text(exercise.how, style = MaterialTheme.typography.bodySmall, color = muted())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Suena hasta que empiezas", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Se calla mientras detecta que las haces y vuelve a sonar si paras. Usa tu canción del paso o el tono de alarma.",
                                style = MaterialTheme.typography.bodySmall,
                                color = muted()
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = nudge,
                            // Near the alarm it can be turned on, not off.
                            enabled = !(lockCode && nudge),
                            onCheckedChange = { nudge = it },
                            colors = plusSwitchColors()
                        )
                    }
                }
                if (mode == StepMode.TIMER || ((mode == StepMode.SCAN || mode == StepMode.MOVE) && kind == RoutineKind.MORNING)) {
                    OutlinedTextField(
                        value = minutes,
                        onValueChange = { minutes = it.filter(Char::isDigit).take(3) },
                        enabled = !lockCode,
                        label = {
                            Text(
                                when (mode) {
                                    StepMode.SCAN -> "Minutos para escanearlo (0 = sin límite)"
                                    StepMode.MOVE -> "Minutos para hacerlas (0 = sin límite)"
                                    else -> "Minutos"
                                }
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (mode == StepMode.SCAN || mode == StepMode.MOVE) {
                        Text(
                            if (mode == StepMode.MOVE) "Si no las haces a tiempo, la alarma vuelve a sonar y luego la rutina sigue aquí."
                            else "Si no lo escaneas a tiempo, la alarma vuelve a sonar y luego la rutina sigue aquí.",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted()
                        )
                    }
                }
                Text("Cuándo empieza", style = MaterialTheme.typography.labelLarge)
                val starts = if (kind == RoutineKind.NIGHT) listOf("Seguido", "Tras esperar", "A su hora") else listOf("Seguido", "Tras esperar")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    starts.forEachIndexed { i, label ->
                        SegmentedButton(
                            selected = start == i,
                            onClick = {
                                start = i
                                if (i == 1 && wait <= 0) wait = 10
                                if (i == 2) pickingTime = true
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = i, count = starts.size),
                            icon = {}
                        ) { Text(if (i == 2 && atMinute >= 0) AppBlocker.minuteLabel(atMinute) else label, maxLines = 1) }
                    }
                }
                if (start == 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Esperar", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        TextButton(colors = dialogButtonColors(), enabled = wait > 1, onClick = { wait = if (wait > 10) wait - 5 else wait - 1 }) { Text("−", fontSize = 22.sp) }
                        Text("$wait min", style = MaterialTheme.typography.titleMedium)
                        TextButton(colors = dialogButtonColors(), enabled = wait < 180, onClick = { wait = if (wait >= 10) wait + 5 else wait + 1 }) { Text("+", fontSize = 22.sp) }
                    }
                }
                Text(
                    when (start) {
                        1 -> "Al acabar el paso anterior, espera $wait min sin molestarte y entonces te avisa con la pantalla y vibración."
                        2 -> "Espera tranquilo hasta esa hora y entonces te avisa con la pantalla y vibración."
                        else -> "Empieza en cuanto acabas el paso anterior."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = muted()
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Qué hacer (opcional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Música o guía de este paso", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Cada paso puede tener la suya: al pasar al siguiente cambia sola (o sigue, si es la misma).",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted()
                )
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilterChip(
                        selected = !com.sweak.qralarm.plus.mind.Guide.isGuide(link),
                        onClick = { if (com.sweak.qralarm.plus.mind.Guide.isGuide(link)) link = "" },
                        label = { Text("Música") }
                    )
                    com.sweak.qralarm.plus.mind.Guide.entries.forEach { g ->
                        androidx.compose.material3.FilterChip(
                            selected = link == g.link,
                            onClick = { link = g.link },
                            label = { Text(g.title) }
                        )
                    }
                }
                val local = com.sweak.qralarm.plus.routine.StepPlayer.isLocal(link)
                if (!com.sweak.qralarm.plus.mind.Guide.isGuide(link)) {
                    if (local) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("♪ " + mediaName.ifBlank { "Canción del móvil" }, modifier = Modifier.weight(1f), maxLines = 2)
                            TextButton(colors = dialogButtonColors(), onClick = { link = ""; mediaName = "" }) { Text("Quitar") }
                        }
                    } else {
                        OutlinedTextField(
                            value = link,
                            onValueChange = { link = it; mediaName = "" },
                            label = { Text("Enlace de Spotify (opcional)") },
                            placeholder = { Text("https://open.spotify.com/playlist/…") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { pickSong.launch(arrayOf("audio/*")) }) {
                            Text(if (local) "Otra canción" else "Canción del móvil")
                        }
                        val others = usedMusic.filter { it.mediaLink.trim() != link.trim() }
                        if (others.isNotEmpty()) Box {
                            TextButton(colors = dialogButtonColors(), onClick = { pickingMusic = true }) { Text("Usar una ya puesta") }
                            DropdownMenu(expanded = pickingMusic, onDismissRequest = { pickingMusic = false }) {
                                others.forEach { s ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                s.title + " · " + (s.mediaName.ifBlank { if (com.sweak.qralarm.plus.routine.StepPlayer.isLocal(s.mediaLink)) "canción" else "Spotify" }),
                                                maxLines = 1
                                            )
                                        },
                                        onClick = {
                                            link = s.mediaLink
                                            mediaName = s.mediaName
                                            volume = s.volumePercent.toFloat()
                                            pickingMusic = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                if (link.isNotBlank() && !com.sweak.qralarm.plus.mind.Guide.isGuide(link)) {
                    Text("Volumen: ${volume.toInt()} %", style = MaterialTheme.typography.bodyMedium)
                    Slider(value = volume, onValueChange = { volume = it }, valueRange = 5f..100f)
                    Text(
                        if (mode == StepMode.SCAN) "Ojo: suena al llegar a este paso, antes de escanear. Para que empiece " +
                            "después de escanear, ponla en el paso siguiente."
                        else if (local) "Suena en bucle dentro de Despertar al llegar a este paso; se pausa con la rutina y para al acabarlo."
                        else "Empieza sola al llegar a este paso (pulsa «Reproducir» en Spotify por ti) y se pausa al acabarlo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                colors = dialogButtonColors(),
                onClick = {
                    if (mode == StepMode.SCAN && code.isNotBlank()) {
                        val name = title.trim()
                        coroutines.launch { com.sweak.qralarm.plus.Upstream.rememberCode(editorContext.applicationContext, code, name) }
                    }
                    onSave(
                        initial.copy(
                            title = when {
                                mode == StepMode.PLAN && (title.isBlank() || title == "Nuevo paso") -> RoutineStore.planTitle(kind)
                                else -> title.ifBlank { "Paso" }
                            },
                            instructions = instructions.trim(),
                            mode = mode,
                            exercise = exercise.key,
                            reps = reps,
                            nudge = nudge,
                            minutes = if (mode == StepMode.SCAN || mode == StepMode.MOVE) {
                                minutes.toIntOrNull()?.coerceIn(0, 240) ?: 0
                            } else {
                                minutes.toIntOrNull()?.coerceIn(1, 240) ?: 5
                            },
                            code = code,
                            mediaLink = link.trim(),
                            mediaName = if (link.isBlank() || com.sweak.qralarm.plus.mind.Guide.isGuide(link)) "" else mediaName,
                            volumePercent = volume.toInt(),
                            atMinute = if (kind == RoutineKind.NIGHT && start == 2) atMinute else -1,
                            waitMinutes = if (start == 1) wait.coerceIn(1, 180) else 0
                        )
                    )
                }
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(colors = dialogButtonColors(), onClick = onDelete) { Text("Borrar", color = ErrorText) }
                TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
    if (pickingTime) {
        TimeDialog(
            initialMinute = if (atMinute >= 0) atMinute else 22 * 60,
            onDismiss = { pickingTime = false },
            onSave = { atMinute = it; start = 2; pickingTime = false }
        )
    }
}
