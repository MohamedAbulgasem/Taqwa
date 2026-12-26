package world.taqwa.timetables

/**
 * What French writes differently, by the app's own rules word for word (its French.kt, which 1.10.0 brings): the first of a month,
 * and "à" before a city whose name begins with an article. When the app of this tree has them, the pages call the app's.
 */

/**
 * A French date with its first of the month as an ordinal, "1er mars", where every other day is a plain number. The day is a 1
 * alone before a space and a month's name, or before the dash of a range that writes the month once.
 */
internal fun withFrenchFirst(text: String): String = FIRST.replace(text) { it.groupValues[1] + "1er" }

private val FIRST = Regex("(^|\\D)1(?=[ \u00A0\u202F]\\p{L}|[ \u00A0\u202F\u2009]*\u2013)")

/**
 * [sentence], in which a city stands after "à", with the two contracted where the city's name begins with an article: "au Caire",
 * "aux Lilas". Every other name, "La Mecque" among them, stays after "à", and every other [language]'s sentence as it is.
 */
internal fun placedInFrench(sentence: String, language: String): String =
    if (language != "fr") sentence else BEFORE_AN_ARTICLE.replace(sentence) {
        val (a, isolate, article) = it.destructured
        (if (a == "À") "Au" else "au") + (if (article == "Les") "x" else "") + " " + isolate
    }

private val BEFORE_AN_ARTICLE = Regex("([àÀ]) (\u2068?)(Les?) ")
