package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs

/** The app's colours by day, to choose: the gradient behind every screen. */
internal enum class AppTheme(val key: String, val label: String, val top: Color, val bottom: Color) {
    CALM("calm", "Calma", Color(0xFF0E1B2C), Color(0xFF2A4F50)),
    QRALARM("qralarm", "Violeta", Color(0xFF2E2157), Color(0xFF1B1C47)),
    OCEAN("ocean", "Océano", Color(0xFF0E3B4F), Color(0xFF0A1C33)),
    FOREST("forest", "Bosque", Color(0xFF173D2E), Color(0xFF0C2120)),
    SUNSET("sunset", "Atardecer", Color(0xFF5A2140), Color(0xFF7A3A1E)),
    LAVA("lava", "Lava", Color(0xFF5C1414), Color(0xFF2A0A12)),
    GOLD("gold", "Oro", Color(0xFF4A3A12), Color(0xFF1F1708)),
    ROSE("rose", "Rosa", Color(0xFF5B2350), Color(0xFF2B1238)),
    GRAPHITE("graphite", "Grafito", Color(0xFF2A2D33), Color(0xFF111215));

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: CALM

        /** The chosen theme, read by every screen (changes show at once). */
        val current = mutableStateOf<AppTheme?>(null)

        fun get(prefs: PlusPrefs): AppTheme = current.value ?: of(prefs.themeKey).also { current.value = it }

        fun set(prefs: PlusPrefs, theme: AppTheme) {
            prefs.themeKey = theme.key
            current.value = theme
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val chosen = AppTheme.get(prefs)
    PlusScreenScaffold("Colores", scope.back) {
        item {
            SettingsGroup("Color de la app") {
                FlowRow(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    AppTheme.entries.forEach { theme ->
                        Column(
                            Modifier.width(72.dp).clickable { AppTheme.set(prefs, theme); scope.refresh() },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val selected = theme == chosen
                            androidx.compose.foundation.layout.Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Brush.verticalGradient(listOf(theme.top, theme.bottom)))
                                    .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.25f), CircleShape)
                            )
                            Text(
                                theme.label,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
        item {
            SettingsGroup {
                SwitchSetting(
                    "Seguir al cielo",
                    prefs.skyFollow,
                    description = "Amanecer al despertar, atardecer antes de dormir y oscuro sin azul por la noche. " +
                        "Apagado, el color elegido se queda todo el día."
                ) { prefs.skyFollow = it; AppTheme.current.value = null; scope.refresh() }
            }
        }
    }
}
