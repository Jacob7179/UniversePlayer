package com.moriafly.universeplayer.data.artwork

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.moriafly.universeplayer.data.backup.BackupPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class ArtworkPreferencesTest {
    @Test
    fun restoresArtworkOptionsAndRejectsUnsupportedSpeeds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "artwork-${UUID.randomUUID()}"
        val store = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            assertEquals(ArtworkPreferences(), store.readArtworkPreferences())
            val expected = ArtworkPreferences(
                enabled = true,
                loopPause = false,
                speedPercent = 175,
                names = "Animated Cover.mp4\nfolder",
            )
            store.edit().putArtworkPreferences(expected).apply()
            val backup = BackupPreferences.export(store, playback = false)
            val editor = store.edit().clear()
            BackupPreferences.restore(backup, editor, playback = false)
            editor.apply()
            assertEquals(expected, store.readArtworkPreferences())
            store.edit().putInt(ArtworkSpeedKey, 126).apply()
            assertEquals(100, store.readArtworkPreferences().speedPercent)
        } finally {
            context.deleteSharedPreferences(name)
        }
    }
}
