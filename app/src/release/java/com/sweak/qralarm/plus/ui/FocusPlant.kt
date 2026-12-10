package com.sweak.qralarm.plus.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.sin

/** Flower colours: every plant of the garden gets its own. */
private val Blooms = listOf(
    Color(0xFFFF8A65), Color(0xFFFFD54F), Color(0xFFF06292), Color(0xFFBA68C8),
    Color(0xFF64B5F6), Color(0xFFFFB74D), Color(0xFFE57373), Color(0xFF4DD0E1)
)

private val Stem = Color(0xFF4CAF50)
private val LeafLight = Color(0xFF81C784)
private val LeafDark = Color(0xFF43A047)
private val Dry = Color(0xFF9E8C74)
private val DryDark = Color(0xFF7D6B55)
private val Pot = Color(0xFFC1774A)
private val PotRim = Color(0xFFD9895A)
private val Soil = Color(0xFF5D4037)

/**
 * A plant in its pot. [growth] 0 is a seed, 1 a plant in flower; [dry] is a plant that was left
 * half-grown. [variant] picks the flower colour. [alive] makes it sway gently.
 */
@Composable
internal fun FocusPlant(
    growth: Float,
    modifier: Modifier,
    variant: Int = 0,
    dry: Boolean = false,
    empty: Boolean = false,
    alive: Boolean = false
) {
    val sway = if (alive) {
        val t = rememberInfiniteTransition(label = "sway")
        val a by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Reverse), label = "a")
        a
    } else 0f
    Canvas(modifier) { drawPlant(growth.coerceIn(0f, 1f), variant, dry, empty, sway) }
}

private fun DrawScope.drawPlant(g: Float, variant: Int, dry: Boolean, empty: Boolean, sway: Float) {
    val w = size.width
    val h = size.height
    // Pot: a trapezoid with a rim, a quarter of the height.
    val potTop = h * 0.74f
    val potH = h * 0.24f
    val potW = w * 0.46f
    val cx = w / 2
    val pot = Path().apply {
        moveTo(cx - potW / 2, potTop)
        lineTo(cx + potW / 2, potTop)
        lineTo(cx + potW * 0.36f, potTop + potH)
        lineTo(cx - potW * 0.36f, potTop + potH)
        close()
    }
    drawPath(pot, Pot)
    drawRoundRect(
        PotRim,
        topLeft = Offset(cx - potW * 0.56f, potTop - h * 0.035f),
        size = androidx.compose.ui.geometry.Size(potW * 1.12f, h * 0.06f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.02f)
    )
    drawOval(Soil, topLeft = Offset(cx - potW * 0.46f, potTop - h * 0.03f), size = androidx.compose.ui.geometry.Size(potW * 0.92f, h * 0.035f))
    if (empty) return

    val ground = potTop - h * 0.02f
    if (g < 0.06f && !dry) {
        // The seed, about to sprout.
        drawOval(Color(0xFF8D6E63), topLeft = Offset(cx - w * 0.03f, ground - h * 0.035f), size = androidx.compose.ui.geometry.Size(w * 0.06f, h * 0.04f))
        if (g > 0.02f) drawLine(Stem, Offset(cx, ground - h * 0.02f), Offset(cx, ground - h * 0.06f), strokeWidth = w * 0.018f, cap = StrokeCap.Round)
        return
    }

    val maxStem = h * 0.6f
    val stemH = maxStem * (0.12f + 0.88f * g)
    // A dry plant droops: its tip bends to one side.
    val bend = if (dry) w * 0.16f else sway * w * 0.025f * (0.4f + g)
    val tip = Offset(cx + bend, ground - stemH * if (dry) 0.82f else 1f)
    val stemPath = Path().apply {
        moveTo(cx, ground)
        quadraticTo(cx - bend * 0.3f, ground - stemH * 0.55f, tip.x, tip.y)
    }
    drawPath(stemPath, if (dry) DryDark else Stem, style = Stroke(w * (0.018f + 0.012f * g), cap = StrokeCap.Round))

    // Leaves come out in pairs as it grows, each one growing in over a short stretch.
    val pairs = listOf(0.12f, 0.32f, 0.52f, 0.72f)
    pairs.forEachIndexed { i, at ->
        val grow = ((g - at) / 0.16f).coerceIn(0f, 1f)
        if (grow <= 0f) return@forEachIndexed
        val along = 0.22f + i * 0.17f
        val p = pointOnStem(cx, ground, bend, stemH * if (dry) 0.82f else 1f, along)
        val len = w * (0.20f - i * 0.025f) * grow
        val droop = if (dry) 50f else 0f
        leaf(p, len, -35f + droop + sway * 4f, if (dry) Dry else LeafLight)
        leaf(p, len, 215f - droop - sway * 4f, if (dry) DryDark else LeafDark)
    }

    // The flower opens over the last stretch.
    val bloom = ((g - 0.86f) / 0.14f).coerceIn(0f, 1f)
    if (bloom > 0f) {
        val color = if (dry) Dry else Blooms[Math.floorMod(variant, Blooms.size)]
        val r = w * 0.085f * bloom
        for (k in 0 until 6) {
            val a = Math.toRadians(k * 60.0 + sway * 6)
            drawCircle(color, r, Offset(tip.x + cos(a).toFloat() * r * 1.05f, tip.y + sin(a).toFloat() * r * 1.05f))
        }
        drawCircle(if (dry) DryDark else Color(0xFFFFF176), r * 0.75f, tip)
    } else if (g > 0.74f && !dry) {
        // A bud before it opens.
        drawCircle(LeafDark, w * 0.03f + w * 0.02f * ((g - 0.74f) / 0.12f), tip)
    }
}

private fun pointOnStem(cx: Float, ground: Float, bend: Float, stemH: Float, t: Float): Offset {
    // Same quadratic as the stem: start (cx, ground), control (cx - bend*0.3, ground - 0.55h), end (cx + bend, ground - h).
    val u = 1 - t
    val x = u * u * cx + 2 * u * t * (cx - bend * 0.3f) + t * t * (cx + bend)
    val y = u * u * ground + 2 * u * t * (ground - stemH * 0.55f) + t * t * (ground - stemH)
    return Offset(x, y)
}

private fun DrawScope.leaf(at: Offset, length: Float, angle: Float, color: Color) {
    if (length <= 0.5f) return
    rotate(angle, pivot = at) {
        val path = Path().apply {
            moveTo(at.x, at.y)
            quadraticTo(at.x + length * 0.5f, at.y - length * 0.42f, at.x + length, at.y)
            quadraticTo(at.x + length * 0.5f, at.y + length * 0.42f, at.x, at.y)
            close()
        }
        drawPath(path, color)
    }
}
