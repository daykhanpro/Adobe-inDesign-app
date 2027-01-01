package com.partsez.kitapchy.ui.tekje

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

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text("Kitap tekj\u00e4m", color = ink, fontSize = 32.sp,
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
        Text(if (books.isEmpty()) "Ilkinji kitaby\u0148y d\u00f6ret" else "${books.size} kitap", color = ink)
        TextButton(onClick = onNight) { Text(if (night) "Gündiz režimi" else "Gije režimi") }

        Column {
            LazyRow(
                Modifier.fillMaxWidth().height(240.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                items(books, key = { it.id }) { book -> Spine(book) { selected = book } }
            }
            Box(Modifier.fillMaxWidth().height(10.dp).background(ink))
        }

        selected?.let { book ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text(book.title, fontSize = 22.sp, fontFamily = FontFamily.Serif)
                    Text(book.author)
                    Row {
                        Button(onClick = { onOpen(book.id) }) { Text("A\u00e7") }
                        TextButton(onClick = { deleting = true }) { Text("Poz") }
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))
        OutlinedButton(
            onClick = { restore.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Fa\u00fdldan dikelt") }
        Button(
            onClick = { adding = true },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink)
        ) { Text("T\u00e4ze kitap d\u00f6ret") }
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
private fun Spine(book: Book, onClick: () -> Unit) {
    val height = 180 + (book.title.length % 4) * 18
    Box(
        Modifier.width(58.dp).height(height.dp)
            .background(Covers[book.cover.coerceIn(Covers.indices)], RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(book.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
            modifier = Modifier.requiredWidth((height - 24).dp).rotate(-90f))
    }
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
