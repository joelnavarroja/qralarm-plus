package com.sweak.qralarm.plus.ui

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.night.NightColors

internal fun nightColorsSummary(prefs: PlusPrefs): String =
    if (!prefs.nightColors) "Desactivado"
    else "De ${AppBlocker.minuteLabel(prefs.nightColorsFrom)} a ${AppBlocker.minuteLabel(prefs.nightColorsTo)}" +
        if (NightColors.isNight(prefs)) " · ahora" else ""

@Composable
internal fun NightColorsScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    // 0 = from, 1 = to
    var picking by remember { mutableStateOf<Int?>(null) }
    fun changed() {
        (scope.context as? Activity)?.let(NightColors::apply)
        scope.refresh()
    }
    PlusScreenScaffold("Colores de noche", scope.back) {
        item {
            SettingsGroup {
                SwitchSetting(
                    "Quitar los azules por la noche",
                    prefs.nightColors,
                    description = "Toda la app en tonos cálidos, sin luz azul: también la lista de alarmas."
                ) { prefs.nightColors = it; changed() }
            }
        }
        item {
            SettingsGroup("Cuándo") {
                ValueSetting("Desde", AppBlocker.minuteLabel(prefs.nightColorsFrom), enabled = prefs.nightColors) { picking = 0 }
                RowDivider()
                ValueSetting("Hasta", AppBlocker.minuteLabel(prefs.nightColorsTo), enabled = prefs.nightColors) { picking = 1 }
            }
        }
        item {
            Note("La luz azul de la pantalla le dice al cuerpo que es de día. Con esto, la app deja de dársela a partir de la hora que elijas.")
        }
    }
    picking?.let { which ->
        TimeDialog(
            initialMinute = if (which == 0) prefs.nightColorsFrom else prefs.nightColorsTo,
            onDismiss = { picking = null },
            onSave = {
                if (which == 0) prefs.nightColorsFrom = it else prefs.nightColorsTo = it
                picking = null
                changed()
            }
        )
    }
}
