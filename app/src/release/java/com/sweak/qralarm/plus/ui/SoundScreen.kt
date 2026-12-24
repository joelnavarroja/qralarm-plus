package com.sweak.qralarm.plus.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.core.domain.alarm.Alarm
import com.sweak.qralarm.plus.sleep.Bedtime
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.scan.CodeScanActivity
import com.sweak.qralarm.plus.wake.WakeCheck
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek

/*
 * The alarm's sound, from Despertar: tone (with a preview), volume, vibration and the gradual rise.
 * The values live in QRAlarm's own alarms (edited through [Upstream]), so QRAlarm's editor and this
 * screen always agree, and an upstream update keeps working.
 */

private const val MIN_VOLUME = 30

internal fun ringtoneLabel(ringtone: Alarm.Ringtone): String = when (ringtone.name) {
    "GENTLE_GUITAR" -> "Guitarra suave"
    "KALIMBA" -> "Kalimba"
    "CLASSIC_ALARM" -> "Alarma clásica"
    "ALARM_CLOCK" -> "Despertador de campana"
    "ROOSTER" -> "Gallo"
    "AIR_HORN" -> "Bocina"
    "SYSTEM_DEFAULT" -> "Tono de alarma del móvil"
    "CUSTOM_SOUND" -> "Tu propio sonido"
    else -> ringtone.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

private fun secondsLabel(seconds: Int): String = when {
    seconds == 0 -> "No"
    seconds < 60 -> "$seconds s"
    seconds % 60 == 0 -> "${seconds / 60} min"
    else -> "${seconds / 60} min ${seconds % 60} s"
}

/** "Kalimba · 80 % · vibración · sube en 30 s". */
internal fun soundSummary(alarm: Alarm): String = listOfNotNull(
    ringtoneLabel(alarm.ringtone),
    Upstream.volumePercent(alarm)?.let { "$it %" },
    if (alarm.areVibrationsEnabled) "vibración" else null,
    if (alarm.gentleWakeUpDurationInSeconds > 0) "sube en ${secondsLabel(alarm.gentleWakeUpDurationInSeconds)}" else null
).joinToString(" · ")

private val DAY_LETTERS = listOf(
    DayOfWeek.MONDAY to "L", DayOfWeek.TUESDAY to "M", DayOfWeek.WEDNESDAY to "X", DayOfWeek.THURSDAY to "J",
    DayOfWeek.FRIDAY to "V", DayOfWeek.SATURDAY to "S", DayOfWeek.SUNDAY to "D"
)

/** "07:00 · L-V", "07:30 · Gimnasio". */
private fun alarmLabel(alarm: Alarm): String {
    val time = AppBlocker.minuteLabel(alarm.alarmHourOfDay * 60 + alarm.alarmMinute)
    val extra = alarm.alarmLabel?.takeIf { it.isNotBlank() } ?: when (val mode = alarm.repeatingMode) {
        is Alarm.RepeatingMode.Days -> {
            val days = mode.repeatingDaysOfWeek.toSet()
            when {
                days.size == 7 -> "todos los días"
                days.size == 5 && DayOfWeek.SATURDAY !in days && DayOfWeek.SUNDAY !in days -> "L-V"
                else -> DAY_LETTERS.filter { it.first in days }.joinToString("") { it.second }
            }
        }
        else -> "una vez"
    }
    return "$time · $extra"
}

/** Plays a short preview of a tone on the alarm stream; one at a time. */
private class Preview(private val context: Context) {
    private var player: MediaPlayer? = null

    fun play(uri: Uri, onEnd: () -> Unit) {
        stop()
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { onEnd() }
                setOnErrorListener { _, _, _ -> onEnd(); true }
                prepareAsync()
            }
        } catch (_: Throwable) {
            onEnd()
            null
        }
    }

    fun stop() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }
}

