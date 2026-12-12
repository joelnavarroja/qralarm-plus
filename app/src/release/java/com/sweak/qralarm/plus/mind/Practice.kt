package com.sweak.qralarm.plus.mind

import android.content.Context
import android.net.Uri
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import kotlinx.serialization.json.Json
import java.io.File

/** The practices built into Despertar: no other app, no internet, ready at any time. */
enum class Guide(val key: String, val title: String, val subtitle: String) {
    MEDITATION("meditation", "Meditación", "Guiada por voz: cuerpo, respiración y una intención"),
    BREATH("breath", "Respiración", "Cuadrada, 4-7-8 o coherente, con el ritmo en pantalla"),
    VISUALIZATION("visualization", "Visualización", "Vive por dentro el día y la persona que eliges ser"),
    AFFIRMATIONS("affirmations", "Afirmaciones", "Las tuyas, en grande y en voz alta"),
    VISION("vision", "Vision board", "Tus fotos de lo que vas a conseguir"),
    GRATITUDE("gratitude", "Gratitud", "Tres cosas buenas de hoy");

    /** What a routine step stores (instead of a Spotify link) to open this practice. */
    val link: String get() = "$SCHEME$key"

    companion object {
        const val SCHEME = "despertar:"
        fun isGuide(link: String) = link.trim().startsWith(SCHEME)
        fun of(link: String): Guide? = entries.firstOrNull { it.link == link.trim() || it.key == link.trim() }
    }
}

/** One spoken line of a guided practice, [at] seconds from the start. */
class Cue(val at: Int, val text: String)

object Scripts {

    /** A guided meditation of [minutes]: arrive, body, breath (with gentle returns), intention. */
    fun meditation(minutes: Int): List<Cue> {
        val total = minutes.coerceAtLeast(3) * 60
        val opening = listOf(
            Cue(0, "Siéntate con la espalda recta y los hombros sueltos. Cierra los ojos."),
            Cue(12, "Toma aire profundo por la nariz… y suéltalo despacio por la boca."),
            Cue(24, "Otra vez: llena el pecho… y suelta todo."),
            Cue(36, "Una última, más lenta… y deja que la respiración vuelva a su ritmo."),
            Cue(55, "Nota el peso de tu cuerpo. Los pies en el suelo, las manos quietas."),
            Cue(75, "Recorre el cuerpo desde la frente hasta los pies, soltando cada zona."),
            Cue(100, "Ahora lleva la atención al aire que entra y sale. Solo eso.")
        )
        val returns = listOf(
            "Si tu mente se va, perfecto: date cuenta y vuelve a la respiración. Eso es entrenar.",
            "Siente el aire fresco al entrar y templado al salir.",
            "Cuenta las respiraciones hasta diez y vuelve a empezar.",
            "Nada que hacer, nada que resolver. Solo este momento.",
            "Cada vez que vuelves, tu foco se hace más fuerte.",
            "Suelta la mandíbula, el entrecejo y los hombros."
        )
        val closingAt = total - 50
        val middle = buildList {
            var t = 150
            var i = 0
            val gap = if (minutes <= 5) 45 else 75
            while (t < closingAt - 20) {
                add(Cue(t, returns[i % returns.size]))
                t += gap
                i++
            }
        }
        val closing = listOf(
            Cue(closingAt, "Ve volviendo. Piensa en una sola cosa que vas a cumplir hoy, pase lo que pase."),
            Cue(total - 25, "Siente que ya la has hecho. Así se siente cumplir tu palabra."),
            Cue(total - 8, "Abre los ojos cuando quieras. A por el día.")
        )
        return opening.filter { it.at < closingAt } + middle + closing
    }

