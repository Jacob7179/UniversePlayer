package com.moriafly.universeplayer.ui.component

import android.Manifest
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.moriafly.universeplayer.ui.component.ArtworkVideoAccess.Grant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ArtworkVideoAccessTest {
    @Test
    fun refreshesOnGrantRevocationAndVideoReselection() {
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            var allowed: String? = null
            override fun checkSelfPermission(permission: String): Int =
                if (permission == allowed) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
        }
        val access = ArtworkVideoAccess()
        access.refresh(context)
        val denied = access.revision
        context.allowed = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
        access.refresh(context)
        assertEquals(Grant.ALL, access.grant)
        assertNotEquals(denied, access.revision)
        val full = access.revision
        access.refresh(context)
        assertEquals(full, access.revision)

        if (Build.VERSION.SDK_INT >= 34) {
            context.allowed = Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            access.refresh(context)
            assertEquals(Grant.SELECTED, access.grant)
            val selected = access.revision
            access.refresh(context)
            assertNotEquals(selected, access.revision)
        }

        val beforeRevocation = access.revision
        context.allowed = null
        access.refresh(context)
        assertEquals(Grant.NONE, access.grant)
        assertNotEquals(beforeRevocation, access.revision)
    }
}
