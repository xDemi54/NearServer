package com.nearserver.app.core.util

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Supported app languages. Default follows Android system locale: Polish if "pl", otherwise English. */
enum class AppLanguage(val code: String, val nativeName: String) {
    PL("pl", "Polski"),
    EN("en", "English"),
    ;

    companion object {
        fun fromCode(code: String?): AppLanguage? =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) }
    }
}

/**
 * Central language manager for NearServer (UI, notifications, server messages, and web UI).
 *
 * When no explicit language has been saved yet, the language follows the Android system
 * setting: Polish for `pl`, English for everything else.
 */
object Lang {

    private const val PREFS = "nearserver_registry"
    private const val KEY_LANGUAGE = "app_language"

    private val _current = MutableStateFlow(systemLanguage())
    val current: StateFlow<AppLanguage> = _current.asStateFlow()

    val language: AppLanguage get() = _current.value
    val isPolish: Boolean get() = _current.value == AppLanguage.PL
    val code: String get() = _current.value.code

    @Volatile
    private var initialized = false

    /** Pick the default language from the Android system locale (Polish → PL, else EN). */
    fun systemLanguage(): AppLanguage {
        val locale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Resources.getSystem().configuration.locales.get(0)
        } else {
            @Suppress("DEPRECATION")
            Resources.getSystem().configuration.locale
        } ?: Locale.getDefault()
        return if (locale.language.equals("pl", ignoreCase = true)) AppLanguage.PL else AppLanguage.EN
    }

    /** Load the saved language choice, or fall back to the Android system setting. */
    fun init(context: Context, forceReload: Boolean = false) {
        if (initialized && !forceReload) return
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, null)
        _current.value = AppLanguage.fromCode(saved) ?: systemLanguage()
        initialized = true
    }

    /** Persist a manual language selection and update the active language immediately. */
    fun setLanguage(context: Context, lang: AppLanguage) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, lang.code)
            .commit()
        _current.value = lang
        initialized = true
    }

    /** Choose between Polish and English text according to the active app language. */
    fun tr(pl: String, en: String): String = if (isPolish) pl else en

    /** Return a Context configured with the active app locale for Android XML resources. */
    fun wrapContext(base: Context): Context {
        val locale = Locale(_current.value.code)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
