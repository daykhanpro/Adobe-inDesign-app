package com.partsez.kitapchy.ui.yazmak

import com.partsez.kitapchy.ui.theme.*
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.roundToInt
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

internal class Page(val bitmap: Bitmap, val count: Int)

internal fun render(file: File, index: Int, paper: Boolean = true): Page =
    PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
        pdf.openPage(index).use { page ->
            // Large custom pages are drawn smaller, to save memory.
            val zoom = minOf(3f, 2000f / maxOf(page.width, page.height))
            val bitmap = Bitmap.createBitmap((page.width * zoom).toInt(), (page.height * zoom).toInt(), Bitmap.Config.ARGB_8888)
            if (paper) bitmap.eraseColor(android.graphics.Color.WHITE)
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
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(index) { scale = 1f; offset = Offset.Zero }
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
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant).safeDrawingPadding().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.align(Alignment.Start)) { Act(Ic.back, "Yza", onClick = onBack) }
        val total by rememberUpdatedState(page?.count ?: 0)
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var drag = 0f
                var pinched = false
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.count { it.pressed } > 1) pinched = true
                    scale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                    val pan = event.calculatePan()
                    if (scale > 1f) {
                        val x = size.width * (scale - 1) / 2
                        val y = size.height * (scale - 1) / 2
                        offset = Offset((offset.x + pan.x).coerceIn(-x, x), (offset.y + pan.y).coerceIn(-y, y))
                    } else {
                        offset = Offset.Zero
                        drag += pan.x
                    }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                if (!pinched && scale == 1f && abs(drag) > size.width * 0.15f) {
                    index = (index + if (drag < 0) 1 else -1).coerceIn(0, maxOf(0, total - 1))
                }
            }
        }, contentAlignment = Alignment.Center) {
            val shown = page
            when {
                failed -> Text("Sahypany g\u00f6rkezip bolmady")
                shown == null -> CircularProgressIndicator()
                else -> Image(shown.bitmap.asImageBitmap(), "Sahypa ${index + 1}", Modifier.fillMaxSize()
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y })
            }
        }
        val count = page?.count ?: 0
        if (count > 1) Slider(index.toFloat(), { index = it.roundToInt() }, valueRange = 0f..(count - 1).toFloat())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = { index-- }, enabled = index > 0) { Icon(Ic.prev, "Öňki sahypa") }
            Text("${index + 1} / $count")
            Button(onClick = { index++ }, enabled = index < count - 1) { Icon(Ic.next, "Indiki sahypa") }
        }
    }
}
