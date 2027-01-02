package com.partsez.kitapchy.ui.yazmak

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.partsez.kitapchy.data.Images

private fun stars(text: String, from: Int, step: Int): Int {
    var i = from
    var n = 0
    while (i in text.indices && text[i] == '*') { n++; i += step }
    return n
}

/** One star means italic, two bold, three both. */
private fun has(count: Int, mark: String) = if (mark == "**") count >= 2 else count % 2 == 1

/** Turns **bold** or *italic* on or off for the selection. */
fun wrap(value: TextFieldValue, mark: String): TextFieldValue {
    val text = value.text
    var a = value.selection.min
    var b = value.selection.max
    if (a == b) return TextFieldValue(text.replaceRange(a, b, mark + mark), TextRange(a + mark.length))
    while (a < b && text[a] == '*') a++
    while (b > a && text[b - 1] == '*') b--
    val selected = text.substring(a, b)
    if ('\n' !in selected) {
        val m = mark.length
        return if (has(minOf(stars(text, a - 1, -1), stars(text, b, 1)), mark)) {
            val out = text.removeRange(b, b + m).removeRange(a - m, a)
            TextFieldValue(out, TextRange(a - m, b - m))
        } else {
            TextFieldValue(text.replaceRange(a, b, mark + selected + mark), TextRange(a + m, b + m))
        }
    }
    // Several lines: widen to whole lines and treat each one.
    val start = text.lastIndexOf('\n', a).let { if (it < 0) 0 else it + 1 }
    val end = text.indexOf('\n', b).let { if (it < 0) text.length else it }
    val lines = text.substring(start, end).split('\n')
    val head = Regex("^(## |> ?)")
    fun core(line: String) = line.trim().replaceFirst(head, "").trim()
    fun wrapped(c: String) = has(minOf(stars(c, 0, 1), stars(c, c.lastIndex, -1)), mark)
    fun eligible(line: String) = core(line).isNotEmpty() && Images.parse(line) == null
    val remove = lines.filter(::eligible).all { wrapped(core(it)) }
    val middle = lines.joinToString("\n") {
        val c = core(it)
        when {
            !eligible(it) -> it
            remove -> it.replaceFirst(c, c.substring(mark.length, c.length - mark.length))
            wrapped(c) -> it
            else -> it.replaceFirst(c, mark + c + mark)
        }
    }
    return TextFieldValue(text.replaceRange(start, end, middle), TextRange(start, start + middle.length))
}

/** Adds the prefix to the selected lines, or removes it if all of them have it. */
fun prefix(value: TextFieldValue, mark: String): TextFieldValue {
    val text = value.text
    val start = text.lastIndexOf('\n', value.selection.min - 1).let { if (value.selection.min == 0) 0 else it + 1 }
    val end = text.indexOf('\n', value.selection.max).let { if (it < 0) text.length else it }
    val lines = text.substring(start, end).split('\n')
    val remove = lines.all { it.startsWith(mark) }
    val middle = lines.joinToString("\n") { if (remove) it.removePrefix(mark) else mark + it }
    return TextFieldValue(text.replaceRange(start, end, middle), TextRange(start + middle.length))
}
