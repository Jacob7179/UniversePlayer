package com.moriafly.universeplayer.data.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import com.moriafly.universeplayer.R
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

internal object AppLocales {
    private const val Preferences = "app_locales"
    private const val Override = "override"
    private const val AndroidNamespace = "http://schemas.android.com/apk/res/android"

    fun supported(context: Context): List<Locale> = buildList<Locale> {
        context.resources.getXml(R.xml.locales_config).use { parser ->
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG || parser.name != "locale") continue
                val tag = parser.getAttributeValue(AndroidNamespace, "name") ?: continue
                Locale.forLanguageTag(tag).takeIf { it.language.isNotEmpty() }?.let(::add)
            }
        }
    }.distinct()

    fun selected(context: Context): Locale? = requested(context)?.get(0)

    /** Returns true when Android will normally deliver the change itself. */
    fun select(context: Context, language: Locale?): Boolean {
        val next = if (language == null) LocaleList.getEmptyLocaleList() else LocaleList(language)
        val previous = platformLocales(context)
        val written = if (previous == next) true else setPlatformLocales(context, next)
        val edit = preferences(context).edit()
        // Empty means an explicit “follow system”, distinct from no override.
        if (written) edit.remove(Override) else edit.putString(Override, next.toLanguageTags())
        edit.apply()
        return written && previous != next
    }

    fun localized(context: Context): Context {
        val target = effective(context)
        if (context.resources.configuration.locales == target) return context
        return context.createConfigurationContext(Configuration().apply { setLocales(target) })
    }

    fun matchesResources(context: Context): Boolean =
        context.resources.configuration.locales[0] == effective(context)[0]

    private fun effective(context: Context): LocaleList {
        val device = systemLocales(context)
        val requested = requested(context)
        if (requested == null || requested.isEmpty) return device
        val ordered = LinkedHashSet<Locale>()
        for (index in 0 until requested.size()) requested[index]?.let(ordered::add)
        for (index in 0 until device.size()) device[index]?.let(ordered::add)
        return LocaleList(*ordered.toTypedArray())
    }

    private fun requested(context: Context): LocaleList? =
        preferences(context).getString(Override, null)?.let(LocaleList::forLanguageTags)
            ?: platformLocales(context)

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