    /** Living, from the inside, the person and the day chosen: goals and commitments woven in. */
    fun visualization(prefs: PlusPrefs, minutes: Int): List<Cue> {
        val total = minutes.coerceAtLeast(3) * 60
        val goal = DayPlans.today(prefs).written.firstOrNull()?.text
        val word = Word.items(prefs).firstOrNull()?.text
        val step = (total - 60) / 8
        val lines = listOf(
            "Cierra los ojos y respira hondo tres veces. Deja que el cuerpo se afloje.",
            "Imagina que estás al final de este día y ha salido exactamente como querías.",
            if (goal != null) "Mira cómo terminas «$goal». Fíjate en dónde estás, qué ves y quién está contigo."
            else "Mira lo más importante que has terminado hoy. Fíjate en dónde estás y qué ves.",
            "Siente la satisfacción en el pecho. Lo has hecho tú, con tu disciplina.",
            if (word != null) "Te ves cumpliendo tu palabra: «$word». Sin excusas, con calma y con fuerza."
            else "Te ves cumpliendo cada cosa que te prometiste. Sin excusas, con calma y con fuerza.",
            "Ahora ve más lejos: dentro de un año. Eres la persona de tu código. ¿Cómo hablas? ¿Cómo te mueves?",
            "Escucha a alguien que te importa decirte lo orgulloso que está de ti.",
            "Quédate con esa sensación. Es real: es hacia donde vas.",
            "Elige el primer paso de hoy hacia esa persona. Uno solo, concreto."
        )
        return lines.mapIndexed { i, text -> Cue(i * step, text) } +
            Cue(total - 10, "Abre los ojos. Ya sabes quién eres. Ve a demostrarlo.")
    }
}

/** A breathing rhythm: phases of (label, seconds), repeated. */
class BreathPattern(val name: String, val note: String, val phases: List<Pair<String, Int>>) {
    val cycle: Int get() = phases.sumOf { it.second }
}

object Breath {
    val patterns = listOf(
        BreathPattern("Cuadrada", "4-4-4-4: calma y foco, la de los equipos de élite",
            listOf("Inspira" to 4, "Mantén" to 4, "Suelta" to 4, "Mantén" to 4)),
        BreathPattern("4-7-8", "Para soltar tensión y dormirte antes",
            listOf("Inspira" to 4, "Mantén" to 7, "Suelta" to 8)),
        BreathPattern("Coherente", "5-5: equilibra el corazón y la mente",
            listOf("Inspira" to 5, "Suelta" to 5))
    )
}

/** Your own affirmations: one per line, in the present, as already true. */
object Affirmations {
    val examples = listOf(
        // Palabra
        "Cumplo lo que prometo, empezando por lo que me prometo a mí.",
        "Mi palabra vale: lo que digo, lo hago.",
        "Cierro lo que empiezo.",
        "Soy alguien en quien se puede confiar, también yo mismo.",
        "Hago hoy lo que dije que haría.",
        // Mañana
        "Me levanto a la primera: mi día empieza ganado.",
        "Cuando suena la alarma, me levanto. Sin negociar.",
        "Las mañanas son mías.",
        "Empiezo el día haciendo lo más importante.",
        "Me muevo, me mojo la cara y la luz me despierta: estoy listo.",
        // Disciplina
        "Mi disciplina me hace libre.",
        "Hago lo que toca, aunque no me apetezca.",
        "Elijo el dolor de la disciplina, no el del arrepentimiento.",
        "No necesito ganas: tengo un sistema.",
        "Un día malo no me define; dos seguidos, no los permito.",
        "Soy constante. Lo pequeño, cada día, me lleva lejos.",
        "Cada vez que cumplo, voto por la persona que quiero ser.",
        // Foco
        "Mi energía y mi foco crean resultados.",
        "Pongo mi atención donde están mis objetivos.",
        "Trabajo en una cosa cada vez y la termino.",
        "El móvil no decide por mí: yo decido.",
        "Lo urgente espera; lo importante va primero.",
        "Protejo mi tiempo como protejo mi dinero.",
        // Ventas y trabajo
        "Cada no me acerca a un sí.",
        "Ayudo a la gente a conseguir lo que quiere, y eso me hace crecer.",
        "Hago la llamada que me da miedo.",
        "Escucho más de lo que hablo.",
        "Aporto valor en cada conversación.",
        "Mi trabajo de hoy construye mi libertad de mañana.",
        // Mente y emoción
        "Soy la persona que decido ser, hoy.",
        "Respiro, me calmo y elijo cómo responder.",
        "Lo que no depende de mí, lo suelto.",
        "Me hablo con respeto, como a alguien a quien quiero.",
        "Merezco las cosas buenas que estoy construyendo.",
        "Estoy agradecido por lo que tengo mientras voy a por lo que quiero.",
        "Los errores me enseñan; no me paran.",
        "Puedo con lo que venga hoy.",
        "Mi valor no depende de un resultado.",
        "Estoy orgulloso de quién me estoy convirtiendo.",
        // Cuerpo y descanso
        "Cuido mi cuerpo: es el que me lleva a todo lo demás.",
        "Me acuesto a mi hora: mañana empieza esta noche.",
        "Duermo bien porque hoy he hecho lo que tocaba.",
        "Mi cuerpo está fuerte y lleno de energía.",
        // Futuro
        "Cada día me acerco a la vida que quiero.",
        "Lo que imagino con claridad, lo construyo con trabajo.",
        "Voy a por mis premios: me los gano día a día.",
        "Hoy es un buen día para ganar."
    )

