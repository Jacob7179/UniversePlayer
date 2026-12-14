package com.moriafly.universeplayer.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceCodeLyricsTest {
    @Test
    fun lexesAllTenSuffixesWithoutEvaluatingSource() {
        val fixtures = listOf(
            Triple("c", "#include \"not-a-lyric.h\"\n// 第一行\nchar q='x'; char *s=\"Second line\";", "第一行\nSecond line"),
            Triple("cpp", "class Song { auto s = u8R\"song(面向对象\n// Still a lyric)song\"; };", "面向对象\n// Still a lyric"),
            Triple("h", "#pragma message(\"not a lyric\")\n#define CHORUS \"Header chorus\"", "Header chorus"),
            Triple("rs", "fn s<'a>() -> &'a str { r#\"Memory safe \"refrain\"\"# } // 收尾", "Memory safe \"refrain\"\n收尾"),
            Triple("py", "#!/usr/bin/env python\n# coding: utf-8\n'''第一段\n第二段'''\ns = r'Keep \\n literal'", "第一段\n第二段\nKeep \\n literal"),
            Triple("java", "import my.Song; class Demo { String text = \"\"\"\n  JVM chorus\n\"\"\"; }", "JVM chorus"),
            Triple("kt", "/* Verse /* nested */ continues */\nval lyrics = \"\"\"空安全\n下一行\"\"\"", "Verse /* nested */ continues\n空安全\n下一行"),
            Triple("go", "package song\nimport (\n \"io\"\n \"path)ignored\"\n)\nvar verse = `并发合唱\n// second`", "并发合唱\n// second"),
            Triple("swift", "import Foundation\nlet verse = ##\"Apple sings \"tonight\"\"##", "Apple sings \"tonight\""),
            Triple("lua", "--[==[Opening\n第一句]==]\nlocal s = [=[Second line]=]", "Opening\n第一句\nSecond line"),
        )
        fixtures.forEach { (suffix, input, expected) ->
            val prefix = when (suffix) {
                "py" -> "#"
                "lua" -> "--"
                else -> "//"
            }
            val source = "$prefix Lyrics: 本句\n$prefix [00:02.05]Only this\n$prefix Unrelated\nval key = \"private\""
            assertEquals(suffix, "本句\n[00:02.05]Only this", decodeMetadataBytes(source.toByteArray(), "song.${suffix.uppercase()}"))
            assertEquals(suffix, expected, decodeSourceCodeLyrics(input, suffix))
        }
    }

    @Test
    fun keepsEscapesAndSourceOrderWithoutRunningTheCode() {
        val input = """// https://example.test
static char *verse = "line\n\u4E00\t\"two\""; /* after */
        """.trimIndent()
        assertEquals("https://example.test\nline\n一\t\"two\"\nafter", decodeSourceCodeLyrics(input, "c"))
        assertEquals("print me", decodeSourceCodeLyrics("raise RuntimeError('print me')", "py"))
        assertEquals("Hello {name}", decodeSourceCodeLyrics("f'Hello {name}'", "py"))
    }

    @Test
    fun ignoresUnterminatedStringsAndSyntaxWithoutLyricText() {
        assertNull(decodeMetadataBytes("int i = 42; char x='s';".toByteArray(), "song.c"))
        assertNull(decodeMetadataBytes("val broken = \"unfinished".toByteArray(), "song.kt"))
        assertNull(decodeMetadataBytes(byteArrayOf(0, 1, 2), "song.rs"))
        assertNull(decodeMetadataBytes(ByteArray(1_048_577) { 65 }, "song.lua"))
    }
}
