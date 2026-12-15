package com.moriafly.universeplayer.data.settings

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.view.ContextThemeWrapper
import androidx.annotation.RequiresApi
import com.moriafly.universeplayer.R
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

internal object AppLocales {
    private const val Preferences = "app_locales"
    private const val Override = "override"
    private const val AndroidNamespace = "http://schemas.android.com/apk/res/android"

    // AAPT drops the Valencia variant. Keep its public language tag and use a private resource code.
    private val valencianResources = Locale.forLanguageTag("qcd")

    fun supported(context: Context): List<Locale> = buildList<Locale> {
        context.resources.getXml(R.xml.locales_config).use { parser ->
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG || parser.name != "locale") continue
                val tag = parser.getAttributeValue(AndroidNamespace, "name") ?: continue
                Locale.forLanguageTag(tag).takeIf { it.language.isNotEmpty() }?.let(::add)
            }
        }
    }.distinct()

    fun requested(context: Context): LocaleList =
        preferences(context).getString(Override, null)?.let(LocaleList::forLanguageTags)
            ?: platformLocales(context) ?: LocaleList.getEmptyLocaleList()

    fun select(context: Context, language: Locale?): LocaleList {
        val next = if (language == null) LocaleList.getEmptyLocaleList() else LocaleList(language)
        val written = platformLocales(context) == next || setPlatformLocales(context, next)
        val edit = preferences(context).edit()
        // Empty means an explicit “follow system”, distinct from no override.
        if (written) edit.remove(Override) else edit.putString(Override, next.toLanguageTags())
        edit.apply()
        return next
    }

    fun localized(context: Context, requested: LocaleList = requested(context)): Context {
        val target = resourceLocales(requested, systemLocales(context))
        if (context.resources.configuration.locales == target) return context
        val override = Configuration().apply { setLocales(target) }
        // Compose still needs the Activity for window services and launching other activities.
        if (context is Activity) {
            return ContextThemeWrapper(context, R.style.Theme_UniversePlayer).apply {
                applyOverrideConfiguration(override)
            }
        }
        return context.createConfigurationContext(override)
    }

    internal fun resourceLocales(requested: LocaleList?, device: LocaleList): LocaleList {
        val first = requested?.get(0) ?: return device
        // The English option is US English. A bare en can resolve to the British translations.
        if (first == Locale.ENGLISH) return LocaleList(Locale.US)
        if (first.language == "ca" && first.variant.equals("valencia", ignoreCase = true)) {
            return LocaleList(valencianResources)
        }
        // Mixing in device languages can make Android promote one ahead of an explicit choice (e.g. tl).
        return requested
    }

    private fun preferences(context: Context) = context.getSharedPreferences(Preferences, Context.MODE_PRIVATE)

    private fun platformLocales(context: Context): LocaleList? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Android13.applicationLocales(context) else null

    private fun setPlatformLocales(context: Context, locales: LocaleList): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && Android13.setApplicationLocales(context, locales)

    private fun systemLocales(context: Context): LocaleList =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Android13.systemLocales(context) else null)
            ?.takeUnless { it.isEmpty } ?: Resources.getSystem().configuration.locales

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Android13 {
        fun applicationLocales(context: Context): LocaleList? =
            runCatching { context.getSystemService(LocaleManager::class.java)?.applicationLocales }.getOrNull()

        fun systemLocales(context: Context): LocaleList? =
            runCatching { context.getSystemService(LocaleManager::class.java)?.systemLocales }.getOrNull()

        fun setApplicationLocales(context: Context, locales: LocaleList): Boolean = runCatching {
            val manager = context.getSystemService(LocaleManager::class.java) ?: return false
            manager.applicationLocales = locales
            manager.applicationLocales == locales
        }.getOrDefault(false)
    }
}
