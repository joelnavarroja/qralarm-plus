package com.sweak.qralarm.plus.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.mind.Quote
import com.sweak.qralarm.plus.night.NightColors

/*
 * The calm look, shared by every full-screen moment (pause, block, limit, reminders…) and, as the
 * "Calma" theme, by the rest of the app: dusk over water, soft light, thin type, one clear choice.
 */

internal val Calm = Color(0xFFA9DCCB)
internal val OnCalm = Color(0xFF12302E)

/** Secondary text over [Dusk]. */
internal val Mist = Color.White.copy(alpha = 0.72f)

/** Dusk over water: quiet, dark enough for the night. */
internal val Dusk = Brush.verticalGradient(listOf(Color(0xFF0E1B2C), Color(0xFF16323C), Color(0xFF2A4F50)))

/** [Dusk], or the warm dark without blue during the "Colores de noche" hours. */
@Composable
internal fun duskNow(): Brush {
    val context = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember {
        val prefs = com.sweak.qralarm.plus.PlusPrefs(context)
        if (NightColors.isNight(prefs, System.currentTimeMillis())) WarmNight else Dusk
    }
}

private val WarmNight = Brush.verticalGradient(listOf(Color(0xFF0C0706), Color(0xFF1F120E), Color(0xFF33201A)))

/** Soft petals of light, one inside the other. [open] 0..1: closed to open. */
internal fun DrawScope.petals(open: Float, color: Color = Calm) {
    val full = size.minDimension / 2
    listOf(1f to 0.10f, 0.80f to 0.14f, 0.60f to 0.20f, 0.42f to 0.32f).forEach { (part, alpha) ->
        val r = full * part * (0.62f + 0.38f * open)
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.55f), Color.Transparent), center = center, radius = r),
            radius = r
        )
    }
}

/** An icon in a light that breathes slowly. */
@Composable
internal fun Halo(icon: ImageVector) {
    val t by rememberInfiniteTransition(label = "halo")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(10_000, easing = LinearEasing)), label = "t")
    val open = ((1 - kotlin.math.cos(2 * Math.PI * t)) / 2).toFloat()
    Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { petals(open) }
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(38.dp))
    }
}

/**
 * A full-screen moment: what it is about in the middle (it scrolls if it does not fit, as with
 * large text) and the [choices] always at hand at the bottom.
 */
@Composable
internal fun CalmMoment(choices: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(
            Modifier.fillMaxSize().background(duskNow()).safeDrawingPadding().padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    content = content
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = choices
            )
        }
    }
}

@Composable
internal fun CalmTitle(text: String) = Text(
    text,
    style = MaterialTheme.typography.headlineMedium,
    fontWeight = FontWeight.Light,
    color = Color.White,
    textAlign = TextAlign.Center
)

@Composable
internal fun CalmText(text: String, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.bodyLarge,
    color = Mist,
    textAlign = TextAlign.Center,
    modifier = modifier.padding(top = 12.dp)
)

@Composable
internal fun CalmQuote(quote: Quote) {
    Text(
        "«${quote.text}»",
        style = MaterialTheme.typography.bodyMedium,
        fontStyle = FontStyle.Italic,
        color = Mist,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 28.dp)
    )
    Text("— ${quote.author}", style = MaterialTheme.typography.bodySmall, color = Mist, modifier = Modifier.padding(top = 4.dp))
}

/** The one clear choice. */
@Composable
internal fun MainChoice(text: String, icon: ImageVector? = null, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Calm, contentColor = OnCalm),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** Any other choice: there, without shouting. [quiet]: the least wanted one. */
@Composable
internal fun QuietChoice(text: String, quiet: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (quiet) Mist else Color.White.copy(alpha = 0.92f),
            disabledContentColor = Color.White.copy(alpha = 0.5f)
        ),
        modifier = Modifier.heightIn(min = 48.dp)
    ) { Text(text, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) }
}
