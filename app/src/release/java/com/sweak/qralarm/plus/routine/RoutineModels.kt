package com.sweak.qralarm.plus.routine

import com.sweak.qralarm.plus.PlusPrefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * How a step ends: by its timer, by tapping "Hecho", by scanning a code somewhere else, or by
 * writing the goals of the day plan (today's in the morning, tomorrow's at night). AWAY: you go
 * out (the gym) and the routine waits, without a rush, until you are back.
 */
@Serializable
enum class StepMode { TIMER, MANUAL, SCAN, PLAN, CREED, MOVE, AWAY }

/** MOVE steps: what the phone's sensors count. */
enum class Exercise(val key: String, val label: String, val unit: String, val how: String) {
    SQUATS(
        "squats", "Sentadillas", "sentadillas",
        "Sujeta el móvil contra el pecho con las dos manos y baja hasta que los muslos queden paralelos al suelo. " +
            "Cuenta solo si bajas y subes de verdad."
    ),
    STEPS(
        "steps", "Pasos", "pasos",
        "Camina con el móvil en la mano o en el bolsillo. Cuenta el sensor de pasos del móvil."
    ),
    HAMSTRINGS(
        "hamstrings", "Isquiotibiales", "estiramientos",
        com.sweak.qralarm.plus.vision.AiExercise.HAMSTRINGS.setup
    ),
    PUSHUPS(
        "pushups", "Flexiones", "flexiones",
        com.sweak.qralarm.plus.vision.AiExercise.PUSHUPS.setup
    );

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: SQUATS
    }
}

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
    /** A readable name for [mediaLink] (a song picked from the phone); empty for links. */
    val mediaName: String = "",
    val volumePercent: Int = 50,
    /** SCAN: the QR or bar code to scan. Empty until registered. */
    val code: String = "",
    /** Night routine: minute of the day the step starts (it waits until then), or -1 right after the previous one. */
    val atMinute: Int = -1,
    /** Minutes to wait (quietly) after the previous step before this one starts; 0 = right away. */
    val waitMinutes: Int = 0,
    /** MOVE: which exercise, and how many the sensors must count. */
    val exercise: String = Exercise.SQUATS.key,
    val reps: Int = 10,
    /** MOVE: sounds until you start moving, goes quiet while you do them, and sounds again if you stop. */
    val nudge: Boolean = true
) {
    val isScan: Boolean get() = mode == StepMode.SCAN && code.isNotBlank()
    val isMove: Boolean get() = mode == StepMode.MOVE && reps > 0
    /** Moves on only with proof (a code scanned, the reps counted), never with a tap. */
    val isProof: Boolean get() = isScan || isMove
}

object RoutineStore {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val defaultMorning = listOf(
        RoutineStep(
            title = "Meditación",
            instructions = "Sentado, fuera de la cama y con la luz encendida.",
            mode = StepMode.TIMER,
            minutes = 5,
            mediaLink = "despertar:meditation",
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

    /** Three good things before sleeping, read again at the morning screen. */
    fun gratitudeStep() = RoutineStep(
        title = "Gratitud",
        instructions = "Tres cosas buenas de hoy. Mañana, al despertar, las vuelves a leer.",
        mode = StepMode.MANUAL,
        minutes = 0,
        mediaLink = com.sweak.qralarm.plus.mind.Guide.GRATITUDE.link
    )

    val defaultNight = listOf(
        gratitudeStep(),
        RoutineStep(
            title = "Móvil a cargar fuera del cuarto",
            instructions = "Déjalo cargando fuera de la habitación y escanea el código que hay junto al " +
                "cargador. Después, sin móvil: dientes, diario en papel y a la cama.",
            mode = StepMode.SCAN,
            minutes = 0
        )
    )

    /** Out to train between getting up and the shower: the routine waits until you are back. */
    fun gymStep() = RoutineStep(
        title = "Gimnasio",
        instructions = "Coge la mochila y sal. La rutina te espera aquí.",
        mode = StepMode.AWAY,
        minutes = 0
    )

    /** [steps] with the gym right before the shower, or at the end without one. */
    fun withGym(steps: List<RoutineStep>): List<RoutineStep> {
        val shower = steps.indexOfFirst { "ducha" in it.title.lowercase() }
        return steps.toMutableList().apply { add(if (shower < 0) size else shower, gymStep()) }
    }

    /** The step that writes the day plan: tomorrow's at night, today's in the morning. */
    fun planStep(kind: RoutineKind) = RoutineStep(
        title = planTitle(kind),
        instructions = if (kind == RoutineKind.NIGHT) {
            "Los 3 objetivos de mañana, el más importante primero. Ponles hora y te avisará."
        } else {
            "Repasa los 3 objetivos de hoy (o escríbelos ahora) y ponles hora."
        },
        mode = StepMode.PLAN,
        minutes = 0
    )

    /** The step that reads (and, if wanted, rewrites) "Mi código". */
    fun creedStep(kind: RoutineKind) = RoutineStep(
        title = "Mi código",
        instructions = if (kind == RoutineKind.NIGHT) {
            "Léelo antes de dormir. ¿Has sido fiel a tu palabra hoy?"
        } else {
            "Léelo despacio antes de empezar: así quieres vivir hoy."
        },
        mode = StepMode.CREED,
        minutes = 0
    )

    fun planTitle(kind: RoutineKind) = if (kind == RoutineKind.NIGHT) "Planificar mañana" else "Plan de hoy"

    fun defaults(kind: RoutineKind) = if (kind == RoutineKind.NIGHT) defaultNight else defaultMorning

    private fun raw(prefs: PlusPrefs, kind: RoutineKind) =
        if (kind == RoutineKind.NIGHT) prefs.nightRoutineJson else prefs.routineJson

    fun load(prefs: PlusPrefs, kind: RoutineKind = RoutineKind.MORNING): List<RoutineStep> {
        if (!prefs.guidesMigrated) migrateGuides(prefs)
        val raw = raw(prefs, kind) ?: return defaults(kind)
        return try {
            json.decodeFromString<List<RoutineStep>>(raw)
        } catch (_: Throwable) {
            defaults(kind)
        }
    }

    /** Once: a meditation step with no music gets Despertar's own guided meditation. */
    private fun migrateGuides(prefs: PlusPrefs) {
        prefs.guidesMigrated = true
        RoutineKind.entries.forEach { kind ->
            val raw = raw(prefs, kind) ?: return@forEach
            val steps = runCatching { json.decodeFromString<List<RoutineStep>>(raw) }.getOrNull() ?: return@forEach
            val changed = steps.map { s ->
                if (s.mode == StepMode.TIMER && s.mediaLink.isBlank() && s.title.trim().lowercase().startsWith("medita")) {
                    s.copy(mediaLink = "despertar:meditation")
                } else s
            }
            if (changed != steps) save(prefs, changed, kind)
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

/**
 * How long a routine waits for you before it is taken as left behind. Out at the gym nothing is
 * tapped for hours: it still counts, as long as the morning does.
 */
internal fun resumeWindowMs(step: RoutineStep?): Long = (if (step?.mode == StepMode.AWAY) 6 else 3) * 3_600_000L

/** On the last of several steps: stopping there leaves one single thing undone. */
internal fun stopIsAlmost(index: Int, total: Int) = total >= 2 && index == total - 1

/** On a step out of home: gone since «Me voy», or since long enough ago to take it for granted. */
internal fun isGone(stepSince: Long, awayAt: Long, now: Long) = awayAt >= stepSince || now - stepSince > 10 * 60_000L
