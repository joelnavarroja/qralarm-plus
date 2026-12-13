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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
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
private val StemDark = Color(0xFF2E7D32)
private val PotShade = Color(0xFF8E4E2E)
private val PotRimLight = Color(0xFFE8A57A)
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
    val cx = w / 2
    // Pot: a tapered terracotta pot with a rounded rim, lit from the left, on a soft shadow.
    val potTop = h * 0.74f
    val potH = h * 0.24f
    val potW = w * 0.46f
    drawOval(
        Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), center = Offset(cx, potTop + potH), radius = potW * 0.7f),
        topLeft = Offset(cx - potW * 0.7f, potTop + potH - h * 0.03f),
        size = Size(potW * 1.4f, h * 0.06f)
    )
    val pot = Path().apply {
        moveTo(cx - potW / 2, potTop)
        lineTo(cx + potW / 2, potTop)
        quadraticTo(cx + potW * 0.42f, potTop + potH * 0.7f, cx + potW * 0.34f, potTop + potH)
        lineTo(cx - potW * 0.34f, potTop + potH)
        quadraticTo(cx - potW * 0.42f, potTop + potH * 0.7f, cx - potW / 2, potTop)
        close()
    }
    drawPath(pot, Brush.horizontalGradient(listOf(PotRim, Pot, PotShade), startX = cx - potW / 2, endX = cx + potW / 2))
    // A highlight down the lit side.
    drawLine(
        Color.White.copy(alpha = 0.16f), Offset(cx - potW * 0.30f, potTop + potH * 0.15f), Offset(cx - potW * 0.24f, potTop + potH * 0.85f),
        strokeWidth = w * 0.025f, cap = StrokeCap.Round
    )
    drawRoundRect(
        Brush.horizontalGradient(listOf(PotRimLight, PotRim, Pot), startX = cx - potW * 0.56f, endX = cx + potW * 0.56f),
        topLeft = Offset(cx - potW * 0.56f, potTop - h * 0.04f),
        size = Size(potW * 1.12f, h * 0.07f),
        cornerRadius = CornerRadius(h * 0.03f)
    )
    drawOval(Soil, topLeft = Offset(cx - potW * 0.46f, potTop - h * 0.035f), size = Size(potW * 0.92f, h * 0.035f))
    if (empty) return

    val ground = potTop - h * 0.025f
    if (g < 0.06f && !dry) {
        // The seed, about to sprout.
        drawOval(
            Brush.radialGradient(listOf(Color(0xFFB08968), Color(0xFF6D4C41)), center = Offset(cx - w * 0.01f, ground - h * 0.03f), radius = w * 0.04f),
            topLeft = Offset(cx - w * 0.03f, ground - h * 0.04f), size = Size(w * 0.06f, h * 0.04f)
        )
        if (g > 0.02f) drawLine(LeafLight, Offset(cx, ground - h * 0.03f), Offset(cx + w * 0.01f, ground - h * 0.07f), strokeWidth = w * 0.016f, cap = StrokeCap.Round)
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
    drawPath(
        stemPath,
        if (dry) SolidColor(DryDark) else Brush.verticalGradient(listOf(LeafLight, Stem, StemDark), startY = tip.y, endY = ground),
        style = Stroke(w * (0.02f + 0.012f * g), cap = StrokeCap.Round)
    )

    // Leaves come out in pairs as it grows, each one growing in over a short stretch.
    val pairs = listOf(0.12f, 0.32f, 0.52f, 0.72f)
    pairs.forEachIndexed { i, at ->
        val grow = ((g - at) / 0.16f).coerceIn(0f, 1f)
        if (grow <= 0f) return@forEachIndexed
        val along = 0.22f + i * 0.17f
        val p = pointOnStem(cx, ground, bend, stemH * if (dry) 0.82f else 1f, along)
        val len = w * (0.21f - i * 0.025f) * grow
        val droop = if (dry) 50f else 0f
        leaf(p, len, -35f + droop + sway * 4f, if (dry) Dry else LeafLight, if (dry) DryDark else LeafDark)
        leaf(p, len, 215f - droop - sway * 4f, if (dry) DryDark else LeafDark, if (dry) DryDark else StemDark)
    }

    // The flower opens over the last stretch: a glow, two rings of petals and a seeded heart.
    val bloom = ((g - 0.86f) / 0.14f).coerceIn(0f, 1f)
    if (bloom > 0f) {
        val color = if (dry) Dry else Blooms[Math.floorMod(variant, Blooms.size)]
        val r = w * 0.10f * bloom
        if (!dry) {
            drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent), center = tip, radius = r * 3.2f),
                radius = r * 3.2f, center = tip
            )
        }
        val light = lerp(color, Color.White, 0.45f)
        petals(tip, r * 1.25f, r * 0.55f, 8, 22.5f + sway * 6, lerp(color, Color.Black, 0.12f), color)
        petals(tip, r * 0.95f, r * 0.42f, 8, sway * 6, color, light)
        drawCircle(
            if (dry) SolidColor(DryDark) else Brush.radialGradient(listOf(Color(0xFFFFF59D), Color(0xFFFFB300)), center = tip, radius = r * 0.5f),
            r * 0.45f, tip
        )
        if (!dry && bloom > 0.6f) {
            for (k in 0 until 7) {
                val a = Math.toRadians(k * 51.4 + 10)
                drawCircle(Color(0xFF8D5A00).copy(alpha = 0.55f), r * 0.05f, Offset(tip.x + cos(a).toFloat() * r * 0.24f, tip.y + sin(a).toFloat() * r * 0.24f))
            }
        }
    } else if (g > 0.74f && !dry) {
        // A bud before it opens: closed petals held by two sepals.
        val b = w * 0.035f + w * 0.025f * ((g - 0.74f) / 0.12f)
        val budColor = Blooms[Math.floorMod(variant, Blooms.size)]
        drawOval(
            Brush.verticalGradient(listOf(lerp(budColor, Color.White, 0.3f), budColor), startY = tip.y - b * 1.4f, endY = tip.y),
            topLeft = Offset(tip.x - b * 0.6f, tip.y - b * 1.4f), size = Size(b * 1.2f, b * 1.6f)
        )
        leaf(tip, b * 0.9f, -60f, LeafDark, StemDark)
        leaf(tip, b * 0.9f, 240f, LeafDark, StemDark)
    }
}

