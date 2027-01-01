package com.partsez.kitapchy.ui.tekje

import androidx.compose.foundation.lazy.LazyColumn
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.data.BookStore
import com.partsez.kitapchy.ui.theme.*

@Composable
fun ShelfScreen(store: BookStore, night: Boolean, onNight: () -> Unit, onOpen: (Long) -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    var books by remember { mutableStateOf(store.load()) }
    var selected by remember { mutableStateOf<Book?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    fun update(list: List<Book>) { books = list; store.save(list) }

    val context = LocalContext.current.applicationContext
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val result = runCatching {
                store.restore(context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
            }
            books = store.load()
            val message = if (result.isSuccess) "Kitap dikeldildi" else "Bu fa\u00fdl okalmady"
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kitaplarym", Modifier.weight(1f), color = ink, fontSize = 30.sp,
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
            Act(Ic.open, "Faýldan dikelt") { restore.launch(arrayOf("*/*")) }
            Act(Ic.moon, if (night) "Gündiz režimi" else "Gije režimi", onClick = onNight)
        }
        if (books.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Entek kitap ýok.\nAşakdaky “Täze kitap” düwmesine basyň.", color = ink)
        } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(books, key = { it.id }) { book ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(book.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(48.dp).height(76.dp).background(Covers[book.cover.coerceIn(Covers.indices)]))
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(book.title, fontSize = 19.sp, fontFamily = FontFamily.Serif,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${book.author} · ${book.chapters.size} bap", fontSize = 13.sp)
                        }
                        Act(Ic.trash, "Poz") { selected = book; deleting = true }
                    }
                }
            }
        }
        Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink)) {
            Icon(Ic.plus, null); Spacer(Modifier.width(8.dp)); Text("Täze kitap")
        }
    }

    if (adding) NewBookDialog(onDismiss = { adding = false }) { title, author ->
        update(books + Book(System.currentTimeMillis(), title, author))
        adding = false
    }

    val target = selected
    if (deleting && target != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Kitaby pozmaly my?") },
        text = { Text(target.title) },
        confirmButton = {
            TextButton(onClick = {
                update(books.filter { it.id != target.id }); selected = null; deleting = false
            }) { Text("Poz") }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Go\u00fdbolsun") } }
    )
}

@Composable
private fun NewBookDialog(onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("T\u00e4ze kitap") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Kitaby\u0148 ady") }, singleLine = true)
                OutlinedTextField(author, { author = it }, label = { Text("Awtor") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { onCreate(title.trim(), author.trim()) }) {
                Text("D\u00f6ret")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Go\u00fdbolsun") } }
    )
}
