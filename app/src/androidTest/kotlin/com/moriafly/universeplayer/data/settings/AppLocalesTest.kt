package com.moriafly.universeplayer.data.settings

import android.content.res.Configuration
import android.os.LocaleList
import androidx.test.platform.app.InstrumentationRegistry
import com.moriafly.universeplayer.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLocalesTest {
    private val device = LocaleList(Locale.SIMPLIFIED_CHINESE)

    @Test
    fun systemSelectionKeepsDeviceLanguages() {
        assertEquals(device, AppLocales.resourceLocales(null, device))
        assertEquals(device, AppLocales.resourceLocales(LocaleList.getEmptyLocaleList(), device))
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
