package com.sweak.qralarm.plus.ui

import android.content.Intent
import android.net.Uri
import com.sweak.qralarm.plus.vision.AiExercise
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
import com.sweak.qralarm.plus.focus.AppBlocker
import androidx.compose.ui.Alignment
import androidx.compose.material3.Switch
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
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
    val editable = !scope.alarmLocked
    PlusScreenScaffold("Mientras suena", scope.back) {
        if (scope.alarmLocked) item { LockedBanner(alarm = true) }
        item {
            SettingsGroup("Que no te escapes") {
                val escape = prefs.blockLeaveAlarm && prefs.blockPowerMenu && prefs.blockVolumeDown && prefs.resumeAfterReboot
                SwitchSetting(
                    "No te deja escapar",
                    escape,
                    editable || !escape,
                    "La alarma vuelve al frente si sales, sin menú de apagado, sin bajar el volumen y vuelve a sonar si reinicias."
                ) {
                    prefs.blockLeaveAlarm = it; prefs.blockPowerMenu = it; prefs.blockVolumeDown = it; prefs.resumeAfterReboot = it
                    scope.refresh()
                }
                MoreOptions("ringing_escape", "Personalizar") {
                    SwitchSetting(
                        "No dejar salir de la alarma",
                        prefs.blockLeaveAlarm,
                        editable || !prefs.blockLeaveAlarm,
                        "Si abres otra app o vas al inicio, la alarma vuelve al frente."
                    ) { prefs.blockLeaveAlarm = it; scope.refresh() }
                    RowDivider()
                    SwitchSetting(
                        "Cerrar el menú de apagado",
                        prefs.blockPowerMenu,
                        editable || !prefs.blockPowerMenu,
                        "También el panel de ajustes rápidos."
                    ) { prefs.blockPowerMenu = it; scope.refresh() }
                    RowDivider()
                    SwitchSetting("No dejar bajar el volumen", prefs.blockVolumeDown, editable || !prefs.blockVolumeDown) {
                        prefs.blockVolumeDown = it; scope.refresh()
                    }
                    RowDivider()
                    SwitchSetting(
                        "Volver a sonar tras reiniciar",
                        prefs.resumeAfterReboot,
                        editable || !prefs.resumeAfterReboot,
                        "Si apagas el móvil mientras suena, sonará al encenderlo."
                    ) { prefs.resumeAfterReboot = it; scope.refresh() }
                }
            }
        }
        item {
            SettingsGroup("Alarma loca") {
                val crazy = prefs.alarmFlash && prefs.alarmBrightness && prefs.alarmVolumeWaves && prefs.alarmRandomVibration && prefs.alarmScreenStrobe
                SwitchSetting(
                    "Todo a la vez",
                    crazy,
                    editable || !crazy,
                    "Flash, brillo, volumen en oleadas, vibración al azar y destellos de colores."
                ) {
                    prefs.alarmFlash = it; prefs.alarmBrightness = it; prefs.alarmVolumeWaves = it
                    prefs.alarmRandomVibration = it; prefs.alarmScreenStrobe = it
                    scope.refresh()
                }
                MoreOptions("ringing_crazy", "Personalizar") {
                    SwitchSetting(
                        "Parpadear el flash",
                        prefs.alarmFlash,
                        editable || !prefs.alarmFlash,
                        "La linterna parpadea mientras suena. Se aparta sola al escanear el código."
                    ) { prefs.alarmFlash = it; scope.refresh() }
                    RowDivider()
                    SwitchSetting(
                        "Brillo como un amanecer",
                        prefs.alarmBrightness,
                        editable || !prefs.alarmBrightness,
                        "La pantalla pasa de tenue a todo el brillo en 45 s y luego late."
                    ) { prefs.alarmBrightness = it; scope.refresh() }
                    RowDivider()
                    SwitchSetting(
                        "Volumen en oleadas",
                        prefs.alarmVolumeWaves,
                        editable || !prefs.alarmVolumeWaves,
                        "Sube y baja entre el 70 % y el máximo, para que el oído no se acostumbre."
                    ) { prefs.alarmVolumeWaves = it; scope.refresh() }
                    RowDivider()
                    SwitchSetting(
                        "Vibración loca",
                        prefs.alarmRandomVibration,
                        editable || !prefs.alarmRandomVibration,
                        "A golpes al azar, cortos y largos, sin ritmo: el cuerpo no se acostumbra."
                    ) { prefs.alarmRandomVibration = it; scope.refresh() }
                    RowDivider()
                    SwitchSetting(
                        "Pantalla loca",
                        prefs.alarmScreenStrobe,
                        editable || !prefs.alarmScreenStrobe,
                        "Destellos de colores al azar sobre la alarma (a partir de 15 s). Se apartan al escanear."
                    ) { prefs.alarmScreenStrobe = it; scope.refresh() }
                    RowDivider()
                    val after = prefs.alarmSecondToneAfterSeconds
                    StepperSetting(
                        "Cambiar de tono a",
                        if (after == 0) "Nunca" else if (after % 60 == 0) "${after / 60} min" else "${after / 60} min ${after % 60} s",
                        editable || after > 0,
                        if (after == 0) "Suena siempre el mismo tono." else "Pasado ese tiempo sonando, el tono cambia a «${com.sweak.qralarm.plus.guard.AlarmChaos.Tone.of(prefs.alarmSecondTone).label}», y cada vez que pasa otro tanto, a otro distinto.",
                        // Sooner is always allowed; later or never, only away from the alarm.
                        canDecrease = after > 30 || (editable && after > 0),
                        canIncrease = editable && after < 600,
                        onDecrease = { prefs.alarmSecondToneAfterSeconds = if (after <= 30) 0 else after - 30; scope.refresh() },
                        onIncrease = { prefs.alarmSecondToneAfterSeconds = if (after == 0) 60 else after + 30; scope.refresh() }
                    )
                    if (after > 0) {
                        RowDivider()
                        ChoiceSetting(
                            "Segundo tono",
                            com.sweak.qralarm.plus.guard.AlarmChaos.Tone.entries.map { it.key },
                            prefs.alarmSecondTone,
                            { com.sweak.qralarm.plus.guard.AlarmChaos.Tone.of(it).label },
                            true
                        ) { prefs.alarmSecondTone = it; scope.refresh() }
                    }
                }
            }
        }
        item {
            SettingsGroup("Seguridad") {
                ChoiceSetting(
                    "Liberar los bloqueos si suena más de",
                    listOf(30, 60, 90).filter { editable || it >= prefs.maxGuardMinutes },
                    prefs.maxGuardMinutes,
                    { "$it min" },
                    editable || prefs.maxGuardMinutes < 90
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
        item { TrialSettings(scope) }
        if (scope.alarmLocked) item { LockedBanner(alarm = true) }
        item {
            SettingsGroup {
                ChoiceSetting(
                    "Intervalo habitual fuera de la prueba",
                    listOf(0, 3, 5, 10, 15).filter { !scope.alarmLocked || prefs.wakeCheckMinutes == 0 || it != 0 },
                    prefs.wakeCheckMinutes,
                    { if (it == 0) "No" else "$it min" },
                    true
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
    val on = prefs.bedtimeEnabled
    val fixed = Bedtime.isFixed(prefs)
    // The night whose time is being picked (0 = Monday … 6 = Sunday), or 7 for every night.
    var pickingNight by remember { mutableStateOf<Int?>(null) }
    fun changed() {
        Bedtime.reschedule(scope.context, prefs.nextAlarmMillis)
        NightRoutine.reschedule(scope.context, prefs.nextAlarmMillis)
        scope.refresh()
    }
    PlusScreenScaffold("Hora de dormir", scope.back) {
        val now = System.currentTimeMillis()
        val next = prefs.nextAlarmMillis
        val bedtime = Bedtime.nextBedtime(prefs, next, now)
        if (on && bedtime > 0) {
            item {
                SettingsGroup {
                    Column(Modifier.padding(16.dp)) {
                        val tonight = bedtime - now < 20 * 3_600_000L
                        Text(
                            if (tonight) {
                                val hour = java.util.Calendar.getInstance().apply { timeInMillis = bedtime }
                                    .get(java.util.Calendar.HOUR_OF_DAY)
                                if (hour in 6..17) "Hoy, a la cama a las" else "Esta noche, a la cama a las"
                            } else "Próxima vez, a la cama ${Bedtime.whenLabel(bedtime, now).substringBefore(" a las")}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = muted()
                        )
                        Text(Bedtime.timeLabel(bedtime), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                        val sleep = Bedtime.sleepUntilAlarm(prefs, bedtime, next)
                        Text(
                            if (sleep != null) "Alarma a las ${Bedtime.timeLabel(next)} · dormirás ${Bedtime.sleepLabel(sleep)}"
                            else "Sin alarma esa mañana",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (sleep != null && sleep < 6 * 60) ErrorText else muted()
                        )
                    }
                }
            }
        }
        if (next > now) item {
            SettingsGroup("Para despertar sin modorra") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val options = listOf(6, 5).map { cycles -> cycles to next - cycles * 90 * 60_000L - 15 * 60_000L }
                    Text(
                        options.joinToString("  ·  ") { (cycles, at) -> "${Bedtime.timeLabel(at)} (${cycles * 3 / 2}${if (cycles % 2 == 1) " h 30" else " h"})" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Para tu alarma de las ${Bedtime.timeLabel(next)}. El sueño va en ciclos de unos 90 min: despertar al final de uno, " +
                            "y no en pleno sueño profundo, quita gran parte de la resaca de la mañana. Ya cuenta 15 min para dormirte.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted()
                    )
                }
            }
        }
        item {
            SettingsGroup {
                SwitchSetting(
                    "Avisarme para ir a la cama",
                    on,
                    description = "Un aviso un rato antes y otro a la hora."
                ) { prefs.bedtimeEnabled = it; changed() }
            }
        }
        item {
            SettingsGroup("Cuándo") {
                ChoiceSetting(
                    "La hora de ir a la cama",
                    listOf(Bedtime.MODE_ALARM, Bedtime.MODE_FIXED),
                    prefs.bedtimeMode,
                    { if (it == Bedtime.MODE_FIXED) "Fija para cada noche" else "Según la alarma" },
                    on,
                    if (fixed) "Una hora para cada noche de la semana, haya alarma o no."
                    else "Cuenta hacia atrás desde la próxima alarma: si la cambias, cambia sola."
                ) { prefs.bedtimeMode = it; changed() }
                RowDivider()
                if (!fixed) {
                    StepperSetting(
                        "Horas de sueño",
                        Bedtime.sleepLabel(prefs.sleepMinutes),
                        on,
                        "Desde que te duermes hasta la alarma.",
                        canDecrease = prefs.sleepMinutes > 4 * 60,
                        canIncrease = prefs.sleepMinutes < 11 * 60,
                        onDecrease = { prefs.sleepMinutes -= 15; changed() },
                        onIncrease = { prefs.sleepMinutes += 15; changed() }
                    )
                } else {
                    Text(
                        "La noche del…",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted(),
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp)
                    )
                    val minutes = prefs.bedtimeDayMinutes
                    val mask = prefs.bedtimeDaysMask
                    Bedtime.DAY_NAMES.forEachIndexed { index, name ->
                        BedtimeNightRow(
                            name = name,
                            minute = minutes[index],
                            active = mask and (1 shl index) != 0,
                            enabled = on,
                            onPickTime = { pickingNight = index },
                            onToggle = { active ->
                                prefs.bedtimeDaysMask = if (active) mask or (1 shl index) else mask and (1 shl index).inv()
                                changed()
                            }
                        )
                    }
                    RowDivider()
                    ValueSetting("Misma hora todas las noches", "Elegir", on) { pickingNight = 7 }
                }
            }
        }
        item {
            SettingsGroup("Avisos") {
                StepperSetting(
                    "Primer aviso",
                    if (prefs.bedtimeLeadMinutes == 0) "Ninguno" else "${prefs.bedtimeLeadMinutes} min antes",
                    on,
                    "Para bajar la luz y dejar las pantallas.",
                    canDecrease = prefs.bedtimeLeadMinutes > 0,
                    canIncrease = prefs.bedtimeLeadMinutes < 120,
                    onDecrease = { prefs.bedtimeLeadMinutes = (prefs.bedtimeLeadMinutes - 5).coerceAtLeast(0); changed() },
                    onIncrease = { prefs.bedtimeLeadMinutes = (prefs.bedtimeLeadMinutes + 5).coerceAtMost(120); changed() }
                )
                RowDivider()
                StepperSetting(
                    "Tiempo para dormirte",
                    "${prefs.fallAsleepMinutes} min",
                    on,
                    if (fixed) "Se descuenta al calcular cuánto dormirás." else "Se suma a las horas de sueño.",
                    canDecrease = prefs.fallAsleepMinutes > 0,
                    canIncrease = prefs.fallAsleepMinutes < 60,
                    onDecrease = { prefs.fallAsleepMinutes = (prefs.fallAsleepMinutes - 5).coerceAtLeast(0); changed() },
                    onIncrease = { prefs.fallAsleepMinutes = (prefs.fallAsleepMinutes + 5).coerceAtMost(60); changed() }
                )
            }
        }
        item {
            Note(
                if (fixed) "Una hora antes de las 06:00 cuenta como madrugada: «viernes 00:30» es la noche del viernes al sábado."
                else "Las noches sin alarma no hay aviso. Para tenerlo siempre, elige «Fija para cada noche»."
            )
        }
    }

    pickingNight?.let { night ->
        val minutes = prefs.bedtimeDayMinutes
        TimeDialog(
            initialMinute = if (night == 7) minutes.first() else minutes[night],
            onDismiss = { pickingNight = null },
            onSave = { minute ->
                if (night == 7) {
                    prefs.bedtimeDayMinutes = List(7) { minute }
                } else {
                    prefs.bedtimeDayMinutes = minutes.toMutableList().also { it[night] = minute }
                    prefs.bedtimeDaysMask = prefs.bedtimeDaysMask or (1 shl night)
                }
                pickingNight = null
                changed()
            }
        )
    }
}

/** One night of the week: its bedtime (tap to change) and whether it has a reminder. */
@Composable
private fun BedtimeNightRow(
    name: String,
    minute: Int,
    active: Boolean,
    enabled: Boolean,
    onPickTime: () -> Unit,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onPickTime)
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, color = if (enabled && active) LocalContentColor.current else muted())
            if (active && minute < Bedtime.AFTER_MIDNIGHT_UNTIL) {
                Text("De madrugada", style = MaterialTheme.typography.bodySmall, color = muted())
            }
        }
        Text(
            if (active) AppBlocker.minuteLabel(minute) else "Sin aviso",
            style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) LocalContentColor.current else muted()
        )
        Spacer(Modifier.width(12.dp))
        Switch(checked = active, onCheckedChange = onToggle, enabled = enabled, colors = plusSwitchColors())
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
                    listOf(-1, 0, 2, 4, 8, 12),
                    prefs.protectHoursBefore,
                    { when (it) { -1 -> "Siempre"; 0 -> "Al sonar"; else -> "$it h antes" } },
                    editable && prefs.protectApp
                ) { prefs.protectHoursBefore = it; scope.refresh() }
            }
        }
        item {
            Note(
                "Así no puedes desactivarla de noche medio dormido. También se protege durante " +
                    "«¿Sigues despierto?» y los códigos de la rutina. Mientras está protegida no se puede " +
                    "cambiar la hora ni abrir las opciones de desarrollador, y si alguien apaga la " +
                    "protección, salta un aviso. Las horas de bloqueo de apps siempre están protegidas.\n\n" +
                    "Con «Siempre», para desinstalarla de verdad, apaga antes aquí «Proteger la app»."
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
        item { ProtectionStatus(scope, showSwitch = true) }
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

@Composable
internal fun MissionScreen(scope: ModuleScope) {
    PlusScreenScaffold("Retos para apagarla", scope.back) {
        if (scope.alarmLocked) item { LockedBanner(alarm = true) }
        item { HushAndBackup(scope) }
        item { MissionSettings(scope) }
        item { MissionExtras(scope) }
        item { AiExerciseSettings() }
        item {
            Note(
                "Escanear el código es solo la primera mitad: la alarma sigue sonando hasta que haces estos retos. " +
                    "Si sales de la pantalla, vuelve. A los 30 min se rinde, para que nunca suene para siempre."
            )
        }
    }
}

/**
 * The way out of a bad morning without cheating: silences (a «Silenciar» button over the ringing
 * alarm and on the challenges) and the spare code, for a lost code. Locked: only harder.
 */
@Composable
private fun HushAndBackup(scope: ModuleScope) {
    val prefs = scope.prefs
    val editable = !scope.alarmLocked
    val context = androidx.compose.ui.platform.LocalContext.current
    val coroutines = androidx.compose.runtime.rememberCoroutineScope()
    val register = androidx.activity.compose.rememberLauncherForActivityResult(
        com.sweak.qralarm.plus.scan.CodeScanActivity.Contract(allowBackup = true)
    ) { code ->
        if (code == null) return@rememberLauncherForActivityResult
        coroutines.launch {
            val known = runCatching { com.sweak.qralarm.plus.scan.CodeBook.list(context).map { it.value } }.getOrDefault(emptyList()) +
                listOfNotNull(prefs.missionWaterCode, prefs.unlockCode.takeIf { it.isNotBlank() })
            if (code in known) {
                android.widget.Toast.makeText(
                    context,
                    "Ese código ya lo usas para otra cosa: el de reserva tiene que ser otro distinto",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            } else {
                prefs.backupCode = code
                android.widget.Toast.makeText(context, "Código de reserva guardado. Guárdalo lejos del móvil.", android.widget.Toast.LENGTH_LONG).show()
                scope.refresh()
            }
        }
    }
    SettingsGroup("Silencios y código de reserva") {
        val mutes = prefs.missionMaxMutes
        StepperSetting(
            "Silencios por mañana",
            if (mutes == 0) "Ninguno" else "$mutes",
            true,
            "Botón «Silenciar» encima de la alarma mientras suena (para ir a por el código) y en los retos. Se comparten.",
            canDecrease = mutes > 0,
            canIncrease = editable && mutes < 10,
            onDecrease = { prefs.missionMaxMutes = mutes - 1; scope.refresh() },
            onIncrease = { prefs.missionMaxMutes = mutes + 1; scope.refresh() }
        )
        if (mutes > 0) {
            RowDivider()
            val muteS = prefs.missionMuteSeconds
            StepperSetting(
                "Cada silencio dura",
                com.sweak.qralarm.plus.wake.WakeMission.muteLabel(muteS),
                true,
                null,
                // Shorter is always allowed; longer, only away from the alarm.
                canDecrease = muteS > 15,
                canIncrease = editable && muteS < 300,
                onDecrease = { prefs.missionMuteSeconds = if (muteS <= 60) muteS - 15 else muteS - 30; scope.refresh() },
                onIncrease = { prefs.missionMuteSeconds = if (muteS < 60) muteS + 15 else muteS + 30; scope.refresh() }
            )
        }
        RowDivider()
        val backup = com.sweak.qralarm.plus.scan.BackupCode
        val set = backup.isSet(prefs)
        val again = backup.availableAgain(prefs)
        ActionSetting(
            "Código de reserva",
            when {
                !set -> "Un segundo QR, guardado lejos (un cajón, la cartera). Si pierdes un código, este vale en su lugar: en la alarma, el lavabo, los bloqueos y las rutinas."
                again != null -> "Gastado: lo has usado ${backup.MAX_USES} veces este mes. Vuelve a valer ${backup.dateLabel(again)}."
                else -> "Registrado. Es para emergencias: si lo usas ${backup.MAX_USES} veces en ${backup.WINDOW_DAYS} días, deja de valer hasta que pase ese tiempo. Te quedan ${backup.usesLeft(prefs)}."
            },
            "Registrar",
            ok = set && again == null,
            enabled = editable,
            doneAction = "Cambiar"
        ) { register.launch(null to "Escanea tu código de reserva (que no sea uno que ya uses)") }
        if (set && editable) {
            androidx.compose.material3.TextButton(
                colors = dialogButtonColors(),
                onClick = { prefs.backupCode = null; scope.refresh() },
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
            ) { Text("Quitar el código de reserva") }
        }
    }
}

/**
 * Exercises the sensors cannot see, counted by a cheap decision model from camera photos. The key
 * is typed here and stays on the phone (VisionAi keeps it out of backups and of the repository).
 */
@Composable
private fun AiExerciseSettings() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var provider by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(com.sweak.qralarm.plus.vision.VisionAi.provider(context))
    }
    var key by androidx.compose.runtime.remember(provider) {
        androidx.compose.runtime.mutableStateOf(com.sweak.qralarm.plus.vision.VisionAi.key(context, provider))
    }
    var typed by androidx.compose.runtime.remember(provider) { androidx.compose.runtime.mutableStateOf("") }
    SettingsGroup("Ejercicios con IA (prueba)") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                "La cámara manda una foto cada segundo a un modelo muy barato que dice si estás arriba o abajo, " +
                    "y cuenta las repeticiones. Unas milésimas de dólar por sesión, con tu propia cuenta. " +
                    "Las fotos van a sus servidores y no se guardan en el móvil.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.sweak.qralarm.plus.vision.VisionAi.Provider.entries.forEach { p ->
                    androidx.compose.material3.FilterChip(
                        selected = p == provider,
                        onClick = {
                            com.sweak.qralarm.plus.vision.VisionAi.setProvider(context, p)
                            provider = p
                        },
                        label = { Text(p.title) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val current = key
            if (current == null) {
                androidx.compose.material3.OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.trim() },
                    label = { Text("Tu clave de ${provider.title}") },
                    supportingText = { Text("Se crea en ${provider.where}. Se queda solo en este móvil.") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    enabled = typed.length >= 8,
                    onClick = {
                        com.sweak.qralarm.plus.vision.VisionAi.setKey(context, provider, typed)
                        key = typed
                        typed = ""
                    }
                ) { Text("Guardar la clave") }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Clave guardada: " + com.sweak.qralarm.plus.vision.VisionAi.masked(current),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        com.sweak.qralarm.plus.vision.VisionAi.setKey(context, provider, null)
                        key = null
                    }) { Text("Quitar") }
                }
            }
        }
        com.sweak.qralarm.plus.vision.AiExercise.entries.forEach { e ->
            RowDivider()
            ActionSetting(
                e.title,
                "10 ${e.unit} con ${e.provider(context).title}.",
                "Probar",
                ok = null,
                enabled = if (e.provider(context) == provider) key != null
                    else com.sweak.qralarm.plus.vision.VisionAi.key(context, e.provider(context)) != null
            ) { com.sweak.qralarm.plus.vision.AiExerciseActivity.start(context, e) }
        }
    }
}

