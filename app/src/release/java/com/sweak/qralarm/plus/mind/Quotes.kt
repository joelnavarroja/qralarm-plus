package com.sweak.qralarm.plus.mind

import com.sweak.qralarm.plus.PlusPrefs

/** A short line from someone worth listening to. */
class Quote(val text: String, val author: String, val tags: Set<Quote.Tag>) {
    enum class Tag { FOCUS, MORNING, NIGHT, WORD, GROWTH, SALES, MIND }
}

/**
 * Lines from people on personal growth, focus, sales and psychology, shown on the block screen,
 * the goal alerts and the evening review. Only well-known lines with a known source: better
 * fewer than a made-up one.
 */
object Quotes {

    private fun q(text: String, author: String, vararg tags: Quote.Tag) = Quote(text, author, tags.toSet())

    val all: List<Quote> = listOf(
        q("No te elevas al nivel de tus metas. Caes al nivel de tus sistemas.", "James Clear", Quote.Tag.FOCUS, Quote.Tag.GROWTH),
        q("Cada acción que haces es un voto por la persona que quieres ser.", "James Clear", Quote.Tag.GROWTH, Quote.Tag.MORNING),
        q("Somos lo que hacemos repetidamente. La excelencia, entonces, no es un acto, sino un hábito.", "Will Durant", Quote.Tag.GROWTH, Quote.Tag.FOCUS),
        q("Al hombre se le puede arrebatar todo salvo una cosa: la última de las libertades humanas, elegir su actitud ante las circunstancias.", "Viktor Frankl", Quote.Tag.MIND),
        q("Quien tiene un porqué para vivir puede soportar casi cualquier cómo.", "Friedrich Nietzsche", Quote.Tag.MIND, Quote.Tag.MORNING),
        q("Lo que no me mata me hace más fuerte.", "Friedrich Nietzsche", Quote.Tag.GROWTH),
        q("Sufrimos más a menudo en la imaginación que en la realidad.", "Séneca", Quote.Tag.MIND, Quote.Tag.NIGHT),
        q("No es que tengamos poco tiempo, sino que perdemos mucho.", "Séneca", Quote.Tag.FOCUS),
        q("Ningún viento es favorable para quien no sabe a qué puerto se dirige.", "Séneca", Quote.Tag.MORNING, Quote.Tag.GROWTH),
        q("Lo que se interpone en el camino se convierte en el camino.", "Marco Aurelio", Quote.Tag.MIND, Quote.Tag.GROWTH),
        q("No son las cosas las que nos perturban, sino las opiniones que tenemos de ellas.", "Epicteto", Quote.Tag.MIND, Quote.Tag.NIGHT),
        q("Primero dite a ti mismo lo que quieres ser; luego haz lo que tengas que hacer.", "Epicteto", Quote.Tag.MORNING, Quote.Tag.WORD),
        q("Un viaje de mil millas comienza con un solo paso.", "Lao Tse", Quote.Tag.MORNING, Quote.Tag.GROWTH),
        q("La disciplina es libertad.", "Jocko Willink", Quote.Tag.FOCUS, Quote.Tag.MORNING),
        q("Sé impecable con tus palabras.", "Miguel Ruiz", Quote.Tag.WORD),
        q("Empieza con un fin en mente.", "Stephen Covey", Quote.Tag.MORNING, Quote.Tag.WORD),
        q("Lo primero es lo primero.", "Stephen Covey", Quote.Tag.FOCUS, Quote.Tag.MORNING),
        q("Donde va tu atención, fluye tu energía.", "Tony Robbins", Quote.Tag.FOCUS),
        q("La gente dice que la motivación no dura. Tampoco la ducha: por eso se recomienda a diario.", "Zig Ziglar", Quote.Tag.MORNING, Quote.Tag.SALES),
        q("Puedes tener todo lo que quieras en la vida si ayudas a suficientes personas a conseguir lo que ellas quieren.", "Zig Ziglar", Quote.Tag.SALES),
        q("La gente no compra lo que haces; compra por qué lo haces.", "Simon Sinek", Quote.Tag.SALES),
        q("El nombre de una persona es, para ella, el sonido más dulce e importante en cualquier idioma.", "Dale Carnegie", Quote.Tag.SALES),
        q("El éxito es tu deber, tu obligación y tu responsabilidad.", "Grant Cardone", Quote.Tag.SALES, Quote.Tag.FOCUS),
        q("Todos sufrimos uno de dos dolores: el de la disciplina o el del arrepentimiento. La disciplina pesa gramos; el arrepentimiento, toneladas.", "Jim Rohn", Quote.Tag.FOCUS, Quote.Tag.NIGHT),
        q("Eres el promedio de las cinco personas con las que más tiempo pasas.", "Jim Rohn", Quote.Tag.GROWTH),
        q("La motivación es lo que te pone en marcha. El hábito es lo que te mantiene.", "Jim Ryun", Quote.Tag.FOCUS, Quote.Tag.MORNING),
        q("No cuentes los días: haz que los días cuenten.", "Muhammad Ali", Quote.Tag.MORNING, Quote.Tag.NIGHT),
        q("Odié cada minuto de entrenamiento, pero me dije: no abandones. Sufre ahora y vive el resto de tu vida como un campeón.", "Muhammad Ali", Quote.Tag.FOCUS),
        q("Tu tiempo es limitado: no lo malgastes viviendo la vida de otro.", "Steve Jobs", Quote.Tag.WORD, Quote.Tag.NIGHT),
        q("Recordar que voy a morir pronto es la herramienta más importante que he encontrado para tomar las grandes decisiones.", "Steve Jobs", Quote.Tag.WORD, Quote.Tag.NIGHT),
        q("La única forma de hacer un gran trabajo es amar lo que haces.", "Steve Jobs", Quote.Tag.GROWTH),
        q("Hecho es mejor que perfecto.", "Sheryl Sandberg", Quote.Tag.FOCUS),
        q("La procrastinación es la ladrona del tiempo.", "Edward Young", Quote.Tag.FOCUS),
        q("Cómete esa rana: empieza el día por la tarea más importante, la que más te cuesta.", "Brian Tracy", Quote.Tag.MORNING, Quote.Tag.FOCUS),
        q("Nada en la vida es tan importante como crees mientras piensas en ello.", "Daniel Kahneman", Quote.Tag.MIND, Quote.Tag.NIGHT),
        q("Llegar a ser es mejor que ser.", "Carol Dweck", Quote.Tag.GROWTH),
        q("La vulnerabilidad es la cuna de la innovación, la creatividad y el cambio.", "Brené Brown", Quote.Tag.MIND, Quote.Tag.GROWTH),
        q("El mayor descubrimiento de mi generación es que el ser humano puede cambiar su vida cambiando su actitud.", "William James", Quote.Tag.MIND),
        q("La vida se encoge o se expande en proporción a nuestro valor.", "Anaïs Nin", Quote.Tag.GROWTH),
        q("Juega a juegos largos con gente de largo plazo.", "Naval Ravikant", Quote.Tag.WORD, Quote.Tag.SALES),
        q("Nadie puede hacerte sentir inferior sin tu consentimiento.", "Eleanor Roosevelt", Quote.Tag.MIND),
        q("El 80 % del éxito consiste en presentarse.", "Woody Allen", Quote.Tag.MORNING, Quote.Tag.FOCUS),
        q("Al amanecer, cuando te cueste levantarte, ten presente: me levanto para hacer la obra de un ser humano.", "Marco Aurelio", Quote.Tag.MORNING),
        q("Deja ya de discutir cómo debe ser un hombre bueno y sé uno.", "Marco Aurelio", Quote.Tag.WORD, Quote.Tag.GROWTH),
        q("La felicidad de tu vida depende de la calidad de tus pensamientos.", "Marco Aurelio", Quote.Tag.MIND),
        q("Mientras aplazamos la vida, pasa.", "Séneca", Quote.Tag.FOCUS, Quote.Tag.MORNING),
        q("No es porque las cosas sean difíciles que no nos atrevemos; es porque no nos atrevemos que son difíciles.", "Séneca", Quote.Tag.GROWTH, Quote.Tag.SALES),
        q("Ningún hombre es libre si no es dueño de sí mismo.", "Epicteto", Quote.Tag.FOCUS, Quote.Tag.MIND),
        q("Tenemos dos orejas y una boca para escuchar más y hablar menos.", "Zenón de Citio", Quote.Tag.SALES),
        q("La gratitud no es solo la mayor de las virtudes, sino la madre de todas las demás.", "Cicerón", Quote.Tag.MIND, Quote.Tag.NIGHT),
        q("Cuando ya no podemos cambiar una situación, tenemos el desafío de cambiarnos a nosotros mismos.", "Viktor Frankl", Quote.Tag.MIND, Quote.Tag.GROWTH),
        q("Pronto a la cama y pronto a levantarse hacen al hombre sano, rico y sabio.", "Benjamin Franklin", Quote.Tag.NIGHT, Quote.Tag.MORNING),
        q("¿Amas la vida? Entonces no malgastes el tiempo, que es la materia de la que está hecha.", "Benjamin Franklin", Quote.Tag.FOCUS),
        q("Bien hecho es mejor que bien dicho.", "Benjamin Franklin", Quote.Tag.WORD),
        q("Pierde una hora por la mañana y la estarás buscando todo el día.", "Richard Whately", Quote.Tag.MORNING),
        q("Quien se atreve a malgastar una hora no ha descubierto el valor de la vida.", "Charles Darwin", Quote.Tag.FOCUS),
        q("El sueño es la cadena de oro que une la salud y nuestro cuerpo.", "Thomas Dekker", Quote.Tag.NIGHT),
        q("Haz lo que puedas, con lo que tengas, donde estés.", "Theodore Roosevelt", Quote.Tag.MORNING, Quote.Tag.GROWTH),
        q("Tanto si crees que puedes como si crees que no puedes, tienes razón.", "Henry Ford", Quote.Tag.MIND),
        q("La calidad nunca es un accidente: siempre es el resultado de un esfuerzo inteligente.", "John Ruskin", Quote.Tag.FOCUS),
        q("El hábito es un cable: tejemos un hilo cada día y al final no podemos romperlo.", "Horace Mann", Quote.Tag.GROWTH),
        q("El trabajo se expande hasta llenar el tiempo disponible para terminarlo.", "C. Northcote Parkinson", Quote.Tag.FOCUS),
        q("No hay nada tan inútil como hacer con gran eficiencia algo que no debería hacerse.", "Peter Drucker", Quote.Tag.FOCUS),
        q("La mejor manera de predecir el futuro es inventarlo.", "Alan Kay", Quote.Tag.GROWTH),
        q("Puedes hacer cualquier cosa, pero no todo.", "David Allen", Quote.Tag.FOCUS),
        q("Tu mente está para tener ideas, no para guardarlas.", "David Allen", Quote.Tag.FOCUS, Quote.Tag.NIGHT),
        q("Los hábitos son el interés compuesto de la mejora personal.", "James Clear", Quote.Tag.GROWTH),
        q("Si mejoras un 1 % cada día durante un año, acabarás siendo treinta y siete veces mejor.", "James Clear", Quote.Tag.GROWTH, Quote.Tag.MORNING),
        q("Nunca falles dos veces.", "James Clear", Quote.Tag.WORD, Quote.Tag.MORNING),
        q("El objetivo no es leer un libro, es convertirte en lector.", "James Clear", Quote.Tag.GROWTH),
        q("La disciplina es el puente entre las metas y los logros.", "Jim Rohn", Quote.Tag.FOCUS, Quote.Tag.MORNING),
        q("O diriges tu día o el día te dirige a ti.", "Jim Rohn", Quote.Tag.MORNING, Quote.Tag.FOCUS),
        q("Trabaja más duro en ti mismo que en tu trabajo.", "Jim Rohn", Quote.Tag.GROWTH),
        q("Lo que consigues al alcanzar tus metas no es tan importante como en lo que te conviertes al alcanzarlas.", "Zig Ziglar", Quote.Tag.GROWTH),
        q("No tienes que ser grande para empezar, pero tienes que empezar para ser grande.", "Zig Ziglar", Quote.Tag.MORNING, Quote.Tag.SALES),
        q("Sé tan bueno que no puedan ignorarte.", "Steve Martin", Quote.Tag.GROWTH, Quote.Tag.SALES),
        q("Si no te avergüenza la primera versión de tu producto, lo lanzaste demasiado tarde.", "Reid Hoffman", Quote.Tag.SALES, Quote.Tag.FOCUS),
        q("El dolor es inevitable; el sufrimiento es opcional.", "Haruki Murakami", Quote.Tag.MIND),
        q("La paciencia es amarga, pero su fruto es dulce.", "Jean-Jacques Rousseau", Quote.Tag.GROWTH),
        q("Cae siete veces, levántate ocho.", "Proverbio japonés", Quote.Tag.MORNING, Quote.Tag.GROWTH),
        q("El mejor momento para plantar un árbol fue hace veinte años. El segundo mejor momento es ahora.", "Proverbio chino", Quote.Tag.MORNING, Quote.Tag.GROWTH)
    )

    /**
     * A line for this moment: one of [tags] if any, otherwise any. Changes every few minutes and
     * by [salt], so two screens shown together do not repeat it.
     */
    fun pick(vararg tags: Quote.Tag, salt: Int = 0): Quote {
        val pool = all.filter { q -> tags.isEmpty() || q.tags.any { it in tags } }.ifEmpty { all }
        val slot = (System.currentTimeMillis() / (7 * 60_000L)).toInt() + salt
        return pool[Math.floorMod(slot * 31 + 7, pool.size)]
    }

    /** The line, or null when the user turned them off. */
    fun pickIfOn(prefs: PlusPrefs, vararg tags: Quote.Tag, salt: Int = 0): Quote? =
        if (prefs.quotesEnabled) pick(*tags, salt = salt) else null

    fun Quote.line() = "«$text» — $author"
}
