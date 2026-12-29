package io.github.giuliorossetti.temperatureblanket

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import io.github.giuliorossetti.temperatureblanket.core.Language
import java.util.Locale

/** La lingua scelta nelle impostazioni; senza scelta vale quella del telefono, o l'inglese se non la parliamo. */
object AppLanguage {
    private const val KEY = "language"
    private fun preferences(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)

    fun chosen(context: Context): Language? =
        preferences(context).getString(KEY, null)?.let { tag -> Language.entries.find { it.tag == tag } }

    fun choose(context: Context, language: Language?) {
        preferences(context).edit { if (language == null) remove(KEY) else putString(KEY, language.tag) }
        apply(context.applicationContext)
    }

    fun apply(context: Context, system: Configuration = context.resources.configuration) {
        Language.current = chosen(context) ?: Language.ofSystem(system.locales[0].language)
    }

    /** Anche i calendari e gli orologi di sistema dentro l'app parlano la stessa lingua. */
    fun wrap(base: Context): Context {
        apply(base)
        if (base.resources.configuration.locales[0].language == Language.current.tag) return base
        return base.createConfigurationContext(Configuration().apply { setLocale(Locale.forLanguageTag(Language.current.tag)) })
    }
}
