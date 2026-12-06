package com.sweak.qralarm.plus.routine

import com.sweak.qralarm.plus.PlusPrefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/** How a step ends: by its timer, by tapping "Hecho", or by scanning a code somewhere else. */
@Serializable
enum class StepMode { TIMER, MANUAL, SCAN }

/** The morning routine starts when the alarm is dismissed; the night one at a set time. */
enum class RoutineKind(val key: String, val label: String) {
    MORNING("morning", "Rutina de mañana"),
    NIGHT("night", "Rutina de noche");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: MORNING
    }
}

@Serializable
data class RoutineStep(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val instructions: String = "",
    val mode: StepMode = StepMode.TIMER,
    /** TIMER: length of the step. SCAN in the morning: time to scan before the alarm rings again (0 = no limit). */
    val minutes: Int = 10,
    /** Spotify (or any) link opened when the step starts. Empty = no music. */
    val mediaLink: String = "",
    val volumePercent: Int = 50,
    /** SCAN: the QR or bar code to scan. Empty until registered. */
    val code: String = ""
) {
    val isScan: Boolean get() = mode == StepMode.SCAN && code.isNotBlank()
}

object RoutineStore {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val defaultMorning = listOf(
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

    val defaultNight = listOf(
        RoutineStep(
            title = "Móvil a cargar fuera del cuarto",
            instructions = "Déjalo cargando fuera de la habitación y escanea el código que hay junto al " +
                "cargador. Después, sin móvil: dientes, diario en papel y a la cama.",
            mode = StepMode.SCAN,
            minutes = 0
        )
    )

    fun defaults(kind: RoutineKind) = if (kind == RoutineKind.NIGHT) defaultNight else defaultMorning

    private fun raw(prefs: PlusPrefs, kind: RoutineKind) =
        if (kind == RoutineKind.NIGHT) prefs.nightRoutineJson else prefs.routineJson

    fun load(prefs: PlusPrefs, kind: RoutineKind = RoutineKind.MORNING): List<RoutineStep> {
        val raw = raw(prefs, kind) ?: return defaults(kind)
        return try {
            json.decodeFromString<List<RoutineStep>>(raw)
        } catch (_: Throwable) {
            defaults(kind)
        }
    }

    fun encode(steps: List<RoutineStep>): String = json.encodeToString(steps)

    fun decode(raw: String?): List<RoutineStep>? = try {
        raw?.let { json.decodeFromString<List<RoutineStep>>(it) }
    } catch (_: Throwable) {
        null
    }

    fun save(prefs: PlusPrefs, steps: List<RoutineStep>, kind: RoutineKind = RoutineKind.MORNING) {
        val encoded = json.encodeToString(steps)
        if (kind == RoutineKind.NIGHT) prefs.nightRoutineJson = encoded else prefs.routineJson = encoded
    }
}
