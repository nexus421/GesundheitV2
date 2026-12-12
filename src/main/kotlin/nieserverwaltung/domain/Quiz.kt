package nieserverwaltung.domain

import kotlin.random.Random

/** Kontrollfrage der Vereidigung mit einer richtigen und zwei falschen Antworten (SPEC 4, Schritt 3). */
data class QuizQuestion(val text: String, val correct: String, val wrong: List<String>, val paragraph: String)

/** Fragen-Pool der Vereidigung. Gezogen werden zwei zufällige Fragen. */
object Quiz {
    const val QUESTIONS_PER_OATH = 2

    val POOL = listOf(
        QuizQuestion(
            "Sie niesen, im Raum ist nur ein Besucher. Zählt das?",
            "Nein, Gäste sind keine Zeugen",
            listOf("Ja, Zeuge ist Zeuge", "Ja, wenn er unterschreibt"),
            "3.3",
        ),
        QuizQuestion(
            "Sie niesen im Home-Office. Wann zählt das?",
            "Nur, wenn Mitstreiter es live per Video sehen",
            listOf("Immer", "Nie"),
            "12",
        ),
        QuizQuestion(
            "Ein Kollege hält Ihnen die Nase zu, der Nieser bleibt aus. Was gilt?",
            "Ich bekomme trotzdem einen Punkt, er verliert einen",
            listOf("Pech gehabt", "Er bekommt meinen Punkt"),
            "5.1",
        ),
        QuizQuestion(
            "Sie haben gestern vergessen, einen Nieser einzutragen. Was nun?",
            "Er zählt nicht mehr",
            listOf("Ich trage ihn heute nach", "Die Amtsleitung trägt ihn nach"),
            "11.3",
        ),
    )

    fun draw(random: Random = Random.Default): List<QuizQuestion> = POOL.shuffled(random).take(QUESTIONS_PER_OATH)
}
