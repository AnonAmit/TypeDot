package com.autokeyboard.engine

import org.junit.Assert.*
import org.junit.Test

class LanguageTest {
    private val words = Lexicon(listOf("keyboard","kindness","kitchen","receive","received"))
    @Test fun language() {
        assertEquals("Hinglish", languageOf("kal meeting hai"))
        assertEquals("Hindi",languageOf("कल मिलते हैं"))
        assertEquals("English",languageOf("meet tomorrow"))
        assertEquals("Hinglish",languageOf("आज meeting"))
    }
    @Test fun script() {
        assertEquals("नमस्ते",transliterate("Namaste"))
        assertEquals("भारत",transliterate("bhaarat"))
        assertEquals("मैं",transliterate("main"))
        assertEquals("हिन्दी",wordTail("hello हिन्दी"))
        assertEquals("नमस्ते",words.suggest("namaste",languages[3],emptyList()).first())
    }
    @Test fun predictions() {
        assertTrue("morning" in words.suggest("good ",languages[0],emptyList()))
        assertTrue("keyboard" in words.suggest("keybo",languages[0],emptyList()))
        assertEquals("🎂",words.suggest("birthday",languages[0],emptyList()).first())
        assertEquals("Amita",words.suggest("Ami",languages[0],listOf("Amita")).first())
        assertEquals("hello",words.swipe("hello"))
        assertEquals("the",words.correction("teh",emptyList()))
        assertNull(words.correction("teh",listOf("teh")))
        assertTrue("keyboard" in words.suggest("keybaord",languages[0],emptyList()))
    }
    @Test fun expiry() {
        val p = Preferences(history=true, expireHours=2)
        val clip = Item(Kind.Clip,"title",created=1)
        assertFalse(clip.expired(p,7200000))
        assertTrue(clip.expired(p,7200001))
        assertFalse(clip.copy(pinned=true).expired(p,7200001))
        assertTrue(clip.copy(pinned=true).expired(p.copy(history=false),4))
    }
    @Test fun measuredPredictionCost() {
        val loaded = Lexicon(java.io.File("../app/src/main/assets/en.txt").readLines())
        val words = listOf("thank","tr","keyboard","keybaord","aap","coffee","आज","good ")
        repeat(100) { loaded.suggest(words[it%8],languages.first(),emptyList()) }
        val durations=LongArray(1000) {
            val start=System.nanoTime()
            loaded.suggest(words[it%8],languages.first(),emptyList())
            System.nanoTime()-start
        }.sorted()
        println("Host Lexicon.suggest median ${durations[500]} ns, p95 ${durations[949]} ns")
    }
}
