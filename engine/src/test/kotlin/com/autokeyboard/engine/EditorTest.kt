package com.autokeyboard.engine

import org.junit.Assert.*
import org.junit.Test
import io.mockk.*

class EditorTest {
    private val s = Snapshot(3,"example","first\nplease 🙂\nlast",9,9)
    @Test fun inputGate() {
        listOf(0,2,18,3,129,145,225,0x80001).forEach { assertTrue(Privacy.privateField(it,0,"")) }
        assertTrue(Privacy.privateField(1,0x1000000,""))
        assertTrue(Privacy.privateField(1,0,"Your OTP"))
        assertFalse(Privacy.privateField(0x20001,0,"Write a message"))
        listOf("764531","pin 12","4111 1111 1111 1111","Bearer value").forEach { assertTrue(Privacy.sensitive(it)) }
    }
    @Test fun rangeAndUndo() {
        val r = s.target()!!
        assertEquals("please 🙂",r.original)
        assertEquals("first\nनमस्ते\nlast",r.after("नमस्ते").text)
        assertEquals(s.text,r.reverse("नमस्ते").after(r.original).text)
        assertEquals("please",s.copy(anchor=12,cursor=6).target()!!.original)
        assertNull(s.copy(cursor=14).target())
        assertNull(s.copy(text="x".repeat(4001)).target())
        assertNull(s.copy(text="").target())
    }
    @Test fun staleEditsAreRejected() {
        val port = mockk<EditorPort>()
        for (changed in listOf(s.copy(cursor=0),s.copy(session=5),s.copy(app="other"),s.copy(text=s.text+"!"))) {
            every { port.read() } returns changed
            assertFalse(port.replace(s.target()!!,"ok"))
        }
        verify(exactly=0) { port.commit(any()) }
    }
    @Test fun rejectedSelectionNeverCommits() {
        val port = mockk<EditorPort>()
        every { port.read() } returns s
        every { port.select(any(),any()) } returns true
        assertFalse(port.replace(s.target()!!,"ok"))
        verify(exactly=0) { port.commit(any()) }
    }
}
