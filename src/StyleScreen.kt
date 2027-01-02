package com.partsez.kitapchy.ui.yazmak

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.partsez.kitapchy.ui.theme.*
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
fun StyleScreen(book: Book, onChange: (Book) -> Unit, onPhoto: () -> Unit, onObjects: () -> Unit, onBack: () -> Unit) {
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
            Act(Ic.back, "Yza", onClick = onBack)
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
        val pageScroll = rememberScrollState()
        val coverScroll = rememberScrollState()
        Column(Modifier.weight(1f).verticalScroll(if (cover) coverScroll else pageScroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (cover) {
                Section("Reňk")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Covers.forEachIndexed { i, color ->
                        Box(Modifier.size(44.dp).background(color, CircleShape).clickable { onChange(book.copy(cover = i)) },
                            contentAlignment = Alignment.Center) {
                            if (book.cover == i) Icon(Ic.check, "Saýlanan", tint = Color.White)
                        }
                    }
                }
                HorizontalDivider()
                Section("Surat")
                OutlinedButton(onPhoto, Modifier.fillMaxWidth()) { Text("Daşlyga surat goý") }
                if (book.coverImage.isNotEmpty()) {
                    TextButton({ onChange(book.copy(coverImage = "")) }) { Text("Daşlyk suratyny aýyr") }
                }
            } else {
                OutlinedButton(onObjects, Modifier.fillMaxWidth()) {
                    Icon(Ic.shapes, null); Spacer(Modifier.width(8.dp)); Text("Obýektler: tekst, surat, şekil")
                }
                Group("Harp") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Styles.forEachIndexed { i, style -> FilterChip(book.style == i, { onChange(book.copy(style = i)) }, { Text(style.name) }) }
                    }
                    FontSettings(book) { onChange(book.copy(design = it)) }
                }
                Group("Ölçeg") {
                fun mm(points: Int) = (points * 25.4f / 72f + 0.5f).toInt()
                val d = book.design
                var w by remember { mutableStateOf(if (d.width == 0) "" else d.width.toString()) }
                var h by remember { mutableStateOf(if (d.height == 0) "" else d.height.toString()) }
                val custom = d.width > 0 && d.height > 0
                val partial = (d.width > 0) != (d.height > 0)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageSizes.forEachIndexed { i, size ->
                        FilterChip(!custom && book.size == i, {
                            w = ""; h = ""
                            onChange(book.copy(size = i, design = d.copy(width = 0, height = 0)))
                        }, { Text(size.name) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
                    OutlinedTextField(w, {
                        w = it.filter(Char::isDigit).take(3)
                        onChange(book.copy(design = d.copy(width = w.toIntOrNull() ?: 0)))
                    }, Modifier.weight(1f), label = { Text("Öz ini, mm") },
                        supportingText = { Text("Adaty: ${mm(PageSizes[book.size.coerceIn(PageSizes.indices)].w)}") }, isError = partial && d.width == 0,
                        singleLine = true, keyboardOptions = number)
                    OutlinedTextField(h, {
                        h = it.filter(Char::isDigit).take(3)
                        onChange(book.copy(design = d.copy(height = h.toIntOrNull() ?: 0)))
                    }, Modifier.weight(1f), label = { Text("Beýikligi, mm") },
                        supportingText = { Text("Adaty: ${mm(PageSizes[book.size.coerceIn(PageSizes.indices)].h)}") }, isError = partial && d.height == 0,
                        singleLine = true, keyboardOptions = number)
                }
                if (partial) Text("Öz ölçegi üçin ini hem, beýikligi hem ýazyň.", color = MaterialTheme.colorScheme.error)
                else if (custom) {
                    val wrong = d.width !in 70..420 || d.height !in 100..600
                    Text((if (wrong) "Çäk: ini 70–420, beýikligi 100–600. " else "") +
                        "Ulanylýan ölçeg: ${d.width.coerceIn(70, 420)}×${d.height.coerceIn(100, 600)} mm",
                        color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
                }
                Group("Gyralar") { MarginSettings(book) { onChange(book.copy(design = it)) } }
                Group("Kolontitul") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sahypa başynda ýazgy", Modifier.weight(1f))
                        Switch(book.header, { onChange(book.copy(header = it)) })
                    }
                    HeadSettings(book.design) { onChange(book.copy(design = it)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mazmun sahypasy", Modifier.weight(1f))
                    Switch(book.toc, { onChange(book.copy(toc = it)) })
                }
            }
        }
    }
}

/** A titled part that opens and closes. */
@Composable
private fun Group(name: String, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(name) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Icon(if (open) Ic.up else Ic.down, if (open) "Ýap" else "Aç")
    }
    if (open) Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    HorizontalDivider()
}

@Composable
private fun Section(name: String) = Text(name, style = MaterialTheme.typography.titleMedium)