/** Calm challenges, done after the physical ones: quiet while you do them. */
@Composable
private fun MissionExtras(scope: ModuleScope) {
    val prefs = scope.prefs
    val editable = !scope.alarmLocked
    if (!prefs.missionEnabled) return
    SettingsGroup("Para la cabeza (en silencio mientras los haces)") {
        com.sweak.qralarm.plus.wake.WakeMission.Extra.entries.forEachIndexed { i, e ->
            if (i > 0) RowDivider()
            val on = e.key in prefs.missionExtras
            val empty = e == com.sweak.qralarm.plus.wake.WakeMission.Extra.CREED && com.sweak.qralarm.plus.mind.Creed.isEmpty(prefs)
            SwitchSetting(
                e.title,
                on,
                editable || !on,
                if (empty) "Escribe antes tu código en «Mi código»." else e.how
            ) { prefs.missionExtras = if (it) prefs.missionExtras + e.key else prefs.missionExtras - e.key; scope.refresh() }
        }
    }
}

/** After the code, Despertar keeps ringing until these are done. Locked: only harder. */
@Composable
private fun MissionSettings(scope: ModuleScope) {
    val prefs = scope.prefs
    val editable = !scope.alarmLocked
    var choosing by remember { mutableStateOf(false) }
    if (choosing && (editable || prefs.missionWaterCode == null)) CodePicker({ choosing = false }) {
        choosing = false
        if (!prefs.isAlarmLocked() || prefs.missionWaterCode == null) {
            prefs.missionWaterCode = it.value
            scope.refresh()
        }
    }
    SettingsGroup("Para el cuerpo") {
        SwitchSetting(
            "Retos después del código",
            prefs.missionEnabled,
            editable || !prefs.missionEnabled,
            "Al escanear el código sigue sonando hasta que haces los retos. Mientras los haces se calla " +
                "sola un rato, y cada reto completado suma ${com.sweak.qralarm.plus.wake.WakeMission.BONUS_SECONDS} s de silencio."
        ) { prefs.missionEnabled = it; scope.refresh() }
        if (prefs.missionEnabled) {
            RowDivider()
            val n = prefs.missionSquats
            StepperSetting(
                "Sentadillas",
                if (n == 0) "No" else "$n",
                true,
                "El móvil las cuenta: solo valen las de verdad.",
                canDecrease = editable && n > 0,
                canIncrease = n < 50,
                onDecrease = { prefs.missionSquats = (n - 5).coerceAtLeast(0); scope.refresh() },
                onIncrease = { prefs.missionSquats = n + 5; scope.refresh() }
            )
            RowDivider()
            val p = prefs.missionPushups
            StepperSetting(
                "Flexiones",
                if (p == 0) "No" else "$p",
                true,
                "La cámara envía fotos a la IA configurada abajo. Sin clave, saldo o conexión, se omite este reto.",
                canDecrease = editable && p > 0,
                canIncrease = p < 50,
                onDecrease = { prefs.missionPushups = (p - 5).coerceAtLeast(0); scope.refresh() },
                onIncrease = { prefs.missionPushups = p + 5; scope.refresh() }
            )
            var testExercise by remember { mutableStateOf<AiExercise?>(null) }
            TextButton(onClick = { testExercise = AiExercise.PUSHUPS }, modifier = Modifier.fillMaxWidth()) {
                Text("Probar 3 flexiones con cámara")
            }
            RowDivider()
            val folds = prefs.missionHamstrings
            StepperSetting(
                "Estirar isquiotibiales",
                if (folds == 0) "No" else "$folds",
                true,
                "De pie, baja hacia los pies y vuelve a subir. Usa OpenAI Decisions. Si falta la clave, el saldo o la conexión, se omite.",
                canDecrease = editable && folds > 0,
                canIncrease = folds < 60,
                onDecrease = { prefs.missionHamstrings = folds - 1; scope.refresh() },
                onIncrease = { prefs.missionHamstrings = folds + 1; scope.refresh() }
            )
            TextButton(onClick = { testExercise = AiExercise.HAMSTRINGS }, modifier = Modifier.fillMaxWidth()) {
                Text("Probar 3 estiramientos con cámara")
            }
            testExercise?.let { exercise ->
                var count by remember { mutableStateOf(0) }
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { testExercise = null },
                    title = { Text("${exercise.title} · $count / 3") },
                    text = {
                        Column {
                            if (count < 3) {
                                Text(exercise.setup)
                                com.sweak.qralarm.plus.vision.ExerciseCamera(
                                    exercise = exercise,
                                    count = count,
                                    target = 3,
                                    onRep = { count++ }, onSkip = { testExercise = null }
                                )
                            } else Text("¡Prueba completada!")
                        }
                    },
                    confirmButton = { TextButton(onClick = { testExercise = null }) { Text("Cerrar") } }
                )
            }
            RowDivider()
            SwitchSetting(
                "Encender la luz",
                prefs.missionLight,
                editable || !prefs.missionLight,
                "El sensor de luz del móvil tiene que notar luz de verdad."
            ) { prefs.missionLight = it; scope.refresh() }
            RowDivider()
            SwitchSetting(
                "Agua fría en la cara",
                prefs.missionWater,
                editable || !prefs.missionWater,
                "Agua fría en la cara y la nuca. Con un código junto al lavabo, lo escaneas allí; sin él, lo confirmas a los 30 s."
            ) { prefs.missionWater = it; scope.refresh() }
            if (prefs.missionWater) {
                RowDivider()
                val code = prefs.missionWaterCode
                ActionSetting(
                    "Código del lavabo",
                    if (code == null) "Opcional: con un código junto al lavabo, tendrás que ir hasta allí para escanearlo."
                    else savedLabel(code),
                    "Registrar",
                    ok = code != null,
                    enabled = editable || code == null,
                    doneAction = "Cambiar"
                ) { choosing = true }
            }
            RowDivider()
            ActionSetting(
                "Probar los retos",
                "Suenan y se ven como por la mañana.",
                "Probar",
                ok = null,
                enabled = com.sweak.qralarm.plus.wake.WakeMission.isEnabled(prefs) &&
                    !com.sweak.qralarm.plus.wake.WakeMission.isActive(prefs)
            ) { com.sweak.qralarm.plus.wake.WakeMission.start(scope.context, null, test = true) }
        }
    }
}
