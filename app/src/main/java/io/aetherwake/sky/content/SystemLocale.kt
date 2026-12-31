package io.aetherwake.sky.content

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import io.aetherwake.sky.AppLanguage
import java.util.Locale

internal fun Context.systemLanguage(): AppLanguage {
    val locales = resources.configuration.locales
    val locale = if (locales.isEmpty) Locale.getDefault() else locales[0]
    return AppLanguage.fromLocale(locale)
}

@Composable
internal fun rememberAppLanguage(): AppLanguage {
    val locales = LocalConfiguration.current.locales
    val locale = if (locales.isEmpty) Locale.getDefault() else locales[0]
    return AppLanguage.fromLocale(locale)
}
