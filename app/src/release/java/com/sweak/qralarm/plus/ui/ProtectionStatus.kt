package com.sweak.qralarm.plus.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import com.sweak.qralarm.plus.guard.GuardAlert
import com.sweak.qralarm.plus.guard.GuardHeal
import com.sweak.qralarm.plus.guard.GuardService

internal fun openProtectionSettings(context: Context) {
    runCatching { context.startActivity(GuardService.settingsIntent()) }
        .recoverCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
}

internal fun openBatterySettings(context: Context) {
    val uri = Uri.fromParts("package", context.packageName, null)
    runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, uri)) }
        .recoverCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        .recoverCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)) }
}

@Composable
internal fun ProtectionStatus(scope: ModuleScope, showSwitch: Boolean = false) {
    val context = scope.context
    val running = GuardService.isRunning()
    val restricted = !context.getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(context.packageName)
    val connected = runCatching { GuardHeal.isEnabled(context) }.getOrDefault(false)
    SettingsGroup {
        if (!running) {
            ActionSetting(
                if (connected) "Protección desconectada" else "Falta accesibilidad",
                if (connected) "Si sigue sin conectar, desactiva y vuelve a activar Despertar · Protección."
                else "Activa Despertar · Protección para recuperar las pausas y los bloqueos.",
                if (connected) "Revisar" else "Activar", ok = false
            ) { openProtectionSettings(context) }
        }
        if (!showSwitch && restricted) {
            RowDivider()
            ActionSetting("Batería", "Permite que Despertar siga funcionando en segundo plano.",
                "Revisar", ok = null) { openBatterySettings(context) }
        }
        if (showSwitch) {
            if (!running) RowDivider()
            SwitchSetting("Avisar si se pierde la accesibilidad", scope.prefs.guardReminders,
                description = "Después de activarla, recibirás como máximo un recordatorio al día si sigue desconectada, y otro antes de dormir si tienes alarma.") {
                scope.prefs.guardReminders = it
                GuardAlert.monitor(context, it)
                scope.refresh()
            }
        }
    }
}
