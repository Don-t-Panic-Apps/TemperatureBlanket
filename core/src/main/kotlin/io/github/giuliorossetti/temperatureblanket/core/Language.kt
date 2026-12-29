package io.github.giuliorossetti.temperatureblanket.core

/** Lingue dell'app. Per aggiungerne una servono i testi in ogni [t]. */
enum class Language(val tag: String, val ownName: String) {
    ITALIAN("it", "Italiano"),
    ENGLISH("en", "English"),
    ;

    companion object {
        @Volatile
        var current: Language = ITALIAN

        /** La lingua del telefono se la conosciamo, altrimenti l'inglese. */
        fun ofSystem(language: String): Language = entries.find { it.tag == language } ?: ENGLISH
    }
}

/**
 * Il testo nella lingua in uso. Le due versioni stanno una accanto all'altra, così non si perdono di vista.
 * Va letto quando serve, mai conservato: la lingua può cambiare.
 */
fun t(italian: String, english: String): String = if (Language.current == Language.ITALIAN) italian else english
