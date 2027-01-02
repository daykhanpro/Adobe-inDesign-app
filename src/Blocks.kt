package com.partsez.kitapchy.ui.yazmak

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.partsez.kitapchy.engine.Marks

/** The table around this position: start, end and its rows. */
fun tableAt(text: String, at: Int): Triple<Int, Int, List<List<String>>>? {
    val lines = text.split('\n')
    val starts = lines.runningFold(0) { sum, line -> sum + line.length + 1 }
    val here = lines.indices.lastOrNull { starts[it] <= at } ?: return null
    if (Marks.cells(lines[here]) == null) return null
    var a = here
    var b = here
    while (a > 0 && Marks.cells(lines[a - 1]) != null) a--
    while (b < lines.lastIndex && Marks.cells(lines[b + 1]) != null) b++
    return Triple(starts[a], starts[b] + lines[b].length, (a..b).map { Marks.cells(lines[it])!! })
}

fun tableText(rows: List<List<String>>) = rows.joinToString("\n") { row -> row.joinToString(" | ", "| ", " |") }

@Composable
fun TableDialog(initial: List<List<String>>, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onSave: (List<List<String>>) -> Unit) {
    val width = initial.maxOf { it.size }
    var rows by remember { mutableStateOf(initial.map { row -> List(width) { row.getOrElse(it) { "" } } }) }
    val columns = rows[0].size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Jedwel") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEachIndexed { c, cell ->
                            OutlinedTextField(cell, { value ->
                                val clean = value.replace("|", "").replace("\n", " ")
                                rows = rows.mapIndexed { i, old -> if (i != r) old else old.mapIndexed { j, o -> if (j == c) clean else o } }
                            }, Modifier.weight(1f))
                        }
                    }
                }
                Row {
                    TextButton({ rows = rows + listOf(List(columns) { "" }) }) { Text("Setir goş") }
                    TextButton({ rows = rows.dropLast(1) }, enabled = rows.size > 1) { Text("Setir aýyr") }
                }
                Row {
                    TextButton({ rows = rows.map { it + "" } }, enabled = columns < 4) { Text("Sütün goş") }
                    TextButton({ rows = rows.map { it.dropLast(1) } }, enabled = columns > 1) { Text("Sütün aýyr") }
                }
                if (onDelete != null) TextButton(onDelete) { Text("Jedweli poz") }
            }
        },
        confirmButton = { TextButton({ onSave(rows) }) { Text("Taýýar") } },
        dismissButton = { TextButton(onDismiss) { Text("Goýbolsun") } }
    )
}

@Composable
fun NoteDialog(initial: String, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var note by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sahypa aşagy bellik") },
        text = {
            Column {
                OutlinedTextField(note, { note = it.replace("]", ")").replace("\n", " ") }, label = { Text("Belligiň teksti") })
                if (onDelete != null) TextButton(onDelete) { Text("Belligi poz") }
            }
        },
        confirmButton = { TextButton({ onSave(note.trim()) }, enabled = note.isNotBlank()) { Text("Taýýar") } },
        dismissButton = { TextButton(onDismiss) { Text("Goýbolsun") } }
    )
}
