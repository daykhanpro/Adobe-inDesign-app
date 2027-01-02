package com.partsez.kitapchy.ui.yazmak

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.data.Chapter
import com.partsez.kitapchy.data.Images

data class Match(val chapter: Int, val start: Int, val end: Int)

private fun find(chapters: List<Chapter>, query: String): List<Match> {
    if (query.isEmpty()) return emptyList()
    return chapters.flatMapIndexed { i, c ->
        generateSequence(c.text.indexOf(query, ignoreCase = true).takeIf { it >= 0 }) { at ->
            c.text.indexOf(query, at + query.length, ignoreCase = true).takeIf { it >= 0 }
        }.filterNot { at ->
            val from = c.text.lastIndexOf('\n', at) + 1
            val to = c.text.indexOf('\n', at).let { if (it < 0) c.text.length else it }
            Images.marker.matches(c.text.substring(from, to).trim())
        }.map { Match(i, it, it + query.length) }.toList()
    }
}

@Composable
fun FindDialog(
    chapters: List<Chapter>, onOpen: (Match) -> Unit,
    onReplace: (List<Chapter>) -> Unit, onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    val matches = remember(chapters, query) { find(chapters, query) }
    var confirming by remember { mutableStateOf(false) }
    fun replaceAll() = onReplace(chapters.map { c ->
        c.copy(text = c.text.split('\n').joinToString("\n") {
            if (Images.marker.matches(it.trim())) it
            else it.replace(query, replacement, ignoreCase = true)
        })
    })
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text(if (replacement.isEmpty()) "Sözleri pozmaly my?" else "Hemmesini çalyşmaly my?") },
        text = { Text(if (replacement.isEmpty()) "${matches.size} ýerde “$query” pozular."
            else "${matches.size} ýerde “$query” → “$replacement”.") },
        confirmButton = { TextButton({ confirming = false; replaceAll() }) { Text("Hawa") } },
        dismissButton = { TextButton({ confirming = false }) { Text("Goýbolsun") } }
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("G\u00f6zle we \u00e7aly\u015f") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text("G\u00f6zlenýän s\u00f6z") }, singleLine = true)
                OutlinedTextField(replacement, { replacement = it }, label = { Text("T\u00e4ze s\u00f6z") }, singleLine = true)
                Text("${matches.size} sany tapyldy")
                LazyColumn(Modifier.heightIn(max = 200.dp)) {
                    items(matches) { m ->
                        val text = chapters[m.chapter].text
                        val around = text.substring(maxOf(0, m.start - 20), minOf(text.length, m.end + 20))
                        Text(
                            "Bap ${m.chapter + 1}: \u2026${around.replace('\n', ' ')}\u2026",
                            Modifier.fillMaxWidth().clickable { onOpen(m) }.padding(vertical = 10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = matches.isNotEmpty(),
                onClick = { confirming = true }
            ) { Text("Hemmesini \u00e7aly\u015f") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("\u00ddap") } }
    )
}

@Composable
fun InfoDialog(book: Book, onDismiss: () -> Unit, onSave: (Book) -> Unit) {
    var draft by remember { mutableStateOf(book) }
    @Composable
    fun field(value: String, label: String, single: Boolean = true, change: (String) -> Unit) =
        OutlinedTextField(value, change, label = { Text(label) }, singleLine = single)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kitap maglumatlary") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field(draft.title, "Kitaby\u0148 ady") { draft = draft.copy(title = it) }
                field(draft.author, "Awtor") { draft = draft.copy(author = it) }
                field(draft.publisher, "Ne\u015firýat") { draft = draft.copy(publisher = it) }
                field(draft.year, "\u00ddyl") { draft = draft.copy(year = it) }
                field(draft.rights, "\u00a9 hukuk eýesi") { draft = draft.copy(rights = it) }
                field(draft.dedication, "Bagy\u015flama", false) { draft = draft.copy(dedication = it) }
            }
        },
        confirmButton = {
            TextButton(enabled = draft.title.isNotBlank(), onClick = { onSave(draft) }) { Text("Sakla") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Go\u00fdbolsun") } }
    )
}
