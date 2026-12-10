package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.routine.Exercise
import com.sweak.qralarm.plus.routine.RoutineKind
import com.sweak.qralarm.plus.routine.RoutineStep
import com.sweak.qralarm.plus.routine.RoutineStore
import com.sweak.qralarm.plus.routine.StepMode

/** A habit that helps getting up, why it works, and (when the app can) a button to put it to use. */
private class Tip(
    val icon: ImageVector,
    val title: String,
    val why: String,
    /** A step for the morning routine, or null. */
    val step: RoutineStep? = null,
    /** A module to open, or null. */
    val open: Pair<String, String>? = null
)

private val TIPS = listOf(
    Tip(
        Icons.Rounded.FitnessCenter,
        "Muévete nada más levantarte",
        "Unas sentadillas suben el pulso y la temperatura del cuerpo, y cortan la inercia del sueño. " +
            "El móvil las cuenta: no se puede hacer trampa.",
        step = RoutineStep(
            title = "Sentadillas",
            mode = StepMode.MOVE,
            minutes = 0,
            exercise = Exercise.SQUATS.key,
            reps = 10
        )
    ),
    Tip(
        Icons.Rounded.WbSunny,
        "Luz fuerte en cuanto te levantas",
        "Es lo que mejor pone en hora el reloj interno: quita la melatonina y te despierta de verdad. " +
            "Persiana arriba o 5–10 minutos fuera; en invierno, todas las luces encendidas.",
        step = RoutineStep(
            title = "Luz natural",
            instructions = "Sube la persiana o sal fuera. Mira al cielo (no al sol) unos minutos.",
            mode = StepMode.TIMER,
            minutes = 5
        )
    ),
    Tip(
        Icons.Rounded.AcUnit,
        "Agua fría",
        "En la cara y la nuca, o 30 segundos al final de la ducha. El frío dispara la alerta del cuerpo en segundos.",
        step = RoutineStep(
            title = "Agua fría",
            instructions = "Agua fría en la cara y la nuca, o 30 segundos al final de la ducha.",
            mode = StepMode.MANUAL,
            minutes = 0
        )
    ),
    Tip(
        Icons.AutoMirrored.Rounded.DirectionsWalk,
        "El código, lejos de la cama",
        "Pega el QR en el baño o en la cocina. Tener que andar hasta él es lo que de verdad te saca de la cama."
    ),
    Tip(
        Icons.Rounded.Visibility,
        "Que te vuelva a preguntar",
        "Unos minutos después de apagarla, la app te pregunta si sigues despierto. Si no contestas, vuelve a sonar.",
        open = "wake_check" to "Abrir"
    ),
    Tip(
        Icons.Rounded.LocalFireDepartment,
        "Nunca falles dos días seguidos",
        "Un día malo le pasa a cualquiera. Dos seguidos son el principio de un mal patrón: el día después de un fallo es el día clave.",
        open = "rewards" to "Ver"
    ),
    Tip(
        Icons.Rounded.CardGiftcard,
        "Prémiate por cumplir",
        "Una recompensa clara (una semana, un mes, seis meses) hace que levantarte tenga premio, no solo esfuerzo.",
        open = "rewards" to "Premios"
    ),
    Tip(
        Icons.Rounded.Bedtime,
        "A la misma hora, también el finde",
        "Acostarte y levantarte a la misma hora es lo que más facilita madrugar a largo plazo. " +
            "Dormir 7–9 horas hace que la alarma cueste mucho menos.",
        open = "bedtime" to "Abrir"
    ),
    Tip(
        Icons.Rounded.Coffee,
        "Algo que te guste, solo por la mañana",
        "Tu café favorito, un podcast o un capítulo: guárdalo para después de levantarte. Le da a la mañana un motivo."
    ),
    Tip(
        Icons.Rounded.Groups,
        "Díselo a alguien",
        "Cuéntale a un amigo a qué hora te levantas y mándale un mensaje al hacerlo. Comprometerte con otro pesa más."
    )
)

/** Puts [step] near the start of the morning routine (after the other wake-up steps). */
private fun addToRoutine(scope: ModuleScope, step: RoutineStep) {
    val steps = RoutineStore.load(scope.prefs, RoutineKind.MORNING)
    val wakeTitles = TIPS.mapNotNull { it.step?.title }.toSet()
    val at = if (step.mode == StepMode.MOVE) 0 else steps.indexOfFirst { it.mode != StepMode.MOVE && it.title !in wakeTitles }
        .let { if (it < 0) steps.size else it }
    RoutineStore.save(scope.prefs, steps.toMutableList().apply { add(at, step.copy(id = java.util.UUID.randomUUID().toString())) }, RoutineKind.MORNING)
    scope.refresh()
}

@Composable
internal fun TipsScreen(scope: ModuleScope) {
    val steps = remember(scope.version) { RoutineStore.load(scope.prefs, RoutineKind.MORNING) }
    PlusScreenScaffold("Trucos para despertar", scope.back) {
        item {
            Note(
                "Lo que mejor funciona, según los estudios del sueño y la gente que madruga: mover el cuerpo, luz, frío " +
                    "y tener un motivo. Combina dos o tres en tu rutina."
            )
        }
        item {
            SettingsGroup {
                TIPS.forEachIndexed { i, tip ->
                    if (i > 0) RowDivider()
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
                        IconBadge(tip.icon)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tip.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(tip.why, style = MaterialTheme.typography.bodyMedium, color = muted())
                            val step = tip.step
                            when {
                                step != null && steps.any { it.title == step.title || (step.mode == StepMode.MOVE && it.mode == StepMode.MOVE) } ->
                                    Text(
                                        "✓ Ya está en tu rutina de mañana",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Ok,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                step != null -> TextButton(colors = dialogButtonColors(), onClick = { addToRoutine(scope, step) }) {
                                    Text("Añadir a la rutina")
                                }
                                tip.open != null -> TextButton(colors = dialogButtonColors(), onClick = { scope.open(tip.open.first) }) {
                                    Text(tip.open.second)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!scope.prefs.routineEnabled) {
            item {
                Note("Tu rutina de mañana está desactivada: actívala para que estos pasos empiecen al apagar la alarma.")
            }
        }
    }
}
