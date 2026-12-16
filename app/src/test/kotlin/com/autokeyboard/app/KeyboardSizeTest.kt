package com.autokeyboard.app

import com.autokeyboard.engine.Preferences
import com.autokeyboard.engine.codec
import org.junit.Assert.*
import org.junit.Test

class KeyboardSizeTest {
    @Test fun portraitReference() {
        val grid=measureGrid(578,891,1.44f,false,SystemSpace(36),Preferences(),4,true,36)
        assertEquals(66,grid.strip)
        assertEquals(76,grid.bottom)
        assertEquals(331,grid.rows)
        assertEquals(473,grid.strip + grid.bottom + (0..3).sumOf { grid.row(it,4) })
        val layout=rows(0,false,1,false,false)
        assertEquals(listOf(10,9,9,6),layout.map { it.size })
        assertEquals(listOf("123",",","Emoji","Space",".","Enter"),layout.last())
        assertTrue("Language" in rows(0,true,0,false,true).last())
    }

    @Test fun navigationInsetsAreCountedOnce() {
        for (width in listOf(320,360,384,411,430)) for (inset in listOf(0,24,48,64,85)) {
            val grid=measureGrid(width*3,870,3f,false,SystemSpace(inset*3),Preferences(),4,true,36)
            assertTrue(grid.bottom >= inset*3)
            val prefit=measureGrid(width*3,870,3f,false,SystemSpace(inset*3,inset*3),Preferences(),4,true,36)
            assertEquals(grid.bottom, prefit.bottom+inset*3)
            val extra=measureGrid(width*3,870,3f,false,SystemSpace(inset*3),Preferences(extraBottom=8),4,true,36)
            assertEquals(grid.bottom+24, extra.bottom)
        }
    }

    @Test fun calibrationRespectsMeasuredHeightAndInsets() {
        for (n in 4..5) for (outside in listOf(0,80,144)) {
            val grid=measureGrid(1080,798,3f,false,SystemSpace(144,outside),
                Preferences(matchedHeightDp=305.33334f),n,true,36)
            assertEquals(916,grid.strip+grid.bottom+outside+(0 until n).sumOf { grid.row(it,n) })
            assertTrue(grid.bottom+outside>=144)
        }
        val compact=measureGrid(2392,360,3f,true,SystemSpace(0,0,true),
            Preferences(matchedHeightDp=330f),4,true,36)
        assertEquals(0,compact.bottom)
        assertTrue(compact.rows / 4 <= 37*3)
    }

    @Test fun upgradeKeepsCustomSizeAndCloudConfiguration() {
        val p=codec.decodeFromString<Preferences>("""{"height":50,"primary":"OpenRouter","configs":{"OpenRouter":{"id":"OpenRouter","model":"openrouter/free","enabled":true}}}""")
        assertTrue(p.standardSize)
        assertTrue(p.referenceSize().config("OpenRouter").enabled)
        assertEquals("openrouter/free",p.referenceSize().config("OpenRouter").model)
        assertFalse(codec.decodeFromString<Preferences>("""{"height":47}""").standardSize)
    }
}
