package com.moriafly.universeplayer.data.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.test.platform.app.InstrumentationRegistry
import com.moriafly.universeplayer.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLocalesTest {
    private val device = LocaleList(Locale.SIMPLIFIED_CHINESE, Locale.UK)

    @Test
    fun systemSelectionKeepsDeviceLanguages() {
        assertEquals(device, AppLocales.resourceLocales(null, device))
        assertEquals(device, AppLocales.resourceLocales(LocaleList.getEmptyLocaleList(), device))
    }

    @Test
    fun localSelectionDistinguishesTheDeviceLanguageFromFollowingSystem() {
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.LOCALE_SERVICE) null else super.getSystemService(name)

            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences("test_$name", mode)
        }
        val language = Resources.getSystem().configuration.locales[0]
        try {
            assertEquals(LocaleList(language), AppLocales.select(context, language))
            assertEquals(language, AppLocales.requested(context)[0])
            assertTrue(AppLocales.select(context, null).isEmpty)
            assertTrue(AppLocales.requested(context).isEmpty)
        } finally {
            context.deleteSharedPreferences("test_app_locales")
        }
    }

    @Test
    fun explicitSelectionsKeepTheirResourceLocaleRegardlessOfDeviceLanguages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (locale in AppLocales.supported(context)) {
            val tag = locale.toLanguageTag()
            val expected = when (tag) {
                "en" -> Locale.US
                "ca-ES-valencia" -> Locale.forLanguageTag("qcd")
                else -> locale
            }
            val requested = LocaleList(locale)
            assertEquals(tag, LocaleList(expected), AppLocales.resourceLocales(requested, device))
            val localized = AppLocales.localized(context, requested)
            assertEquals(tag, expected, localized.resources.configuration.locales[0])
        }
    }

    @Test
    fun selectedLanguageResolvesItsOwnPackagedResources() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val supported = AppLocales.supported(context)
        fun text(tag: String, id: Int): String {
            val locale = Locale.forLanguageTag(tag)
            assertTrue(tag, locale in supported)
            val configuration = Configuration().apply {
                setLocales(AppLocales.resourceLocales(LocaleList(locale), device))
            }
            return context.createConfigurationContext(configuration).getString(id)
        }

        assertEquals("Mga ayos", text("tl", R.string.settings))
        assertEquals("Mga setting", text("fil", R.string.settings))
        assertEquals("שפּראַך", text("yi", R.string.app_language))
        assertEquals("Este mes", text("ca-ES-valencia", R.string.listening_month))
        assertEquals("Aquest mes", text("ca", R.string.listening_month))
        assertEquals("Favorites", text("en", R.string.favorites))
        assertTrue('\u2003' in text("qaz", R.string.listening_month))
    }
}
