package com.moriafly.universeplayer.data.lyrics

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EasyWorshipScheduleTest {
    @Test fun separatesPresentationSlidesFromScheduleSongs() {
        val dir = Files.createTempDirectory("easyworship").toFile()
        try {
            val dbFile = File(dir, "source.db")
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
                db.execSQL("CREATE TABLE presentation(rowid INTEGER PRIMARY KEY, presentation_type, order_index)")
                db.execSQL("CREATE TABLE slide(rowid INTEGER PRIMARY KEY, presentation_id, order_index)")
                db.execSQL("CREATE TABLE element(rowid INTEGER PRIMARY KEY, slide_id, element_type, element_style_type, foreground_resource_id, order_index)")
                db.execSQL("CREATE TABLE resource_text(resource_id, rtf)")
                db.execSQL("INSERT INTO presentation VALUES (1,6,0),(2,1,1)")
                db.execSQL("INSERT INTO slide VALUES (1,1,0),(2,2,0)")
                db.execSQL("INSERT INTO element VALUES (1,1,6,4,1,0),(2,2,6,4,2,0)")
                db.execSQL("INSERT INTO resource_text VALUES (1,'{\\rtf1 Song}'),(2,'{\\rtf1 Slide}')")
            }
            val archive = File(dir, "schedule.zip")
            ZipOutputStream(archive.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("main.db"))
                dbFile.inputStream().use { it.copyTo(out) }
            }
            assertEquals("Song", readEasyWorshipScheduleLyrics(archive, dir))
            assertEquals("Slide", readEasyWorshipPresentationLyrics(archive, dir))
            assertTrue(dir.listFiles()!!.none { it.name.startsWith("easyworship-") })
        } finally {
            dir.deleteRecursively()
        }
    }
}
