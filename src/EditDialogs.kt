package com.partsez.kitapchy.ui.yazmak

import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.partsez.kitapchy.ui.theme.*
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
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Act(Ic.back, "Yza", onClick = onDismiss)
                    Text("Gözle we çalyş", style = MaterialTheme.typography.titleLarge)
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Gözlenýän söz") }, singleLine = true)
                OutlinedTextField(replacement, { replacement = it }, Modifier.fillMaxWidth(), label = { Text("Täze söz") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${matches.size} sany tapyldy", Modifier.weight(1f))
                    TextButton({ confirming = true }, enabled = matches.isNotEmpty()) { Text("Hemmesini çalyş") }
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(matches) { m ->
                        val text = chapters[m.chapter].text
                        val around = text.substring(maxOf(0, m.start - 40), minOf(text.length, m.end + 40))
                        Text("Bap ${m.chapter + 1}: …${around.replace('\n', ' ')}…",
                            Modifier.fillMaxWidth().clickable { onOpen(m) }.padding(vertical = 12.dp))
                        HorizontalDivider()
                    }
                }
            }
        }
    }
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
