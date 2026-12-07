package com.sweak.qralarm.plus.ui

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.sweak.qralarm.plus.backup.Backup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

private fun backupDate(at: Long) = SimpleDateFormat("d MMM yyyy, HH:mm", Spanish).format(Date(at))

internal fun backupSummary(at: Long): String =
    if (at <= 0L) "Sin copia todavía: hazla antes de cambiar de móvil" else "Última copia: ${backupDate(at)}"

@Composable
internal fun BackupScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    val coroutines = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var toRestore by remember { mutableStateOf<Pair<Uri, Backup.Info>?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        coroutines.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Backup.export(context, uri) } }
            busy = false
            result.onSuccess {
                Toast.makeText(context, "Copia guardada (${it.photos} fotos)", Toast.LENGTH_LONG).show()
                scope.refresh()
            }.onFailure { Toast.makeText(context, "No se ha podido guardar: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutines.launch {
            val info = withContext(Dispatchers.IO) { Backup.inspect(context, uri) }
            if (info == null) Toast.makeText(context, "Ese archivo no es una copia de Despertar", Toast.LENGTH_LONG).show()
            else toRestore = uri to info
        }
    }

    PlusScreenScaffold(title = "Copia de seguridad", onBack = scope.back) {
        item {
            SettingsGroup("Guardar") {
                ValueSetting(
                    "Guardar una copia",
                    if (busy) "Guardando…" else "Guardar",
                    enabled = !busy,
                    description = backupSummary(prefs.lastBackupAt)
                ) { save.launch(Backup.fileName()) }
            }
        }
        item {
            SettingsGroup("Recuperar") {
                ValueSetting(
                    "Recuperar una copia",
                    "Elegir archivo",
                    enabled = !scope.locked && !busy,
                    description = if (scope.locked) "Ahora no: hay un bloqueo o la alarma está cerca (${lockReason(prefs)})."
                    else "En el móvil nuevo: instala Despertar, ábrelo y elige aquí el archivo."
                ) { pick.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
            }
        }
        item {
            Note(
                "Un solo archivo con todo: tus alarmas, las rutinas, el plan, los bloqueos, Mi código, tus victorias y las fotos " +
                    "de tus momentos. Guárdalo en Drive o envíatelo, y ábrelo desde el móvil nuevo."
            )
        }
    }

    toRestore?.let { (uri, info) ->
        AlertDialog(
            onDismissRequest = { toRestore = null },
            title = { Text("¿Recuperar esta copia?") },
            text = {
                Text(
                    "Copia del ${backupDate(info.at)}" +
                        (if (info.hasAlarms) ", con tus alarmas" else "") +
                        (if (info.moments > 0) ", ${info.moments} momentos" else "") +
                        (if (info.photos > 0) " y ${info.photos} ${if (info.photos == 1) "foto" else "fotos"}" else "") +
                        ".\n\nSustituye todo lo que hay ahora en este móvil. La app se cerrará y se volverá a abrir."
                )
            },
            confirmButton = {
                TextButton(colors = dialogButtonColors(), onClick = {
                    toRestore = null
                    busy = true
                    coroutines.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { Backup.restore(context, uri) } }
                        busy = false
                        result.onSuccess { (context as? Activity)?.let(Backup::restart) }
                            .onFailure { Toast.makeText(context, "No se ha podido recuperar: ${it.message}", Toast.LENGTH_LONG).show() }
                    }
                }) { Text("Recuperar") }
            },
            dismissButton = { TextButton(colors = dialogButtonColors(), onClick = { toRestore = null }) { Text("Cancelar") } }
        )
    }
}
