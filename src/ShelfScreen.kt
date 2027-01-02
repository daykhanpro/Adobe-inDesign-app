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
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.partsez.kitapchy.data.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.data.BookStore
import com.partsez.kitapchy.ui.theme.*

@Composable
fun ShelfScreen(store: BookStore, night: Boolean, onNight: () -> Unit, onOpen: (Long) -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    var books by remember { mutableStateOf(store.load()) }
    var adding by remember { mutableStateOf(false) }

    fun update(list: List<Book>) { books = list; store.save(list) }

    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(0) }
    var deleted by remember { mutableStateOf(store.deleted) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(deleted) {
        val gone = deleted ?: return@LaunchedEffect
        val answer = snackbar.showSnackbar("“${gone.title}” pozuldy", "Yzyna gaýtar",
            withDismissAction = true, duration = SnackbarDuration.Indefinite)
        if (answer == SnackbarResult.ActionPerformed) store.undoDelete() else store.forgetDeleted()
        books = store.load()
        deleted = null
    }
    val shown = books.filter { it.title.contains(query.trim(), true) || it.author.contains(query.trim(), true) }
        .let { list ->
            when (sort) {
                1 -> list.sortedBy { it.title.lowercase() }
                2 -> list.sortedBy { it.author.lowercase() }
                else -> list.sortedByDescending { it.id }
            }
        }

    val context = LocalContext.current.applicationContext
    val busy = rememberBusy()
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy.run({
                store.restore(context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
            }) { result ->
                books = store.load()
                val message = if (result.isSuccess) "Kitap dikeldildi" else "Bu fa\u00fdl okalmady"
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kitaplarym", Modifier.weight(1f), color = ink, fontSize = 30.sp,
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
            Box {
                var more by remember { mutableStateOf(false) }
                Act(Ic.more, "Ýene") { more = true }
                DropdownMenu(more, { more = false }) {
                    DropdownMenuItem({ Text("Faýldan dikelt") }, { more = false; restore.launch(arrayOf("*/*")) },
                        leadingIcon = { Icon(Ic.open, null) })
                    DropdownMenuItem({ Text(if (night) "Gündiz režimi" else "Gije režimi") }, { more = false; onNight() },
                        leadingIcon = { Icon(Ic.moon, null) })
                }
            }
        }
        if (books.isNotEmpty()) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                placeholder = { Text("Ady ýa-da awtory boýunça gözle") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Täzeler", "Ady", "Awtor").forEachIndexed { i, name ->
                    FilterChip(sort == i, { sort = i }, { Text(name) })
                }
            }
        }
        if (books.isNotEmpty() && shown.isEmpty()) Text("Hiç zat tapylmady", color = ink)
        if (books.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Entek kitap ýok.\nAşakdaky “Täze kitap” düwmesine basyň.", color = ink)
        } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(shown, key = { it.id }) { book ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(book.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverThumb(book)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(book.title, fontSize = 19.sp, fontFamily = FontFamily.Serif,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${book.author} · ${book.chapters.size} bap", fontSize = 13.sp)
                        }
                        Box {
                            var more by remember { mutableStateOf(false) }
                            Act(Ic.more, "Kitap menýusy") { more = true }
                            DropdownMenu(more, { more = false }) {
                                DropdownMenuItem({ Text("Kitaby poz") },
                                    { more = false; store.delete(book.id); books = store.load(); deleted = store.deleted },
                                    leadingIcon = { Icon(Ic.trash, null) })
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar)
        Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink)) {
            Icon(Ic.plus, null); Spacer(Modifier.width(8.dp)); Text("Täze kitap")
        }
    }

    BusyDialog(busy)

    if (adding) NewBookDialog(onDismiss = { adding = false }) { title, author ->
        update(books + Book(System.currentTimeMillis(), title, author))
        adding = false
    }


}

@Composable
private fun CoverThumb(book: Book) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, book.coverImage) {
        value = withContext(Dispatchers.IO) {
            Images.file(book.coverImage)?.let {
                val (w, h) = Images.size(it)
                val o = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(w, h) / 300) }
                BitmapFactory.decodeFile(it.path, o)
            }
        }
    }
    val size = Modifier.width(48.dp).height(76.dp)
    val image = bitmap
    if (image != null) Image(image.asImageBitmap(), null, size, contentScale = ContentScale.Crop)
    else Box(size.background(Covers[book.cover.coerceIn(Covers.indices)]))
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
