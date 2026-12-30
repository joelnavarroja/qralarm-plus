package com.sweak.qralarm.plus.vision

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What the camera makes of you right now, in the test and in the real challenges alike. */
internal enum class PoseStatus(val color: Color) {
    LOOKING(Color.White),
    UP(Color(0xFF7FD8A0)),
    DOWN(Color(0xFFFFD27F)),
    /** Seen, but not clearly enough to count. */
    UNSURE(Color(0xFFFFB26B)),
    LOST(Color(0xFFFF7A6B));

    fun text(exercise: AiExercise, confidence: Double, brief: Boolean = false): String {
        val sure = " · ${(confidence.coerceIn(0.0, 1.0) * 100).toInt()} %"
        return when (this) {
            LOOKING -> "Mirando…"
            UP -> exercise.upLabel + sure
            DOWN -> exercise.downLabel + sure
            UNSURE -> "Te veo a medias$sure"
            LOST -> if (brief) "No te veo" else "No te veo: ponte en la imagen"
        }
    }

    companion object {
        /** The same limits as [PoseCounter]: green or yellow means that it counts. */
        fun of(choice: String?, confidence: Double): PoseStatus = when {
            choice == null -> LOOKING
            choice != "up" && choice != "down" -> LOST
            confidence !in 0.5..1.0 -> UNSURE
            choice == "up" -> UP
            else -> DOWN
        }
    }
}

@Composable
internal fun StatusPill(text: String, color: Color, fontSize: TextUnit = 16.sp, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.Black,
        fontSize = fontSize,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = modifier.background(color, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp)
    )
}
