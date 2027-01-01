package com.partsez.kitapchy.ui.yazmak

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.engine.PdfExporter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Page(val bitmap: Bitmap, val count: Int)

private fun render(file: File, index: Int): Page =
    PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
        pdf.openPage(index).use { page ->
            val bitmap = Bitmap.createBitmap(page.width * 3, page.height * 3, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            Page(bitmap, pdf.pageCount)
        }
    }

/** Shows the real PDF, so the preview matches the exported file exactly. */
@Composable
fun PreviewScreen(book: Book, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val cache = LocalContext.current.cacheDir
    var index by remember { mutableStateOf(0) }
    var file by remember { mutableStateOf<File?>(null) }
    var page by remember { mutableStateOf<Page?>(null) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(book) {
        runCatching {
            withContext(Dispatchers.IO) {
                File(cache, "preview.pdf").also { f -> f.outputStream().use { PdfExporter.export(book, it) } }
            }
        }.onSuccess { file = it }.onFailure { failed = true }
    }
    LaunchedEffect(file, index) {
        val f = file ?: return@LaunchedEffect
        runCatching { withContext(Dispatchers.IO) { render(f, index) } }
            .onSuccess { page = it }.onFailure { failed = true }
    }

    Column(
        Modifier.fillMaxSize().background(Color(0xFFE3E3E0)).safeDrawingPadding().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TextButton(onClick = onBack, Modifier.align(Alignment.Start)) { Text("Yza") }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val shown = page
            when {
                failed -> Text("Sahypany g\u00f6rkezip bolmady")
                shown == null -> CircularProgressIndicator()
                else -> Image(shown.bitmap.asImageBitmap(), "Sahypa ${index + 1}", Modifier.fillMaxSize())
            }
        }
        val count = page?.count ?: 0
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = { index-- }, enabled = index > 0) { Text("\u2190") }
            Text("${index + 1} / $count")
            Button(onClick = { index++ }, enabled = index < count - 1) { Text("\u2192") }
        }
    }
}
