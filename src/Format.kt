package com.partsez.kitapchy.ui.yazmak

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Wraps every selected line in the marker: **bold** or *italic*. */
fun wrap(value: TextFieldValue, mark: String): TextFieldValue {
    val a = value.selection.min
    val b = value.selection.max
    val middle = if (a == b) mark + mark else value.text.substring(a, b).split('\n').joinToString("\n") {
        val head = Regex("^(## |> ?)").find(it.trim())?.value ?: ""
        val core = it.trim().removePrefix(head).trim()
        if (core.isEmpty()) it else it.replaceFirst(core, mark + core + mark)
    }
    val cursor = if (a == b) a + mark.length else a + middle.length
    return TextFieldValue(value.text.replaceRange(a, b, middle), TextRange(cursor))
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
