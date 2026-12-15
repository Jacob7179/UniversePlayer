package com.moriafly.universeplayer.ui.screen.settings

import android.app.LocaleConfig
import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.moriafly.universeplayer.R
import java.util.Locale

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun LanguageSettings() {
    val context = LocalContext.current
    val manager = context.getSystemService(LocaleManager::class.java) ?: return
    val options = remember(context) {
        val supported = LocaleConfig(context).supportedLocales
        val languages = if (supported == null) {
            emptyList()
        } else {
            (0 until supported.size()).mapNotNull { supported[it] }.sortedBy { it.languageLabel() }
        }
        listOf<Locale?>(null) + languages
    }

    val current = manager.applicationLocales
    SettingChoices(
        options = options,
        current = if (current.isEmpty) null else current[0],
        label = { locale -> locale?.languageLabel() ?: stringResource(R.string.theme_system) },
        onSelect = { locale ->
            val next = if (locale == null) LocaleList.getEmptyLocaleList() else LocaleList(locale)
            if (current != next) manager.applicationLocales = next
        },
    )
}

private fun Locale.languageLabel(): String = when (language) {
    "lzh" -> "文言"
    "zxx" -> "😀"
    "qaa" -> "滚木语"
    "cbk" -> "Chavacano de Zamboanga"
    else -> getDisplayName(this)
}
