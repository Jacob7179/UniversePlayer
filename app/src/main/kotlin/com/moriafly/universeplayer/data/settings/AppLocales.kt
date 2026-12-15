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
    private val ValencianResources = Locale.forLanguageTag("qcd")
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

    fun selected(context: Context): Locale? =
        (stored(context) ?: platformLocales(context))?.get(0)

    fun select(context: Context, language: Locale?) {
        // Empty is an explicit “follow device”, not “use an old per-app choice”.
        preferences(context).edit().putString(Override, language?.toLanguageTag().orEmpty()).apply()
    }

    fun overrideConfiguration(context: Context): Configuration? {
        val override = stored(context)
        // Leave Android's preference alone until the first in-app selection, unless
        // it needs our packaged resource tag for Valencian.
        val requested = override ?: platformLocales(context)
        val device = if (requested == null || requested.isEmpty) systemLocales(context) else null
        val primary = requested?.get(0) ?: device?.get(0)
        val valencian = primary?.language == "ca" && primary.variant.equals("valencia", ignoreCase = true)
        // The assembled APK discards the BCP 47 variant resource qualifier. Keep the
        // real selection tag in preferences and map only Android resource lookups.
        val locales = when {
            valencian -> LocaleList(ValencianResources)
            override == null -> return null
            // More than one candidate lets Android promote a device language while matching.
            else -> device ?: override
        }
        return Configuration().apply { setLocales(locales) }
    }

    fun localized(context: Context): Context =
        overrideConfiguration(context)?.let(context::createConfigurationContext) ?: context

    private fun stored(context: Context): LocaleList? =
        preferences(context).getString(Override, null)?.let(LocaleList::forLanguageTags)

    private fun preferences(context: Context) = context.getSharedPreferences(Preferences, Context.MODE_PRIVATE)

    private fun platformLocales(context: Context): LocaleList? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Android13.applicationLocales(context) else null

    private fun systemLocales(context: Context): LocaleList =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Android13.systemLocales(context) else null)
            ?.takeUnless { it.isEmpty } ?: Resources.getSystem().configuration.locales

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Android13 {
        fun applicationLocales(context: Context): LocaleList? =
            runCatching { context.getSystemService(LocaleManager::class.java)?.applicationLocales }.getOrNull()

        fun systemLocales(context: Context): LocaleList? =
            runCatching { context.getSystemService(LocaleManager::class.java)?.systemLocales }.getOrNull()
    }
}
