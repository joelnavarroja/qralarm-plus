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
        q("El 80 % del éxito consiste en presentarse.", "Woody Allen", Quote.Tag.MORNING, Quote.Tag.FOCUS)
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
