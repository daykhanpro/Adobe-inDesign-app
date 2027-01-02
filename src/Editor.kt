package com.partsez.kitapchy.ui.yazmak

import com.partsez.kitapchy.ui.theme.*
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.partsez.kitapchy.engine.Marks
import com.partsez.kitapchy.data.Images
import com.partsez.kitapchy.data.Pic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val inline = Regex("(\\*\\*\\*|\\*\\*|\\*)(?=\\S)(.+?)(?<=\\S)\\1")

/** Shows formatting instead of the marks; the stored text does not change. */
val BookText = VisualTransformation { source ->
    val text = source.text
    val hidden = BooleanArray(text.length)
    val shown = text.toCharArray()
    val labels = mutableMapOf<Int, Pair<Int, String>>()
    val spans = mutableListOf<Triple<SpanStyle, Int, Int>>()

    fun rich(part: String, base: Int) {
        inline.findAll(part).forEach { m ->
            val mark = m.groupValues[1].length
            val from = base + m.range.first
            val to = base + m.range.last + 1
            for (i in 0 until mark) { hidden[from + i] = true; hidden[to - 1 - i] = true }
            if (mark >= 2) spans.add(Triple(SpanStyle(fontWeight = FontWeight.Bold), from, to))
            if (mark != 2) spans.add(Triple(SpanStyle(fontStyle = FontStyle.Italic), from, to))
            rich(m.groupValues[2], from + mark)
        }
    }

    var at = 0
    var pictures = 0
    text.split('\n').forEach { line ->
        val end = at + line.length
        when {
            Images.parse(line) != null -> labels[at] = end to "[ Surat ${++pictures} ]"
            line.startsWith("## ") -> {
                for (i in at until at + 3) hidden[i] = true
                spans.add(Triple(SpanStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold), at, end))
                rich(line.substring(3), at + 3)
            }
            line.startsWith(">") -> {
                shown[at] = '\u2503'
                spans.add(Triple(SpanStyle(fontStyle = FontStyle.Italic), at, end))
                rich(line.substring(1), at + 1)
            }
            else -> {
                if (Marks.cells(line) != null) line.forEachIndexed { k, ch -> if (ch == '|') shown[at + k] = '\u2502' }
                rich(line, at)
            }
        }
        at = end + 1
    }

    // A footnote is shown as its number; tapping it opens its text.
    Marks.note.findAll(text).forEachIndexed { n, m -> labels[m.range.first] = (m.range.last + 1) to "[${n + 1}]" }

    val out = StringBuilder()
    val toShown = IntArray(text.length + 1)
    val toSource = mutableListOf<Int>()
    var i = 0
    while (i < text.length) {
        val label = labels[i]
        if (label != null) {
            val (end, name) = label
            val start = out.length
            out.append(name)
            for (k in name.indices) toSource.add(if (k == 0) i else end)
            for (k in i until end) toShown[k] = start
            i = end
            continue
        }
        toShown[i] = out.length
        if (!hidden[i]) { out.append(shown[i]); toSource.add(i) }
        i++
    }
    toShown[text.length] = out.length
    toSource.add(text.length)

    val result = AnnotatedString.Builder(out.toString())
    spans.forEach { (style, a, b) -> if (toShown[b] > toShown[a]) result.addStyle(style, toShown[a], toShown[b]) }
    TransformedText(result.toAnnotatedString(), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = toShown[offset.coerceIn(0, text.length)]
        override fun transformedToOriginal(offset: Int) = toSource[offset.coerceIn(0, toSource.lastIndex)]
    })
}

