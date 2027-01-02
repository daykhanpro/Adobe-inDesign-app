package com.partsez.kitapchy.ui.yazmak

import androidx.compose.ui.graphics.luminance
import com.partsez.kitapchy.ui.theme.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.partsez.kitapchy.data.Book
import com.partsez.kitapchy.data.Frame
import com.partsez.kitapchy.data.Images
import com.partsez.kitapchy.engine.PdfExporter
import com.partsez.kitapchy.ui.theme.BusyDialog
import com.partsez.kitapchy.ui.theme.rememberBusy
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Palette = listOf(0xFF000000, 0xFF14213D, 0xFFFFFFFF, 0xFFA8324A, 0xFFFFB000, 0xFF1F7A6D, 0xFF3B4CC0, 0xFFE3E3E0)
    .map { it.toInt() }

/** Free placement of text, pictures and shapes on any page. */
@Composable
fun FrameScreen(book: Book, onChange: (Book) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current.applicationContext
    val busy = rememberBusy()
    var index by remember { mutableStateOf(0) }
    var content by remember { mutableStateOf<Page?>(null) }
    // Frames are kept here while a finger moves them and saved when it lifts.
    var frames by remember { mutableStateOf(book.frames) }
    var selected by remember { mutableStateOf(-1) }
    val undo = remember { mutableStateListOf<List<Frame>>() }
    val redo = remember { mutableStateListOf<List<Frame>>() }
    var lastTyped by remember { mutableStateOf(0L) }
    var typedFrame by remember { mutableStateOf(-1) }
    val pictures = remember { mutableMapOf<String, Bitmap?>() }

    val plain = book.copy(frames = emptyList())
    LaunchedEffect(plain, index) {
        content = null
        content = withContext(Dispatchers.IO) {
            runCatching {
                val file = File.createTempFile("frames", ".pdf", context.cacheDir)
                try {
                    file.outputStream().use { PdfExporter.export(plain, it) }
                    // A page past the text has only frames; show it as empty paper.
                    runCatching { render(file, index, paper = false) }
                        .getOrElse { Page(render(file, 0).bitmap.also { it.eraseColor(0) }, render(file, 0).count) }
                } finally {
                    file.delete()
                }
            }.getOrNull()
        }
    }
    val count = maxOf(content?.count ?: 1, (frames.filter { !it.all }.maxOfOrNull { it.page } ?: 0) + 1, index + 1)

    fun snapshot() {
        redo.clear()
        lastTyped = 0L
        undo.add(book.frames)
        if (undo.size > 50) undo.removeAt(0)
    }
    fun commit(new: List<Frame>) {
        snapshot()
        frames = new
        onChange(book.copy(frames = new))
    }
    /** Quick keystrokes in one text frame make a single undo step. */
    fun type(value: String) {
        if (selected !in frames.indices) return
        val now = System.currentTimeMillis()
        val new = frames.mapIndexed { i, f -> if (i == selected) f.copy(text = value) else f }
        if (selected != typedFrame || now - lastTyped > 1000) snapshot()
        frames = new
        onChange(book.copy(frames = new))
        typedFrame = selected
        lastTyped = now
    }
    fun step(from: MutableList<List<Frame>>, to: MutableList<List<Frame>>) {
        if (from.isEmpty()) return
        to.add(book.frames)
        frames = from.removeAt(from.lastIndex)
        selected = -1
        lastTyped = 0L
        onChange(book.copy(frames = frames))
    }
    fun edit(change: (Frame) -> Frame) {
        if (selected in frames.indices) commit(frames.mapIndexed { i, f -> if (i == selected) change(f) else f })
    }
    fun add(type: String, image: String = "") {
        val h = when (type) { "line" -> 0.02f; "text" -> 0.12f; else -> 0.2f }
        commit(frames + Frame(index, type, 0.25f, 0.35f, 0.5f, h,
            text = if (type == "text") "Tekst" else "", image = image, behind = false))
        selected = frames.lastIndex
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) busy.run({ Images.import(context, uri) }) { result ->
            result.onSuccess { add("image", it) }
                .onFailure { Toast.makeText(context, "Surat okalmady", Toast.LENGTH_LONG).show() }
        }
    }
    fun bitmap(n: String) = pictures.getOrPut(n) { Images.file(n)?.let { BitmapFactory.decodeFile(it.path) } }

    val latest by rememberUpdatedState(book)
    val save by rememberUpdatedState(onChange)

    /** Topmost frame under a point given in page fractions; front frames first. */
    fun hit(x: Float, y: Float): Int {
        val here = frames.indices.filter { i ->
            val f = frames[i]
            f.on(index) && x >= f.x - 0.02f && x <= f.x + f.w + 0.02f && y >= f.y - 0.02f && y <= f.y + f.h + 0.02f
        }
        return here.lastOrNull { !frames[it].behind } ?: here.lastOrNull() ?: -1
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Act(Ic.back, "Yza", onClick = onBack)
            Spacer(Modifier.weight(1f))
            Act(Ic.prev, "Öňki sahypa", index > 0) { index--; selected = -1 }
            Text("${index + 1} / $count")
            Act(Ic.next, "Indiki sahypa", index < count - 1) { index++; selected = -1 }
            Spacer(Modifier.weight(1f))
            Act(Ic.undo, "Yza gaýtar", undo.isNotEmpty()) { step(undo, redo) }
            Act(Ic.redo, "Öňe gaýtar", redo.isNotEmpty()) { step(redo, undo) }
        }
        val (pageW, pageH) = PdfExporter.pageSize(book)
        Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFFBDBDB8)).padding(12.dp),
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.aspectRatio(pageW.toFloat() / pageH)
                .pointerInput(index) {
                    detectTapGestures { selected = hit(it.x / size.width, it.y / size.height) }
                }
                .pointerInput(index) {
                    var resize = false
                    var moved = false
                    var before = emptyList<Frame>()
                    fun finish() {
                        if (moved) {
                            undo.add(before)
                            redo.clear()
                            lastTyped = 0L
                            save(latest.copy(frames = frames))
                        }
                        moved = false
                    }
                    detectDragGestures(
                        onDragStart = { at ->
                            val x = at.x / size.width
                            val y = at.y / size.height
                            val current = frames.getOrNull(selected)?.takeIf { it.on(index) }
                            // The round handle at the lower right corner changes the size.
                            resize = current != null &&
                                (Offset((current.x + current.w) * size.width, (current.y + current.h) * size.height) - at)
                                    .getDistance() < 32.dp.toPx()
                            if (!resize) selected = hit(x, y)
                            before = frames
                        },
                        onDragEnd = { finish() },
                        onDragCancel = { finish() }
                    ) { event, amount ->
                        event.consume()
                        val dx = amount.x / size.width
                        val dy = amount.y / size.height
                        if (selected in frames.indices) {
                            moved = true
                            frames = frames.mapIndexed { i, f ->
                                if (i != selected) f
                                else if (resize) f.copy(w = (f.w + dx).coerceIn(0.03f, 1f), h = (f.h + dy).coerceIn(0.01f, 1f))
                                else f.copy(x = (f.x + dx).coerceIn(-f.w / 2, 1f - f.w / 2),
                                    y = (f.y + dy).coerceIn(-f.h / 2, 1f - f.h / 2))
                            }
                        }
                    }
                }) {
                val scale = size.width / pageW
                drawRect(Color.White)
                drawIntoCanvas { canvas ->
                    val c = canvas.nativeCanvas
                    c.save()
                    c.scale(scale, scale)
                    val own = frames.filter { it.on(index) }
                    own.filter { it.behind }.forEach { PdfExporter.drawFrame(c, book, it, ::bitmap) }
                    content?.let { c.drawBitmap(it.bitmap, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), null) }
                    own.filter { !it.behind }.forEach { PdfExporter.drawFrame(c, book, it, ::bitmap) }
                    c.restore()
                }
                frames.getOrNull(selected)?.takeIf { it.on(index) }?.let { f ->
                    val corner = Offset(f.x * size.width, f.y * size.height)
                    val area = Size(f.w * size.width, f.h * size.height)
                    drawRect(Color(0xFF2979FF), corner, area, style = Stroke(2.dp.toPx()))
                    drawCircle(Color(0xFF2979FF), 9.dp.toPx(), corner + Offset(area.width, area.height))
                }
            }
        }
        Column(Modifier.weight(0.8f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ add("text") }, { Text("Tekst") }, leadingIcon = { Icon(Ic.text, null) })
                AssistChip({ pick.launch("image/*") }, { Text("Surat") }, leadingIcon = { Icon(Ic.photo, null) })
                AssistChip({ add("rect") }, { Text("Dörtburçluk") }, leadingIcon = { Icon(Ic.rect, null) })
                AssistChip({ add("oval") }, { Text("Tegelek") }, leadingIcon = { Icon(Ic.oval, null) })
                AssistChip({ add("line") }, { Text("Çyzyk") }, leadingIcon = { Icon(Ic.line, null) })
            }
            val f = frames.getOrNull(selected)?.takeIf { it.on(index) }
            if (f == null) Text("Bu ýerde sahypanyň islendik ýerine tekst, surat ýa-da şekil goýup bilersiňiz. " +
                "Kitabyň esasy teksti baplarda ýazylýar, şrifti we gyralary “Bezeg”de sazlanýar.\n\n" +
                "Obýekt goşuň ýa-da üstüne basyp saýlaň. Süýşürip ýerini, gök tegelek bilen ölçegini üýtgediň.")
            else {
                if (f.type == "text") {
                    var text by remember(selected, index) { mutableStateOf(f.text) }
                    OutlinedTextField(text, { text = it; type(it) },
                        Modifier.fillMaxWidth(), label = { Text("Tekst") })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Harp: ${f.textSize}", Modifier.weight(1f))
                        OutlinedButton({ edit { it.copy(textSize = (it.textSize - 2).coerceAtLeast(6)) } }) { Icon(Ic.minus, "Kiçelt") }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton({ edit { it.copy(textSize = (it.textSize + 2).coerceAtMost(96)) } }) { Icon(Ic.plus, "Ulalt") }
                    }
                }
                if (f.type != "image") Row(Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Palette.forEach { color ->
                        Box(Modifier.size(36.dp).background(Color.Gray, CircleShape).padding(2.dp)
                            .background(Color(color), CircleShape).clickable { edit { it.copy(color = color) } },
                            contentAlignment = Alignment.Center) {
                            if (f.color == color) Icon(Ic.check, "Saýlanan reňk",
                                tint = if (Color(color).luminance() > 0.5f) Color.Black else Color.White)
                        }
                    }
                }
                if (f.type == "rect" || f.type == "oval") Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Içi reňkli", Modifier.weight(1f))
                    Switch(f.filled, { on -> edit { it.copy(filled = on) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ähli sahypalarda", Modifier.weight(1f))
                    Switch(f.all, { on -> edit { it.copy(all = on, page = index) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Esasy tekstiň aşagynda", Modifier.weight(1f))
                    Switch(f.behind, { on -> edit { it.copy(behind = on) } })
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({
                        val to = frames.lastIndex
                        commit(frames.toMutableList().apply { add(removeAt(selected)) })
                        selected = to
                    }) { Icon(Ic.toFront, null); Text(" Üste goý") }
                    OutlinedButton({
                        commit(frames.toMutableList().apply { add(0, removeAt(selected)) })
                        selected = 0
                    }) { Icon(Ic.toBack, null); Text(" Aşak goý") }
                    OutlinedButton({
                        val at = selected
                        selected = -1
                        commit(frames.filterIndexed { i, _ -> i != at })
                    }) { Icon(Ic.trash, null); Text(" Poz") }
                }
            }
        }
    }
    BusyDialog(busy)
}
