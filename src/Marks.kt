package com.partsez.kitapchy.engine

/** "[^text]" is a footnote; "| a | b |" is a table row. */
object Marks {
    val note = Regex("\\[\\^([^\\]]+)]")

    fun cells(line: String): List<String>? {
        val t = line.trim()
        if (t.length < 3 || !t.startsWith("|") || !t.endsWith("|")) return null
        return t.substring(1, t.length - 1).split('|').map { it.trim() }
    }
}
