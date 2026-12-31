package com.sweak.qralarm.plus.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.Goal
import com.sweak.qralarm.plus.plan.SubStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val Sparks = listOf(Color(0xFFFFD54F), Color(0xFF5BD08A), Color(0xFFFF8A80), Color(0xFF80DEEA), Color(0xFFB39DDB))

/**
 * A small win: when [done] turns true, what is inside pops and throws a few sparks, with a tap felt.
 * For a step or a moment of something bigger, which has its full screen ([com.sweak.qralarm.plus.mind.CelebrateActivity]).
 * The sparks come out of the middle, or of [from] (from the left). Off with the celebrations.
 */
@Composable
internal fun MiniWin(done: Boolean, modifier: Modifier = Modifier, from: Dp? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val burst = remember { Animatable(1f) }
    val pop = remember { Animatable(1f) }
    val before = remember { booleanArrayOf(done) }
    LaunchedEffect(done) {
        val won = done && !before[0]
        before[0] = done
        if (!won || !PlusPrefs(context).celebrate) {
            burst.snapTo(1f)
            pop.snapTo(1f)
            return@LaunchedEffect
        }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        launch {
            pop.snapTo(0.75f)
            pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 420f))
        }
        burst.snapTo(0f)
        burst.animateTo(1f, tween(750, easing = LinearOutSlowInEasing))
    }
    Box(
        modifier.drawWithContent {
            drawContent()
            if (burst.value < 1f) sparks(burst.value, Offset(from?.toPx() ?: (size.width / 2), size.height / 2))
        },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }) { content() }
    }
}

private fun DrawScope.sparks(t: Float, center: Offset) {
    val fade = 1f - t * t * t // bright while they fly, gone at the end
    drawCircle(Sparks[1].copy(alpha = 0.6f * fade), radius = (10 + 16 * t).dp.toPx(), center = center, style = Stroke(2.dp.toPx() * fade))
    repeat(10) { i ->
        val angle = (i * 36f + 18f) * Math.PI.toFloat() / 180f
        val reach = (12 + (if (i % 2 == 0) 26 else 17) * t).dp.toPx()
        drawCircle(
            Sparks[i % Sparks.size].copy(alpha = fade),
            radius = (if (i % 2 == 0) 3.6f else 2.6f).dp.toPx() * (0.4f + 0.6f * fade),
            center = center + Offset(cos(angle), sin(angle)) * reach
        )
    }
}

/**
 * The steps of [goal] to tick while working on it, the next one standing out. With [follow], in a
 * list that scrolls on its own, the next one is brought into sight.
 */
@Composable
internal fun StepList(
    goal: Goal,
    modifier: Modifier = Modifier,
    ink: Color = LocalContentColor.current,
    accent: Color = plusAccent().first,
    follow: Boolean = false,
    onTick: (SubStep, Boolean) -> Unit
) {
    val next = goal.nextStep?.id
    Column(modifier.fillMaxWidth()) {
        goal.steps.forEach { step ->
            key(step.id) {
                val place = remember { BringIntoViewRequester() }
                if (follow && step.id == next) {
                    LaunchedEffect(Unit) {
                        if (step.id != goal.steps.first().id) delay(800) // after the small win of the one before
                        place.bringIntoView()
                    }
                }
                Row(
                    Modifier
                        .bringIntoViewRequester(place)
                        .fillMaxWidth()
                        .toggleable(value = step.done, role = Role.Checkbox) { onTick(step, it) }
                        .heightIn(min = 48.dp)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniWin(step.done, Modifier.padding(horizontal = 6.dp)) {
                        Checkbox(
                            checked = step.done,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = accent,
                                uncheckedColor = if (step.id == next) accent else ink.copy(alpha = 0.5f),
                                checkmarkColor = Color(0xFF0B1F18)
                            )
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        step.text,
                        style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (step.done) TextDecoration.LineThrough else null),
                        fontWeight = if (step.id == next) FontWeight.SemiBold else null,
                        color = ink.copy(alpha = if (step.id == next) 1f else if (step.done) 0.5f else 0.75f),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
