package com.edosko.wp.util

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

object LocaleHelper {

    const val PREFS = "edosko_wp_settings"
    const val KEY_LANGUAGE = "app_language"
    const val LANGUAGE_SYSTEM = "system"

    val SUPPORTED_TAGS = listOf(
        LANGUAGE_SYSTEM,
        "tr",
        "en",
        "es",
        "pt-BR",
        "id",
        "hi",
        "de",
        "fr",
        "ru",
        "ar"
    )

    fun getLanguageTag(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LANGUAGE, LANGUAGE_SYSTEM) ?: LANGUAGE_SYSTEM
    }

    fun persistLanguage(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, tag)
            .apply()
    }

    fun applyStoredLocale(context: Context) {
        val tag = getLanguageTag(context)
        val locales = if (tag == LANGUAGE_SYSTEM) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    fun displayName(context: Context, tag: String): String = when (tag) {
        LANGUAGE_SYSTEM -> context.getString(com.edosko.wp.R.string.language_system)
        "tr" -> context.getString(com.edosko.wp.R.string.language_tr)
        "en" -> context.getString(com.edosko.wp.R.string.language_en)
        "es" -> context.getString(com.edosko.wp.R.string.language_es)
        "pt-BR" -> context.getString(com.edosko.wp.R.string.language_pt_br)
        "id" -> context.getString(com.edosko.wp.R.string.language_id)
        "hi" -> context.getString(com.edosko.wp.R.string.language_hi)
        "de" -> context.getString(com.edosko.wp.R.string.language_de)
        "fr" -> context.getString(com.edosko.wp.R.string.language_fr)
        "ru" -> context.getString(com.edosko.wp.R.string.language_ru)
        "ar" -> context.getString(com.edosko.wp.R.string.language_ar)
        else -> tag
    }
}
