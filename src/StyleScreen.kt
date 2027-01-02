package com.partsez.kitapchy.ui.yazmak

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.engine.PageSizes
import com.partsez.kitapchy.engine.PdfExporter
import com.partsez.kitapchy.engine.Styles
import com.partsez.kitapchy.ui.theme.Covers
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun StyleScreen(book: Book, onChange: (Book) -> Unit, onCover: () -> Unit, onPhoto: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val cache = LocalContext.current.cacheDir
    var cover by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<Page?>(null) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(book, cover) {
        delay(150)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                // A file of its own, so an older render still running cannot damage it.
                val file = File.createTempFile("style", ".pdf", cache)
                try {
                    file.outputStream().use {
                        if (cover) PdfExporter.exportCover(book, it) else PdfExporter.export(book, it)
                    }
                    render(file, if (cover) 0 else PdfExporter.firstChapterPage(book))
                } finally {
                    file.delete()
                }
            }
        }
        page = result.getOrNull()
        failed = result.isFailure
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onBack) { Text("Yza") }
            Spacer(Modifier.weight(1f))
            FilterChip(!cover, { cover = false }, { Text("Sahypa") })
            FilterChip(cover, { cover = true }, { Text("Daşlyk") })
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFFE3E3E0)).padding(12.dp),
            contentAlignment = Alignment.Center) {
            val shown = page
            if (failed) Text("Görkezip bolmady", color = Color.Black)
            else if (shown == null) CircularProgressIndicator()
            else Image(shown.bitmap.asImageBitmap(), "Öňünden görnüş", Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PageSizes.forEachIndexed { i, s -> FilterChip(book.size == i, { onChange(book.copy(size = i)) }, { Text(s.name) }) }
            }
            Styles.forEachIndexed { i, style -> FilterChip(book.style == i, { onChange(book.copy(style = i)) }, { Text(style.name) }) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sahypa başynda kitabyň ady", Modifier.weight(1f))
                Switch(book.header, { onChange(book.copy(header = it)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mazmun sahypasy", Modifier.weight(1f))
                Switch(book.toc, { onChange(book.copy(toc = it)) })
            }
            Text("Daşlygyň reňki")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Covers.forEachIndexed { i, color ->
                    Box(Modifier.size(44.dp).background(color, CircleShape)
                        .clickable { cover = true; onChange(book.copy(cover = i)) },
                        contentAlignment = Alignment.Center) { if (book.cover == i) Text("\u2713", color = Color.White) }
                }
            }
            OutlinedButton({ cover = true; onPhoto() }, Modifier.fillMaxWidth()) { Text("Daşlyga surat goý") }
            if (book.coverImage.isNotEmpty()) {
                TextButton({ onChange(book.copy(coverImage = "")) }) { Text("Daşlyk suratyny aýyr") }
            }
            OutlinedButton(onCover, Modifier.fillMaxWidth()) { Text("Daşlyk PDF çykar") }
            DesignSettings(book.design) { cover = false; onChange(book.copy(design = it)) }
        }
    }
}