    /** For a practice with no affirmations of your own: seven of the examples, a different set each day. */
    fun today(): List<String> {
        val day = (System.currentTimeMillis() / 86_400_000L).toInt()
        return examples.shuffled(java.util.Random(day.toLong())).take(7)
    }

    fun list(prefs: PlusPrefs): List<String> =
        prefs.affirmationsText.lines().map { it.trim() }.filter { it.isNotEmpty() }

    /** One for today: the same all day, a different one each day. */
    fun pick(prefs: PlusPrefs): String? {
        val all = list(prefs)
        if (all.isEmpty()) return null
        val day = (System.currentTimeMillis() / 86_400_000L).toInt()
        return all[Math.floorMod(day, all.size)]
    }
}

/** Vision board: photos copied into the app (they stay even if deleted from the gallery). */
object VisionBoard {
    private fun dir(context: Context) = File(context.filesDir, "vision").apply { mkdirs() }

    fun photos(context: Context): List<File> =
        dir(context).listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()

    fun add(context: Context, uri: Uri): Boolean = runCatching {
        val file = File(dir(context), "v${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } } != null
    }.getOrDefault(false)

    fun remove(file: File) = file.delete()
}

/** Three good things a day, kept for good: "yyyy-MM-dd" -> lines. */
object Gratitude {
    private val json = Json { ignoreUnknownKeys = true }

    fun all(prefs: PlusPrefs): Map<String, List<String>> =
        prefs.gratitudeJson?.let { runCatching { json.decodeFromString<Map<String, List<String>>>(it) }.getOrNull() }.orEmpty()

    fun today(prefs: PlusPrefs): List<String> = all(prefs)[DayPlans.dayKey(prefs, 0)].orEmpty()

    fun save(prefs: PlusPrefs, lines: List<String>) {
        val clean = lines.map { it.trim() }.filter { it.isNotEmpty() }
        val map = all(prefs).toMutableMap()
        val day = DayPlans.dayKey(prefs, 0)
        if (clean.isEmpty()) map.remove(day) else map[day] = clean
        prefs.gratitudeJson = json.encodeToString(map.toSortedMap() as Map<String, List<String>>)
    }

    /** Last night's lines (read again at the morning screen), or empty. */
    fun yesterday(prefs: PlusPrefs): List<String> = all(prefs)[DayPlans.dayKey(prefs, -1)].orEmpty()

    /** A day at least a week old, to read again ("3 de diciembre" to its lines), or null. */
    fun memory(prefs: PlusPrefs): Pair<String, List<String>>? {
        val cutoff = DayPlans.dayKey(prefs, -7)
        val old = all(prefs).filterKeys { it <= cutoff }.entries.toList()
        if (old.isEmpty()) return null
        val day = (System.currentTimeMillis() / 86_400_000L).toInt()
        val pick = old[Math.floorMod(day, old.size)]
        return gratitudeDayLabel(pick.key) to pick.value
    }

    /** Days in a row (up to today or yesterday) with something written. */
    fun streak(prefs: PlusPrefs): Int {
        val days = all(prefs).keys
        var offset = if (DayPlans.dayKey(prefs, 0) in days) 0 else -1
        var n = 0
        while (DayPlans.dayKey(prefs, offset) in days) { n++; offset-- }
        return n
    }
}
