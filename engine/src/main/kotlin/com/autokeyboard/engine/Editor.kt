package com.autokeyboard.engine

object Privacy {
    private val privateHint = Regex("(?i)password|passcode|pin\\b|otp|one.?time|verification|security.?code|authenticat|credit|debit|card.?num|cvv|cvc|bank|account.?num|secret|token|api.?key|payment|upi|2fa")
    private val secret = Regex("(?i)(?:\\b(?:otp|pin|pwd|password|passcode|secret|bearer|token|api.?key|cvv|cvc|verification code)\\b|(?:sk|ghp|AIza)[-_a-z0-9]{12,}|(?:\\d[ -]?){12,19}|(?<!\\d)\\d{4,8}(?!\\d)|[a-z0-9_+/=-]{32,})")
    fun sensitive(value: String) = secret.containsMatchIn(value)
    fun privateField(type: Int, flags: Int, hint: String): Boolean {
        // EditorInfo masks are kept here so this check can run on a host JVM.
        return (type and 15) != 1 || (type and 0xff0) in setOf(0x10,0x20,0x80,0x90,0xd0,0xe0) ||
            flags and 0x01000000 != 0 || type and 0x80000 != 0 || privateHint.containsMatchIn(hint)
    }
}

data class Snapshot(val session: Long, val app: String, val text: String, val anchor: Int, val cursor: Int) {
    val left get() = minOf(anchor,cursor)
    val right get() = maxOf(anchor,cursor)
    val valid get() = left >= 0 && right <= text.length && text.length <= 32768 &&
        listOf(left,right).none { it in 1 until text.length && text[it].isLowSurrogate() }
    fun target(): Range? {
        if (!valid) return null
        val selected = left != right
        val start = if (selected) left else text.lastIndexOf('\n',left-1)+1
        val end = if (selected) right else text.indexOf('\n', right).let { if (it < 0) text.length else it }
        val value = text.substring(start,end)
        if (value.isBlank() || value.length > 4000 || Privacy.sensitive(value)) return null
        return Range(this,start,end)
    }
}
data class Range(val snapshot: Snapshot, val start: Int, val end: Int) {
    val original get() = snapshot.text.substring(start,end)
    fun after(value: String) = snapshot.copy(text = snapshot.text.replaceRange(start,end,value),
        anchor = start+value.length, cursor = start+value.length)
    fun reverse(value: String) = Range(after(value),start,start+value.length)
}

interface EditorPort {
    fun read(): Snapshot?
    fun select(start: Int,end: Int): Boolean
    fun commit(value: String): Boolean
}

// No delete-then-insert. The host owns a single selection replacement.
fun EditorPort.replace(range: Range, value: String): Boolean {
    val s = range.snapshot
    if (!s.valid || read() != s || range.start !in 0..s.text.length ||
        range.end !in range.start..s.text.length || value.length > 12000) return false
    if (s.left != range.start || s.right != range.end) {
        if (!select(range.start,range.end)) return false
        if (read() != s.copy(anchor = range.start,cursor = range.end)) return false
    }
    if (commit(value)) return true
    select(s.anchor,s.cursor)
    return false
}
