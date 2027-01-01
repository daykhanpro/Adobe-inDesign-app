package com.partsez.kitapchy.ui.yazmak

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.partsez.kitapchy.data.Images
import com.partsez.kitapchy.engine.PageSizes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.engine.Report
import com.partsez.kitapchy.engine.Styles
import com.partsez.kitapchy.ui.theme.Covers
import androidx.activity.compose.BackHandler
import com.partsez.kitapchy.engine.PdfExporter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.partsez.kitapchy.data.BookStore
import com.partsez.kitapchy.data.Chapter
import com.partsez.kitapchy.data.Stats
import com.partsez.kitapchy.engine.Epub
import com.partsez.kitapchy.engine.Import
import android.provider.OpenableColumns
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions

@Composable
fun BookScreen(store: BookStore, id: Long, onBack: () -> Unit) {
    var book by remember { mutableStateOf(store.load().first { it.id == id }) }
    var open by rememberSaveable { mutableStateOf(-1) }
    var deleting by remember { mutableStateOf(false) }

    val undo = remember { mutableStateListOf<List<Chapter>>() }
    val redo = remember { mutableStateListOf<List<Chapter>>() }
    var lastTyped by remember { mutableStateOf(0L) }

    val context = LocalContext.current.applicationContext
    val stats = remember { Stats(context) }
    var counting by remember { mutableStateOf(false) }

    fun change(new: Book) {
        book = new
        store.update(new)
    }
    /** typing = true merges quick keystrokes into one undo step. */
    fun update(chapters: List<Chapter>, typing: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!typing || now - lastTyped > 1000 || undo.isEmpty()) {
            undo.add(book.chapters)
            if (undo.size > 100) undo.removeAt(0)
        }
        lastTyped = if (typing) now else 0L
        // Only typed or pasted words count towards the daily goal.
        if (typing) chapters.getOrNull(open)?.let {
            stats.add(words(it.text) - words(book.chapters.getOrNull(open)?.text ?: ""))
        }
        redo.clear()
        change(book.copy(chapters = chapters))
    }
    fun step(from: MutableList<List<Chapter>>, to: MutableList<List<Chapter>>) {
        if (from.isEmpty()) return
        to.add(book.chapters)
        lastTyped = 0L
        change(book.copy(chapters = from.removeAt(from.lastIndex)))
    }
    fun move(i: Int, by: Int) =
        update(book.chapters.toMutableList().apply { add(i + by, removeAt(i)) })

    var renaming by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var previewing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Match?>(null) }
    var styling by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }

    fun back() { if (open >= 0) open = -1 else onBack() }
    BackHandler { back() }

    val export = fileSaver("application/pdf") { out -> PdfExporter.export(book, out) }
    val exportCover = fileSaver("application/pdf") { out -> PdfExporter.exportCover(book, out) }
    val backup = fileSaver("application/json") { out -> out.write(store.backup(book).toByteArray()) }

    val epub = fileSaver("application/epub+zip") { out -> Epub.export(book, out) }
    var cursor by rememberSaveable { mutableStateOf(0) }
    fun importImage(uri: Uri?, use: (String) -> Unit) {
        if (uri == null) return
        runCatching { Images.import(context, uri) }.onSuccess(use)
            .onFailure { Toast.makeText(context, "Surat okalmady", Toast.LENGTH_LONG).show() }
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        importImage(uri) { name ->
            val c = book.chapters.getOrNull(open) ?: return@importImage
            val at = cursor.coerceIn(0, c.text.length)
            val new = c.text.substring(0, at) + "\n[surat:$name]\n" + c.text.substring(at)
            update(book.chapters.mapIndexed { i, old -> if (i == open) c.copy(text = new) else old })
        }
    }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        importImage(uri) { change(book.copy(coverImage = it)) }
    }

    val pickText = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val resolver = context.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Bap"
            Import.read(resolver.openInputStream(uri)!!.use { it.readBytes() }, name)
        }.onSuccess {
            update(book.chapters + it)
            Toast.makeText(context, "${it.size} bap goşuldy", Toast.LENGTH_LONG).show()
        }.onFailure { Toast.makeText(context, "Faýl okalmady", Toast.LENGTH_LONG).show() }
    }

    if (previewing) {
        PreviewScreen(book) { previewing = false }
        return
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = { back() }) { Text("Yza") }
            TextButton(onClick = { step(undo, redo) }, enabled = undo.isNotEmpty()) { Text("\u21b6 Undo") }
            TextButton(onClick = { step(redo, undo) }, enabled = redo.isNotEmpty()) { Text("\u21b7 Redo") }
            TextButton(onClick = { finding = true }) { Text("G\u00f6zle") }
        }
        val chapter = book.chapters.getOrNull(open)
        if (chapter == null) {
            Text(book.title, fontSize = 28.sp, fontFamily = FontFamily.Serif)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = {
                    pickText.launch(arrayOf("text/plain",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                }) { Text("TXT/DOCX giriz") }
                TextButton(onClick = { epub.launch("kitap.epub") }, enabled = book.chapters.isNotEmpty()) { Text("EPUB çykar") }
                TextButton(onClick = { counting = true }) { Text("Statistika") }
            }
            Row {
                TextButton(onClick = { renaming = true }) { Text("Maglumatlar") }
                TextButton(onClick = { previewing = true }) { Text("G\u00f6r") }
                TextButton(onClick = { backup.launch("kitap.kitapchy.json") }) { Text("Fa\u00fdla sakla") }
            }
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(book.chapters) { i, c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { open = i }.padding(vertical = 14.dp)) {
                            Text("${i + 1}. " + c.title.ifBlank { "Atsyz bap" }, fontSize = 18.sp)
                            Text("${words(c.text)} s\u00f6z", fontSize = 13.sp)
                        }
                        TextButton(onClick = { move(i, -1) }, enabled = i > 0) { Text("\u2191") }
                        TextButton(onClick = { move(i, 1) }, enabled = i < book.chapters.lastIndex) { Text("\u2193") }
                    }
                    HorizontalDivider()
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { styling = true }, Modifier.weight(1f)) {
                    Text("Stil we da\u015flyk")
                }
                OutlinedButton(onClick = { checking = true }, Modifier.weight(1f)) {
                    Text("\u00c7ap barlagy")
                }
            }
            OutlinedButton(
                onClick = { export.launch("kitap.pdf") },
                enabled = book.chapters.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text("PDF \u00e7ykar (${PageSizes[book.size.coerceIn(PageSizes.indices)].name})") }
            Button(
                onClick = { update(book.chapters + Chapter("", "")); open = book.chapters.lastIndex },
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text("T\u00e4ze bap") }
        } else {
            fun edit(c: Chapter) = update(book.chapters.mapIndexed { i, old -> if (i == open) c else old }, typing = true)

            var field by remember(open) { mutableStateOf(TextFieldValue(chapter.text)) }
            // Undo, redo and replace change the text from outside the field.
            if (field.text != chapter.text) {
                val cursor = field.selection.end.coerceAtMost(chapter.text.length)
                field = TextFieldValue(chapter.text, TextRange(cursor))
            }
            val focus = remember { FocusRequester() }
            LaunchedEffect(target, open) {
                val match = target
                if (match != null && match.chapter == open) {
                    field = field.copy(selection = TextRange(match.start, match.end))
                    focus.requestFocus()
                    target = null
                }
            }
            OutlinedTextField(
                chapter.title, { edit(chapter.copy(title = it)) },
                label = { Text("Baby\u0148 ady") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                fun apply(new: TextFieldValue) {
                    field = new
                    update(book.chapters.mapIndexed { i, old -> if (i == open) chapter.copy(text = new.text) else old })
                }
                TextButton(onClick = { apply(wrap(field, "**")) }) { Text("G", fontWeight = FontWeight.Bold) }
                TextButton(onClick = { apply(wrap(field, "*")) }) { Text("\u00dd", fontStyle = FontStyle.Italic) }
                TextButton(onClick = { apply(prefix(field, "## ")) }) { Text("S\u00f6zba\u015fy") }
                TextButton(onClick = { apply(prefix(field, "> ")) }) { Text("Go\u015fgy") }
                TextButton(onClick = { cursor = field.selection.max; pickPhoto.launch("image/*") }) { Text("Surat") }
            }
            OutlinedTextField(
                field, {
                    field = it
                    if (it.text != chapter.text) edit(chapter.copy(text = it.text))
                },
                label = { Text("Tekst") },
                textStyle = TextStyle(fontFamily = FontFamily.Serif, fontSize = 17.sp, lineHeight = 27.sp),
                modifier = Modifier.fillMaxWidth().weight(1f).focusRequester(focus)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${words(chapter.text)} s\u00f6z", Modifier.weight(1f).padding(top = 12.dp))
                TextButton(onClick = { deleting = true }) { Text("Baby poz") }
            }
        }
    }

    if (renaming) InfoDialog(book, { renaming = false }) {
        change(it)
        renaming = false
    }

    if (counting) {
        var goal by remember { mutableStateOf(stats.goal.toString()) }
        val today = stats.day()
        val target = goal.toIntOrNull() ?: 0
        AlertDialog(
            onDismissRequest = { counting = false },
            title = { Text("Söz statistikasy") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(goal, { v ->
                        goal = v.filter { it.isDigit() }.take(5)
                        stats.goal = goal.toIntOrNull() ?: 0
                    }, label = { Text("Gündelik maksat (söz)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Text("Şu gün: $today / $target (ähli kitaplar)")
                    if (target > 0) LinearProgressIndicator({ (today.toFloat() / target).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                    HorizontalDivider()
                    (0L..6L).forEach {
                        val d = java.time.LocalDate.now().minusDays(it)
                        Text("$d: ${stats.day(d)} söz")
                    }
                    HorizontalDivider()
                    Text("Bu kitapda: ${book.chapters.sumOf { words(it.text) }} söz, ${book.chapters.size} bap")
                }
            },
            confirmButton = { TextButton(onClick = { counting = false }) { Text("Bolýar") } }
        )
    }

    if (finding) FindDialog(
        book.chapters,
        onOpen = { open = it.chapter; target = it; finding = false },
        onReplace = { update(it) },
        onDismiss = { finding = false }
    )

    if (styling) StyleDialog(
        book, ::change,
        onCover = { exportCover.launch("dashlyk.pdf") },
        onPhoto = { pickCover.launch("image/*") },
        onDismiss = { styling = false }
    )

    if (checking) {
        val report = remember(book) { PdfExporter.check(book) }
        CheckDialog(report) { checking = false }
    }

    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Baby pozmaly my?") },
        confirmButton = {
            TextButton(onClick = {
                val index = open
                open = -1
                deleting = false
                update(book.chapters.filterIndexed { i, _ -> i != index })
            }) { Text("Poz") }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Go\u00fdbolsun") } }
    )
}

private fun words(text: String) = text.split(Regex("\\s+")).count { it.isNotBlank() }

@Composable
private fun StyleDialog(book: Book, onChange: (Book) -> Unit, onCover: () -> Unit, onPhoto: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stil we da\u015flyk") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Styles.forEachIndexed { i, style ->
                    FilterChip(book.style == i, { onChange(book.copy(style = i)) }, { Text(style.name) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageSizes.forEachIndexed { i, s ->
                        FilterChip(book.size == i, { onChange(book.copy(size = i)) }, { Text(s.name) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Sahypa ba\u015fynda kitabyň ady", Modifier.weight(1f))
                    Switch(book.header, { onChange(book.copy(header = it)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mazmun sahypasy", Modifier.weight(1f))
                    Switch(book.toc, { onChange(book.copy(toc = it)) })
                }
                Text("Da\u015flygy\u0148 re\u0148ki")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Covers.forEachIndexed { i, color ->
                        Box(
                            Modifier.size(44.dp).background(color, CircleShape)
                                .clickable { onChange(book.copy(cover = i)) },
                            contentAlignment = Alignment.Center
                        ) { if (book.cover == i) Text("\u2713", color = Color.White) }
                    }
                }
                OutlinedButton(onClick = onPhoto, Modifier.fillMaxWidth()) { Text("Da\u015flyga surat goý") }
                if (book.coverImage.isNotEmpty()) {
                    TextButton(onClick = { onChange(book.copy(coverImage = "")) }) { Text("Da\u015flyk suratyny aýyr") }
                }
                OutlinedButton(onClick = onCover, Modifier.fillMaxWidth()) { Text("Da\u015flyk PDF \u00e7ykar") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Ta\u00fd\u00fdar") } }
    )
}

@Composable
private fun CheckDialog(report: Report, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("\u00c7ap barlagy") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${report.pages} sahypa (${report.size}), ${report.blank} sany bo\u015f sahypa")
                Text("Jildi\u0148 arka ini: %.1f mm".format(report.spineMm))
                HorizontalDivider()
                if (report.issues.isEmpty()) Text("Kem\u00e7ilik tapylmady")
                report.issues.forEach { Text("\u2022 $it") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Bol\u00fdar") } }
    )
}