@Composable
internal fun SoundScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    // Near the alarm it can only get harder to sleep through: louder, sooner, shorter silence.
    val editable = !scope.alarmLocked
    val coroutines = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    val alarms by produceState<List<Alarm>?>(null, reload, scope.version) {
        value = runCatching { Upstream.allAlarms(context) }.getOrDefault(emptyList())
            .sortedBy { it.alarmHourOfDay * 60 + it.alarmMinute }
    }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var saving by remember { mutableStateOf(false) }
    val preview = remember { Preview(context) }
    var playing by remember { mutableStateOf<Alarm.Ringtone?>(null) }
    DisposableEffect(Unit) { onDispose { preview.stop() } }
    // A preview stops by itself after a while: it is a taste, not the whole song.
    LaunchedEffect(playing) {
        if (playing != null) {
            delay(15_000)
            preview.stop()
            playing = null
        }
    }

    val list = alarms
    val alarm = list?.firstOrNull { it.alarmId == selectedId }
        ?: list?.filter { it.isAlarmEnabled }?.minByOrNull { it.nextAlarmTimeInMillis }
        ?: list?.firstOrNull()

    // The home screen shows the sound of the next alarm.
    LaunchedEffect(list) {
        val next = list?.filter { it.isAlarmEnabled }?.minByOrNull { it.nextAlarmTimeInMillis } ?: return@LaunchedEffect
        prefs.alarmSoundSummary = soundSummary(next)
    }

    fun edit(newFile: String? = null, ids: List<Long>? = null, change: (Alarm) -> Alarm) {
        val target = alarm ?: return
        saving = true
        coroutines.launch {
            var ok = true
            for (id in ids ?: listOf(target.alarmId)) {
                ok = Upstream.editAlarmSound(context, id, if (id == target.alarmId) newFile else null, change) && ok
            }
            saving = false
            if (!ok) Toast.makeText(context, "No se pudo guardar el sonido", Toast.LENGTH_LONG).show()
            reload++
        }
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) edit(newFile = uri.toString()) { it.copy(ringtone = Upstream.customRingtone) }
    }

    var codeFor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Long?>(null) }
    val scanCode = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { code ->
        val id = codeFor
        codeFor = null
        if (code != null && id != null) {
            saving = true
            coroutines.launch {
                val ok = runCatching { Upstream.setAlarmCode(context, id, code) }.getOrDefault(false)
                saving = false
                Toast.makeText(
                    context,
                    if (ok) "Guardado: esta alarma se apaga con ese código" else "No se pudo guardar el código",
                    Toast.LENGTH_LONG
                ).show()
                reload++
            }
        }
    }

    fun togglePreview(ringtone: Alarm.Ringtone, customUri: String?) {
        if (playing == ringtone) {
            preview.stop()
            playing = null
            return
        }
        val uri = Upstream.ringtoneUri(context, ringtone, customUri)
        if (uri == null) {
            Toast.makeText(context, "Este sonido no está disponible", Toast.LENGTH_SHORT).show()
            return
        }
        playing = ringtone
        preview.play(uri) { playing = null }
    }

    PlusScreenScaffold("Sonido de la alarma", scope.back) {
        if (scope.alarmLocked) item { LockedBanner(alarm = true) }

        if (list == null) {
            item {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            return@PlusScreenScaffold
        }
        if (alarm == null) {
            item {
                SettingsGroup {
                    Column(Modifier.padding(20.dp)) {
                        Text("Aún no tienes alarmas", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Crea una y vuelve aquí para elegir cómo suena.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = muted(),
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                        )
                        FilledTonalButton(onClick = { openAlarms(context) }) { Text("Crear alarma") }
                    }
                }
            }
            return@PlusScreenScaffold
        }

        // Which alarm: chips when there are several.
        item {
            Column(Modifier.padding(horizontal = 4.dp)) {
                if (list.size > 1) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        list.forEach { item ->
                            FilterChip(
                                selected = item.alarmId == alarm.alarmId,
                                onClick = { selectedId = item.alarmId },
                                label = { Text(alarmLabel(item)) },
                                leadingIcon = if (item.alarmId == alarm.alarmId) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                } else null
                            )
                        }
                    }
                } else {
                    Text(alarmLabel(alarm), style = MaterialTheme.typography.titleMedium)
                }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        soundSummary(alarm),
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
        }

        item {
            SettingsGroup("Código para apagarla") {
                val code = if (Upstream.usesCode(alarm)) Upstream.codeOf(alarm) else null
                ActionSetting(
                    "QR o código de barras",
                    when {
                        code != null -> "Registrado: ${code.take(40)}. Mientras suena, usa «Escanear con zoom» si la cámara no lo lee."
                        Upstream.usesCode(alarm) -> "Ahora se apaga con cualquier código. Registra uno que esté lejos de la cama."
                        else -> "Esta alarma se apaga sin código. Registra uno que esté lejos de la cama."
                    },
                    "Registrar",
                    ok = code != null,
                    enabled = editable && !saving,
                    doneAction = "Cambiar"
                ) {
                    codeFor = alarm.alarmId
                    scanCode.launch(null to "Escanea el QR o código de barras que apagará la alarma")
                }
            }
        }

        item {
            SettingsGroup("Tono") {
                Upstream.builtInRingtones.forEachIndexed { index, ringtone ->
                    if (index > 0) RowDivider()
                    ToneRow(
                        title = ringtoneLabel(ringtone),
                        selected = alarm.ringtone == ringtone,
                        playing = playing == ringtone,
                        enabled = editable,
                        onSelect = { edit { it.copy(ringtone = ringtone) } },
                        onPreview = { togglePreview(ringtone, null) }
                    )
                }
                RowDivider()
                val custom = Upstream.customRingtone
                val hasFile = alarm.customRingtoneUriString != null
                ToneRow(
                    title = ringtoneLabel(custom),
                    subtitle = if (hasFile) "Tu canción o audio, guardado en la app" else "Elige una canción o audio del móvil",
                    selected = alarm.ringtone == custom,
                    playing = playing == custom,
                    enabled = editable,
                    canPreview = hasFile,
                    onSelect = {
                        if (hasFile) edit { it.copy(ringtone = custom) } else pickFile.launch(arrayOf("audio/*"))
                    },
                    onPreview = { togglePreview(custom, alarm.customRingtoneUriString) }
                )
                if (alarm.ringtone == custom || hasFile) {
                    Row(Modifier.padding(start = 56.dp, bottom = 10.dp)) {
                        OutlinedButton(
                            onClick = { pickFile.launch(arrayOf("audio/*")) },
                            enabled = editable,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (hasFile) "Cambiar archivo" else "Elegir archivo")
                        }
                    }
                }
            }
        }

        item {
            val percent = Upstream.volumePercent(alarm)
            SettingsGroup("Volumen") {
                SwitchSetting(
                    title = "Volumen fijo",
                    checked = percent != null,
                    enabled = editable || percent == null,
                    description = if (percent != null) "Al sonar, pone el volumen de alarma a este nivel aunque lo hayas bajado."
                    else "Suena con el volumen de alarma del móvil."
                ) { on -> edit { it.copy(alarmVolumeMode = Upstream.volumeMode(if (on) 80 else null)) } }
                if (percent != null) {
                    RowDivider()
                    StepperSetting(
                        title = "Nivel",
                        value = "$percent %",
                        description = "Mínimo $MIN_VOLUME %: más bajo no despierta a nadie.",
                        canDecrease = editable && percent > MIN_VOLUME,
                        canIncrease = percent < 100,
                        onDecrease = { edit { it.copy(alarmVolumeMode = Upstream.volumeMode((percent - 10).coerceAtLeast(MIN_VOLUME))) } },
                        onIncrease = { edit { it.copy(alarmVolumeMode = Upstream.volumeMode((percent + 10).coerceAtMost(100))) } }
                    )
                }
            }
        }

        item {
            SettingsGroup("Al sonar") {
                SwitchSetting("Vibración", alarm.areVibrationsEnabled, editable || !alarm.areVibrationsEnabled) { on ->
                    edit { it.copy(areVibrationsEnabled = on) }
                }
                RowDivider()
                ChoiceSetting(
                    title = "Subida gradual",
                    options = Upstream.gentleWakeUpSeconds.filter { editable || it <= alarm.gentleWakeUpDurationInSeconds },
                    selected = alarm.gentleWakeUpDurationInSeconds,
                    label = ::secondsLabel,
                    enabled = editable || alarm.gentleWakeUpDurationInSeconds > 0,
                    description = "Empieza bajito y sube hasta el volumen en este tiempo."
                ) { seconds -> edit { it.copy(gentleWakeUpDurationInSeconds = seconds) } }
                if (alarm.isUsingCode) {
                    MoreOptions("sound_code", "Más opciones") {
                        var hush by remember { mutableIntStateOf(prefs.scanMuteSeconds) }
                        StepperSetting(
                            title = "Silencio al pulsar «Detener»",
                            value = if (hush == 0) "No" else "$hush s",
                            description = if (hush == 0) "Sigue sonando mientras vas a escanear el código."
                            else "Al abrir la cámara, el sonido para $hush s; la vibración sigue a golpes al azar. " +
                                "Después vuelve a sonar hasta que escanees. Vale para todas las alarmas.",
                            canDecrease = hush > 0,
                            canIncrease = editable && hush < 15,
                            onDecrease = { hush = (hush - 1).coerceAtLeast(0); prefs.scanMuteSeconds = hush },
                            onIncrease = { hush = (hush + 1).coerceAtMost(15); prefs.scanMuteSeconds = hush }
                        )
                        RowDivider()
                        var lock by remember { mutableIntStateOf(prefs.alarmEditLockMinutes) }
                        StepperSetting(
                            title = "Puedes cambiarla hasta",
                            value = if (lock % 60 == 0) "${lock / 60} h antes" else "${lock / 60} h ${lock % 60} min antes",
                            description = "Hasta entonces la cambias o la apagas sin código (una noche que te acuestas tarde). " +
                                "Más cerca de la hora, solo escaneando. Vale para todas las alarmas.",
                            canDecrease = editable && lock > 30,
                            canIncrease = lock < 240,
                            onDecrease = {
                                lock = (lock - 30).coerceAtLeast(30); prefs.alarmEditLockMinutes = lock
                                com.sweak.qralarm.plus.guard.GuardService.instance?.capCancelLock()
                            },
                            onIncrease = {
                                lock = (lock + 30).coerceAtMost(240); prefs.alarmEditLockMinutes = lock
                                val value = lock
                                edit(ids = list.orEmpty().filter { it.isUsingCode }.map { it.alarmId }) { it.copy(cancelLockDurationInMinutes = value) }
                            }
                        )
                    }
                }
            }
        }

        if (list.size > 1) {
            item {
                val others = list.filter { it.alarmId != alarm.alarmId }
                val customTone = alarm.ringtone == Upstream.customRingtone
                OutlinedButton(
                    onClick = {
                        val source = alarm
                        edit(ids = others.map { it.alarmId }) {
                            it.copy(
                                ringtone = if (customTone) it.ringtone else source.ringtone,
                                alarmVolumeMode = source.alarmVolumeMode,
                                areVibrationsEnabled = source.areVibrationsEnabled,
                                gentleWakeUpDurationInSeconds = source.gentleWakeUpDurationInSeconds,
                                temporaryMuteDurationInSeconds = source.temporaryMuteDurationInSeconds
                            )
                        }
                        Toast.makeText(context, "Aplicado a ${others.size + 1} alarmas", Toast.LENGTH_SHORT).show()
                    },
                    enabled = editable && !saving,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Usar estos ajustes en todas las alarmas") }
                if (customTone) {
                    Text(
                        "Tu propio sonido se elige alarma por alarma; el resto de ajustes sí se copia.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted(),
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                    )
                }
            }
        }

        item {
            SettingsGroup("Avisos de Despertar") {
                MoreOptions("sound_notifs", "Elegir el sonido de cada aviso", divider = false) {
                    NotificationSoundRow("Objetivos del día", "A la hora de cada objetivo y el repaso de la noche") {
                        DayPlans.channelSettingsIntent(context)
                    }
                    RowDivider()
                    NotificationSoundRow("Fin del pomodoro", "Cuando acaba un pomodoro o un descanso") {
                        Pomodoro.channels(context)
                        channelIntent(context, "despertar_focus_done")
                    }
                    RowDivider()
                    NotificationSoundRow("Hora de dormir", "El aviso para ir a la cama") {
                        Bedtime.ensureAlertChannel(context)
                        channelIntent(context, Bedtime.ALERT_CHANNEL_ID)
                    }
                    RowDivider()
                    NotificationSoundRow("Rutina de noche", "Cuando empieza y cuando llega cada paso") {
                        com.sweak.qralarm.plus.routine.RoutineEngine.ensureAlertChannel(context)
                        channelIntent(context, com.sweak.qralarm.plus.routine.RoutineEngine.ALERT_CHANNEL_ID)
                    }
                    RowDivider()
                    NotificationSoundRow("¿Sigues despierto?", "La comprobación tras apagar la alarma") {
                        WakeCheck.ensureChannel(context)
                        channelIntent(context, "despertar_wake_check")
                    }
                }
            }
        }

        item {
            Note(
                "Se guarda al momento en la alarma: QRAlarm y Despertar ven lo mismo. Cerca de la hora de la alarma " +
                    "solo puedes hacerla más fuerte, para que no la dejes en silencio la noche antes. " +
                    "Un bloqueo de apps no la toca."
            )
        }
    }
}

private fun channelIntent(context: Context, channel: String) = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    .putExtra(Settings.EXTRA_CHANNEL_ID, channel)

@Composable
private fun NotificationSoundRow(title: String, description: String, intent: () -> Intent) {
    val context = androidx.compose.ui.platform.LocalContext.current
    ValueSetting(title, "Elegir", description = description) {
        runCatching { context.startActivity(intent()) }
    }
}

/** One tone: tap to choose it, ▶ to hear it. */
@Composable
private fun ToneRow(
    title: String,
    selected: Boolean,
    playing: Boolean,
    enabled: Boolean,
    subtitle: String? = null,
    canPreview: Boolean = true,
    onSelect: () -> Unit,
    onPreview: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onSelect)
            .background(if (selected) LocalContentColor.current.copy(alpha = 0.06f) else androidx.compose.ui.graphics.Color.Transparent)
            .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect, enabled = enabled)
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = muted())
        }
        if (canPreview) {
            IconButton(onClick = onPreview) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(LocalContentColor.current.copy(alpha = if (playing) 0.22f else 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Parar" else "Escuchar «$title»"
                    )
                }
            }
        }
    }
}