/** [count] oval petals around [center], each [length] long, lit from its base. */
private fun DrawScope.petals(center: Offset, length: Float, width: Float, count: Int, offsetDeg: Float, base: Color, tip: Color) {
    for (k in 0 until count) {
        rotate(offsetDeg + k * 360f / count, pivot = center) {
            drawOval(
                Brush.horizontalGradient(listOf(base, tip), startX = center.x, endX = center.x + length),
                topLeft = Offset(center.x, center.y - width / 2),
                size = Size(length, width)
            )
        }
    }
}

private fun pointOnStem(cx: Float, ground: Float, bend: Float, stemH: Float, t: Float): Offset {
    // Same quadratic as the stem: start (cx, ground), control (cx - bend*0.3, ground - 0.55h), end (cx + bend, ground - h).
    val u = 1 - t
    val x = u * u * cx + 2 * u * t * (cx - bend * 0.3f) + t * t * (cx + bend)
    val y = u * u * ground + 2 * u * t * (ground - stemH * 0.55f) + t * t * (ground - stemH)
    return Offset(x, y)
}

private fun DrawScope.leaf(at: Offset, length: Float, angle: Float, color: Color, vein: Color = color) {
    if (length <= 0.5f) return
    rotate(angle, pivot = at) {
        val path = Path().apply {
            moveTo(at.x, at.y)
            cubicTo(at.x + length * 0.25f, at.y - length * 0.42f, at.x + length * 0.75f, at.y - length * 0.36f, at.x + length, at.y)
            cubicTo(at.x + length * 0.75f, at.y + length * 0.30f, at.x + length * 0.25f, at.y + length * 0.36f, at.x, at.y)
            close()
        }
        drawPath(path, Brush.horizontalGradient(listOf(lerp(color, Color.White, 0.12f), color, lerp(color, Color.Black, 0.15f)), startX = at.x, endX = at.x + length))
        drawLine(vein.copy(alpha = 0.55f), at, Offset(at.x + length * 0.85f, at.y), strokeWidth = (length * 0.035f).coerceAtLeast(1f), cap = StrokeCap.Round)
    }
}
