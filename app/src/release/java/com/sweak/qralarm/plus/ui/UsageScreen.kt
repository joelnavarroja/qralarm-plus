package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.focus.AppLimit
import com.sweak.qralarm.plus.focus.AppUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * The apps opened each day (time and times opened) and the ones left alone, with the pause
 * before opening switched on or off for each one right there.
 */
@Composable
internal fun UsageScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    var offset by remember { mutableIntStateOf(0) }
    var showUnopened by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf(AppBlocker.cachedApps()) }
    LaunchedEffect(Unit) { apps = withContext(Dispatchers.IO) { AppBlocker.launchableApps(context) } }
    val day = remember(scope.version, offset) { AppUsage.day(prefs, offset) }
    val paused = prefs.pausePkgs
    val limited = prefs.limitPkgs

    fun setPause(pkg: String, on: Boolean) {
        prefs.pausePkgs = if (on) paused + pkg else paused - pkg
        if (on) prefs.pauseEnabled = true
        scope.refresh()
    }

    PlusScreenScaffold(title = "Qué abres", onBack = scope.back) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { offset-- }, enabled = offset > -13) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Día anterior")
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(dayLabel(offset), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val total = day.values.sumOf { it.millis }
                    val opens = day.values.sumOf { it.opens }
                    Text(
                        "${AppLimit.duration(total)} en apps · $opens ${if (opens == 1) "vez" else "veces"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted()
                    )
                }
                IconButton(onClick = { offset++ }, enabled = offset < 0) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Día siguiente")
                }
            }
        }
        val opened = day.filter { it.value.opens > 0 || it.value.millis >= 30_000L }.entries
            .sortedWith(compareByDescending<Map.Entry<String, AppUsage.Day>> { it.value.millis }.thenByDescending { it.value.opens })
        item {
            SettingsGroup("Abiertas") {
                if (opened.isEmpty()) {
                    Text(
                        if (AppUsage.hasData(prefs)) "Ninguna este día." else "Aún no hay datos: se apunta desde ahora, con la protección activa.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted(),
                        modifier = Modifier.padding(16.dp)
                    )
                }
                opened.forEachIndexed { i, (pkg, use) ->
                    if (i > 0) RowDivider()
                    val detail = listOfNotNull(
                        "${use.opens} ${if (use.opens == 1) "vez" else "veces"}",
                        "con tiempo".takeIf { pkg in limited }
                    ).joinToString(" · ")
                    UsageAppRow(pkg, AppBlocker.cachedLabel(context, pkg), detail, AppLimit.duration(use.millis), pkg in paused) { setPause(pkg, it) }
                }
            }
        }
        val unopened = apps.orEmpty().filter { it.packageName !in day.keys || day[it.packageName]?.let { d -> d.opens == 0 && d.millis < 30_000L } == true }
        if (unopened.isNotEmpty()) item {
            SettingsGroup("Sin abrir") {
                Row(
                    Modifier.fillMaxWidth().clickable { showUnopened = !showUnopened }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${unopened.size} apps que no has tocado" + if (offset == 0) " hoy" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Text(if (showUnopened) "Ocultar" else "Ver", color = muted())
                }
                if (showUnopened) unopened.forEach { app ->
                    RowDivider()
                    UsageAppRow(app.packageName, app.label, null, null, app.packageName in paused) { setPause(app.packageName, it) }
                }
            }
        }
        item {
            Note(
                "El interruptor pone o quita la pausa para pensar antes de abrir cada app. " +
                    "Se cuenta con la protección activa; la pantalla de inicio y Despertar no cuentan."
            )
        }
    }
}

@Composable
private fun UsageAppRow(pkg: String, label: String, detail: String?, time: String?, paused: Boolean, onPause: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(pkg)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = muted())
        }
        if (time != null) {
            Text(time, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(12.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Pausa", style = MaterialTheme.typography.labelSmall, color = muted())
            Switch(checked = paused, onCheckedChange = onPause, colors = plusSwitchColors())
        }
    }
}

private fun dayLabel(offset: Int): String = when (offset) {
    0 -> "Hoy"
    -1 -> "Ayer"
    else -> SimpleDateFormat("EEEE d", Locale("es", "ES"))
        .format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }.time)
        .replaceFirstChar { it.uppercase() }
}
