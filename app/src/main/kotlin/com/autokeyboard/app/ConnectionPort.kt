package com.autokeyboard.app

import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.autokeyboard.engine.*

class ConnectionPort(private val input: InputConnection, private val session: Long,
    private val app: String) : EditorPort {
    override fun read(): Snapshot? {
        val x = try {
            input.getExtractedText(ExtractedTextRequest().apply { hintMaxChars=32769 },0)
        } catch (_: RuntimeException) {
            // The editor may have closed or rejected extraction during a toolbar tap.
            null
        } ?: return null
        if (x.startOffset != 0 || x.partialStartOffset >= 0) return null
        return Snapshot(session,app,x.text?.toString() ?: return null,x.selectionStart,x.selectionEnd).takeIf { it.valid }
    }
    override fun select(start: Int,end: Int) = input.setSelection(start,end)
    override fun commit(value: String) = input.commitText(value,1)
}
