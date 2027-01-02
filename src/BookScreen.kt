package com.partsez.kitapchy.ui.yazmak

import androidx.compose.ui.focus.onFocusChanged
import com.partsez.kitapchy.ui.theme.*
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.pointer.pointerInput

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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

    var warnEpub by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var previewing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Match?>(null) }
    var styling by remember { mutableStateOf(false) }
    var framing by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }

    fun back() { if (open >= 0) open = -1 else onBack() }
    BackHandler { back() }

    val export = fileSaver("application/pdf") { out -> PdfExporter.export(book, out) }
    val exportCover = fileSaver("application/pdf") { out -> PdfExporter.exportCover(book, out) }
    val backup = fileSaver("application/json") { out -> out.write(store.backup(book).toByteArray()) }

    val epub = fileSaver("application/epub+zip") { out -> Epub.export(book, out) }
    var cursor by rememberSaveable { mutableStateOf(0) }
    val busy = rememberBusy()
    fun importImage(uri: Uri?, use: (String) -> Unit) {
        if (uri == null) return
        busy.run({ Images.import(context, uri) }) { result ->
            result.onSuccess(use)
                .onFailure { Toast.makeText(context, "Surat okalmady", Toast.LENGTH_LONG).show() }
        }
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
        if (uri != null) busy.run({
            val resolver = context.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Bap"
            Import.read(resolver.openInputStream(uri)!!.use { it.readBytes() }, name)
        }) { result ->
            result.onSuccess {
                update(book.chapters + it)
                Toast.makeText(context, "${it.size} bap goşuldy", Toast.LENGTH_LONG).show()
            }.onFailure { Toast.makeText(context, "Faýl okalmady", Toast.LENGTH_LONG).show() }
        }
    }

    if (previewing) {
        PreviewScreen(book) { previewing = false }
        return
    }

    if (styling) {
        StyleScreen(
            book, ::change,
            onCover = { exportCover.launch("dashlyk.pdf") },
            onPhoto = { pickCover.launch("image/*") },
            onBack = { styling = false }
        )
        BusyDialog(busy)
        return
    }

    if (framing) {
        FrameScreen(book, ::change) { framing = false }
        return
    }

    var menu by remember { mutableStateOf(false) }
    val chapter = book.chapters.getOrNull(open)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Act(Ic.back, "Yza") { back() }
            Text(if (chapter == null) book.title else "${ordinal(open + 1)} bap", Modifier.weight(1f),
                fontSize = 20.sp, fontFamily = FontFamily.Serif, maxLines = 1)
            Act(Ic.undo, "Yza gaýtar", undo.isNotEmpty()) { step(undo, redo) }
            Act(Ic.redo, "Öňe gaýtar", redo.isNotEmpty()) { step(redo, undo) }
            Act(Ic.search, "Gözle") { finding = true }
            if (chapter == null) Act(Ic.eye, "Gör") { previewing = true }
            else Box {
                var more by remember { mutableStateOf(false) }
                Act(Ic.more, "Ýene") { more = true }
                DropdownMenu(more, { more = false }) {
                    DropdownMenuItem({ Text("Baby pozmak") }, { more = false; deleting = true },
                        leadingIcon = { Icon(Ic.trash, null) })
                }
            }
        }
        if (chapter == null) {
            if (book.chapters.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("Entek bap ýok.\nAşakdaky “Täze bap” düwmesine basyp ýazyp başlaň.")
            } else {
            val listState = rememberLazyListState()
            val scope = rememberCoroutineScope()
            var drag by remember { mutableStateOf<List<Chapter>?>(null) }
            var dragged by remember { mutableStateOf(-1) }
            fun under(y: Float) = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { y >= it.offset && y <= it.offset + it.size }?.index
            fun finish() {
                drag?.let { if (it != book.chapters) update(it) }
                drag = null
                dragged = -1
            }
            if (book.chapters.size > 1) Text("Tertibi üýtgetmek üçin baby basyp saklap süýşüriň", Modifier.padding(horizontal = 16.dp), fontSize = 12.sp)
            LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp).pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { at -> under(at.y)?.let { dragged = it; drag = book.chapters } },
                    onDragEnd = { finish() },
                    onDragCancel = { finish() }
                ) { event, _ ->
                    event.consume()
                    val y = event.position.y
                    val to = under(y)
                    val list = drag
                    if (list != null && to != null && to != dragged) {
                        drag = list.toMutableList().apply { add(to, removeAt(dragged)) }
                        dragged = to
                    }
                    val edge = 64.dp.toPx()
                    if (y < edge) scope.launch { listState.scrollBy(-24f) }
                    else if (y > size.height - edge) scope.launch { listState.scrollBy(24f) }
                }
            }, state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(drag ?: book.chapters) { i, c ->
                    Card(Modifier.fillMaxWidth().clickable { open = i },
                        colors = if (i == dragged) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                            else CardDefaults.cardColors()) {
                        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                                Text("${i + 1}. " + c.title.ifBlank { "Atsyz bap" }, fontSize = 17.sp)
                                Text("${words(c.text)} söz", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            }
            Button(onClick = { update(book.chapters + Chapter("", "")); open = book.chapters.lastIndex },
                modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp)) {
                Icon(Ic.plus, null); Spacer(Modifier.width(8.dp)); Text("Täze bap")
            }
            HorizontalDivider()
            Row {
                Tool(Ic.info, "Maglumat") { renaming = true }
                Tool(Ic.brush, "Bezeg") { styling = true }
                Tool(Ic.shapes, "Obýektler") { framing = true }
                Tool(Ic.check, "Barlag") { checking = true }
                Tool(Ic.share, "Faýllar") { menu = true }
            }
        } else {
            fun edit(c: Chapter) = update(book.chapters.mapIndexed { i, old -> if (i == open) c else old }, typing = true)

            var field by remember(open) { mutableStateOf(TextFieldValue(chapter.text)) }
            // Undo, redo and replace change the text from outside the field.
            if (field.text != chapter.text) {
                val at = field.selection.end.coerceAtMost(chapter.text.length)
                field = TextFieldValue(chapter.text, TextRange(at))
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
            fun apply(new: TextFieldValue) {
                field = new
                update(book.chapters.mapIndexed { i, old -> if (i == open) chapter.copy(text = new.text) else old })
            }
            val side = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            // While the text is being typed, everything but the text and the tools steps aside.
            var typing by remember { mutableStateOf(false) }
            val compact = WindowInsets.isImeVisible && typing
            if (!compact) OutlinedTextField(chapter.title, { edit(chapter.copy(title = it)) },
                placeholder = { Text("Babyň adyny ýazyň") }, singleLine = true, modifier = side)
            OutlinedTextField(field, {
                    val new = keepPictures(field.text, it)
                    field = new
                    if (new.text != chapter.text) edit(chapter.copy(text = new.text))
                },
                visualTransformation = BookText,
                placeholder = { Text("Teksti şu ýere ýazyň…") },
                textStyle = TextStyle(fontFamily = FontFamily.Serif, fontSize = 17.sp, lineHeight = 27.sp),
                modifier = side.padding(top = 8.dp).weight(1f).focusRequester(focus).onFocusChanged { typing = it.isFocused })
            if (!compact) Text("${words(chapter.text)} söz", side.padding(vertical = 4.dp), fontSize = 12.sp)
            PictureStrip(chapter.text, compact) { text ->
                update(book.chapters.mapIndexed { i, old -> if (i == open) chapter.copy(text = text) else old })
            }
            fun insert(block: String) {
                val at = field.selection.max
                val out = field.text.substring(0, at) + block + field.text.substring(at)
                apply(TextFieldValue(out, TextRange(at + block.length)))
            }
            Row {
                Tool(Ic.bold, "Galyň", label = !compact) { apply(wrap(field, "**")) }
                Tool(Ic.italic, "Ýapgyt", label = !compact) { apply(wrap(field, "*")) }
                Tool(Ic.heading, "Sözbaşy", label = !compact) { apply(prefix(field, "## ")) }
                Tool(Ic.poem, "Goşgy", label = !compact) { apply(prefix(field, "> ")) }
                Tool(Ic.photo, "Surat", label = !compact) { cursor = field.selection.max; pickPhoto.launch("image/*") }
                Tool(Ic.table, "Jedwel", label = !compact) { insert("\n| Sütün 1 | Sütün 2 |\n|  |  |\n") }
                Tool(Ic.note, "Bellik", label = !compact) { insert("[^Bellik]") }
            }
        }
    }

    if (menu) Menu(listOfNotNull(
        if (book.chapters.isEmpty()) null else Choice(Ic.share, "PDF çykar", "Çap etmek üçin") { export.launch("kitap.pdf") },
        if (book.chapters.isEmpty()) null else Choice(Ic.share, "EPUB çykar", "Elektron kitap") { if (book.frames.isEmpty()) epub.launch("kitap.epub") else warnEpub = true },
        Choice(Ic.open, "TXT / DOCX giriz", "Taýýar teksti baplara goş") {
            pickText.launch(arrayOf("text/plain", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
        },
        Choice(Ic.save, "Ätiýaçlyk nusga", "Kitaby faýla sakla") { backup.launch("kitap.kitapchy.json") },
        Choice(Ic.stats, "Statistika", "Gündelik söz maksady") { counting = true }
    )) { menu = false }

    if (warnEpub) AlertDialog(
        onDismissRequest = { warnEpub = false },
        title = { Text("EPUB-da obýektler bolmaz") },
        text = { Text("“Obýektler” ekranynda goşan tekst, surat we şekilleriňiz EPUB faýlyna geçmeýär. PDF-de olar saklanýar.") },
        confirmButton = { TextButton({ warnEpub = false; epub.launch("kitap.epub") }) { Text("Dowam et") } },
        dismissButton = { TextButton({ warnEpub = false }) { Text("Goýbolsun") } }
    )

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

    if (checking) {
        val report by produceState<Result<Report>?>(null, book) {
            value = withContext(Dispatchers.Default) { runCatching { PdfExporter.check(book) } }
        }
        val result = report
        val ready = result?.getOrNull()
        if (ready != null) CheckDialog(ready) { checking = false }
        else AlertDialog(
            onDismissRequest = { checking = false },
            confirmButton = { TextButton(onClick = { checking = false }) { Text("Ýap") } },
            text = { if (result == null) CircularProgressIndicator() else Text("Barlap bolmady") }
        )
    }

    BusyDialog(busy)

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

/** Turkmen ordinal: 6-njy, 9-njy, 10-njy, but 7-nji, 20-nji, 100-nji. */
private fun ordinal(n: Int) =
    "$n-" + if (n % 10 == 6 || n % 10 == 9 || n % 100 in listOf(10, 30, 40, 60, 90)) "njy" else "nji"

private fun words(text: String) = text.split(Regex("\\s+")).count { it.isNotBlank() }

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
