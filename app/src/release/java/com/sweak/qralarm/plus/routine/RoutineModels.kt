package com.sweak.qralarm.plus.routine

import com.sweak.qralarm.plus.PlusPrefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class StepMode { TIMER, MANUAL }

@Serializable
data class RoutineStep(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val instructions: String = "",
    val mode: StepMode = StepMode.TIMER,
    val minutes: Int = 10,
    /** Spotify (or any) link opened when the step starts. Empty = no music. */
    val mediaLink: String = "",
    val volumePercent: Int = 50
)

object RoutineStore {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val defaultSteps = listOf(
        RoutineStep(
            title = "Meditación",
            instructions = "Sentado, fuera de la cama y con la luz encendida.",
            mode = StepMode.TIMER,
            minutes = 5,
            volumePercent = 40
        ),
        RoutineStep(
            title = "Diario",
            instructions = "En papel:\n• ¿Quién soy?\n• Mi testamento",
            mode = StepMode.MANUAL,
            minutes = 0
        ),
        RoutineStep(
            title = "Ducha",
            instructions = "",
            mode = StepMode.TIMER,
            minutes = 10,
            volumePercent = 70
        ),
        RoutineStep(
            title = "Cierre",
            instructions = "Vístete, bebe un vaso de agua y apunta las 3 prioridades del día.",
            mode = StepMode.MANUAL,
            minutes = 0
        )
    )

    fun load(prefs: PlusPrefs): List<RoutineStep> {
        val raw = prefs.routineJson ?: return defaultSteps
        return try {
            json.decodeFromString<List<RoutineStep>>(raw)
        } catch (_: Throwable) {
            defaultSteps
        }
    }

    fun save(prefs: PlusPrefs, steps: List<RoutineStep>) {
        prefs.routineJson = json.encodeToString(steps)
    }
}
