package io.aetherwake.sky

import java.util.Locale

enum class AppLanguage {
    ZH, EN;

    val isZh: Boolean get() = this == ZH

    companion object {
        fun fromLanguageTag(tag: String?): AppLanguage {
            val normalized = tag?.trim()?.lowercase(Locale.ROOT) ?: return EN
            return if (normalized.startsWith("zh")) ZH else EN
        }

        fun fromLocale(locale: Locale?): AppLanguage =
            fromLanguageTag(locale?.language)
    }
}

internal fun AppLanguage.pick(zh: String, en: String): String =
    if (this == AppLanguage.ZH) zh else en
