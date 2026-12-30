package com.sweak.qralarm.plus.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.sweak.qralarm.app.activity.MainActivity
import com.sweak.qralarm.core.designsystem.theme.BlueZodiac
import com.sweak.qralarm.core.designsystem.theme.Jacarta
import com.sweak.qralarm.core.designsystem.theme.QRAlarmTheme
import com.sweak.qralarm.core.designsystem.theme.isQRAlarmTheme

/*
 * The only place where Plus screens use upstream UI code: its theme and colours (so every screen
 * looks like the rest of QRAlarm) and its alarms screen. If an upstream update moves any of these,
 * this file is the one to fix.
 */

/** QRAlarm's theme over its purple gradient. Screens inside draw on a transparent background. */
@Composable
internal fun PlusTheme(content: @Composable () -> Unit) {
    QRAlarmTheme {
        // QRAlarm's purple by day; warm at dawn and sunset, no blue at night (ui/Sky.kt).
        val context = androidx.compose.ui.platform.LocalContext.current
        val prefs = androidx.compose.runtime.remember { com.sweak.qralarm.plus.PlusPrefs(context) }
        val theme = AppTheme.get(prefs)
        val day = if (theme == AppTheme.QRALARM) Sky.Colors(Jacarta, BlueZodiac) else Sky.Colors(theme.top, theme.bottom)
        val sky = if (MaterialTheme.isQRAlarmTheme) (if (prefs.skyFollow) rememberSky(day) else day) else null
        val colors = if (sky != null) {
            listOf(sky.top, sky.bottom)
        } else {
            listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)
        }
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalSkyTop provides sky?.top
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(colors))
            ) {
                if (sky != null && theme == AppTheme.CALM) CalmColors(content)
                else if (sky != null) MaterialTheme(
                    colorScheme = MaterialTheme.colorScheme.copy(outlineVariant = Color.White.copy(alpha = 0.5f)),
                    typography = MaterialTheme.typography,
                    content = content
                )
                else content()
            }
        }
    }
}

/** "Calma": the soft green of the pause for whatever is chosen, active or to be tapped. */
@Composable
private fun CalmColors(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = MaterialTheme.colorScheme.copy(
        primary = Calm,
        onPrimary = OnCalm,
        primaryContainer = Color(0xFF2F5A58),
        onPrimaryContainer = Color.White,
        secondaryContainer = Color(0xFF2F5A58),
        onSecondaryContainer = Color.White,
        surface = Color(0xFF122431),
        surfaceContainerLow = Color(0xFF162C38),
        surfaceContainer = Color(0xFF19323D),
        surfaceContainerHigh = Color(0xFF1B3641),
        surfaceContainerHighest = Color(0xFF26474F),
        onSurfaceVariant = Color(0xFFC3D2D3),
        outline = Color(0xFF7F9A9B),
        // The edge of chips and quiet buttons: it has to be seen on the warm end of the sky too.
        outlineVariant = Color(0xFF9DB4B4)
    ),
    typography = MaterialTheme.typography,
    content = content
)

private val isCalm: Boolean get() = AppTheme.current.value == AppTheme.CALM

/** Top bars: the colour at the top of the gradient, so content scrolls under it unseen. */
@Composable
internal fun plusTopBarColor(): Color =
    if (MaterialTheme.isQRAlarmTheme) LocalSkyTop.current ?: Jacarta else MaterialTheme.colorScheme.background

/** Cards: a soft glass over the gradient, or the theme's own container colour. */
@Composable
internal fun plusCardColor(): Color =
    if (MaterialTheme.isQRAlarmTheme) Color.White.copy(alpha = 0.08f)
    else MaterialTheme.colorScheme.surfaceContainerHigh

/** The main call to action: white on the purple theme, so it stands out from the cards. */
@Composable
internal fun plusAccent(): Pair<Color, Color> =
    if (MaterialTheme.isQRAlarmTheme) (if (isCalm) Calm to OnCalm else Color.White to BlueZodiac)
    else MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary

/** Text buttons (dialogs): a light lavender that reads well on dark surfaces. */
@Composable
internal fun dialogButtonColors(): ButtonColors = ButtonDefaults.textButtonColors(
    contentColor = if (MaterialTheme.isQRAlarmTheme) (if (isCalm) Calm else Color(0xFFC9C3FF)) else MaterialTheme.colorScheme.primary
)

/** Opens QRAlarm's own alarm list (in the same task, so "back" returns to Despertar). */
internal fun openAlarms(context: Context) {
    context.startActivity(Intent(context, MainActivity::class.java))
}
