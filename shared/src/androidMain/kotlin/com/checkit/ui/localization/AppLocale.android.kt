package com.checkit.ui.localization

import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLocale
import java.util.Locale

actual object LocalAppLocale {
    private var default: Locale? = null

    actual val current: String
        @Composable get() = LocalLocale.current.platformLocale.toString()

    @Composable
    actual infix fun provides(value: String?): ProvidedValue<*> {
        if (default == null) {
            default = LocalLocale.current.platformLocale
        }

        val nextLocale = value?.let(Locale::forLanguageTag) ?: default!!
        Locale.setDefault(nextLocale)

        val configuration = Configuration(LocalConfiguration.current).apply {
            setLocales(LocaleList(nextLocale))
        }
        return LocalConfiguration.provides(configuration)
    }
}