/** Deleting one character of a picture line removes the whole picture line. */
fun keepPictures(old: String, new: TextFieldValue): TextFieldValue {
    val p = new.selection.start
    if (new.text.length != old.length - 1 || p !in old.indices || old.removeRange(p, p + 1) != new.text) return new
    if (old[p] == '\n') return new
    Marks.note.findAll(old).firstOrNull { p in it.range }?.let {
        return TextFieldValue(old.removeRange(it.range.first, it.range.last + 1), androidx.compose.ui.text.TextRange(it.range.first))
    }
    val start = old.lastIndexOf('\n', p).let { if (it < 0) 0 else it + 1 }
    val end = old.indexOf('\n', p).let { if (it < 0) old.length else it }
    if (Images.parse(old.substring(start, end)) == null) return new
    return TextFieldValue(old.removeRange(start, end), androidx.compose.ui.text.TextRange(start))
}

@Composable
private fun Thumb(name: String, modifier: Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, name) {
        value = withContext(Dispatchers.IO) {
            Images.file(name)?.let {
                val (w, h) = Images.size(it)
                val o = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(w, h) / 400) }
                BitmapFactory.decodeFile(it.path, o)
            }
        }
    }
    bitmap?.let { Image(it.asImageBitmap(), "Surat", modifier) } ?: Box(modifier)
}

/** The chapter's pictures; tapping one opens its size and place settings. */
@Composable
fun PictureStrip(text: String, compact: Boolean, selected: Int?, onSelect: (Int?) -> Unit, onChange: (String) -> Unit) {
    val lines = text.split('\n')
    val found = lines.indices.filter { Images.parse(lines[it]) != null }
    if (found.isEmpty()) return
    if (!compact) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        found.forEachIndexed { n, index ->
            Column(Modifier.clickable { onSelect(index) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Thumb(Images.parse(lines[index])!!.name, Modifier.size(56.dp))
                Text("Surat ${n + 1}", fontSize = 11.sp)
            }
        }
    }
    val index = selected ?: return
    val pic = lines.getOrNull(index)?.let { Images.parse(it) } ?: return
    fun set(new: Pic) = onChange(lines.toMutableList().apply { this[index] = new.line }.joinToString("\n"))
    fun move(by: Int) {
        val to = index + by
        if (to !in lines.indices) return
        onChange(lines.toMutableList().apply { add(to, removeAt(index)) }.joinToString("\n"))
        onSelect(to)
    }
    AlertDialog(
        onDismissRequest = { onSelect(null) },
        title = { Text("Surat sazlamalary") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Thumb(pic.name, Modifier.fillMaxWidth().height(160.dp))
                Text("\u00d6l\u00e7egi (sahypanyň ini boýunça)")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(25, 50, 75, 100).forEach { FilterChip(pic.width == it, { set(pic.copy(width = it)) }, { Text("$it%") }) }
                }
                Text("Ýerleşişi")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("l" to "Çepde", "c" to "Ortada", "r" to "Sagda").forEach { (key, name) ->
                        FilterChip(pic.align == key, { set(pic.copy(align = key)) }, { Text(name) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tekst suratyň ýanyndan aýlansyn (25–50%, çepde ýa sagda)", Modifier.weight(1f))
                    Switch(pic.wrap, { on ->
                        set(if (on) pic.copy(wrap = true, width = pic.width.coerceAtMost(50),
                            align = if (pic.align == "c") "l" else pic.align) else pic.copy(wrap = false))
                    })
                }
                var caption by remember(index) { mutableStateOf(pic.caption) }
                OutlinedTextField(caption, { caption = it.replace("\n", " "); set(pic.copy(caption = caption)) },
                    label = { Text("Surat astyndaky ýazgy") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ move(-1) }, enabled = index > 0) { Icon(Ic.up, null); Text("Ýokary") }
                    OutlinedButton({ move(1) }, enabled = index < lines.lastIndex) { Icon(Ic.down, null); Text("Aşak") }
                }
                TextButton({
                    onSelect(null)
                    onChange(lines.filterIndexed { i, _ -> i != index }.joinToString("\n"))
                }) { Text("Suraty aýyr") }
            }
        },
        confirmButton = { TextButton({ onSelect(null) }) { Text("Taýýar") } }
    )
}
